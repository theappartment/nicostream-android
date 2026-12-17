package com.nicostream.demo;
import android.app.AlertDialog;
import android.graphics.*;
import android.os.Build;
import android.text.InputType;
import android.view.*;
import android.webkit.WebSettings;
import android.widget.*;
import org.json.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;

final class TogetherUI implements AutoCloseable {
    final MainActivity app;final TogetherClient client=new TogetherClient();TogetherPlayerAdapter adapter;
    JSONObject pendingContent,candidate;TextView summary,roster,overlay;String displayedRoom="",invitationCode="",lastNotification="";
    TogetherUI(MainActivity app){this.app=app;client.content=c->{pendingContent=c;resolve(c,client.state!=null&&client.state.optInt("epoch")>1);};client.changed=()->{refresh();if(app.screen.equals("together")&&!displayedRoom.equals(client.room))screen();};}
    boolean enabled(){return app.prefs.getBoolean("togetherEnabled",false);}
    static JSONObject metadata(JSONObject item){
        if(item==null||item.optBoolean("isLive")||item.optLong("scTitleId")<=0||item.optString("scAction").equals("season")||item.optInt("episodeNumber")==0&&item.optString("tag").contains("SERIE"))return null;
        return TogetherClient.json("provider","streamingcommunity","id",String.valueOf(item.optLong("scTitleId")),"title",item.optString("seriesTitle",item.optString("title")),"kind",item.optInt("episodeNumber")>0?"episode":"movie","season",item.optInt("seasonNumber"),"episode",item.optInt("episodeNumber"));
    }
    void watch(JSONObject item){if(!enabled())return;JSONObject media=metadata(item);if(media==null){app.showError("Questa sorgente non ha ancora un identificativo Together compatibile.");return;}candidate=item;if(client.active()){if(client.host())client.command("content",TogetherClient.json("content",media));else app.showError("Solo l’host può scegliere un nuovo contenuto.");}else{screen();client.admit(true,media,"",app.prefs.getString("togetherNickname","Spettatore TV"),Build.MODEL,app.prefs.getString("serverKey",""));}}
    void screen(){app.screen="together";app.base();app.addNavigation("Together");ScrollView scroll=new ScrollView(app);LinearLayout body=body();scroll.addView(body);app.root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));displayedRoom=client.room;}
    void panel(){LinearLayout body=body();ScrollView scroll=new ScrollView(app);scroll.addView(body);new AlertDialog.Builder(app).setTitle("NicoStream Together").setView(scroll).setNegativeButton("Torna al video",null).show();}
    LinearLayout body(){
        LinearLayout box=app.col();box.setPadding(app.dp(20),app.dp(20),app.dp(20),app.dp(20));box.addView(app.title("🍿 NicoStream Together",28));app.space(box,16);
        if(candidate!=null){String image=candidate.optString("backdrop");if(image.isEmpty())image=candidate.optString("art");if(image.startsWith("https://"))box.addView(app.artwork(image,-1,150));}
        if(client.host()&&app.social!=null&&app.social.enabled()&&app.account.verified())box.addView(app.button("Invita amici",()->app.social.invite()));
        summary=app.text(client.message,16,app.MINT);box.addView(summary);roster=app.text("",14,app.WHITE);box.addView(roster);
        if(!client.active()){
            EditText nickname=new EditText(app);nickname.setTextColor(app.WHITE);nickname.setHint("Nickname");nickname.setText(app.prefs.getString("togetherNickname","Spettatore TV"));box.addView(nickname);
            EditText code=new EditText(app);code.setTextColor(app.WHITE);code.setHint("Codice di 6 cifre");code.setText(invitationCode);code.setInputType(InputType.TYPE_CLASS_NUMBER);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});box.addView(code);
            box.addView(app.button("Entra nella stanza",()->{String n=nickname.getText().toString().trim(),c=code.getText().toString();if(n.isEmpty()||!c.matches("[0-9]{6}"))return;app.prefs.edit().putString("togetherNickname",n).apply();client.admit(false,null,c,n,Build.MODEL,app.prefs.getString("serverKey",""));}));
            box.addView(app.button("Crea stanza",()->{app.section="Scopri";app.home();}));
            box.addView(app.text("Crea una stanza da 🍿 Guarda insieme nella scheda di un film o episodio.",14,app.MUTED));
        }else{
            JSONObject state=client.state;if(state!=null){box.addView(app.title(state.optJSONObject("content").optString("title"),24));TextView code=app.title(state.optString("code"),42);code.setTextIsSelectable(true);box.addView(code);try{BitMatrix matrix=new MultiFormatWriter().encode("nicostream://together/join?code="+state.optString("code"),BarcodeFormat.QR_CODE,240,240);Bitmap bitmap=Bitmap.createBitmap(240,240,Bitmap.Config.ARGB_8888);for(int y=0;y<240;y++)for(int x=0;x<240;x++)bitmap.setPixel(x,y,matrix.get(x,y)?Color.BLACK:Color.WHITE);ImageView qr=new ImageView(app);qr.setImageBitmap(bitmap);qr.setContentDescription("Codice QR della stanza");box.addView(qr,new LinearLayout.LayoutParams(app.dp(140),app.dp(140)));}catch(Exception ignored){}}
            box.addView(app.button("Pronto · prepara il video",()->{if(pendingContent!=null)resolve(pendingContent);}));
            if(client.host()){box.addView(app.button("Avvia riproduzione",()->client.command("start",null)));box.addView(app.button("Annulla countdown",()->client.command("cancel",null)));}
            box.addView(app.button("Impostazioni e partecipanti",this::settings));
            if(client.host())box.addView(app.button("Scegli un altro contenuto",()->{app.section="Scopri";app.home();}));
            box.addView(app.button("Abbandona stanza",()->{client.leave();if(adapter!=null){adapter.close();adapter=null;}if(app.screen.equals("together"))screen();}));
            if(state!=null&&state.optBoolean("chat")){EditText chat=new EditText(app);chat.setHint("Messaggio");chat.setTextColor(app.WHITE);chat.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});box.addView(chat);box.addView(app.button("Invia messaggio",()->{String text=chat.getText().toString().trim();if(!text.isEmpty())client.command("chat",TogetherClient.json("text",text));chat.setText("");}));}
            if(state!=null&&state.optBoolean("reactions")){LinearLayout emojis=new LinearLayout(app);for(String emoji:new String[]{"🍿","❤️","😂","👏","😮","👍"})emojis.addView(app.button(emoji,()->client.command("reaction",TogetherClient.json("text",emoji))));box.addView(emojis);}
        }
        refresh();return box;
    }
    static String status(String value){switch(value){case "connected":return "Connesso";case "loading":return "Caricamento";case "ready":return "Pronto";case "playing":return "In riproduzione";case "disconnected":return "Disconnesso";default:return "Buffering";}}
    void settings(){
        JSONObject s=client.state;if(s==null)return;
        if(!client.host()){app.showError("Queste impostazioni sono riservate all’host.");return;}
        String[] options={s.optBoolean("locked")?"Consenti ingressi":"Blocca ingressi",s.optString("controls").equals("host")?"Controlli per tutti":"Controlli solo host",s.optString("buffering").equals("together")?"Riproduzione continua":"Tutti insieme",s.optBoolean("chat")?"Disattiva chat":"Attiva chat",s.optBoolean("reactions")?"Disattiva reazioni":"Attiva reazioni","Gestisci partecipanti","Chiudi stanza per tutti"};
        new AlertDialog.Builder(app).setTitle("Impostazioni stanza").setItems(options,(dialog,index)->{
            switch(index){
                case 0:client.command("settings",TogetherClient.json("settings",TogetherClient.json("locked",!s.optBoolean("locked"))));break;
                case 1:client.command("settings",TogetherClient.json("settings",TogetherClient.json("controls",s.optString("controls").equals("host")?"everyone":"host")));break;
                case 2:client.command("settings",TogetherClient.json("settings",TogetherClient.json("buffering",s.optString("buffering").equals("together")?"continuous":"together")));break;
                case 3:client.command("settings",TogetherClient.json("settings",TogetherClient.json("chat",!s.optBoolean("chat"))));break;
                case 4:client.command("settings",TogetherClient.json("settings",TogetherClient.json("reactions",!s.optBoolean("reactions"))));break;
                case 5:members();break;
                case 6:client.command("close",null);break;
            }
        }).show();
    }
    void members(){JSONArray values=client.state.optJSONArray("members");if(values==null)return;String[] names=new String[values.length()];for(int i=0;i<names.length;i++)names[i]=values.optJSONObject(i).optString("nickname");new AlertDialog.Builder(app).setTitle("Partecipanti").setItems(names,(d,index)->{JSONObject m=values.optJSONObject(index);if(m.optString("id").equals(client.member))return;new AlertDialog.Builder(app).setTitle(names[index]).setItems(new String[]{"Trasferisci ruolo host","Rimuovi"},(dialog,op)->client.command(op==0?"transfer":"kick",TogetherClient.json("member",m.optString("id")))).show();}).show();}
    void refresh(){
        JSONObject s=client.state;
        if(summary!=null)summary.setText((s==null?"":s.optString("code")+" · ")+client.message);
        if(roster!=null&&s!=null){StringBuilder text=new StringBuilder();JSONArray members=s.optJSONArray("members");if(members!=null)for(int i=0;i<members.length();i++){JSONObject m=members.optJSONObject(i);text.append(m.optString("nickname")).append(m.optString("id").equals(s.optString("host"))?" · Host":"").append(" · ").append(m.optString("device")).append(" · ").append(status(m.optString("status"))).append('\n');}for(String line:client.chat)text.append(line).append('\n');roster.setText(text);}
        if(overlay!=null)overlay.setText("🍿 "+(s==null?0:s.optJSONArray("members").length())+" · "+(adapter==null?client.message:adapter.synchronization)+(android.os.SystemClock.elapsedRealtime()<client.notificationUntil?" · "+client.notification:""));
        if(overlay!=null&&!client.notification.equals(lastNotification)){lastNotification=client.notification;overlay.setScaleX(.95f);overlay.setScaleY(.95f);overlay.animate().scaleX(1).scaleY(1).setDuration(250).start();}
    }
    void resolve(JSONObject content){resolve(content,true);}
    void resolve(JSONObject content,boolean prepare){
        if(adapter!=null){adapter.close();adapter=null;}if(app.player!=null)app.player.pause();
        if(!content.optString("provider").equals("streamingcommunity")){app.showError("Sorgente Together non supportata su questo dispositivo.");return;}
        if(candidate!=null&&!candidate.optString("scAction").equals("title")&&!candidate.optString("scAction").equals("season")&&matches(metadata(candidate),content)){if(prepare)app.resumeSource(candidate,0);else screen();return;}
        if(!prepare)screen();
        long id=content.optLong("id");if(id<=0)return;String origin=app.providerOrigin(),ua=WebSettings.getDefaultUserAgent(app);int version=client.generation,epoch=client.state.optInt("epoch");
        app.worker.execute(()->{try{
            JSONObject props=app.scPage(origin+"/it/titles/"+id,ua);if(props.getJSONObject("title").optLong("id")!=id)throw new IllegalArgumentException();JSONObject target=null;
            if(content.optString("kind").equals("episode")){
                JSONArray seasons=StreamingCommunityCatalog.seasons(props,origin);for(int i=0;i<seasons.length();i++){JSONObject season=seasons.getJSONObject(i);if(season.optInt("seasonNumber")==content.optInt("season")){JSONObject page=app.scPage(season.getString("url"),ua);JSONArray episodes=StreamingCommunityCatalog.episodes(page,origin);for(int j=0;j<episodes.length();j++)if(episodes.getJSONObject(j).optInt("episodeNumber")==content.optInt("episode"))target=episodes.getJSONObject(j);}}
            }else{JSONObject title=props.getJSONObject("title");target=StreamingCommunityCatalog.titleEntry(title,props,origin);target.put("scAction","movie").put("url",origin+"/it/watch/"+id);}
            JSONObject resolved=target;if(resolved==null)throw new IllegalArgumentException();app.main.post(()->{if(client.generation==version&&client.state!=null&&client.state.optInt("epoch")==epoch){candidate=resolved;if(prepare)app.resumeSource(resolved,0);else screen();}});
        }catch(Exception e){app.main.post(()->app.showError("Impossibile risolvere questo titolo Together con la sorgente locale."));}});
    }
    static boolean matches(JSONObject a,JSONObject b){return a!=null&&b!=null&&a.optString("id").equals(b.optString("id"))&&a.optString("kind").equals(b.optString("kind"))&&a.optInt("season")==b.optInt("season")&&a.optInt("episode")==b.optInt("episode");}
    void attach(androidx.media3.exoplayer.ExoPlayer player,FrameLayout frame){
        if(!client.active())return;if(!matches(metadata(app.playingSource),client.state.optJSONObject("content"))){player.pause();app.showError("Esci da Together per riprodurre un contenuto diverso.");return;}if(adapter!=null)adapter.close();adapter=new TogetherPlayerAdapter(client,player);
        overlay=app.button("🍿 Together",this::panel);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);p.leftMargin=app.dp(20);p.topMargin=app.dp(20);frame.addView(overlay,p);
        Runnable refresh=new Runnable(){public void run(){if(app.player!=player||!client.active())return;TogetherUI.this.refresh();app.main.postDelayed(this,500);}};app.main.post(refresh);
    }
    boolean next(JSONObject next){if(!client.active())return false;if(client.host()){JSONObject media=metadata(next);if(media!=null){candidate=next;client.command("next",TogetherClient.json("content",media));}}return true;}
    public void close(){if(adapter!=null)adapter.close();client.close();}
}
