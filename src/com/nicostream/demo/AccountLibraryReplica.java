package com.nicostream.demo;
import org.json.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** No Android or administrator SDK: normal Firebase user token, optimistic commits. */
final class AccountLibraryReplica {
    interface Transport {JSONObject request(String path,JSONObject body)throws Exception;}
    static final class Conflict extends Exception {}
    static final class State {
        final String uid;private List<JSONObject> entries=new ArrayList<>();
        State(String uid,JSONArray saved){this.uid=uid;List<JSONObject> values=new ArrayList<>();for(int i=0;i<saved.length();i++){JSONObject e=saved.optJSONObject(i);if(AccountLibraryEntry.valid(e)&&!e.optString("kind").equals("favorite"))values.add(e);}entries=AccountLibraryEntry.merge(values,Collections.emptyList());}
        synchronized List<JSONObject> entries(){return new ArrayList<>(entries);}
        synchronized JSONArray saved(){JSONArray array=new JSONArray();for(JSONObject e:entries)array.put(e);return array;}
        synchronized void mergeRemote(List<JSONObject> remote){entries=AccountLibraryEntry.merge(entries,remote);}
        synchronized void put(JSONObject value){if(value!=null)entries=AccountLibraryEntry.merge(entries,Collections.singletonList(value));}
        synchronized double nextTime(){double now=System.currentTimeMillis()/1000.0;return entries.isEmpty()?now:Math.max(now,entries.get(0).optDouble("changedAt")+.001);}
    }
    static void active(BooleanSupplier active)throws InterruptedException {if(!active.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedException("Account changed");}
    static void sync(State state,String project,Transport network,BooleanSupplier isActive)throws Exception {
        if(!state.uid.matches("[A-Za-z0-9_-]{1,128}")||!project.matches("[a-z][a-z0-9-]{4,60}"))throw new IllegalArgumentException();
        String base="/users/"+state.uid+"/library",prefix="projects/"+project+"/databases/(default)/documents";
        for(int attempt=0;attempt<3;attempt++){
            active(isActive);List<JSONObject> remote=new ArrayList<>();Map<String,String> versions=new HashMap<>();String page="";int pages=0;
            do{
                active(isActive);if(++pages>100)throw new IllegalStateException("Library pagination limit");
                JSONObject response=network.request(base+"?pageSize=100"+(page.isEmpty()?"":"&pageToken="+java.net.URLEncoder.encode(page,"UTF-8")),null);active(isActive);
                JSONArray documents=response.optJSONArray("documents");if(documents==null)documents=new JSONArray();
                for(int i=0;i<documents.length();i++){
                    JSONObject doc=documents.getJSONObject(i),entry;try{entry=AccountLibraryEntry.decode(doc.optJSONObject("fields"));}catch(Exception invalid){continue;}
                    if(entry==null||entry.optString("kind").equals("favorite"))continue;
                    String id=AccountLibraryEntry.documentID(entry),expected=prefix+base+"/"+id;
                    if(!expected.equals(doc.optString("name")))continue;
                    remote.add(entry);if(!doc.optString("updateTime").isEmpty())versions.put(id,doc.getString("updateTime"));
                }
                String next=response.optString("nextPageToken");if(!next.isEmpty()&&next.equals(page))throw new IllegalStateException("Repeated page");page=next;
            }while(!page.isEmpty());
            active(isActive);state.mergeRemote(remote);Map<String,JSONObject> known=new HashMap<>();for(JSONObject e:remote)known.put(AccountLibraryEntry.id(e),e);
            List<JSONObject> pending=new ArrayList<>();for(JSONObject e:state.entries()){
                JSONObject old=known.get(AccountLibraryEntry.id(e));if(old==null||!AccountLibraryEntry.fields(old).toString().equals(AccountLibraryEntry.fields(e).toString()))pending.add(e);
            }
            try {
                for(int offset=0;offset<pending.size();offset+=100){JSONArray writes=new JSONArray();
                    for(JSONObject e:pending.subList(offset,Math.min(offset+100,pending.size()))){String id=AccountLibraryEntry.documentID(e),version=versions.get(id);JSONObject condition=version==null?new JSONObject().put("exists",false):new JSONObject().put("updateTime",version);
                        writes.put(new JSONObject().put("currentDocument",condition).put("update",new JSONObject().put("name",prefix+base+"/"+id).put("fields",AccountLibraryEntry.fields(e))));
                    }
                    active(isActive);network.request(":commit",new JSONObject().put("writes",writes));active(isActive);
                }
                return;
            }catch(Conflict conflict){if(attempt==2)throw conflict;}
        }
    }
}
