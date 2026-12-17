package com.nicostream.demo;
import org.json.*;
/** Firebase REST auth, with only the refresh token persisted through PrivateStore. */
final class FirebaseAccountSession {
    interface Transport {JSONObject request(String url,JSONObject body,boolean form,String bearer)throws Exception;}
    static final class Identity {final String uid,email;final boolean verified;Identity(String uid,String email,boolean verified){this.uid=uid;this.email=email;this.verified=verified;}}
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
        return new Identity(uid,user.optString("email"),user.optBoolean("emailVerified"));
    }
    synchronized Identity login(String email,String password,boolean register)throws Exception {
        if(email.trim().isEmpty()||password.isEmpty()||register&&password.length()<8)throw new Exception("Inserisci email e password; per un nuovo account usa almeno 8 caratteri.");
        JSONObject response=transport.request("https://identitytoolkit.googleapis.com/v1/accounts:"+(register?"signUp":"signInWithPassword")+"?key="+apiKey,new JSONObject().put("email",email.trim()).put("password",password).put("returnSecureToken",true),false,"");
        String fresh=response.getString("idToken");Identity identity=lookup(fresh,response.optString("localId"));store.write("account.refresh",response.getString("refreshToken"));token=fresh;currentUID=identity.uid;expiresAt=System.currentTimeMillis()+3600000;return identity;
    }
    synchronized Identity restore()throws Exception {
        String refresh=store.read("account.refresh");if(refresh==null||refresh.isEmpty())return null;
        JSONObject response=transport.request("https://securetoken.googleapis.com/v1/token?key="+apiKey,new JSONObject().put("grant_type","refresh_token").put("refresh_token",refresh),true,"");
        String fresh=response.getString("id_token");Identity identity=lookup(fresh,response.optString("user_id"));store.write("account.refresh",response.getString("refresh_token"));token=fresh;currentUID=identity.uid;expiresAt=System.currentTimeMillis()+3600000;return identity;
    }
    synchronized void logout()throws Exception {currentUID="";expiresAt=0;token="";store.remove("account.refresh");}
    void verifyEmail()throws Exception {if(token.isEmpty())throw new Exception("Accedi di nuovo");transport.request("https://nicostream.theappartment.it/accounts/v1/verify-email",new JSONObject(),false,token);}
    void reset(String email)throws Exception {if(email.trim().isEmpty())throw new Exception("Inserisci la tua email");transport.request("https://nicostream.theappartment.it/accounts/v1/password-reset",new JSONObject().put("email",email.trim()),false,"");}
}
