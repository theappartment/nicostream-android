package com.nicostream.demo;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Wire v1 shared with Apple. Public catalog identity only, never stream URLs. */
final class RemoteTVProtocol {
    static final int MAX_FRAME=65536;
    static String id(){return UUID.randomUUID().toString();}
    static String secret(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.getEncoder().encodeToString(b);}
    static boolean uuid(String value){try{return UUID.fromString(value).toString().equalsIgnoreCase(value);}catch(Exception e){return false;}}
    static JSONObject packet(String kind)throws JSONException{return new JSONObject().put("version",1).put("id",id()).put("kind",kind);}
    static byte[] key(String value){try{byte[] k=Base64.getDecoder().decode(value);return k.length==32?k:null;}catch(Exception e){return null;}}
    static String proof(String key,String message)throws Exception {Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(Base64.getDecoder().decode(key),"HmacSHA256"));return Base64.getEncoder().encodeToString(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));}
    static boolean verifies(String provided,String key,String message){try{return MessageDigest.isEqual(Base64.getDecoder().decode(provided),Base64.getDecoder().decode(proof(key,message)));}catch(Exception e){return false;}}
    static boolean validSelection(JSONObject s){
        if(s==null)return false;
        long title=s.optLong("titleID"),episode=s.optLong("episodeID",-1);String path=s.optString("path"),series=s.optString("seriesPath");
        if(title<=0||episode<0||s.optString("title").length()>300||s.optString("seriesTitle").length()>300)return false;
        if(!path.matches("^/it/(titles/"+title+"-[A-Za-z0-9_-]+|watch/"+title+"(?:\\?e="+episode+")?)$"))return false;
        if(!series.isEmpty()&&!series.matches("^/it/titles/"+title+"-[A-Za-z0-9_-]+$"))return false;
        if(s.optInt("season",0)<0||s.optInt("season",0)>1000||s.optInt("episode",0)<0||s.optInt("episode",0)>10000)return false;
        return (!s.has("startAt")||(Double.isFinite(s.optDouble("startAt"))&&s.optDouble("startAt")>=0&&s.optDouble("startAt")<=604800))&&(!s.has("duration")||(Double.isFinite(s.optDouble("duration"))&&s.optDouble("duration")>0&&s.optDouble("duration")<=604800));
    }
    static final class Recent {
        final LinkedHashSet<String> ids=new LinkedHashSet<>();
        boolean accept(String id){if(!uuid(id)||!ids.add(id))return false;if(ids.size()>256)ids.remove(ids.iterator().next());return true;}
    }
}
