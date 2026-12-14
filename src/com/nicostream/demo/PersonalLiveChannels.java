package com.nicostream.demo;
import org.json.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;
final class PersonalLiveChannels {
    private final PrivateStore store;private final Supplier<String> owner;
    PersonalLiveChannels(PrivateStore store,Supplier<String> owner){this.store=store;this.owner=owner;}
    private String require(String expected)throws Exception {String uid=owner.get();if(uid==null||uid.isEmpty()||!uid.equals(expected))throw new Exception("Accedi di nuovo per gestire i tuoi canali");return uid;}
    private String key(String uid)throws Exception {byte[] digest=MessageDigest.getInstance("SHA-256").digest(uid.getBytes("UTF-8"));StringBuilder out=new StringBuilder("channels.");for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    List<PersonalLiveChannel> list()throws Exception {String uid=owner.get();if(uid==null||uid.isEmpty())return Collections.emptyList();return list(uid);}
    private List<PersonalLiveChannel> list(String uid)throws Exception {
        require(uid);String raw=store.read(key(uid));if(raw==null)return new ArrayList<>();if(raw.length()>524288)throw new Exception("Elenco canali non valido");
        JSONArray data=new JSONArray(raw);if(data.length()>40)throw new Exception("Elenco canali non valido");List<PersonalLiveChannel> result=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(int i=0;i<data.length();i++){JSONObject row=data.getJSONObject(i);String id=row.getString("id");if(!ids.add(id))throw new Exception("Elenco canali non valido");result.add(new PersonalLiveChannel(id,row.getString("name"),row.getString("address")));}require(uid);return result;
    }
    private void saveList(String uid,List<PersonalLiveChannel> values)throws Exception {require(uid);JSONArray rows=new JSONArray();for(PersonalLiveChannel value:values)rows.put(value.json());store.write(key(uid),rows.toString());}
    void save(String uid,String id,String name,String address)throws Exception {
        require(uid);PersonalLiveChannel value=new PersonalLiveChannel(id,name,address);List<PersonalLiveChannel> values=list(uid);int found=-1;for(int n=0;n<values.size();n++)if(values.get(n).id.equals(value.id))found=n;
        if(found>=0)values.set(found,value);else{if(values.size()>=40)throw new Exception("Puoi salvare fino a 40 canali rapidi");values.add(value);}saveList(uid,values);
    }
    void remove(String uid,String id)throws Exception {List<PersonalLiveChannel> values=list(require(uid));values.removeIf(v->v.id.equals(id));saveList(uid,values);}
    void move(String uid,String id,int step)throws Exception {List<PersonalLiveChannel> values=list(require(uid));for(int n=0;n<values.size();n++)if(values.get(n).id.equals(id)&&n+step>=0&&n+step<values.size()){Collections.swap(values,n,n+step);break;}saveList(uid,values);}
}
