package com.nicostream.demo;
import android.app.*;import android.os.*;import android.content.*;import org.json.*;import java.io.*;
import org.bouncycastle.tls.*;import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto;import java.net.*;import java.security.SecureRandom;

/** Emulator-only receiver/Keystore/QR/player-command verification. No video provider needed. */
public class RemoteTVInstrumentation extends PersonalChannelsInstrumentation {
 static class Client implements AutoCloseable {
  Socket socket;TlsClientProtocol tls;DataInputStream input;DataOutputStream out;
  Client(int port,JSONObject c)throws Exception {socket=new Socket("127.0.0.1",port);socket.setSoTimeout(4000);tls=new TlsClientProtocol(socket.getInputStream(),socket.getOutputStream());
   tls.connect(new PSKTlsClient(new BcTlsCrypto(new SecureRandom()),new BasicTlsPSKIdentity(c.getString("id"),RemoteTVProtocol.key(c.getString("key")))){protected ProtocolVersion[] getSupportedVersions(){return new ProtocolVersion[]{ProtocolVersion.TLSv12};}protected int[] getSupportedCipherSuites(){return new int[]{CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256};}});
   input=new DataInputStream(tls.getInputStream());out=new DataOutputStream(tls.getOutputStream());
   JSONObject hello=RemoteTVProtocol.packet("hello").put("identity",c.getString("id")).put("name","QA iPhone");hello.put("proof",RemoteTVProtocol.proof(c.getString("key"),hello.getString("id")+c.getString("id")+"QA iPhone"));RemoteTVServer.send(out,hello);
  }
  JSONObject read()throws Exception{return RemoteTVServer.read(input);}
  JSONObject command(String command,Double value)throws Exception {JSONObject p=RemoteTVProtocol.packet("command").put("command",command);if(value!=null)p.put("value",value);RemoteTVServer.send(out,p);for(int i=0;i<20;i++){JSONObject r=read();if(p.getString("id").equals(r.optString("replyTo")))return r;}throw new IOException("No acknowledgment");}
  public void close()throws IOException{socket.close();}
 }
 @Override public void onStart(){Bundle result=new Bundle();boolean previous=false;try{
  app=(MainActivity)startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext(),"com.nicostream.demo.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();Thread.sleep(1500);previous=app.remoteTV.enabled();output=new File(app.getExternalFilesDir(null),"remote-tv-qa");output.mkdirs();
  ui(()->{app.cancelJob();app.prefs.edit().putBoolean("remoteTV.enabled",true).apply();app.remoteTV.resume();});
  for(int i=0;i<100&&!app.remoteTV.ready;i++)Thread.sleep(100);check(app.remoteTV.ready,"Bonjour service registered on Android TV");
  ui(()->app.remoteTV.pair());Thread.sleep(300);screenshot("associa-iphone-tv");
  JSONObject enrollment; synchronized(app.remoteTV){enrollment=new JSONObject(app.remoteTV.pairing.toString());}
  JSONObject individual;
  try(Client c=new Client(app.remoteTV.server.port(),enrollment)){JSONObject paired=c.read();check("paired".equals(paired.optString("kind")),"QR enrolls phone");individual=paired.getJSONObject("credential");check("androidTV".equals(individual.optString("device")),"Receiver classified as TV");check(!enrollment.getString("key").equals(individual.getString("key")),"Individual rotated secret");}
  try(Client c=new Client(app.remoteTV.server.port(),individual)){
   JSONObject state=c.read();check("state".equals(state.optString("kind")),"Authenticated phone receives state");check(!state.toString().contains("serverKey"),"State excludes engine key");
   ui(()->{app.screen="player";app.selected=new JSONObject().put("title","Synthetic fixture");app.player=new androidx.media3.exoplayer.ExoPlayer.Builder(app).build();});
   check("ack".equals(c.command("volume",.25).optString("kind")),"Volume command accepted");ui(()->check(Math.abs(app.player.getVolume()-.25)<.001,"Command updates actual ExoPlayer"));
   check("ack".equals(c.command("play",null).optString("kind")),"Play acknowledged");ui(()->check(app.player.getPlayWhenReady(),"Actual player playWhenReady set"));
   check("ack".equals(c.command("pause",null).optString("kind")),"Pause acknowledged");ui(()->check(!app.player.getPlayWhenReady(),"Actual player paused"));
   JSONObject invalid=RemoteTVProtocol.packet("command").put("command","watch").put("selection",new JSONObject().put("path","https://private/token"));RemoteTVServer.send(c.out,invalid);JSONObject error;do{error=c.read();}while(!invalid.getString("id").equals(error.optString("replyTo")));check("error".equals(error.optString("kind")),"Arbitrary URLs rejected");
   ui(()->{app.remoteTV.peers.clear();app.remoteTV.save();});Thread.sleep(1300);check(!app.remoteTV.authorized(individual.getString("id")),"Revocation removes authorization");
  }
  ui(()->{app.remoteTV.settings();});screenshot("impostazioni-telecomando-tv");
  result.putInt("assertions",assertions);finish(Activity.RESULT_OK,result);
 }catch(Throwable failure){StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));result.putString("failure",trace.toString());finish(1,result);
 }finally{if(app!=null){final boolean restore=previous;try{ui(()->{app.remoteTV.close();app.prefs.edit().putBoolean("remoteTV.enabled",restore).apply();if(app.player!=null){app.player.release();app.player=null;}});}catch(Exception ignored){}}}}
}
