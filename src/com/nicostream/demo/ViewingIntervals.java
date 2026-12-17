package com.nicostream.demo;
import org.json.*;
import java.util.*;
/** Measures uninterrupted wall-clock playback; never uses seek distance as time. */
final class ViewingIntervals {
    JSONObject title,lastEvent;long lastClock,lastWall,lastPosition,start,measured;boolean previousPlaying,shared;
    JSONArray sample(JSONObject next,long position,boolean playing,float rate,boolean together,long clock,long wall){
        JSONArray out=new JSONArray();long elapsed=lastClock==0?0:clock-lastClock,advance=position-lastPosition;
        boolean same=title!=null&&next!=null&&title.optLong("titleID")==next.optLong("titleID")&&title.optLong("episodeID")==next.optLong("episodeID");
        boolean continuous=same&&previousPlaying&&playing&&elapsed>0&&elapsed<=2500&&Math.abs(advance-elapsed*rate)<Math.max(700,elapsed*.5)&&Math.abs(wall-lastWall-elapsed)<1500&&shared==together;
        if(!continuous){append(out,finish(false));start=wall;if(!same)lastEvent=null;}
        title=next;shared=together;
        if(continuous){if(measured==0)start=lastWall;measured+=elapsed;}
        lastClock=clock;lastWall=wall;lastPosition=position;previousPlaying=next!=null&&playing;
        if(measured>=30000)append(out,finish(false));return out;
    }
    JSONObject finish(boolean completed){
        try{
            if(measured<=0){if(completed&&lastEvent!=null){JSONObject copy=new JSONObject(lastEvent.toString());copy.put("id",UUID.randomUUID().toString()).put("completed",true);return copy;}return null;}
            if(title==null)return null;
            JSONObject event=new JSONObject(title.toString());event.put("id",UUID.randomUUID().toString()).put("start",start).put("end",lastWall).put("watchedMs",Math.min(measured,Math.max(0,lastWall-start))).put("completed",completed).put("together",shared);lastEvent=event;return event;
        }catch(Exception ignored){return null;}finally{measured=0;}
    }
    private static void append(JSONArray out,JSONObject event){if(event!=null)out.put(event);}
}
