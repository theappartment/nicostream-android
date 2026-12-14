package com.nicostream.demo;
import org.json.*;
import java.net.URI;
import java.util.*;
final class PersonalLiveChannel {
    final String id,name,address;
    PersonalLiveChannel(String id,String name,String address)throws Exception {
        this.id=id==null?UUID.randomUUID().toString():id;this.name=name.trim();this.address=address.trim();
        if(this.name.isEmpty()||this.name.length()>80||!validAddress(this.address))throw new Exception("Inserisci un nome (massimo 80 caratteri) e un indirizzo HTTPS valido, senza nome utente o password nell’indirizzo.");
    }
    static boolean validAddress(String address){try{URI u=new URI(address);return address.length()<=4096&&"https".equals(u.getScheme())&&u.getHost()!=null&&!u.getHost().isEmpty()&&u.getUserInfo()==null&&!u.getHost().equalsIgnoreCase("nicostream.theappartment.it");}catch(Exception e){return false;}}
    boolean direct(){try{String path=new URI(address).getPath().toLowerCase(Locale.ROOT);return path.endsWith(".m3u8")||path.endsWith(".mp4")||path.endsWith(".m4v");}catch(Exception e){return false;}}
    JSONObject json()throws Exception {return new JSONObject().put("id",id).put("name",name).put("address",address);}
    JSONObject media(String uid)throws Exception {return new JSONObject().put("id","personal:"+uid+":"+id).put("title",name).put("url",address).put("personalOwner",uid).put("personalLive",true).put("isLive",true).put("isPlayable",true).put("isPlugin",false).put("addonId","personal-live").put("tag","IN DIRETTA");}
    static boolean owned(JSONObject media,String uid){return media!=null&&uid!=null&&!uid.isEmpty()&&media.optBoolean("personalLive")&&uid.equals(media.optString("personalOwner"))&&validAddress(media.optString("url"));}
}
