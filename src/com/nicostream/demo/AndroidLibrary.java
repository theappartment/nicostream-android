package com.nicostream.demo;

import android.content.*;
import android.os.*;
import android.webkit.WebSettings;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Account-scoped continuing library; guest/addon history never uploads implicitly. */
final class AndroidLibrary implements AutoCloseable {
    final MainActivity app;final PrivateStore privateStore;final AccountLibraryReplica.Transport testNetwork;final ExecutorService worker=Executors.newSingleThreadExecutor(),cacheIO=Executors.newSingleThreadExecutor(),artwork=Executors.newSingleThreadExecutor();
    volatile String owner="";volatile long generation;volatile boolean closed;boolean loaded,busy,requested,urgent,foreground;
    AccountLibraryReplica.State state;android.content.SharedPreferences storage;
    String message="";long lastSync,lastAttempt,scheduledAt=Long.MAX_VALUE;final Map<Long,Long> artworkAttempts=new HashMap<>();final Set<Long> artworkPending=new HashSet<>();
    final Runnable scheduled=()->sync();
    final Runnable periodic=new Runnable(){public void run(){if(closed||!foreground)return;request(true);app.main.postDelayed(this,60000);}};
    AndroidLibrary(MainActivity app,PrivateStore privateStore){this(app,privateStore,null);}
    AndroidLibrary(MainActivity app,PrivateStore privateStore,AccountLibraryReplica.Transport testNetwork){if(testNetwork!=null&&!BuildConfig.DEBUG)throw new IllegalArgumentException();this.app=app;this.privateStore=privateStore;this.testNetwork=testNetwork;storage=app.prefs;}
    void notifyStatus(){if(app.accountUI!=null&&app.accountUI.libraryStatus!=null&&app.accountUI.libraryStatus.isAttachedToWindow())app.accountUI.libraryStatus.setText(status());}
    android.content.SharedPreferences preferences(){return storage;}
    String verifiedOwner(){return app.account!=null&&app.account.verified()?app.account.uid():"";}
    boolean active(String uid,long epoch){return !closed&&generation==epoch&&owner.equals(uid)&&uid.equals(verifiedOwner());}
    void changed(){
        String next=verifiedOwner();if(next.equals(owner)){if(!next.isEmpty())request(true);return;}
        // Finish the old user's local progress before switching the visible cache.
        app.savePlayback(true);if(app.player!=null||app.browser!=null)app.home();
        generation++;owner=next;loaded=false;busy=false;requested=false;urgent=false;scheduledAt=Long.MAX_VALUE;message="";lastSync=0;lastAttempt=0;artworkAttempts.clear();artworkPending.clear();app.main.removeCallbacks(scheduled);
        storage=next.isEmpty()?app.prefs:app.getSharedPreferences("nicoflix_history_"+AccountLibraryEntry.hash(next),Context.MODE_PRIVATE);
        state=next.isEmpty()?null:new AccountLibraryReplica.State(next,new JSONArray());
        if(app.screen.equals("home"))app.home();
        if(next.isEmpty())return;
        final long epoch=generation;final AccountLibraryReplica.State loading=state;final JSONArray durable=app.playbackHistory();
        cacheIO.execute(()->{try{String saved=privateStore.read("library."+loading.uid);if(saved!=null)loading.mergeRemote(new AccountLibraryReplica.State(loading.uid,new JSONArray(saved)).entries());}catch(Exception ignored){}
            for(int i=0;i<durable.length();i++)try{loading.put(AccountLibraryEntry.progress(durable.optJSONObject(i)));}catch(Exception ignored){}
            app.main.post(()->{if(!active(loading.uid,epoch))return;loaded=true;apply(loading);request(true);});});
    }
    void resume(){foreground=true;app.main.removeCallbacks(periodic);changed();request(true);app.main.postDelayed(periodic,60000);}
    void suspend(){foreground=false;app.main.removeCallbacks(periodic);request(true);}
    void originChanged(){if(state!=null&&loaded)apply(state);}
    void capture(JSONObject record,boolean immediate){
        if(closed||state==null)return;
        try{JSONObject entry=AccountLibraryEntry.progress(record);if(entry==null)return;
            for(JSONObject old:state.entries())if(AccountLibraryEntry.id(old).equals(AccountLibraryEntry.id(entry))){JSONObject a=AccountLibraryEntry.fields(old),b=AccountLibraryEntry.fields(entry);a.remove("changedAt");b.remove("changedAt");if(a.toString().equals(b.toString())){request(immediate);return;}}
            entry.put("changedAt",state.nextTime());state.put(entry);persist(state);request(immediate);}catch(Exception ignored){}
    }
    void visibility(JSONObject media,boolean hidden){
        if(closed||state==null)return;
        try{JSONObject entry=AccountLibraryEntry.base(media,"visibility",state.nextTime());if(entry==null)return;entry.put("deleted",hidden);state.put(entry);persist(state);request(true);}catch(Exception ignored){}
    }
    void restoreVisible(JSONObject media){
        Set<String> hidden=new HashSet<>(storage.getStringSet("hiddenContinueGroups",Collections.emptySet()));
        if(hidden.remove(PlaybackHistory.group(media))){storage.edit().putStringSet("hiddenContinueGroups",hidden).apply();visibility(media,false);}
    }
    void persist(AccountLibraryReplica.State captured){cacheIO.execute(()->{try{privateStore.write("library."+captured.uid,captured.saved().toString());}catch(Exception ignored){}});}
    void request(boolean immediate){
        if(closed||state==null||!loaded||!owner.equals(verifiedOwner()))return;
        if(busy){requested=true;urgent|=immediate;return;}
        long now=SystemClock.elapsedRealtime(),delay=immediate?0:Math.max(1000,30000-(now-lastAttempt));
        if(scheduledAt<=now+delay)return;app.main.removeCallbacks(scheduled);scheduledAt=now+delay;app.main.postDelayed(scheduled,delay);
    }
    void sync(){
        scheduledAt=Long.MAX_VALUE;
        if(closed||busy||state==null||!loaded||!owner.equals(verifiedOwner()))return;
        busy=true;requested=false;urgent=false;lastAttempt=SystemClock.elapsedRealtime();notifyStatus();final AccountLibraryReplica.State current=state;final long epoch=generation;
        worker.execute(()->{String error="";try{
            AccountLibraryReplica.sync(current,project(),(path,body)->{AccountLibraryReplica.active(()->active(current.uid,epoch));return testNetwork!=null?testNetwork.request(path,body):network(current.uid,path,body);},()->active(current.uid,epoch));
            if(active(current.uid,epoch))persist(current);
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}catch(Exception ignored){error="Sincronizzazione in attesa. I progressi restano sul dispositivo.";}
            final String result=error;app.main.post(()->{if(!active(current.uid,epoch))return;busy=false;message=result;notifyStatus();if(result.isEmpty()){lastSync=SystemClock.elapsedRealtime();apply(current);notifyStatus();}if(requested){boolean immediate=urgent;requested=false;urgent=false;request(immediate);}});
        });
    }
    String project()throws Exception {JSONObject config=new JSONObject(app.read(app.getAssets().open("firebase-config.json")));String id=config.getString("projectId");if(!id.equals("nicoflix-social"))throw new IOException("Unexpected project");return id;}
    JSONObject network(String uid,String path,JSONObject body)throws Exception {
        String root="https://firestore.googleapis.com/v1/projects/"+project()+"/databases/(default)/documents";
        if(!(path.equals(":commit")||path.startsWith("/users/"+uid+"/library?")))throw new IOException("Invalid library endpoint");
        String bearer=app.account.libraryToken(uid);HttpURLConnection c=(HttpURLConnection)new URL(root+path).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(20000);c.setRequestProperty("Authorization","Bearer "+bearer);c.setRequestProperty("Content-Type","application/json");
        try{
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}}
            int code=c.getResponseCode();InputStream input=code<400?c.getInputStream():c.getErrorStream();if(input==null)throw new IOException("Library response missing");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=input){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){bytes.write(b,0,n);if(bytes.size()>2097152)throw new IOException("Library page too large");}}
            JSONObject value=new JSONObject(bytes.toString("UTF-8"));if(code<200||code>=300){String status=value.optJSONObject("error")==null?"":value.getJSONObject("error").optString("status");if(code==409||status.equals("FAILED_PRECONDITION")||status.equals("ABORTED"))throw new AccountLibraryReplica.Conflict();throw new IOException("LIBRARY_"+code);}
            return value;
        }finally{c.disconnect();}
    }
    JSONArray metadata(){
        JSONArray cache=new JSONArray();try{JSONArray saved=new JSONArray(storage.getString("libraryArtwork","[]"));for(int i=0;i<saved.length();i++)cache.put(saved.getJSONObject(i));}catch(Exception ignored){}
        for(int i=0;i<app.playbackHistory().length();i++){JSONObject r=app.playbackHistory().optJSONObject(i);if(r!=null&&r.optJSONObject("source")!=null)cache.put(r.optJSONObject("source"));}
        for(JSONObject item:app.knownSeries.values())cache.put(item);
        collect(app.discoverFeed,cache,0);collect(app.items,cache,0);return cache;
    }
    void collect(Object value,JSONArray cache,int depth){if(depth>6||cache.length()>2000)return;if(value instanceof JSONObject){JSONObject object=(JSONObject)value;if(object.optLong("scTitleId")>0)cache.put(object);for(String key:new String[]{"rails","items","source"})if(object.has(key))collect(object.opt(key),cache,depth+1);}else if(value instanceof JSONArray){JSONArray array=(JSONArray)value;for(int i=0;i<array.length();i++)collect(array.opt(i),cache,depth+1);}}
    void apply(AccountLibraryReplica.State current){
        if(current!=state||!owner.equals(verifiedOwner()))return;String origin=app.providerOrigin();if(!origin.matches("https://[A-Za-z0-9.-]+"))return;
        try{
            JSONArray local=app.playbackHistory(),cache=metadata();List<JSONObject> entries=current.entries();JSONArray next=AccountLibraryEntry.history(entries,local,origin,cache);
            Set<String> hidden=new HashSet<>(storage.getStringSet("hiddenContinueGroups",Collections.emptySet()));for(JSONObject e:entries)if(e.optString("kind").equals("visibility")){String group="sc:"+e.optLong("titleID");if(e.optBoolean("deleted"))hidden.add(group);else hidden.remove(group);}
            boolean changed=!local.toString().equals(next.toString())||!hidden.equals(storage.getStringSet("hiddenContinueGroups",Collections.emptySet()));storage.edit().putString("playbackHistory",next.toString()).putStringSet("hiddenContinueGroups",hidden).apply();
            if(changed&&app.screen.equals("home")&&app.section.equals("Scopri")&&app.discoverBody!=null){app.rememberDiscover();app.renderDiscover();}
            hydrate(next,current,generation,origin);
        }catch(Exception ignored){message="Sincronizzazione in attesa. I progressi restano sul dispositivo.";}
    }
    void hydrate(JSONArray history,AccountLibraryReplica.State current,long epoch,String origin){
        final String ua=WebSettings.getDefaultUserAgent(app);int count=0;
        for(int i=0;i<history.length()&&count<3;i++){JSONObject record=history.optJSONObject(i),source=record==null?null:record.optJSONObject("source");if(!AccountLibraryEntry.supported(source)||!source.optString("art").isEmpty()||record.optBoolean("completed"))continue;
            long id=source.optLong("scTitleId");if(artworkPending.contains(id)||SystemClock.elapsedRealtime()-artworkAttempts.getOrDefault(id,-300000L)<300000)continue;artworkPending.add(id);artworkAttempts.put(id,SystemClock.elapsedRealtime());count++;
            artwork.execute(()->{JSONObject decorated=null;try{if(active(current.uid,epoch)){JSONObject props=app.scPage(origin+"/it/watch/"+id,ua),title=props.getJSONObject("title");if(title.optLong("id")==id)decorated=StreamingCommunityCatalog.titleEntry(title,props,origin);}}catch(Exception ignored){}
                final JSONObject metadata=decorated;app.main.post(()->{if(!active(current.uid,epoch)||current!=state||!origin.equals(app.providerOrigin()))return;artworkPending.remove(id);if(metadata==null)return;try{JSONArray cached=new JSONArray(storage.getString("libraryArtwork","[]")),updated=new JSONArray().put(metadata);for(int n=0;n<cached.length()&&updated.length()<48;n++)if(cached.optJSONObject(n).optLong("scTitleId")!=id)updated.put(cached.getJSONObject(n));storage.edit().putString("libraryArtwork",updated.toString()).apply();apply(current);}catch(Exception ignored){}});
            });
        }
    }
    void importGuest(){
        if(closed||state==null)return;try{JSONArray guest=new JSONArray(app.prefs.getString("playbackHistory","[]"));Set<String> hidden=app.prefs.getStringSet("hiddenContinueGroups",Collections.emptySet());for(int i=0;i<guest.length();i++){JSONObject record=guest.getJSONObject(i);if(hidden.contains(PlaybackHistory.group(record.optJSONObject("source"))))continue;state.put(AccountLibraryEntry.progress(record));}persist(state);apply(state);request(true);}catch(Exception ignored){}
    }
    String status(){if(owner.isEmpty())return "Accedi con email verificata per sincronizzare i progressi.";if(!message.isEmpty())return message;return busy?"Sincronizzazione in corso…":lastSync>0?"Continua a guardare sincronizzato con il tuo account":"Aggiornamento dei progressi dell’account…";}
    public void close(){closed=true;generation++;app.main.removeCallbacks(scheduled);app.main.removeCallbacks(periodic);worker.shutdown();cacheIO.shutdown();artwork.shutdownNow();}
}
