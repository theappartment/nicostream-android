package com.nicostream.demo;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Same schema, seconds and SHA256 document IDs as Apple AccountLibraryEntry. */
final class AccountLibraryEntry {
    static final String[] STRINGS={"kind","title","seriesTitle","tag","year","imdbID"};
    static final String[] INTS={"titleID","episodeID","season","episode","tvdbID","tmdbID"};
    static final String[] DOUBLES={"position","duration","changedAt"};
    static final String[] BOOLS={"completed","deleted"};
    static String id(JSONObject e){return e.optString("kind")+":"+e.optLong("titleID")+":"+e.optLong("episodeID");}
    static String hash(String value){try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}catch(Exception e){throw new IllegalStateException(e);}}
    static String documentID(JSONObject e){return hash(id(e));}
    static boolean supported(JSONObject s){return s!=null&&s.optLong("scTitleId")>0&&!s.optBoolean("isLive")&&Arrays.asList("episode","movie","title","play","season").contains(s.optString("scAction"))&&(s.optString("addonId").isEmpty()||s.optString("addonId").equals("plugin.video.s4me"));}
    static String shortText(String s,int max){int end=s.offsetByCodePoints(0,Math.min(max,s.codePointCount(0,s.length())));return s.substring(0,end);}
    static JSONObject base(JSONObject source,String kind,double changedAt)throws Exception {
        if(!supported(source))return null;
        JSONObject identity=source.optJSONObject("introIdentity");if(identity==null||identity.optLong("scTitleId")!=source.optLong("scTitleId"))identity=new JSONObject();
        JSONObject e=new JSONObject().put("kind",kind).put("titleID",source.getLong("scTitleId")).put("episodeID",kind.equals("visibility")?0:Math.max(0,source.optLong("scEpisodeId")))
            .put("season",kind.equals("visibility")?0:Math.max(0,source.optInt("seasonNumber"))).put("episode",kind.equals("visibility")?0:Math.max(0,source.optInt("episodeNumber")))
            .put("title",shortText(source.optString("title"),300)).put("seriesTitle",shortText(source.optString("seriesTitle"),300)).put("tag",shortText(source.optString("tag"),40)).put("year",shortText(source.optString("year"),4))
            .put("tvdbID",Math.max(0,identity.optLong("tvdb_id"))).put("tmdbID",Math.max(0,identity.optLong("tmdb_id"))).put("imdbID",identity.optString("imdb_id"))
            .put("position",0).put("duration",0).put("completed",false).put("deleted",false).put("changedAt",changedAt);
        return valid(e)?e:null;
    }
    static JSONObject progress(JSONObject record)throws Exception {
        if(record==null)return null;JSONObject e=base(record.optJSONObject("source"),"progress",record.optDouble("updated")/1000);if(e==null)return null;
        double duration=record.optDouble("duration")/1000,position=record.optDouble("position")/1000;
        e.put("duration",duration).put("position",Math.min(duration,Math.max(0,position))).put("completed",record.optBoolean("completed"));return valid(e)?e:null;
    }
    static boolean valid(JSONObject e){
        if(e==null||!Arrays.asList("favorite","progress","visibility").contains(e.optString("kind"))||e.optLong("titleID")<=0)return false;
        for(String key:INTS)if(!(e.opt(key) instanceof Number)||e.optDouble(key)!=e.optLong(key)||e.optLong(key)<0)return false;
        for(String key:DOUBLES)if(!(e.opt(key) instanceof Number)||!Double.isFinite(e.optDouble(key))||e.optDouble(key)<0)return false;
        for(String key:BOOLS)if(!(e.opt(key) instanceof Boolean))return false;
        for(String key:STRINGS)if(!(e.opt(key) instanceof String))return false;
        if(e.optString("title").codePointCount(0,e.optString("title").length())>300||e.optString("seriesTitle").codePointCount(0,e.optString("seriesTitle").length())>300||e.optString("tag").length()>40||e.optString("year").length()>4)return false;
        if(e.optDouble("duration")>86400||e.optDouble("position")>e.optDouble("duration")||e.optLong("tvdbID")>100000000||e.optLong("tmdbID")>10000000||!e.optString("imdbID").matches("^(|tt[0-9]{7,8})$"))return false;
        return !e.optString("kind").equals("visibility")||(e.optLong("episodeID")==0&&e.optLong("season")==0&&e.optLong("episode")==0&&e.optDouble("position")==0&&e.optDouble("duration")==0);
    }
    static JSONObject fields(JSONObject e)throws Exception {
        if(!valid(e))throw new IllegalArgumentException("Invalid library entry");JSONObject fields=new JSONObject();
        for(String key:STRINGS)fields.put(key,new JSONObject().put("stringValue",e.getString(key)));
        for(String key:INTS)fields.put(key,new JSONObject().put("integerValue",Long.toString(e.getLong(key))));
        for(String key:DOUBLES)fields.put(key,new JSONObject().put("doubleValue",e.getDouble(key)));
        for(String key:BOOLS)fields.put(key,new JSONObject().put("booleanValue",e.getBoolean(key)));
        return fields;
    }
    static JSONObject decode(JSONObject fields)throws Exception {
        if(fields==null)return null;JSONObject e=new JSONObject();
        for(String key:STRINGS)e.put(key,fields.getJSONObject(key).getString("stringValue"));
        for(String key:INTS)e.put(key,Long.parseLong(fields.getJSONObject(key).getString("integerValue")));
        for(String key:DOUBLES){JSONObject f=fields.getJSONObject(key);e.put(key,f.has("doubleValue")?f.getDouble("doubleValue"):Double.parseDouble(f.getString("integerValue")));}
        for(String key:BOOLS)e.put(key,fields.getJSONObject(key).getBoolean("booleanValue"));
        return valid(e)?e:null;
    }
    static List<JSONObject> merge(Collection<JSONObject> local,Collection<JSONObject> remote){
        Map<String,JSONObject> entries=new HashMap<>();for(Collection<JSONObject> source:Arrays.asList(local,remote))for(JSONObject e:source)if(valid(e)){
            JSONObject before=entries.get(id(e));if(before==null||e.optDouble("changedAt")>=before.optDouble("changedAt"))entries.put(id(e),e);
        }
        List<JSONObject> out=new ArrayList<>(entries.values());out.sort((a,b)->Double.compare(b.optDouble("changedAt"),a.optDouble("changedAt")));return out;
    }
    static JSONObject media(JSONObject e,String origin,JSONArray cache)throws Exception {
        if(!valid(e)||!origin.matches("https://[A-Za-z0-9.-]+"))throw new IllegalArgumentException("Invalid catalog origin");
        long title=e.getLong("titleID"),episode=e.getLong("episodeID");String route=origin+"/it/watch/"+title+(episode>0?"?e="+episode:"");
        JSONObject item=new JSONObject().put("id",route).put("url",route).put("scTitleId",title).put("scEpisodeId",episode).put("scAction",episode>0?"episode":"movie").put("isWeb",true).put("isPlayable",true)
            .put("title",e.getString("title")).put("seriesTitle",e.getString("seriesTitle")).put("seasonNumber",e.getInt("season")).put("episodeNumber",e.getInt("episode")).put("tag",e.getString("tag")).put("year",e.getString("year"));
        for(int pass=0;pass<2;pass++)for(int i=0;i<cache.length();i++){JSONObject c=cache.optJSONObject(i);if(c==null||c.optLong("scTitleId")!=title||(pass==0&&c.optLong("scEpisodeId")!=episode))continue;
            for(String key:new String[]{"art","thumb","backdrop","description"})if(item.optString(key).isEmpty()&&!c.optString(key).isEmpty())item.put(key,c.getString(key));
        }
        if(e.optLong("tvdbID")>0||e.optLong("tmdbID")>0||!e.optString("imdbID").isEmpty())item.put("introIdentity",new JSONObject().put("scTitleId",title).put("tvdb_id",e.optLong("tvdbID")).put("tmdb_id",e.optLong("tmdbID")).put("imdb_id",e.optString("imdbID")));
        return item;
    }
    static JSONArray history(List<JSONObject> entries,JSONArray local,String origin,JSONArray cache)throws Exception {
        List<JSONObject> result=new ArrayList<>();for(JSONObject e:entries)if(e.optString("kind").equals("progress")&&!e.optBoolean("deleted"))result.add(new JSONObject().put("source",media(e,origin,cache)).put("position",Math.round(e.optDouble("position")*1000)).put("duration",Math.round(e.optDouble("duration")*1000)).put("completed",e.optBoolean("completed")).put("updated",Math.round(e.optDouble("changedAt")*1000)));
        for(int i=0;i<local.length();i++){JSONObject record=local.optJSONObject(i);if(record!=null&&!supported(record.optJSONObject("source")))result.add(record);}
        result.sort((a,b)->Long.compare(b.optLong("updated"),a.optLong("updated")));JSONArray out=new JSONArray();for(JSONObject r:result)if(out.length()<12)out.put(r);return out;
    }
}
