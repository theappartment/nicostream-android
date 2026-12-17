package com.nicostream.demo;
import android.os.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
final class NicoAccount {
    interface Result {void done(String error);}
    private final MainActivity app;private final ExecutorService profileWorker=Executors.newSingleThreadExecutor();private boolean profileNamesBusy;private boolean closed;
    private final Handler main=new Handler(Looper.getMainLooper());private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final FirebaseAccountSession session;private final Runnable changed;private volatile FirebaseAccountSession.Identity identity;private volatile long epoch=0;boolean busy;private long refreshedAt;private volatile List<FirebaseAccountSession.Profile> profiles=Collections.emptyList();
    NicoAccount(MainActivity app,PrivateStore store,Runnable changed) {
        this.app=app;this.changed=changed;String apiKey="";try{JSONObject config=new JSONObject(app.read(app.getAssets().open("firebase-config.json")));apiKey=config.getString("apiKey");}catch(Exception ignored){}
        session=new FirebaseAccountSession(store,NicoAccount::request,apiKey);
    }
    String uid(){FirebaseAccountSession.Identity current=identity;return current==null?null:current.uid;}
    String libraryToken(String expectedUID)throws Exception {if(!verified()||!expectedUID.equals(uid()))throw new Exception("Sessione account non valida");return session.libraryBearer(expectedUID);}
    String socialToken()throws Exception {if(!verified())throw new Exception("Sessione account non valida");return session.bearer();}
    List<FirebaseAccountSession.Profile> profiles(){return profiles;}
    void loadProfiles(Result result){worker.execute(()->{try{List<FirebaseAccountSession.Profile> values=session.profiles();main.post(()->{profiles=values;result.done(null);refreshProfileNames();});}catch(Exception e){main.post(()->result.done("Impossibile leggere i profili salvati"));}});}
    void refreshProfileNames(){if(closed||profileNamesBusy)return;profileNamesBusy=true;long request=epoch;profileWorker.execute(()->{try{session.refreshProfileNames();}catch(Exception ignored){}main.post(()->{profileNamesBusy=false;if(closed)return;if(epoch!=request){refreshProfileNames();return;}loadProfileLabels();});});}
    private void loadProfileLabels(){long request=epoch;worker.execute(()->{try{List<FirebaseAccountSession.Profile> values=session.profiles();main.post(()->{if(closed||epoch!=request)return;profiles=values;if(app.accountUI!=null)app.accountUI.profiles.labelsChanged();});}catch(Exception ignored){}});}
    void select(String uid,Result result){if(busy){result.done("Accesso già in corso");return;}identity=null;changed.run();run(()->session.select(uid),result);}
    void guest(Result result){if(busy){result.done("Accesso già in corso");return;}epoch++;identity=null;changed.run();worker.execute(()->{String error=null;try{session.suspend();}catch(Exception e){error="Impossibile chiudere la sessione";}String value=error;main.post(()->result.done(value));});}
    String email(){FirebaseAccountSession.Identity current=identity;return current==null?"":current.email;}
    boolean verified(){FirebaseAccountSession.Identity current=identity;return current!=null&&current.verified;}
    void restore(Result result){run(()->session.restore(),result);}
    void maybeRefresh(){if(!busy&&uid()!=null&&android.os.SystemClock.elapsedRealtime()-refreshedAt>3000000)restore(error->{});}
    void login(String email,String password,boolean register,Result result){run(()->session.login(email,password,register),result);}
    interface Task {FirebaseAccountSession.Identity execute()throws Exception;}
    private void run(Task task,Result result){
        if(busy){result.done("Accesso già in corso");return;}busy=true;long request=++epoch;
        worker.execute(()->{try{FirebaseAccountSession.Identity value=task.execute();List<FirebaseAccountSession.Profile> saved=session.profiles();main.post(()->{if(epoch!=request)return;busy=false;identity=value;profiles=saved;refreshedAt=android.os.SystemClock.elapsedRealtime();changed.run();result.done(null);refreshProfileNames();});}catch(Exception e){main.post(()->{if(epoch!=request)return;busy=false;String detail=e.getMessage()==null?"":e.getMessage();if(detail.contains("INVALID_REFRESH_TOKEN")||detail.contains("USER_DISABLED")||detail.contains("USER_NOT_FOUND")||detail.contains("TOKEN_EXPIRED")||detail.contains("Sessione account")){identity=null;worker.execute(()->{try{session.suspend();}catch(Exception ignored){}});changed.run();}result.done(explain(e));});}});
    }
    void logout(Result result){if(busy){result.done("Accesso già in corso");return;}epoch++;busy=false;identity=null;changed.run();worker.execute(()->{String error=null;try{session.logout();}catch(Exception e){error="Non è stato possibile rimuovere la sessione salvata";}final String message=error;main.post(()->loadProfiles(e->result.done(message==null?e:message)));});}
    void verify(Result result){worker.execute(()->{String error=null;try{session.verifyEmail();}catch(Exception e){error=explain(e);}final String value=error;main.post(()->result.done(value));});}
    void reset(String email,Result result){worker.execute(()->{String error=null;try{session.reset(email);}catch(Exception e){error=explain(e);}final String value=error;main.post(()->result.done(value));});}
    void close(){closed=true;epoch++;worker.shutdownNow();profileWorker.shutdownNow();}
    static String explain(Exception e){String message=e.getMessage()==null?"":e.getMessage();if(message.contains("INVALID_PASSWORD")||message.contains("EMAIL_NOT_FOUND")||message.contains("INVALID_LOGIN_CREDENTIALS"))return "Email o password non corrette";if(message.contains("EMAIL_EXISTS"))return "Esiste già un account con questa email";if(message.contains("TOO_MANY"))return "Troppi tentativi. Riprova tra poco";if(message.contains("WEAK_PASSWORD"))return "Usa una password di almeno 8 caratteri";if(message.contains("Sessione account"))return "Sessione scaduta. Accedi di nuovo";return "Operazione account non riuscita. Controlla la connessione e riprova";}
    private static JSONObject request(String address,JSONObject body,boolean form,String bearer)throws Exception {
        URI uri=new URI(address);boolean mail=EngineAccess.sameOrigin(EngineAccess.SERVER,address)&&uri.getPath().startsWith("/accounts/v1/");
        boolean profile="firestore.googleapis.com".equals(uri.getHost())&&uri.getRawPath().matches("/v1/projects/nicoflix-social/databases/\\(default\\)/documents/(?:profiles|profilePhotos)/[A-Za-z0-9_%+-]{1,384}")&&uri.getRawQuery()==null&&body==null&&!bearer.isEmpty();
        if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||!(profile||mail||Arrays.asList("identitytoolkit.googleapis.com","securetoken.googleapis.com").contains(uri.getHost())))throw new IOException("Endpoint account non valido");
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(15000);connection.setReadTimeout(20000);connection.setRequestMethod(profile?"GET":"POST");connection.setDoOutput(!profile);
        connection.setRequestProperty("Content-Type",form?"application/x-www-form-urlencoded":"application/json");if((mail||profile)&&!bearer.isEmpty())connection.setRequestProperty("Authorization","Bearer "+bearer);
        String encoded=body==null?"":body.toString();if(form){StringBuilder out=new StringBuilder();Iterator<String> keys=body.keys();while(keys.hasNext()){String k=keys.next();if(out.length()>0)out.append('&');out.append(URLEncoder.encode(k,"UTF-8")).append('=').append(URLEncoder.encode(body.getString(k),"UTF-8"));}encoded=out.toString();}
        try{if(!profile)try(OutputStream out=connection.getOutputStream()){out.write(encoded.getBytes("UTF-8"));}int status=connection.getResponseCode();InputStream source=status>=400?connection.getErrorStream():connection.getInputStream();if(source==null)throw new IOException("Risposta account non valida");ByteArrayOutputStream data=new ByteArrayOutputStream();try(InputStream in=source){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){data.write(b,0,n);if(data.size()>524288)throw new IOException("Risposta account troppo grande");}}JSONObject result=new JSONObject(data.toString("UTF-8"));if(status==404&&profile&&uri.getPath().contains("/profilePhotos/"))return new JSONObject();if(status<200||status>=300)throw new IOException(result.optJSONObject("error")==null?"ACCOUNT_ERROR":result.getJSONObject("error").optString("message","ACCOUNT_ERROR"));return result;}finally{connection.disconnect();}
    }
}
