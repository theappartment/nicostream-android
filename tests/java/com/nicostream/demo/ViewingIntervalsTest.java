package com.nicostream.demo;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
public class ViewingIntervalsTest {
    JSONObject title(int episode)throws Exception{return new JSONObject().put("titleID",12).put("episodeID",episode).put("title","Film").put("kind",episode==0?"movie":"episode").put("seriesTitle","");}
    JSONArray tick(ViewingIntervals j,int time,long position,boolean ready,float rate)throws Exception{return j.sample(title(0),position,ready,rate,false,1000+time*1000,1797336000000L+time*1000);}
    @Test public void seekExcludesJump()throws Exception {ViewingIntervals j=new ViewingIntervals();tick(j,0,0,true,1);tick(j,1,1000,true,1);assertEquals(1000,tick(j,2,2580000,true,1).getJSONObject(0).getLong("watchedMs"));tick(j,3,2581000,true,1);assertEquals(1000,j.finish(false).getLong("watchedMs"));}
    @Test public void pauseBufferAndGapExcluded()throws Exception {ViewingIntervals j=new ViewingIntervals();tick(j,0,0,true,1);tick(j,1,1000,true,1);assertEquals(1000,tick(j,2,1000,false,1).getJSONObject(0).getLong("watchedMs"));tick(j,60,1000,false,1);assertNull(j.finish(false));}
    @Test public void speedCountsActualSeconds()throws Exception {ViewingIntervals j=new ViewingIntervals();tick(j,0,0,true,2);tick(j,1,2000,true,2);assertEquals(1000,j.finish(false).getLong("watchedMs"));}
    @Test public void completionAtSliceBoundaryRetainsEpisode()throws Exception {ViewingIntervals j=new ViewingIntervals();JSONArray emitted=null;for(int i=0;i<=30;i++)emitted=tick(j,i,i*1000,true,1);assertEquals(1,emitted.length());JSONObject completed=j.finish(true);assertTrue(completed.getBoolean("completed"));assertEquals(30000,completed.getLong("watchedMs"));assertNotEquals(emitted.getJSONObject(0).getString("id"),completed.getString("id"));}
    @Test public void changedTitleDoesNotInheritCompletion()throws Exception {ViewingIntervals j=new ViewingIntervals();tick(j,0,0,true,1);tick(j,1,1000,true,1);j.sample(title(99),0,true,1,false,3000,1797336002000L);assertNull(j.finish(true));}
}
