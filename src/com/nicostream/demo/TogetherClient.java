package com.nicostream.demo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.*;
import okhttp3.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Control-plane only. The client never accepts a playback URL from Together. */
final class TogetherClient implements AutoCloseable {
    final Handler main=new Handler(Looper.getMainLooper());
    final OkHttpClient http=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).connectTimeout(8,TimeUnit.SECONDS).readTimeout(10,TimeUnit.SECONDS).pingInterval(5,TimeUnit.SECONDS).build();
    JSONObject state;
    String room="",member="",token="",key="",message="",lastContent="";
    String notification="";long notificationUntil;
    boolean connected,hasClock,pending;
    double offset,bestRtt=Double.MAX_VALUE;
    int generation,retry=1,lastEpoch;
    WebSocket socket;
    Runnable changed=()->{};
    java.util.function.Consumer<JSONObject> content=c->{};
    final ArrayList<String> chat=new ArrayList<>();
    final LinkedHashSet<String> roomEvents=new LinkedHashSet<>();
    final HashMap<String,Long> pings=new HashMap<>();
    final Runnable heartbeat=new Runnable(){public void run(){if(!active())return;String id=UUID.randomUUID().toString();long now=SystemClock.elapsedRealtime();pings.entrySet().removeIf(x->now-x.getValue()>15000);pings.put(id,now);send(json("v",1,"op","ping","id",id,"clientMs",now));main.postDelayed(this,5000);}};
    boolean active(){return !room.isEmpty();}
    boolean host(){return state!=null&&member.equals(state.optString("host"));}
    boolean controls(){return host()||state!=null&&state.optString("controls").equals("everyone");}
    double serverNow(){return SystemClock.elapsedRealtime()+offset;}
    static JSONObject json(Object... args){JSONObject j=new JSONObject();try{for(int i=0;i<args.length;i+=2)j.put((String)args[i],args[i+1]);}catch(JSONException ignored){}return j;}
    void admit(boolean create,JSONObject metadata,String code,String nickname,String device,String access){
        if(active())return;key=access;int version=++generation;
        JSONObject body=json("nickname",nickname,"device",device);try{body.put(create?"content":"code",create?metadata:code);}catch(JSONException ignored){}
        Request req=new Request.Builder().url(EngineAccess.SERVER+"/together/v1/"+(create?"rooms":"join")).header("Authorization","Bearer "+access).post(RequestBody.create(body.toString(),MediaType.get("application/json"))).build();
        http.newCall(req).enqueue(new Callback(){
            public void onFailure(Call c,IOException e){main.post(()->{if(generation==version){message="Together non disponibile. Puoi guardare individualmente.";changed.run();}});}
            public void onResponse(Call c,Response response){
                try(Response r=response){if(!r.isSuccessful()||r.body()==null)throw new IOException();String text=r.body().string();if(text.length()>16384)throw new IOException();JSONObject data=new JSONObject(text);main.post(()->{if(generation!=version)return;clearRoomMessages();room=data.optString("room");member=data.optString("member");token=data.optString("resumeToken");hasClock=false;lastContent="";connect();});}
                catch(Exception e){onFailure(c,new IOException());}
            }
        });
    }
    void connect(){
        if(!active())return;int version=generation;
        Request request=new Request.Builder().url(EngineAccess.SERVER.replace("https://","wss://")+"/together/v1/rooms/"+room+"/ws").header("Authorization","Bearer "+key).header("X-Together-Token",token).build();
        socket=http.newWebSocket(request,new WebSocketListener(){
            public void onOpen(WebSocket ws,Response response){main.post(()->{if(generation!=version){ws.close(1000,"Cancelled");return;}retry=1;main.removeCallbacks(heartbeat);heartbeat.run();});}
            public void onMessage(WebSocket ws,String text){if(text.length()>16384){ws.close(1009,"Too large");return;}main.post(()->{if(generation==version)receive(text);});}
            public void onFailure(WebSocket ws,Throwable e,Response r){if(r!=null&&(r.code()==401||r.code()==400||r.code()==403)){main.post(()->{if(generation==version){leave();message="Stanza non più disponibile. Entra di nuovo con il codice.";changed.run();}});}else lost(version);}
            public void onClosed(WebSocket ws,int code,String reason){if(code==1000||code==1008){main.post(()->{if(generation==version){leave();message="Stanza terminata";changed.run();}});}else lost(version);}
            public void onClosing(WebSocket ws,int code,String reason){ws.close(code,reason);}
        });
    }
    void lost(int version){main.post(()->{if(generation!=version||!active())return;connected=false;pending=false;message="Riconnessione…";main.removeCallbacks(heartbeat);changed.run();int delay=retry;retry=Math.min(15,retry*2);main.postDelayed(()->{if(generation==version)connect();},delay*1000L);});}
    void receive(String text){try{
        JSONObject j=new JSONObject(text);String type=j.optString("type");
        if(type.equals("state")){
            if(state!=null&&(state.optInt("epoch")>j.optInt("epoch")||state.optInt("epoch")==j.optInt("epoch")&&state.optLong("revision")>j.optLong("revision")))return;
            state=j;connected=true;boolean present=false;JSONArray members=j.optJSONArray("members");if(members!=null)for(int i=0;i<members.length();i++)if(members.optJSONObject(i).optString("id").equals(member))present=true;
            if(j.optBoolean("closed")||!present){leave();message="Stanza chiusa";changed.run();return;}
            message=j.optBoolean("held")?"In attesa dei partecipanti":"Stanza connessa";
            JSONObject media=j.optJSONObject("content");if(media!=null&&(!media.toString().equals(lastContent)||lastEpoch!=j.optInt("epoch"))){lastContent=media.toString();lastEpoch=j.optInt("epoch");content.accept(media);}
        }else if(type.equals("pong")){
            Long sent=pings.remove(j.optString("id"));if(sent!=null){double rtt=SystemClock.elapsedRealtime()-sent;if(rtt>=0&&rtt<3000&&rtt<=bestRtt*1.5){offset=j.optDouble("serverMs")-(sent+SystemClock.elapsedRealtime())/2.;bestRtt=Math.min(bestRtt,rtt);hasClock=true;}}
        }else if(type.equals("ack"))pending=false;
        else if(type.equals("error")){pending=false;message="Together: "+j.optString("error");}
        else if(type.equals("notice")){if(!rememberRoomEvent(j.optString("id")))return;String op=j.optString("op"),action=op.equals("joined")?"è entrato nella stanza":op.equals("pause")?"ha messo in pausa":op.equals("seek")?"ha spostato la riproduzione":op.equals("next")?"ha scelto il prossimo episodio":"ha ripreso la riproduzione";notification=j.optString("nickname")+" "+action;notificationUntil=SystemClock.elapsedRealtime()+4000;}
        else if(type.equals("chat")||type.equals("reaction")){if(!rememberRoomEvent(j.optString("id")))return;String name="Partecipante";JSONArray members=state==null?null:state.optJSONArray("members");if(members!=null)for(int i=0;i<members.length();i++)if(members.optJSONObject(i).optString("id").equals(j.optString("member")))name=members.optJSONObject(i).optString("nickname");chat.add(name+": "+j.optString("text"));notification=chat.get(chat.size()-1);notificationUntil=SystemClock.elapsedRealtime()+4000;while(chat.size()>50)chat.remove(0);}
        changed.run();
    }catch(JSONException ignored){}}
    void send(JSONObject j){if(socket!=null)socket.send(j.toString());}
    void command(String op,JSONObject fields){
        if(!connected||state==null)return;boolean controlled=Arrays.asList("play","pause","seek","start","cancel","settings","content","next","close","kick","transfer").contains(op);if(controlled&&pending)return;if(controlled)pending=true;
        JSONObject j=fields==null?new JSONObject():fields;try{j.put("v",1).put("id",UUID.randomUUID().toString()).put("op",op).put("epoch",state.optInt("epoch")).put("revision",state.optLong("revision"));send(j);}catch(JSONException ignored){}
    }
    private boolean rememberRoomEvent(String id){if(id.isEmpty()||!roomEvents.add(id))return false;if(roomEvents.size()>128){Iterator<String> oldest=roomEvents.iterator();oldest.next();oldest.remove();}return true;}
    private void clearRoomMessages(){chat.clear();notification="";notificationUntil=0;roomEvents.clear();}
    void leave(){command("leave",null);generation++;clearRoomMessages();room="";token="";key="";member="";state=null;lastContent="";connected=false;pending=false;main.removeCallbacks(heartbeat);if(socket!=null)socket.close(1000,"Left");socket=null;}
    public void close(){leave();http.dispatcher().cancelAll();http.dispatcher().executorService().shutdown();http.connectionPool().evictAll();}
}
