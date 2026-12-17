package com.nicostream.demo;
import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import com.google.firebase.*;
import com.google.firebase.messaging.FirebaseMessaging;

final class SocialClient implements AutoCloseable {
    final MainActivity app;final PrivateStore secrets;final ExecutorService worker=Executors.newSingleThreadExecutor();final JSONObject config;
    JSONArray inbox=new JSONArray(),queue=new JSONArray();JSONObject settings=new JSONObject();String owner="",message="",pendingNotification="",lastBearer="",registeredToken="",registeredOwner="";ViewingIntervals journal=new ViewingIntervals();boolean refreshing,flushing;long lastRefresh,lastFlush;int unread;
    final Runnable tick=new Runnable(){public void run(){if(!app.alive)return;changed();if(enabled()&&app.account.verified())app.account.maybeRefresh();sample();if(enabled()&&app.account.verified()&&SystemClock.elapsedRealtime()-lastRefresh>20000)refresh(false);app.main.postDelayed(this,1000);}};
    SocialClient(MainActivity app,PrivateStore secrets){this.app=app;this.secrets=secrets;JSONObject c;try{c=new JSONObject(app.read(app.getAssets().open("firebase-config.json")));}catch(Exception e){c=new JSONObject();}config=c;app.main.post(tick);}
    boolean enabled(){return config.optString("socialEnabled").equals("true");}
    String device(){String id=app.prefs.getString("socialDevice","");if(id.isEmpty()){id=UUID.randomUUID().toString();app.prefs.edit().putString("socialDevice",id).apply();}return id;}
    void changed(){
        String next=app.account.verified()&&app.account.uid()!=null?app.account.uid():"";
        if(next.equals(owner))return;
        String previous=owner,bearer=lastBearer;owner=next;
        if(next.isEmpty())app.prefs.edit().putBoolean("socialPushEnabled",false).apply();refreshing=false;flushing=false;registeredToken="";registeredOwner="";inbox=new JSONArray();queue=new JSONArray();settings=new JSONObject();journal=new ViewingIntervals();unread=0;lastRefresh=0;
        if(!previous.isEmpty()&&next.isEmpty()&&!bearer.isEmpty())worker.execute(()->{try{request("/devices/"+device(),null,"DELETE",bearer);}catch(Exception ignored){}try{if(FirebaseApp.getApps(app).size()>0){FirebaseMessaging.getInstance().setAutoInitEnabled(false);FirebaseMessaging.getInstance().deleteToken();secrets.remove("social.fcm");}}catch(Exception ignored){};((NotificationManager)app.getSystemService(Context.NOTIFICATION_SERVICE)).cancelAll();});
        if(!next.isEmpty())worker.execute(()->{try{String saved=secrets.read("social.watch."+next);JSONArray values=saved==null?new JSONArray():new JSONArray(saved);app.main.post(()->{if(owner.equals(next))queue=values;});}catch(Exception ignored){}});
    }
    interface Result{void done(JSONObject value,String error);}
    void call(String path,JSONObject body,String method,Result result){
        String uid=owner;if(!enabled()||uid.isEmpty()){result.done(null,"Accedi e verifica l’email per usare le notifiche.");return;}
        worker.execute(()->{try{String token=app.account.socialToken();lastBearer=token;JSONObject value=request(path,body,method,token);app.main.post(()->{if(owner.equals(uid))result.done(value,null);});}catch(Exception e){app.main.post(()->{if(owner.equals(uid))result.done(null,"Operazione social non disponibile. Riprova tra poco.");});}});
    }
    JSONObject request(String path,JSONObject body,String method,String token)throws Exception {
        if(!path.startsWith("/")||path.contains("..")||path.contains("?"))throw new IOException("Invalid social endpoint");
        HttpURLConnection c=(HttpURLConnection)new URL(EngineAccess.SERVER+"/social/v1"+path).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestMethod(method);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");
        try{if(body!=null){c.setDoOutput(true);try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}}
            int status=c.getResponseCode();if(status<200||status>=300)throw new IOException("SOCIAL_"+status);
            try(InputStream in=c.getInputStream()){ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){data.write(b,0,n);if(data.size()>524288)throw new IOException("Too large");}return new JSONObject(data.toString("UTF-8"));}
        }finally{c.disconnect();}
    }
    void refresh(boolean render){
        if(refreshing||!enabled()||owner.isEmpty())return;refreshing=true;lastRefresh=SystemClock.elapsedRealtime();
        call("/settings",null,"GET",(prefs,error)->{if(error!=null){refreshing=false;message=error;return;}settings=prefs;if(!settings.optBoolean("statistics")){queue=new JSONArray();journal=new ViewingIntervals();persist();}
            call("/inbox",null,"GET",(value,problem)->{refreshing=false;if(problem!=null){message=problem;return;}inbox=value.optJSONArray("notifications");if(inbox==null)inbox=new JSONArray();unread=0;for(int i=0;i<inbox.length();i++)if(!inbox.optJSONObject(i).optBoolean("read"))unread++;registerToken();flush();if(render||app.screen.equals("social"))screen(false);if(!pendingNotification.isEmpty()){String id=pendingNotification;pendingNotification="";open(id);}});
        });
    }
    void screen(boolean refresh){
        app.screen="social";app.base();app.addNavigation("Notifiche");ScrollView scroll=new ScrollView(app);LinearLayout body=app.col();body.setPadding(app.dp(24),app.dp(20),app.dp(24),app.dp(24));scroll.addView(body);app.root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body.addView(app.title("Notifiche",28));
        if(!enabled())body.addView(app.text("Il servizio sarà attivato dopo il deployment.",16,app.WHITE));else if(!app.account.verified())body.addView(app.button("Accedi al tuo account",()->app.accountUI.screen()));else{
            body.addView(app.button("Preferenze notifiche e recap",this::preferences));body.addView(app.button("Il tuo recap",this::recap));
            if(inbox.length()==0)body.addView(app.text("Qui troverai inviti Together e valutazioni dei tuoi amici.",16,app.WHITE));
            for(int i=0;i<inbox.length();i++){JSONObject n=inbox.optJSONObject(i);String id=n.optString("id"),kind=n.optString("kind");String label=n.optString("nickname")+(kind.equals("invite")?" ti invita a guardare ":n.optDouble("rating")==6?" consiglia vivamente ":" ha valutato ")+n.optString("title");body.addView(app.text(label,18,app.WHITE));if(n.optDouble("rating")>0)body.addView(app.text(n.optDouble("rating")==6?"★ Consigliatissimo":String.valueOf(n.optDouble("rating"))+" / 5",15,app.MINT));body.addView(app.button(kind.equals("invite")?"Entra nella stanza":"Apri titolo",()->open(id)));if(!n.optBoolean("read"))body.addView(app.button("Segna come letta",()->call("/notifications/"+id+"/read",new JSONObject(),"POST",(v,e)->refresh(true))));app.space(body,20);}
        }
        if(!message.isEmpty())body.addView(app.text(message,14,app.MINT));if(refresh)refresh(true);
    }
    void open(String id){
        if(!id.matches("[a-f0-9]{64}"))return;JSONObject item=null;for(int i=0;i<inbox.length();i++)if(inbox.optJSONObject(i).optString("id").equals(id))item=inbox.optJSONObject(i);
        if(item==null){message="La notifica non è più disponibile.";screen(false);return;}final JSONObject notification=item;
        if(item.optString("kind").equals("invite")){
            if(app.together.client.active()){app.showError("Esci dalla stanza attuale prima di accettare un altro invito.");return;}
            call("/notifications/"+id+"/accept",new JSONObject(),"POST",(value,error)->{if(error!=null){app.showError("Invito scaduto o stanza non disponibile.");return;}String code=value.optString("code");if(!code.matches("[0-9]{6}"))return;app.prefs.edit().putBoolean("togetherEnabled",true).apply();app.together.client.admit(false,null,code,app.prefs.getString("togetherNickname","Spettatore TV"),android.os.Build.MODEL,app.prefs.getString("serverKey",""));app.together.screen();});
        }else{
            call("/notifications/"+id+"/read",new JSONObject(),"POST",(v,e)->{});
            long tid=item.optLong("titleID");if(tid<=0)return;JSONObject media=TogetherClient.json("title",notification.optString("title"),"scTitleId",tid,"scAction","title","url",app.providerOrigin()+"/it/titles/"+tid,"tag",notification.optString("tag"));app.openItem(media);
        }
    }
    void invite(){
        if(!enabled()||!app.account.verified()){app.showError("Accedi con un account verificato per invitare gli amici.");return;}
        call("/friends",null,"GET",(value,error)->{if(error!=null){app.showError(error);return;}JSONArray friends=value.optJSONArray("friends");if(friends==null||friends.length()==0){app.showError("Aggiungi e accetta gli amici da NicoFlix per poterli invitare.");return;}String[] labels=new String[friends.length()];boolean[] selected=new boolean[friends.length()];for(int i=0;i<labels.length;i++)labels[i]=friends.optJSONObject(i).optString("nickname");new AlertDialog.Builder(app).setTitle("Invita amici").setMultiChoiceItems(labels,selected,(d,i,on)->selected[i]=on).setPositiveButton("Invia",(d,w)->{if(!app.together.client.host())return;JSONArray recipients=new JSONArray();for(int i=0;i<selected.length;i++)if(selected[i])recipients.put(friends.optJSONObject(i).optString("uid"));if(recipients.length()==0||recipients.length()>8)return;call("/invites",TogetherClient.json("room",app.together.client.room,"participantToken",app.together.client.token,"recipients",recipients),"POST",(v,e)->Toast.makeText(app,e==null?"Invito inviato":e,Toast.LENGTH_LONG).show());}).setNegativeButton("Annulla",null).show();});
    }
    void preferences(){
        String[] names={"Inviti Together","Valutazioni e consigli","Raccogli minuti per il recap"};boolean[] values={settings.optBoolean("invites",true),settings.optBoolean("ratings",true),settings.optBoolean("statistics",false)};
        new AlertDialog.Builder(app).setTitle("Notifiche e statistiche private").setMultiChoiceItems(names,values,(d,i,on)->values[i]=on).setPositiveButton("Salva",(d,w)->call("/settings",TogetherClient.json("invites",values[0],"ratings",values[1],"statistics",values[2]),"PUT",(v,e)->{if(v!=null)settings=v;message=e==null?"Preferenze salvate":e;})).setNeutralButton("Attiva push",(d,w)->enablePush()).setNegativeButton("Chiudi",null).show();
    }
    void recap(){
        java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM",Locale.ROOT);f.setTimeZone(TimeZone.getTimeZone("UTC"));String month=f.format(new Date());
        call("/recap/"+month,null,"GET",(v,e)->{if(e!=null){app.showError(e);return;}new AlertDialog.Builder(app).setTitle("Il tuo NicoFlix · "+month).setMessage(String.format(Locale.ITALIAN,"%.1f ore di visione\n%d film completati\n%d episodi completati\n%d minuti in Together\n\nStatistiche private, disponibili dall’attivazione della raccolta.",v.optDouble("watchedMs")/3600000,v.optInt("movies"),v.optInt("episodes"),(int)(v.optDouble("togetherMs")/60000))).setPositiveButton("Chiudi",null).setNeutralButton("Elimina statistiche",(d,w)->new AlertDialog.Builder(app).setTitle("Eliminare le statistiche?").setMessage("La raccolta verrà disattivata. Preferiti e progressi vengono conservati.").setPositiveButton("Elimina",(a,b)->call("/statistics",null,"DELETE",(r,x)->{if(x==null){settings.remove("statistics");queue=new JSONArray();persist();}})).setNegativeButton("Annulla",null).show()).show();});
    }
    void enablePush(){
        if(!enabled()||!app.account.verified()||!config.optString("pushEnabled").equals("true")){app.showError("Le push saranno attivate dopo la configurazione del servizio. La campanella funziona anche senza push.");return;}
        try{if(FirebaseApp.getApps(app).isEmpty())FirebaseApp.initializeApp(app,new FirebaseOptions.Builder().setApplicationId(config.getString("androidAppId")).setApiKey(config.getString("apiKey")).setGcmSenderId(config.getString("messagingSenderId")).setProjectId(config.getString("projectId")).build());
            if(Build.VERSION.SDK_INT>=33&&app.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)app.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},8201);
            app.prefs.edit().putBoolean("socialPushEnabled",true).apply();
            FirebaseMessaging.getInstance().setAutoInitEnabled(true);FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token->{worker.execute(()->{try{secrets.write("social.fcm",token);}catch(Exception ignored){}});register(token);});
        }catch(Exception e){app.showError("Notifiche push non disponibili su questo dispositivo.");}
    }
    void register(String token){if(token!=null&&!owner.isEmpty()&&(!token.equals(registeredToken)||!owner.equals(registeredOwner)))call("/devices",TogetherClient.json("device",device(),"token",token,"platform","android"),"POST",(v,e)->{if(e==null){registeredToken=token;registeredOwner=owner;}});}
    void registerToken(){if(!config.optString("pushEnabled").equals("true")||!app.prefs.getBoolean("socialPushEnabled",false))return;worker.execute(()->{try{String token=secrets.read("social.fcm");if(token!=null)app.main.post(()->register(token));}catch(Exception ignored){}});}
    void sample(){
        if(!enabled()||owner.isEmpty()||!settings.optBoolean("statistics")){journal=new ViewingIntervals();return;}
        JSONObject source=app.playingSource,meta=null;
        if(source!=null&&!source.optBoolean("isLive")&&source.optLong("scTitleId")>0)meta=TogetherClient.json("titleID",source.optLong("scTitleId"),"episodeID",source.optLong("scEpisodeId"),"title",source.optString("title"),"seriesTitle",source.optString("seriesTitle"),"kind",source.optLong("scEpisodeId")>0?"episode":"movie");
        JSONArray events=journal.sample(meta,app.player==null?0:app.player.getCurrentPosition(),app.player!=null&&app.player.isPlaying(),app.player==null?1:app.player.getPlaybackParameters().speed,app.together.client.active(),SystemClock.elapsedRealtime(),System.currentTimeMillis());enqueue(events);
        if(SystemClock.elapsedRealtime()-lastFlush>30000)flush();
    }
    void finish(boolean completed){JSONObject e=journal.finish(completed);if(e!=null)enqueue(new JSONArray().put(e));}
    void enqueue(JSONArray events){if(events.length()==0)return;for(int i=0;i<events.length();i++)queue.put(events.optJSONObject(i));while(queue.length()>1000)queue.remove(0);persist();}
    void persist(){String uid=owner,data=queue.toString();if(uid.isEmpty())return;worker.execute(()->{try{secrets.write("social.watch."+uid,data);}catch(Exception ignored){}});}
    void flush(){if(flushing||queue.length()==0||!settings.optBoolean("statistics"))return;for(int i=queue.length()-1;i>=0;i--){JSONObject event=queue.optJSONObject(i);if(event==null||event.optLong("end")<System.currentTimeMillis()-7L*86400000||event.optLong("start")>System.currentTimeMillis()+120000)queue.remove(i);}persist();if(queue.length()==0)return;flushing=true;lastFlush=SystemClock.elapsedRealtime();JSONArray batch=new JSONArray();Set<String> ids=new HashSet<>();for(int i=0;i<Math.min(20,queue.length());i++){batch.put(queue.optJSONObject(i));ids.add(queue.optJSONObject(i).optString("id"));}call("/watch",TogetherClient.json("events",batch),"POST",(v,e)->{flushing=false;if(e==null){for(int i=queue.length()-1;i>=0;i--)if(ids.contains(queue.optJSONObject(i).optString("id")))queue.remove(i);persist();}});}
    public void close(){app.main.removeCallbacks(tick);worker.shutdownNow();}
}
