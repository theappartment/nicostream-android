package com.nicostream.demo;
import org.json.*;
import org.junit.Test;
import org.bouncycastle.tls.*;
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto;
import java.net.*;import java.io.*;import java.security.SecureRandom;import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

public class RemoteTVTransportTest {
    @Test public void tlsPairingProofCommandsDeduplicationRevocationAndWrongKey()throws Exception {
        String enrollment=RemoteTVProtocol.id(),enrollmentKey=RemoteTVProtocol.secret(),individual=RemoteTVProtocol.id(),individualKey=RemoteTVProtocol.secret();
        AtomicBoolean paired=new AtomicBoolean(),revoked=new AtomicBoolean();AtomicInteger commands=new AtomicInteger();
        RemoteTVServer.Delegate delegate=new RemoteTVServer.Delegate(){
            public String key(String id){return id.equals(enrollment)&&!paired.get()?enrollmentKey:id.equals(individual)&&!revoked.get()?individualKey:null;}
            public JSONObject hello(JSONObject p,String identity)throws Exception {
                String key=key(identity);if(key==null||!RemoteTVProtocol.verifies(p.optString("proof"),key,p.getString("id")+identity+p.getString("name")))return null;
                if(identity.equals(enrollment)){paired.set(true);return RemoteTVProtocol.packet("paired").put("credential",new JSONObject().put("id",individual).put("key",individualKey));}
                return RemoteTVProtocol.packet("state").put("state",snapshot());
            }
            public boolean authorized(String id){return id.equals(individual)&&!revoked.get();}
            public JSONObject snapshot(){try{return new JSONObject().put("position",2580);}catch(Exception e){throw new RuntimeException(e);}}
            public void command(String id,JSONObject p,java.util.function.Consumer<String> done){commands.incrementAndGet();done.accept("");}
        };
        try(RemoteTVServer host=new RemoteTVServer(delegate)){
            try(Client client=new Client(host.port(),enrollment,enrollmentKey)){JSONObject p=client.hello(enrollment,enrollmentKey);assertEquals("paired",p.getString("kind"));assertNotEquals(enrollmentKey,p.getJSONObject("credential").getString("key"));}
            try(Client client=new Client(host.port(),individual,individualKey)){
                assertEquals(2580,client.hello(individual,individualKey).getJSONObject("state").getInt("position"));
                JSONObject command=RemoteTVProtocol.packet("command").put("command","seek").put("value",2580);client.send(command);JSONObject ack=client.read();assertEquals("ack",ack.getString("kind"));assertEquals(command.getString("id"),ack.getString("replyTo"));
                client.send(command);client.send(RemoteTVProtocol.packet("ping"));assertEquals("pong",client.read().getString("kind"));assertEquals(1,commands.get());
                revoked.set(true);Thread.sleep(1200);try{while(true)client.read();}catch(IOException expected){}
            }
            try{new Client(host.port(),individual,RemoteTVProtocol.secret()).close();fail("Wrong TLS key accepted");}catch(IOException expected){}
            try{new Client(host.port(),enrollment,enrollmentKey).close();fail("Consumed QR accepted");}catch(IOException expected){}
        }
    }
    static class Client implements AutoCloseable {
        final Socket socket;final TlsClientProtocol tls;final DataInputStream input;final DataOutputStream output;
        Client(int port,String id,String key)throws Exception {
            socket=new Socket("127.0.0.1",port);socket.setSoTimeout(3000);tls=new TlsClientProtocol(socket.getInputStream(),socket.getOutputStream());
            try{tls.connect(new PSKTlsClient(new BcTlsCrypto(new SecureRandom()),new BasicTlsPSKIdentity(id,java.util.Base64.getDecoder().decode(key))){protected ProtocolVersion[] getSupportedVersions(){return new ProtocolVersion[]{ProtocolVersion.TLSv12};}protected int[] getSupportedCipherSuites(){return new int[]{CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256};}});}catch(Exception e){socket.close();throw e;}
            input=new DataInputStream(tls.getInputStream());output=new DataOutputStream(tls.getOutputStream());
        }
        JSONObject hello(String id,String key)throws Exception {JSONObject p=RemoteTVProtocol.packet("hello").put("identity",id).put("name","Test iPhone");p.put("proof",RemoteTVProtocol.proof(key,p.getString("id")+id+"Test iPhone"));send(p);return read();}
        void send(JSONObject p)throws Exception{RemoteTVServer.send(output,p);}JSONObject read()throws Exception{return RemoteTVServer.read(input);}public void close()throws IOException{socket.close();}
    }
}
