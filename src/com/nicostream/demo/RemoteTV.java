package com.nicostream.demo;

import android.app.AlertDialog;
import android.net.nsd.*;
import android.os.*;
import android.widget.*;
import android.graphics.*;
import org.json.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.net.URLEncoder;
import java.util.*;
import java.util.function.Consumer;

/** Android TV adapter for the existing Apple remote protocol. Same Wi-Fi, opt-in. */
final class RemoteTV implements AutoCloseable,RemoteTVServer.Delegate {
    final MainActivity app;final PrivateStore vault;final String serverID;
    final LinkedHashMap<String,JSONObject> peers=new LinkedHashMap<>();
    final NsdManager nsd;RemoteTVServer server;NsdManager.RegistrationListener registration;
    String serviceName="";JSONObject pairing;long expires;volatile boolean foreground;boolean ready;volatile String snapshot="{}";
    long watchGeneration;
    final Runnable tick=new Runnable(){public void run(){if(!foreground)return;try{snapshot=makeSnapshot().toString();}catch(Exception ignored){}app.main.postDelayed(this,1000);}};
    RemoteTV(MainActivity app,PrivateStore vault){
        this.app=app;this.vault=vault;nsd=(NsdManager)app.getSystemService(android.content.Context.NSD_SERVICE);
        String saved=app.prefs.getString("remoteTV.id","");serverID=RemoteTVProtocol.uuid(saved)?saved:RemoteTVProtocol.id();app.prefs.edit().putString("remoteTV.id",serverID).apply();
        try{String raw=vault.read("remoteTV.peers");if(raw!=null){JSONArray list=new JSONArray(raw);for(int i=0;i<Math.min(8,list.length());i++){JSONObject p=list.getJSONObject(i),c=p.getJSONObject("credential");if(RemoteTVProtocol.uuid(c.optString("id"))&&RemoteTVProtocol.key(c.optString("key"))!=null&&serverID.equals(c.optString("server")))peers.put(c.getString("id"),p);}}}catch(Exception ignored){}
    }
    synchronized void save()throws Exception {JSONArray list=new JSONArray();for(JSONObject p:peers.values())list.put(p);vault.write("remoteTV.peers",list.toString());}
    boolean enabled(){return app.prefs.getBoolean("remoteTV.enabled",false);}
    void resume(){foreground=true;if(enabled())start();app.main.removeCallbacks(tick);app.main.post(tick);}
    void suspend(){foreground=false;watchGeneration++;app.main.removeCallbacks(tick);synchronized(this){pairing=null;}if(pairDialog!=null){pairDialog.dismiss();pairDialog=null;}}
    void start(){
        if(server!=null||!foreground)return;
        try{server=new RemoteTVServer(this);NsdServiceInfo info=new NsdServiceInfo();info.setServiceName("NicoFlix-TV-"+serverID.substring(0,8));info.setServiceType("_nicoflix-rc._tcp.");info.setPort(server.port());info.setAttribute("v","1");info.setAttribute("device","androidTV");info.setAttribute("name",name());
            registration=new NsdManager.RegistrationListener(){public void onServiceRegistered(NsdServiceInfo s){app.main.post(()->{if(server!=null){serviceName=s.getServiceName();ready=true;}});}public void onRegistrationFailed(NsdServiceInfo s,int code){app.main.post(()->{stop();Toast.makeText(app,"Telecomando locale non disponibile",Toast.LENGTH_LONG).show();});}public void onServiceUnregistered(NsdServiceInfo s){}public void onUnregistrationFailed(NsdServiceInfo s,int code){}};
            nsd.registerService(info,NsdManager.PROTOCOL_DNS_SD,registration);
        }catch(Exception e){stop();Toast.makeText(app,"Impossibile attivare il telecomando",Toast.LENGTH_LONG).show();}
    }
    void stop(){ready=false;if(pairDialog!=null){pairDialog.dismiss();pairDialog=null;}synchronized(this){pairing=null;}if(registration!=null){try{nsd.unregisterService(registration);}catch(Exception ignored){}registration=null;}if(server!=null){server.close();server=null;}}
    String name(){return "TV · "+Build.MODEL;}
    JSONObject credential(String id,String key)throws Exception{return new JSONObject().put("id",id).put("server",serverID).put("service",serviceName).put("name",name()).put("key",key).put("device","androidTV");}
    synchronized JSONObject currentCredential(String id){if(pairing!=null&&SystemClock.elapsedRealtime()<expires&&id.equals(pairing.optString("id")))return pairing;JSONObject p=peers.get(id);return p==null?null:p.optJSONObject("credential");}
    public synchronized String key(String id){if(!foreground||!enabled())return null;JSONObject c=currentCredential(id);return c==null?null:c.optString("key");}
    public synchronized boolean authorized(String id){return foreground&&enabled()&&peers.containsKey(id);}
    public synchronized JSONObject hello(JSONObject packet,String identity)throws Exception {
        if(!foreground||!enabled())return null;
        JSONObject c=currentCredential(identity);String device=packet.optString("name");
        if(c==null||device.isEmpty()||device.length()>80||!RemoteTVProtocol.verifies(packet.optString("proof"),c.getString("key"),packet.getString("id")+identity+device))return null;
        if(c==pairing){
            if(peers.size()>=8)return null;
            JSONObject individual=credential(RemoteTVProtocol.id(),RemoteTVProtocol.secret());String id=individual.getString("id");
            peers.put(id,new JSONObject().put("credential",individual).put("name",device));
            try{save();}catch(Exception e){peers.remove(id);return null;}
            pairing=null;return RemoteTVProtocol.packet("paired").put("credential",individual);
        }
        return RemoteTVProtocol.packet("state").put("state",snapshot());
    }
    public JSONObject snapshot(){try{return new JSONObject(snapshot);}catch(Exception e){return new JSONObject();}}
    JSONObject makeSnapshot()throws Exception {
        boolean playing=app.player!=null&&app.screen.equals("player");JSONObject m=playing?(app.playingSource!=null?app.playingSource:app.selected):null;
        String title=m==null?"":m.optString("seriesTitle");if(title.isEmpty()&&m!=null)title=m.optString("title");
        return new JSONObject().put("title",title).put("subtitle",m==null?"":m.optString("title")).put("poster","")
            .put("playing",playing&&app.player.isPlaying()).put("buffering",playing&&app.player.getPlaybackState()==androidx.media3.common.Player.STATE_BUFFERING)
            .put("position",playing?Math.max(0,app.player.getCurrentPosition())/1000.0:0).put("duration",playing?Math.max(0,app.player.getDuration())/1000.0:0)
            .put("volume",playing?app.player.getVolume():1).put("canControl",!app.together.client.active()).put("live",playing&&app.player.isCurrentMediaItemLive())
            .put("tab","TV").put("page","").put("cards",new JSONArray()).put("next",playing&&app.selected!=null&&app.selected.optJSONObject("nextEpisode")!=null).put("skip",!app.together.client.active()&&app.skipSegmentButton!=null&&app.skipSegmentButton.getVisibility()==android.view.View.VISIBLE?app.skipSegmentButton.getText().toString():"")
            .put("subtitles",new JSONArray()).put("audio",new JSONArray()).put("subtitleID","").put("audioID","").put("resume",false).put("busy",app.screen.equals("loading")||app.screen.equals("web")).put("notice","");
    }
    public void command(String identity,JSONObject packet,Consumer<String> done){app.main.post(()->{
        if(!authorized(identity)){done.accept("Apri NicoFlix sulla TV.");return;}
        try{
            String command=packet.optString("command");
            if(app.together.client.active()&&!command.equals("volume")){done.accept("Usa i controlli Together o esci dalla stanza sulla TV.");return;}
            if(command.equals("watch")){watch(packet.optJSONObject("selection"),done);return;}
            if(app.player==null||!app.screen.equals("player")){done.accept("Nessun video nel player della TV.");return;}
            switch(command){
                case "toggle":app.togglePlay();break;
                case "play":app.player.play();break;
                case "pause":app.player.pause();break;
                case "seek":double seconds=packet.optDouble("value");if(!Double.isFinite(seconds)||!app.player.isCurrentMediaItemSeekable()||app.player.isCurrentMediaItemLive())throw new Exception();app.seekBy((long)(seconds*1000)-app.player.getCurrentPosition());break;
                case "volume":double v=packet.optDouble("value");if(!Double.isFinite(v))throw new Exception();app.player.setVolume((float)Math.max(0,Math.min(1,v)));break;
                case "next":JSONObject next=app.selected.optJSONObject("nextEpisode");if(next==null)throw new Exception();app.startNext(next);break;
                case "skip":app.skipMarkedSegment();break;
                case "close":app.home();break;
                default:done.accept("Comando non disponibile sulla TV.");return;
            }
            done.accept("");
        }catch(Exception e){done.accept("Comando non disponibile per questo video.");}
    });}
    void watch(JSONObject s,Consumer<String> done)throws Exception {
        if(!RemoteTVProtocol.validSelection(s)){done.accept("Titolo non compatibile con Guarda su TV.");return;}
        if(app.prefs.getString("serverKey","").isEmpty()){done.accept("Autorizza prima NicoFlix nelle impostazioni della TV.");return;}
        final long request=++watchGeneration;final long started=SystemClock.elapsedRealtime();
        // Refresh catalog origin using this TV's access, never the sender's video URL.
        app.withSourceIndex(()->{if(request!=watchGeneration||!foreground){done.accept("Trasferimento annullato.");return;}try{
            long title=s.getLong("titleID"),episode=s.getLong("episodeID");String origin=app.providerOrigin();if(origin.isEmpty())throw new Exception();
            JSONObject item=StreamingCommunityCatalog.entry(s.getString("title"),origin+(episode>0?s.getString("path"):"/it/watch/"+title),episode>0?"episode":"play").put("scTitleId",title).put("scEpisodeId",episode).put("isWeb",true).put("isPlayable",true).put("seriesTitle",s.optString("seriesTitle")).put("seasonNumber",s.optInt("season")).put("episodeNumber",s.optInt("episode"));
            if(s.has("startAt"))item.put("resumeAt",(long)(s.getDouble("startAt")*1000));
            if(!s.has("startAt")&&s.getString("path").startsWith("/it/titles/")){
                item.put("url",origin+s.getString("path")).put("scAction","title");app.scCatalog(item);done.accept("");return;
            }
            if(episode>0)app.scCatalog(item);else app.openSourcePage(item,true);
            app.main.post(new Runnable(){boolean sought=false;public void run(){
                if(request!=watchGeneration||!foreground){done.accept("Trasferimento annullato.");return;}
                if(SystemClock.elapsedRealtime()-started>60000){done.accept("La TV non è pronta. La riproduzione sul telefono continua.");return;}
                if(app.player!=null&&app.screen.equals("player")&&app.selected!=null&&(app.playingSource!=null?app.playingSource:app.selected).optLong("scTitleId")==title&&(app.playingSource!=null?app.playingSource:app.selected).optLong("scEpisodeId")==episode&&app.player.getPlaybackState()==androidx.media3.common.Player.STATE_READY){
                    if(!s.has("startAt")){done.accept("");return;}
                    double duration=app.player.getDuration()/1000.0,expected=s.optDouble("duration",duration),position=s.optDouble("startAt");
                    if(duration>0&&Math.abs(duration-expected)>Math.max(10,expected*.02)){app.player.pause();done.accept("La versione del video sulla TV ha una durata diversa.");return;}
                    if(!app.player.isCurrentMediaItemSeekable()||position>duration){done.accept("Impossibile riprendere da questo punto sulla TV.");return;}
                    if(!sought){sought=true;app.player.seekTo((long)(position*1000));app.player.play();}
                    else if(Math.abs(app.player.getCurrentPosition()/1000.0-position)<3&&app.player.isPlaying()){done.accept("");return;}
                }
                app.main.postDelayed(this,250);
            }});
        }catch(Exception e){done.accept("Impossibile aprire il titolo sulla TV.");}});
    }
    void settings(){
        LinearLayout content=app.col();content.setPadding(app.dp(24),app.dp(12),app.dp(24),app.dp(12));
        content.addView(app.text("Scegli un film o un episodio su iPhone/iPad e premi Guarda su… → TV. Collega entrambi alla stessa rete Wi-Fi. NicoFlix deve restare aperta sulla TV.",15,app.MUTED));
        content.addView(app.button(enabled()?"Disattiva telecomando":"Attiva telecomando",()->{app.prefs.edit().putBoolean("remoteTV.enabled",!enabled()).apply();if(enabled())start();else stop();dialog.dismiss();settings();}));
        if(enabled())content.addView(app.button("Associa iPhone o iPad · QR",()->{dialog.dismiss();pair();}));
        synchronized(this){for(JSONObject p:new ArrayList<>(peers.values())){String id=p.optJSONObject("credential").optString("id");content.addView(app.button("Revoca · "+p.optString("name"),()->{synchronized(this){JSONObject old=peers.remove(id);try{save();}catch(Exception e){peers.put(id,old);Toast.makeText(app,"Revoca non riuscita",Toast.LENGTH_LONG).show();return;}}dialog.dismiss();settings();}));}}
        ScrollView scroll=new ScrollView(app);scroll.addView(content);dialog=new AlertDialog.Builder(app).setTitle("Guarda sulla TV · Telecomando").setView(scroll).setNegativeButton("Chiudi",null).create();dialog.show();
    }
    AlertDialog dialog,pairDialog;
    void pair(){
        if(!ready){Toast.makeText(app,"Attendi il collegamento alla rete locale e riprova",Toast.LENGTH_LONG).show();settings();return;}
        try{
            final JSONObject c=credential(RemoteTVProtocol.id(),RemoteTVProtocol.secret());synchronized(this){if(peers.size()>=8)throw new Exception();pairing=c;expires=SystemClock.elapsedRealtime()+120000;}
            StringBuilder link=new StringBuilder("nicoflixlight://remote/pair?v=1");for(String field:new String[]{"id","server","service","name","key","device"})link.append('&').append(field).append('=').append(URLEncoder.encode(c.getString(field),"UTF-8").replace("+","%20"));
            BitMatrix matrix=new com.google.zxing.qrcode.QRCodeWriter().encode(link.toString(),BarcodeFormat.QR_CODE,600,600);Bitmap bitmap=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888);for(int y=0;y<600;y++)for(int x=0;x<600;x++)bitmap.setPixel(x,y,matrix.get(x,y)?Color.BLACK:Color.WHITE);
            LinearLayout content=app.col();content.setPadding(app.dp(20),app.dp(10),app.dp(20),app.dp(10));content.addView(app.text("Su iPhone/iPad: Guarda su… → Associa Mac o TV → Scansiona QR. Valido due minuti, per un solo dispositivo.",14,app.MUTED));ImageView image=new ImageView(app);image.setImageBitmap(bitmap);content.addView(image,new LinearLayout.LayoutParams(app.dp(250),app.dp(250)));
            final AlertDialog qr=new AlertDialog.Builder(app).setTitle("Associa il tuo telefono").setView(content).setNegativeButton("Chiudi",null).create();pairDialog=qr;qr.setOnDismissListener(d->{synchronized(this){if(pairing==c)pairing=null;}});qr.show();
            app.main.postDelayed(new Runnable(){public void run(){boolean active;synchronized(RemoteTV.this){active=pairing==c&&SystemClock.elapsedRealtime()<expires;}if(!active){qr.dismiss();return;}if(qr.isShowing())app.main.postDelayed(this,500);}},500);
        }catch(Exception e){Toast.makeText(app,"Impossibile creare l’associazione",Toast.LENGTH_LONG).show();}
    }
    public void close(){suspend();stop();if(dialog!=null)dialog.dismiss();}
}
