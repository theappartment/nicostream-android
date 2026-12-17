package com.nicostream.demo;
import android.app.*;import android.os.*;import android.content.*;import org.json.*;import java.io.*;import java.util.*;import java.util.concurrent.*;

/** Real Activity/Keystore/cache lifecycle, injected local replica only; no production writes. */
public class LibrarySyncInstrumentation extends PersonalChannelsInstrumentation {
 static class Backend implements AccountLibraryReplica.Transport {
  final Map<String,Map<String,JSONObject>> users=new HashMap<>();volatile boolean offline;volatile CountDownLatch blocked,release;volatile int writes;
  synchronized void put(String uid,JSONObject e)throws Exception{users.computeIfAbsent(uid,x->new HashMap<>()).put(AccountLibraryEntry.id(e),new JSONObject(e.toString()));}
  synchronized JSONObject get(String uid,String kind){for(JSONObject e:users.getOrDefault(uid,Collections.emptyMap()).values())if(e.optString("kind").equals(kind))return e;return null;}
  public JSONObject request(String path,JSONObject body)throws Exception {
   if(offline)throw new IOException("Local simulated offline");
   if(!path.equals(":commit")&&blocked!=null){CountDownLatch waiting=blocked;blocked=null;waiting.countDown();release.await(10,TimeUnit.SECONDS);}
   synchronized(this){
    if(path.equals(":commit")){JSONArray batch=body.getJSONArray("writes");for(int i=0;i<batch.length();i++){JSONObject update=batch.getJSONObject(i).getJSONObject("update");String uid=update.getString("name").split("/users/")[1].split("/")[0];put(uid,AccountLibraryEntry.decode(update.getJSONObject("fields")));writes++;}return new JSONObject();}
    String uid=path.split("/users/")[1].split("/")[0];JSONArray docs=new JSONArray();for(JSONObject e:users.getOrDefault(uid,Collections.emptyMap()).values())docs.put(new JSONObject().put("name","projects/nicoflix-social/databases/(default)/documents/users/"+uid+"/library/"+AccountLibraryEntry.documentID(e)).put("fields",AccountLibraryEntry.fields(e)).put("updateTime","2026-12-01T10:00:00Z"));return new JSONObject().put("documents",docs);
   }
  }
 }
 interface Condition{boolean ready()throws Exception;}
 void waitUntil(Condition test)throws Exception{for(int i=0;i<100;i++){final boolean[] value={false};ui(()->value[0]=test.ready());if(value[0])return;Thread.sleep(100);}throw new AssertionError("Library UI update timeout");}
 JSONObject media(long id)throws Exception{return new JSONObject().put("id","https://old.example/it/watch/"+id+"?e=55").put("url","https://old.example/it/watch/"+id+"?e=55").put("scTitleId",id).put("scEpisodeId",55).put("scAction","episode").put("seasonNumber",1).put("episodeNumber",2).put("title","Puntata locale").put("seriesTitle","Serie locale").put("art","fixture");}
 JSONObject record(long id,long position)throws Exception{return new JSONObject().put("source",media(id)).put("position",position).put("duration",2800000).put("completed",false).put("updated",System.currentTimeMillis());}
 void playback(long position)throws Exception{JSONObject r=record(12,position);app.historyPreferences().edit().putString("playbackHistory",new JSONArray().put(r).toString()).apply();app.library.capture(r,true);}
 @Override public void onStart(){Bundle result=new Bundle();String guest=null,originalOrigin=null;final String a="qa-library-a-"+System.nanoTime(),b="qa-library-b-"+System.nanoTime();Backend backend=new Backend();DevicePrivateStore vault=null;
 try {
  app=(MainActivity)startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext(),"com.nicostream.demo.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();Thread.sleep(1000);output=new File(app.getExternalFilesDir(null),"library-sync-qa");output.mkdirs();guest=app.prefs.getString("playbackHistory","[]");originalOrigin=app.prefs.getString("scOrigin","");vault=new DevicePrivateStore(app);
  JSONObject initial=AccountLibraryEntry.progress(record(12,450000));initial.put("changedAt",10);backend.put(a,initial);
  ui(()->{app.cancelJob();if(app.providerOrigin().isEmpty())app.prefs.edit().putString("scOrigin","https://streamingcommunity.example").apply();app.library.close();app.library=new AndroidLibrary(app,new DevicePrivateStore(app),backend);app.knownSeries.put(12L,media(12));app.prefs.edit().putString("playbackHistory",new JSONArray().put(record(77,123000)).toString()).apply();identity(a);app.library.changed();app.library.resume();});
  waitUntil(()->app.playbackHistory().length()==1&&app.playbackHistory().getJSONObject(0).getLong("position")==450000);
  ui(()->{check(app.playbackHistory().getJSONObject(0).getJSONObject("source").getLong("scTitleId")==12,"Apple episode displayed in account cache");check(app.playbackHistory().getJSONObject(0).getJSONObject("source").getString("url").endsWith("/it/watch/12?e=55"),"Correct public episode route");check(backend.get(a,"progress").getLong("titleID")==12,"Guest history not uploaded implicitly");playback(900000);});
  waitUntil(()->backend.get(a,"progress").optDouble("position")==900);
  ui(()->{check(true,"Android progress uploaded");app.library.visibility(media(12),true);});
  waitUntil(()->backend.get(a,"visibility")!=null&&backend.get(a,"visibility").optBoolean("deleted"));
  ui(()->playback(1000000));waitUntil(()->backend.get(a,"progress").optDouble("position")==1000);
  ui(()->{check(backend.get(a,"visibility").optBoolean("deleted"),"Late playback does not undo removal");app.library.restoreVisible(media(12));});
  waitUntil(()->!backend.get(a,"visibility").optBoolean("deleted"));ui(()->check(true,"Explicit playback can restore visibility"));
  backend.offline=true;ui(()->playback(1100000));waitUntil(()->!app.library.message.isEmpty());
  ui(()->{app.library.close();app.library=new AndroidLibrary(app,new DevicePrivateStore(app),backend);app.library.changed();app.library.resume();});
  waitUntil(()->app.library.loaded&&app.playbackHistory().length()>0&&app.playbackHistory().getJSONObject(0).optLong("position")==1100000);ui(()->check(true,"Offline progress survives receiver recreation via encrypted cache"));
  backend.offline=false;ui(()->app.library.request(true));waitUntil(()->backend.get(a,"progress").optDouble("position")==1100);
  CountDownLatch gate=new CountDownLatch(1);backend.blocked=gate;backend.release=new CountDownLatch(1);ui(()->app.library.request(true));check(gate.await(10,TimeUnit.SECONDS),"Old account request started");
  ui(()->{identity(b);app.library.changed();});backend.release.countDown();waitUntil(()->app.library.loaded&&!app.library.busy);ui(()->check(app.playbackHistory().length()==0,"Late response never leaks into another account"));
  ui(()->{identity(a);app.library.changed();});waitUntil(()->app.playbackHistory().length()>0);ui(()->{check(app.playbackHistory().getJSONObject(0).getLong("position")==1100000,"Original account progress retained");app.library.importGuest();});
  waitUntil(()->backend.users.get(a).size()>=3);ui(()->{check(backend.users.get(a).values().stream().anyMatch(e->e.optLong("titleID")==77),"Explicit guest import uploads selected history");app.accountUI.screen();});screenshot("account-continua-sincronizzato");
  ui(()->{identity(null);app.library.changed();check(app.playbackHistory().getJSONObject(0).getJSONObject("source").getLong("scTitleId")==77,"Logout restores separate guest cache");});
  result.putInt("assertions",assertions);finish(Activity.RESULT_OK,result);
 }catch(Throwable failure){StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));result.putString("failure",trace.toString());finish(1,result);
 }finally{if(app!=null){final String saved=guest,restoreOrigin=originalOrigin;try{ui(()->{app.library.close();if(saved!=null)app.prefs.edit().putString("playbackHistory",saved).apply();if(restoreOrigin!=null)app.prefs.edit().putString("scOrigin",restoreOrigin).apply();for(String uid:new String[]{a,b})app.getSharedPreferences("nicoflix_history_"+AccountLibraryEntry.hash(uid),0).edit().clear().commit();identity(null);app.library=new AndroidLibrary(app,new DevicePrivateStore(app));});if(vault!=null){vault.remove("library."+a);vault.remove("library."+b);}}catch(Exception ignored){}}}
 }
}
