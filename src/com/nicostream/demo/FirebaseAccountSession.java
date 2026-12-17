package com.nicostream.demo;
import org.json.*;
import java.util.*;
/** Firebase REST auth, with only the refresh token persisted through PrivateStore. */
final class FirebaseAccountSession {
    interface Transport {JSONObject request(String url,JSONObject body,boolean form,String bearer)throws Exception;}
    static final class Identity {final String uid,email,name;final boolean verified;Identity(String uid,String email,boolean verified){this(uid,email,"",verified);}Identity(String uid,String email,String name,boolean verified){this.uid=uid;this.email=email;this.name=name;this.verified=verified;}}
    static final class Profile {final String uid,email,name,photo;Profile(String uid,JSONObject value){this.uid=uid;email=value.optString("email");name=nickname(value.optString("nickname"));photo=photo(value.optString("photo"));}String label(){return name.isEmpty()?"Profilo":name;}}
    static String nickname(String raw){String value=raw.trim();return value.length()>=2&&value.length()<=32&&!value.contains("@")&&!value.matches("(?s).*[\\p{Cntrl}].*")?value:"";}
    static String photo(String value){if(value.length()>64000)return "";try{byte[] bytes=Base64.getDecoder().decode(value);return bytes.length>=4&&bytes.length<=48000&&(bytes[0]&255)==255&&(bytes[1]&255)==216&&(bytes[bytes.length-2]&255)==255&&(bytes[bytes.length-1]&255)==217?value:"";}catch(Exception invalid){return "";}}
    private JSONObject savedProfiles()throws Exception {String raw=store.read("account.profiles");return raw==null?new JSONObject():new JSONObject(raw);}
    synchronized List<Profile> profiles()throws Exception {JSONObject values=savedProfiles();List<Profile> result=new ArrayList<>();Iterator<String> keys=values.keys();while(keys.hasNext()){String uid=keys.next();JSONObject value=values.optJSONObject(uid);if(value!=null&&!value.optString("refresh").isEmpty())result.add(new Profile(uid,value));}result.sort(Comparator.comparing(Profile::label,String.CASE_INSENSITIVE_ORDER).thenComparing(p->p.uid));return Collections.unmodifiableList(result);}
    private void remember(Identity identity,String refresh)throws Exception {JSONObject values=savedProfiles();JSONObject before=values.optJSONObject(identity.uid);values.put(identity.uid,new JSONObject().put("email",identity.email).put("nickname",identity.name).put("photo",before==null?"":photo(before.optString("photo"))).put("refresh",refresh));store.write("account.profiles",values.toString());store.write("account.refresh",refresh);}
    /** Fetch public profile names off the auth executor; never activate another account. */
    void refreshProfileNames()throws Exception {
        for(Profile profile:profiles())try{
            String original,bearer,rotated="";
            synchronized(this){JSONObject saved=savedProfiles().optJSONObject(profile.uid);if(saved==null)continue;original=saved.getString("refresh");bearer=profile.uid.equals(currentUID)?token:"";}
            if(bearer.isEmpty()){
                JSONObject response=transport.request("https://securetoken.googleapis.com/v1/token?key="+apiKey,new JSONObject().put("grant_type","refresh_token").put("refresh_token",original),true,"");
                bearer=response.getString("id_token");Identity checked=lookup(bearer,profile.uid);if(!checked.verified)continue;rotated=response.getString("refresh_token");
            }
            String path="projects/nicoflix-social/databases/(default)/documents/profiles/"+java.net.URLEncoder.encode(profile.uid,"UTF-8");
            JSONObject document=transport.request("https://firestore.googleapis.com/v1/"+path,null,false,bearer);
            if(document.has("name")&&!document.optString("name").equals(path))continue;
            JSONObject fields=document.optJSONObject("fields"),field=fields==null?null:fields.optJSONObject("nickname");String label=field==null?"":nickname(field.optString("stringValue"));
            String picture="";boolean photoFetched=false;
            try{JSONObject image=transport.request("https://firestore.googleapis.com/v1/"+path.replace("/profiles/","/profilePhotos/"),null,false,bearer);JSONObject imageFields=image.optJSONObject("fields"),jpeg=imageFields==null?null:imageFields.optJSONObject("jpeg");picture=jpeg==null?"":photo(jpeg.optString("stringValue"));photoFetched=true;}catch(Exception ignored){}
            if(label.isEmpty()&&!photoFetched)continue;
            synchronized(this){JSONObject values=savedProfiles(),current=values.optJSONObject(profile.uid);if(current==null||!original.equals(current.optString("refresh")))continue;
                if(!label.isEmpty())current.put("nickname",label);if(photoFetched)current.put("photo",picture);if(!rotated.isEmpty())current.put("refresh",rotated);store.write("account.profiles",values.toString());
                if(!rotated.isEmpty()&&original.equals(store.read("account.refresh")))store.write("account.refresh",rotated);
            }
        }catch(Exception ignored){/* Keep the cached nickname and normal playback when offline. */}
    }
    synchronized Identity select(String uid)throws Exception {JSONObject profile=savedProfiles().optJSONObject(uid);if(profile==null||profile.optString("refresh").isEmpty())throw new Exception("Profilo non disponibile. Accedi di nuovo");token="";currentUID="";expiresAt=0;return refresh(profile.getString("refresh"),uid);}
    synchronized void suspend()throws Exception {token="";currentUID="";expiresAt=0;store.remove("account.refresh");}
    private final PrivateStore store;private final Transport transport;private final String apiKey;
    private volatile String token="";
    private String currentUID="";private long expiresAt;
    synchronized String libraryBearer(String uid)throws Exception {
        if(!uid.equals(currentUID)||token.isEmpty())throw new Exception("Sessione account non valida");
        if(System.currentTimeMillis()+60000>=expiresAt){Identity fresh=restore();if(fresh==null||!fresh.verified||!uid.equals(fresh.uid))throw new Exception("Sessione account non valida");}
        return token;
    }
    String bearer()throws Exception {if(token.isEmpty())throw new Exception("Sessione account non valida");return token;}
    FirebaseAccountSession(PrivateStore store,Transport transport,String apiKey){this.store=store;this.transport=transport;this.apiKey=apiKey;}
    private Identity lookup(String value,String expected)throws Exception {
        JSONObject response=transport.request("https://identitytoolkit.googleapis.com/v1/accounts:lookup?key="+apiKey,new JSONObject().put("idToken",value),false,"");
        JSONObject user=response.getJSONArray("users").getJSONObject(0);String uid=user.optString("localId");
        if(uid.isEmpty()||uid.length()>128||user.optBoolean("disabled")||!expected.isEmpty()&&!expected.equals(uid))throw new Exception("Sessione account non valida");
        JSONObject saved=savedProfiles().optJSONObject(uid);return new Identity(uid,user.optString("email"),saved==null?"":nickname(saved.optString("nickname")),user.optBoolean("emailVerified"));
    }
    synchronized Identity login(String email,String password,boolean register)throws Exception {
        if(email.trim().isEmpty()||password.isEmpty()||register&&password.length()<8)throw new Exception("Inserisci email e password; per un nuovo account usa almeno 8 caratteri.");
        JSONObject response=transport.request("https://identitytoolkit.googleapis.com/v1/accounts:"+(register?"signUp":"signInWithPassword")+"?key="+apiKey,new JSONObject().put("email",email.trim()).put("password",password).put("returnSecureToken",true),false,"");
        String fresh=response.getString("idToken");Identity identity=lookup(fresh,response.optString("localId"));remember(identity,response.getString("refreshToken"));token=fresh;currentUID=identity.uid;expiresAt=System.currentTimeMillis()+3600000;return identity;
    }
    synchronized Identity restore()throws Exception {
        String refresh=store.read("account.refresh");if(refresh==null||refresh.isEmpty())return null;
        return refresh(refresh,"");
    }
    private Identity refresh(String refresh,String expected)throws Exception {
        JSONObject response=transport.request("https://securetoken.googleapis.com/v1/token?key="+apiKey,new JSONObject().put("grant_type","refresh_token").put("refresh_token",refresh),true,"");
        String fresh=response.getString("id_token");Identity identity=lookup(fresh,response.optString("user_id"));if(!expected.isEmpty()&&!expected.equals(identity.uid))throw new Exception("Sessione account non valida");remember(identity,response.getString("refresh_token"));token=fresh;currentUID=identity.uid;expiresAt=System.currentTimeMillis()+3600000;return identity;
    }
    synchronized void logout()throws Exception {String uid=currentUID;JSONObject values=savedProfiles();if(!uid.isEmpty())values.remove(uid);if(values.length()==0)store.remove("account.profiles");else store.write("account.profiles",values.toString());suspend();}
    void verifyEmail()throws Exception {if(token.isEmpty())throw new Exception("Accedi di nuovo");transport.request("https://nicostream.theappartment.it/accounts/v1/verify-email",new JSONObject(),false,token);}
    void reset(String email)throws Exception {if(email.trim().isEmpty())throw new Exception("Inserisci la tua email");transport.request("https://nicostream.theappartment.it/accounts/v1/password-reset",new JSONObject().put("email",email.trim()),false,"");}
}
