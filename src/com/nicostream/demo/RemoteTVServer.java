package com.nicostream.demo;

import org.json.*;
import org.bouncycastle.tls.*;
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Bounded local-only TLS-PSK receiver. No trust-all certificates or plaintext commands. */
final class RemoteTVServer implements AutoCloseable {
    interface Delegate {
        String key(String identity);
        JSONObject hello(JSONObject packet,String tlsIdentity)throws Exception;
        JSONObject snapshot();
        boolean authorized(String identity);
        void command(String identity,JSONObject packet,java.util.function.Consumer<String> done);
    }
    final Delegate delegate;
    final ServerSocket listener;
    final ExecutorService workers=new ThreadPoolExecutor(0,4,20,TimeUnit.SECONDS,new SynchronousQueue<>());
    final ScheduledExecutorService scheduler=Executors.newSingleThreadScheduledExecutor();
    final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    final Deque<Long> attempts=new ArrayDeque<>();
    volatile boolean closed;
    RemoteTVServer(Delegate delegate)throws IOException {
        this.delegate=delegate;listener=new ServerSocket(0,4);
        Thread accept=new Thread(()->{while(!closed){try{
            Socket socket=listener.accept();long now=System.nanoTime();
            synchronized(attempts){while(!attempts.isEmpty()&&now-attempts.peekFirst()>TimeUnit.MINUTES.toNanos(1))attempts.removeFirst();if(attempts.size()>=30){socket.close();continue;}attempts.addLast(now);}
            sockets.add(socket);try{workers.execute(()->serve(socket));}catch(RejectedExecutionException e){sockets.remove(socket);socket.close();}
        }catch(IOException e){if(!closed)close();}}},"NicoFlix-TV-listener");accept.setDaemon(true);accept.start();
    }
    int port(){return listener.getLocalPort();}
    void serve(Socket socket){
        ScheduledFuture<?> pulse=null;TlsServerProtocol tls=null;Writer writer=null;
        try {
            socket.setSoTimeout(10000);socket.setTcpNoDelay(true);socket.setKeepAlive(true);
            final String[] identity={""};
            TlsPSKIdentityManager manager=new TlsPSKIdentityManager(){public byte[] getHint(){return new byte[0];}public byte[] getPSK(byte[] id){
                String value=new String(id,StandardCharsets.UTF_8);if(!RemoteTVProtocol.uuid(value))return null;
                String secret=delegate.key(value);byte[] key=secret==null?null:RemoteTVProtocol.key(secret);if(key!=null)identity[0]=value;return key;
            }};
            tls=new TlsServerProtocol(socket.getInputStream(),socket.getOutputStream());
            tls.accept(new PSKTlsServer(new BcTlsCrypto(new SecureRandom()),manager){
                // PSK has no certificate: do not advertise OCSP status extensions.
                protected boolean allowCertificateStatus(){return false;}
                protected boolean allowMultiCertStatus(){return false;}
                protected ProtocolVersion[] getSupportedVersions(){return new ProtocolVersion[]{ProtocolVersion.TLSv12};}
                protected int[] getSupportedCipherSuites(){return new int[]{CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256};}
            });
            final DataInputStream input=new DataInputStream(tls.getInputStream());final DataOutputStream output=new DataOutputStream(tls.getOutputStream());
            JSONObject hello=read(input);if(!"hello".equals(hello.optString("kind"))||!identity[0].equals(hello.optString("identity")))return;
            JSONObject paired=delegate.hello(hello,identity[0]);
            if(paired==null)return;
            send(output,paired);
            if("paired".equals(paired.optString("kind")))return; // Reconnect with the individual key.
            socket.setSoTimeout(15000);
            writer=new Writer(socket,output);final Writer outgoing=writer;
            final RemoteTVProtocol.Recent recent=new RemoteTVProtocol.Recent();recent.accept(hello.optString("id"));
            pulse=scheduler.scheduleAtFixedRate(()->{try{if(!delegate.authorized(identity[0])){socket.close();return;}outgoing.enqueue(RemoteTVProtocol.packet("state").put("state",delegate.snapshot()));}catch(Exception e){try{socket.close();}catch(Exception ignored){}}},1,1,TimeUnit.SECONDS);
            long window=System.nanoTime();int count=0;
            while(!closed&&delegate.authorized(identity[0])){
                JSONObject packet=read(input);long now=System.nanoTime();if(now-window>TimeUnit.SECONDS.toNanos(1)){window=now;count=0;}if(++count>30)break;
                if(!recent.accept(packet.optString("id")))continue;
                if("ping".equals(packet.optString("kind"))){outgoing.enqueue(RemoteTVProtocol.packet("pong"));continue;}
                if(!"command".equals(packet.optString("kind")))break;
                delegate.command(identity[0],packet,error->{try{if(!delegate.authorized(identity[0]))return;outgoing.enqueue(RemoteTVProtocol.packet(error.isEmpty()?"ack":"error").put("replyTo",packet.getString("id")).put("text",error));}catch(Exception e){try{socket.close();}catch(Exception ignored){}}});
            }
        }catch(Exception ignored){ // No keys, content URLs or packet payloads in logs.
        }finally{if(pulse!=null)pulse.cancel(false);if(writer!=null)writer.queue.shutdownNow();try{socket.close();}catch(Exception ignored){}sockets.remove(socket);}
    }
    final class Writer {
        final Socket socket;final DataOutputStream output;
        final java.util.concurrent.atomic.AtomicInteger bytes=new java.util.concurrent.atomic.AtomicInteger();
        final ExecutorService queue=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64));
        Writer(Socket socket,DataOutputStream output){this.socket=socket;this.output=output;}
        void enqueue(JSONObject packet){
            int size=packet.toString().getBytes(StandardCharsets.UTF_8).length+4;
            if(size>RemoteTVProtocol.MAX_FRAME+4||bytes.addAndGet(size)>262144){disconnect();return;}
            try{queue.execute(()->{
                ScheduledFuture<?> timeout=null;
                try{timeout=scheduler.schedule(this::disconnect,8,TimeUnit.SECONDS);send(output,packet);}catch(Exception e){disconnect();}
                finally{bytes.addAndGet(-size);if(timeout!=null)timeout.cancel(false);}
            });}catch(RejectedExecutionException e){disconnect();}
        }
        void disconnect(){try{socket.close();}catch(Exception ignored){}}
    }
    static JSONObject read(DataInputStream input)throws Exception {
        int size=input.readInt();if(size<=0||size>RemoteTVProtocol.MAX_FRAME)throw new IOException("Frame limit");
        byte[] body=new byte[size];input.readFully(body);JSONObject packet=new JSONObject(new String(body,StandardCharsets.UTF_8));
        if(packet.optInt("version")!=1||!RemoteTVProtocol.uuid(packet.optString("id")))throw new IOException("Protocol version");return packet;
    }
    static void send(DataOutputStream output,JSONObject packet)throws Exception {
        byte[] body=packet.toString().getBytes(StandardCharsets.UTF_8);if(body.length>RemoteTVProtocol.MAX_FRAME)throw new IOException("Frame limit");
        synchronized(output){output.writeInt(body.length);output.write(body);output.flush();}
    }
    public void close(){closed=true;try{listener.close();}catch(Exception ignored){}for(Socket s:sockets)try{s.close();}catch(Exception ignored){}workers.shutdownNow();scheduler.shutdownNow();}
}
