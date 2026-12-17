package com.nicostream.demo;
import org.json.*;import org.junit.Test;import static org.junit.Assert.*;import java.util.*;import java.nio.file.*;import java.util.concurrent.atomic.*;

public class AccountLibraryTest {
 static JSONObject source()throws Exception{return new JSONObject().put("id","https://old.example/it/watch/12?e=55").put("url","https://old.example/it/watch/12?e=55").put("scAction","episode").put("scTitleId",12).put("scEpisodeId",55).put("seasonNumber",1).put("episodeNumber",2).put("title","S1 E2 · Puntata").put("seriesTitle","Serie").put("tag","SERIE TV").put("year","2026").put("art","https://image.example/poster.jpg").put("introIdentity",new JSONObject().put("scTitleId",12).put("tvdb_id",123).put("tmdb_id",456).put("imdb_id","tt1234567"));}
 static JSONObject record(long position,long changed)throws Exception{return new JSONObject().put("source",source()).put("position",position).put("duration",2800000).put("updated",changed).put("completed",false);}
 static JSONObject entry(double position,double changed)throws Exception{return AccountLibraryEntry.progress(record((long)(position*1000),(long)(changed*1000)));}
 static JSONObject fixture()throws Exception {try(java.io.InputStream in=AccountLibraryTest.class.getResourceAsStream("/continuing.json")){if(in==null)throw new java.io.IOException("Missing shared Apple fixture");java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return new JSONObject(out.toString("UTF-8"));}}

