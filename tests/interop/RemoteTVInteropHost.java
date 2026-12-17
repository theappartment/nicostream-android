package com.nicostream.demo;
import java.nio.file.*;import java.nio.file.attribute.*;import java.util.*;import java.util.concurrent.*;import org.json.*;
public class RemoteTVInteropHost {
 public static void main(String[] args)throws Exception {
  String id=RemoteTVProtocol.id(),serverID=RemoteTVProtocol.id(),key=RemoteTVProtocol.secret();
  JSONObject credential=new JSONObject().put("id",id).put("server",serverID).put("service","NicoFlix-Test-TV").put("name","Test Android TV").put("key",key).put("device","androidTV");
  RemoteTVServer host=new RemoteTVServer(new RemoteTVServer.Delegate(){
   public String key(String identity){return identity.equals(id)?key:null;}
   public boolean authorized(String identity){return identity.equals(id);}
   public JSONObject hello(JSONObject p,String identity)throws Exception {if(!RemoteTVProtocol.verifies(p.optString("proof"),key,p.getString("id")+identity+p.getString("name")))return null;return RemoteTVProtocol.packet("state").put("state",snapshot());}
   public JSONObject snapshot(){try{return new JSONObject("{\"title\":\"Android TV fixture\",\"subtitle\":\"\",\"poster\":\"\",\"playing\":true,\"buffering\":false,\"position\":2580,\"duration\":3600,\"volume\":1,\"canControl\":true,\"live\":false,\"tab\":\"TV\",\"page\":\"\",\"cards\":[],\"next\":false,\"skip\":\"\",\"subtitles\":[],\"audio\":[],\"subtitleID\":\"\",\"audioID\":\"\",\"resume\":false,\"busy\":false,\"notice\":\"\"}");}catch(Exception e){throw new RuntimeException(e);}}
   public void command(String identity,JSONObject p,java.util.function.Consumer<String> done){done.accept("watch".equals(p.optString("command"))&&!RemoteTVProtocol.validSelection(p.optJSONObject("selection"))?"Invalid public selection":"");}
  });
  Path out=Paths.get(args[0]);Files.write(out,new JSONObject().put("credential",credential).put("port",host.port()).toString().getBytes("UTF-8"));Files.setPosixFilePermissions(out,PosixFilePermissions.fromString("rw-------"));
  Runtime.getRuntime().addShutdownHook(new Thread(()->host.close()));Thread.sleep(300000);host.close();
 }
}
