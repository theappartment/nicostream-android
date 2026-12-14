package com.nicostream.demo;
import org.json.*;
final class LiveDirectoryLayout {
 static final String ROOT="plugin://plugin.video.nikod.programfeed/";
 static JSONArray days(JSONArray source){JSONArray result=new JSONArray();for(int n=0;n<source.length();n++){JSONObject item=source.optJSONObject(n);if(item!=null&&item.optBoolean("isFolder"))result.put(item);}return result;}
 static JSONArray children(JSONArray source)throws Exception{JSONArray first=new JSONArray(),other=new JSONArray();for(int n=0;n<source.length();n++){JSONObject original=source.optJSONObject(n);if(original==null)continue;JSONObject item=new JSONObject(original.toString());String title=item.optString("title").trim();if(item.optBoolean("isFolder")&&(title.equalsIgnoreCase("Italian")||title.equalsIgnoreCase("Italiano"))){item.put("title","Italiano");first.put(item);}else other.put(item);}for(int n=0;n<other.length();n++)first.put(other.get(n));return first;}
}