 @Test public void actualAppleFixtureMatchesAndroidSecondsFieldsHashAndIntroMetadata()throws Exception{
  JSONObject apple=fixture().getJSONObject("progress"),android=entry(450,10),decoded=AccountLibraryEntry.decode(apple.getJSONObject("fields"));
  assertEquals(apple.getString("documentID"),AccountLibraryEntry.documentID(android));assertEquals(AccountLibraryEntry.fields(decoded).toString(),AccountLibraryEntry.fields(android).toString());
  JSONObject item=AccountLibraryEntry.media(decoded,"https://new.example",new JSONArray().put(source()));assertEquals("https://new.example/it/watch/12?e=55",item.getString("url"));assertEquals("https://image.example/poster.jpg",item.getString("art"));assertEquals(123,item.getJSONObject("introIdentity").getInt("tvdb_id"));
  for(String forbidden:new String[]{"https:","cookie","headers","token","route","poster.jpg"})assertFalse(AccountLibraryEntry.fields(android).toString().contains(forbidden));
 }
 @Test public void lastChangeWinsIncludingBackwardSeekAndCompletion()throws Exception{
  JSONObject first=entry(2500,10),rewound=entry(450,20);List<JSONObject> values=AccountLibraryEntry.merge(Arrays.asList(first),Arrays.asList(rewound));assertEquals(450,values.get(0).getDouble("position"),.001);
  JSONObject completed=entry(0,30).put("completed",true);assertTrue(AccountLibraryEntry.merge(values,Arrays.asList(completed)).get(0).getBoolean("completed"));
 }
 @Test public void titleVisibilityIsIndependentOfLatePlaybackAndExplicitlyRestorable()throws Exception{
  JSONObject hidden=AccountLibraryEntry.decode(fixture().getJSONObject("visibility").getJSONObject("fields"));
  List<JSONObject> merged=AccountLibraryEntry.merge(Arrays.asList(hidden),Arrays.asList(entry(1500,50)));assertEquals(2,merged.size());assertTrue(merged.stream().filter(e->e.optString("kind").equals("visibility")).findFirst().get().getBoolean("deleted"));
  JSONObject restored=new JSONObject(hidden.toString()).put("deleted",false).put("changedAt",60);merged=AccountLibraryEntry.merge(merged,Arrays.asList(restored));assertFalse(merged.stream().filter(e->e.optString("kind").equals("visibility")).findFirst().get().getBoolean("deleted"));
 }
 @Test public void deletedProgressDoesNotReappearAndPrivateAddonsRemainLocal()throws Exception{
  JSONObject addon=new JSONObject().put("source",new JSONObject().put("id","private-addon").put("url","plugin://private?token=secret").put("addonId","plugin.video.private")).put("position",123000).put("duration",500000).put("updated",30000);
  assertNull(AccountLibraryEntry.progress(addon));JSONObject live=record(10000,10000);live.getJSONObject("source").put("isLive",true);assertNull(AccountLibraryEntry.progress(live));
  JSONObject removed=entry(450,30).put("deleted",true);JSONArray history=AccountLibraryEntry.history(Arrays.asList(removed),new JSONArray().put(record(450000,10000)).put(addon),"https://new.example",new JSONArray());assertEquals(1,history.length());assertEquals("private-addon",history.getJSONObject(0).getJSONObject("source").getString("id"));
 }
 @Test public void stableMovieKeyIgnoresCatalogDomainAndSlug()throws Exception{
  JSONObject a=source().put("scEpisodeId",0).put("id","https://old.example/it/titles/12-old"),b=new JSONObject(a.toString()).put("id","https://new.example/it/watch/12");assertEquals(PlaybackHistory.key(a),PlaybackHistory.key(b));
 }
 @Test public void paginationPreservesUnsupportedFavoriteAndUsesConditionalWrites()throws Exception{
  AccountLibraryReplica.State state=new AccountLibraryReplica.State("alice",new JSONArray());state.put(entry(900,20));AtomicInteger reads=new AtomicInteger(),commits=new AtomicInteger();
  AccountLibraryReplica.sync(state,"demo-nicoflix-accounts",(path,body)->{if(path.equals(":commit")){commits.incrementAndGet();JSONObject write=body.getJSONArray("writes").getJSONObject(0);assertEquals("t1",write.getJSONObject("currentDocument").getString("updateTime"));assertEquals("progress",write.getJSONObject("update").getJSONObject("fields").getJSONObject("kind").getString("stringValue"));return new JSONObject();}
   if(reads.incrementAndGet()==1)return new JSONObject().put("nextPageToken","opaque+page");assertTrue(path.contains("opaque%2Bpage"));JSONObject e=entry(450,10),favorite=AccountLibraryEntry.base(source(),"favorite",10);return new JSONObject().put("documents",new JSONArray().put(document(e,"demo-nicoflix-accounts","alice","t1")).put(document(favorite,"demo-nicoflix-accounts","alice","t2")));},()->true);
  assertEquals(2,reads.get());assertEquals(1,commits.get());assertEquals(1,state.entries().size());
 }
 static JSONObject document(JSONObject e,String project,String uid,String version)throws Exception{return new JSONObject().put("name","projects/"+project+"/databases/(default)/documents/users/"+uid+"/library/"+AccountLibraryEntry.documentID(e)).put("fields",AccountLibraryEntry.fields(e)).put("updateTime",version);}
 @Test public void concurrentCloudWriteTriggersRereadAndKeepsNewerRemoteProgress()throws Exception{
  AccountLibraryReplica.State state=new AccountLibraryReplica.State("alice",new JSONArray());state.put(entry(900,20));AtomicInteger reads=new AtomicInteger(),commits=new AtomicInteger();
  AccountLibraryReplica.sync(state,"demo-nicoflix-accounts",(path,body)->{if(path.equals(":commit")){commits.incrementAndGet();throw new AccountLibraryReplica.Conflict();}int count=reads.incrementAndGet();return new JSONObject().put("documents",new JSONArray().put(document(entry(count==1?450:2700,count==1?10:30),"demo-nicoflix-accounts","alice","t"+count)));},()->true);
  assertEquals(2,reads.get());assertEquals(1,commits.get());assertEquals(2700,state.entries().get(0).getDouble("position"),.001);
 }
 @Test public void logoutDuringReadPreventsCommitAndCrossAccountPathsAreRejected()throws Exception{
  AccountLibraryReplica.State state=new AccountLibraryReplica.State("alice",new JSONArray());state.put(entry(900,20));AtomicBoolean active=new AtomicBoolean(true);AtomicInteger commits=new AtomicInteger();
  try{AccountLibraryReplica.sync(state,"demo-nicoflix-accounts",(path,body)->{if(path.equals(":commit"))commits.incrementAndGet();active.set(false);return new JSONObject();},active::get);fail();}catch(InterruptedException expected){}assertEquals(0,commits.get());
  try{AccountLibraryReplica.sync(new AccountLibraryReplica.State("../bob",new JSONArray()),"demo-nicoflix-accounts",(p,b)->new JSONObject(),()->true);fail();}catch(IllegalArgumentException expected){}
 }
}
