package com.nicostream.demo;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.webkit.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.LoadEventInfo;
import androidx.media3.exoplayer.source.MediaLoadData;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.datasource.DefaultDataSource;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    final int BG=Color.BLACK, PANEL=Color.rgb(14,16,19), MINT=Color.rgb(124,159,181), WHITE=Color.rgb(240,246,246), MUTED=Color.rgb(156,165,174);
    AppOpening opening;
    ToonArtwork toonArtwork;
    DoomsdayCollection doomsday;LinearLayout doomsdaySlot;int marvelChapter;boolean marvelSearch,marvelDetail;
    final TvFocusNavigation tvFocus=new TvFocusNavigation();
    LinearLayout root,body,nav,transport;
    JSONArray items=new JSONArray();
    String section="Scopri",screen="home",catalogTitle="Stream4me";
    JSONObject selected,currentSeries,playingSource,discoverFeed;
    JSONArray addonRoot=new JSONArray();
    LinearLayout discoverBody;
    ScrollView discoverScroll;
    int discoverScrollY=0;
    final Map<String,Integer> discoverRowOffsets=new HashMap<>();
    boolean discoverLoading=false;
    boolean sourceIndexLoading=false,sourceIndexWarning=false;
    long sourceIndexUpdated=0;
    int sourceIndexFailures=0;
    final ArrayList<Runnable> sourceIndexWaiters=new ArrayList<>();
    final Runnable sourceIndexPoll=new Runnable(){
        @Override public void run(){
            if(!alive)return;
            if(prefs!=null&&!prefs.getString("serverKey","").isEmpty())refreshSourceIndex(false,true,null);
            main.postDelayed(this,5*60*1000);
        }
    };
    boolean programHomeLoading=false,programHomePendingRender=false;
    final Runnable programHomeRefresh=new Runnable(){public void run(){
        if(!alive)return;
        if(screen.equals("home")&&section.equals("Scopri")){
            if(programHomePendingRender)renderProgramHome();
            loadProgramHome(false);
        }
        main.postDelayed(this,15*60*1000);
    }};
    long programHomeUpdated=0;
    long programHomeRevision=0;
    String programHomeServer="";
    JSONObject programHomeFeed=null;
    LinearLayout programHomeSlot;
    String discoverError="";
    long discoverUpdated=0;
    boolean playingStarted=false;
    long lastProgressSave=0;
    JSONArray seriesSeasons=new JSONArray();
    String focusItem="";
    final Map<Long,JSONObject> knownSeries=new HashMap<>();
    final Map<Long,JSONArray> knownSeasons=new HashMap<>();
    final android.util.LruCache<String,android.graphics.Bitmap> artworkCache=new android.util.LruCache<String,android.graphics.Bitmap>(16*1024*1024){protected int sizeOf(String k,android.graphics.Bitmap b){return b.getByteCount();}};
    final ExecutorService artworkWorker=Executors.newFixedThreadPool(2);
    android.content.SharedPreferences prefs;
    final ExecutorService worker=Executors.newFixedThreadPool(3);
    final Handler main=new Handler(Looper.getMainLooper());
    TextView status,clock,pauseButton,sourceDomainStatus;
    ExoPlayer player;
    TogetherUI together;
    AndroidLibrary library;
    NicoAccount account; NicoAccountUI accountUI; LiveDirectoryUI liveDirectory; SocialClient social;
    IntroSkipSession introSkip;
    TextView skipSegmentButton;
    boolean episodeCompleted;
    SeriesScreen seriesScreen;
    SearchScreen searchScreen;
    boolean unifiedSearchBusy;
    String searchBackSection="Scopri",searchBackTitle="Stream4me",searchLastQuery="";
    JSONArray searchBackItems=new JSONArray(),searchLastResults;

    PosterBadges posterBadges;
    HeroCarousel heroCarousel;
    volatile long heroEnrichmentGeneration;
    final Map<String,JSONObject> heroRecordCache=new ConcurrentHashMap<>();
    final Set<String> heroLookups=Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    RemoteTV remoteTV;
    AppUpdates updates;
    SeekBar seek;
    volatile String currentJob="";
    volatile long generation=0;
    volatile boolean alive=true;
    boolean seeking=false;
    long controlUntil=0;
    int revealKey=KeyEvent.KEYCODE_UNKNOWN;
    ArrayDeque<JSONArray> history=new ArrayDeque<>();
    ArrayDeque<String> titles=new ArrayDeque<>();
    ArrayDeque<String> historySections=new ArrayDeque<>();
    AlertDialog activeDialog;
    WebView browser;
    JSONObject browserMediaCandidate;
    String browserPage="";
    String browserIdentity="";
    TextView nativePlayerButton;
    JSONObject automaticEpisode;
    FrameLayout webFrame;
    View webCustomView;
    WebChromeClient.CustomViewCallback webCustomCallback;

    int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("nico",0);homeTrailerAudio=prefs.getBoolean("homeTrailerAudio",true);posterBadges=new PosterBadges();toonArtwork=new ToonArtwork(this);doomsday=new DoomsdayCollection(this);
        together=new TogetherUI(this);
        PrivateStore privateStore=new DevicePrivateStore(this);
        remoteTV=new RemoteTV(this,privateStore);
        account=new NicoAccount(this,privateStore,()->{if(!alive)return;if(library!=null)library.changed();if(accountUI!=null)accountUI.changed();if(liveDirectory!=null)liveDirectory.changed();if(social!=null)social.changed();});
        accountUI=new NicoAccountUI(this);
        liveDirectory=new LiveDirectoryUI(this,new PersonalLiveChannels(privateStore,()->account.uid()));
        social=new SocialClient(this,privateStore);
        library=new AndroidLibrary(this,privateStore);
        updates=new AppUpdates(this,()->screen.equals("home")&&section.equals("Scopri")&&currentJob.isEmpty());
        if(getIntent().getBooleanExtra("import_engine_setup",false)){
            File setup=new File(getExternalFilesDir(null),"engine-setup.json");
            try{JSONObject config=new JSONObject(new String(java.nio.file.Files.readAllBytes(setup.toPath()),"UTF-8"));String endpoint=config.getString("server"),key=config.getString("key");if(endpoint.equals(EngineAccess.SERVER)&&key.matches("[a-f0-9]{64}"))prefs.edit().putString("serverKey",key).apply();}catch(Exception ignored){}finally{setup.delete();getIntent().removeExtra("import_engine_setup");}
        }
        prefs.edit().remove("server").apply();
        android.util.Log.i("NicoStreamPlayback","WIDEVINE_SUPPORTED="+android.media.MediaDrm.isCryptoSchemeSupported(C.WIDEVINE_UUID));
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        try{currentSeries=new JSONObject(prefs.getString("scLastTitle","{}"));}catch(Exception ignored){}
        try{if(prefs.getInt("discoverVersion",0)==1){discoverFeed=new JSONObject(prefs.getString("discoverFeed","{}"));discoverUpdated=0;}}catch(Exception ignored){}
        localCatalog();items=new JSONArray();if(prefs.getString("serverKey","").isEmpty())settings();else{refreshSourceIndex(true,null);home();}
        Uri togetherLink=getIntent().getData();
        if(togetherLink!=null&&"nicostream".equals(togetherLink.getScheme())&&"together".equals(togetherLink.getHost())&&"/join".equals(togetherLink.getPath())){String code=togetherLink.getQueryParameter("code");if(code!=null&&code.matches("[0-9]{6}")){prefs.edit().putBoolean("togetherEnabled",true).apply();together.invitationCode=code;together.screen();}}
        if(b==null){opening=new AppOpening(this,()->{if(heroCarousel!=null)heroCarousel.setActive(getWindow().getDecorView().hasWindowFocus());});opening.show();if(heroCarousel!=null&&opening.visible())heroCarousel.setActive(false);}
        accountUI.profiles.launch(b==null,()->{if(!alive)return;social.changed();if(getIntent().hasExtra("socialNotificationID")){social.pendingNotification=getIntent().getStringExtra("socialNotificationID");social.refresh(true);}});
    }
    String server(){return EngineAccess.SERVER;}
    void localCatalog(){try{items=new JSONObject(read(getAssets().open("catalog.json"))).getJSONArray("items");}catch(Exception e){items=new JSONArray();}}
    String read(InputStream in)throws IOException{
        try(InputStream s=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;
            while((n=s.read(b))!=-1){out.write(b,0,n);if(out.size()>2097152)throw new IOException("Risposta troppo grande");}
            return out.toString("UTF-8");
        }
    }
    JSONObject api(String path,JSONObject post)throws Exception{return api(path,post,65000);}
    JSONObject api(String path,JSONObject post,int readTimeout)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(server()+path).openConnection();
        c.setConnectTimeout(Math.min(10000,readTimeout));c.setReadTimeout(readTimeout);c.setInstanceFollowRedirects(false);
        String authorization=EngineAccess.authorization(server(),server()+path,prefs.getString("serverKey",""));if(!authorization.isEmpty())c.setRequestProperty("Authorization",authorization);
        try{
            if(post!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(post.toString().getBytes("UTF-8"));}}
            int code=c.getResponseCode();
            if(code==401||code==403)throw new IOException("Accesso al server non autorizzato. Controlla la chiave nelle impostazioni.");
            JSONObject result=new JSONObject(read(code<400?c.getInputStream():c.getErrorStream()));
            if(code>=400)throw new IOException(result.optString("error","Errore server "+code));
            return result;
        }finally{c.disconnect();}
    }
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    android.graphics.drawable.Drawable focus(){return focus(PANEL);}
    android.graphics.drawable.Drawable focus(int idle){return new TvFocusDrawable(getResources().getDisplayMetrics().density,idle);}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("kern");t.setIncludeFontPadding(false);t.setLineSpacing(dp(2),1.04f);t.setPadding(0,dp(4),0,dp(4));return t;}
    TextView title(String s,int size){TextView t=text(s,size,WHITE);t.setTypeface(Typeface.create("sans-serif-medium",0));return t;}
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setClipChildren(false);l.setClipToPadding(false);return l;}
    void space(LinearLayout l,int h){l.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    TextView button(String label,Runnable action){TextView b=text(label,16,WHITE);b.setGravity(Gravity.CENTER);b.setPadding(dp(20),dp(13),dp(20),dp(13));b.setMinHeight(dp(46));b.setBackground(focus());b.setFocusable(true);b.setClickable(true);b.setOnClickListener(v->action.run());return b;}
    void base(){
        if(introSkip!=null){introSkip.close();introSkip=null;}
        skipSegmentButton=null;
        liveRecovery=null;
        if(seriesScreen!=null){seriesScreen.close();seriesScreen=null;}
        if(searchScreen!=null){searchScreen.close();searchScreen=null;if(unifiedSearchBusy){unifiedSearchBusy=false;cancelJob();}}
        revealKey=KeyEvent.KEYCODE_UNKNOWN;
        if(heroCarousel!=null){heroCarousel.dispose();heroCarousel=null;}
        savePlayback(false);playingSource=null;playingStarted=false;episodeCompleted=false;
        automaticEpisode=null;
        if(browser!=null){try{ServiceWorkerController.getInstance().setServiceWorkerClient(null);}catch(RuntimeException ignored){}browser.stopLoading();browser.destroy();browser=null;}
        if(webCustomCallback!=null){webCustomCallback.onCustomViewHidden();webCustomCallback=null;}webCustomView=null;
        if(player!=null){if(social!=null)social.finish(false);player.release();player=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        transport=null;root=col();root.setBackgroundColor(BG);root.setPadding(dp(26),dp(18),dp(26),dp(12));setContentView(root);
    }
    void addNavigation(String activeSection){
        HorizontalScrollView menu=new HorizontalScrollView(this);menu.setHorizontalScrollBarEnabled(false);nav=new LinearLayout(this);
        for(String s:(together.enabled()?new String[]{"Cerca","Scopri","Film","Serie TV","Dirette","Preferiti","Together","Impostazioni"}:new String[]{"Cerca","Scopri","Film","Serie TV","Dirette","Preferiti","Impostazioni"})){
            TextView b=button(s.equals("Scopri")?"Home":s,()->{
                if(section.equals("Dirette")&&liveDirectory.loading)liveDirectory.cancelLoading();
                if(s.equals("Dirette")){liveDirectory.root();return;}
                if(s.equals("Together")){together.screen();return;}
                if(s.equals("Impostazioni")){settings();return;}
                if(s.equals("Cerca")){searchCatalog();return;}
                history.clear();titles.clear();historySections.clear();
                if(s.equals("Scopri"))discoverScrollY=0;
                items=addonRoot;catalogTitle="Stream4me";section=s;focusItem="";home();
            });
            b.setTextSize(14);b.setTextColor(activeSection.equals(s)?WHITE:MUTED);b.setPadding(dp(14),dp(7),dp(14),dp(5));b.setMinHeight(dp(40));
            StateListDrawable navFocus=new StateListDrawable();
            GradientDrawable illuminated=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{Color.argb(25,224,235,243),Color.argb(10,224,235,243)});illuminated.setCornerRadius(dp(8));
            navFocus.addState(new int[]{android.R.attr.state_pressed},bg(Color.argb(35,224,235,243),8));navFocus.addState(new int[]{android.R.attr.state_focused},illuminated);navFocus.addState(new int[]{},bg(Color.TRANSPARENT,8));navFocus.setEnterFadeDuration(140);navFocus.setExitFadeDuration(140);b.setBackground(navFocus);
            android.content.res.ColorStateList navColors=new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_focused},new int[]{android.R.attr.state_pressed},new int[]{}},new int[]{WHITE,WHITE,activeSection.equals(s)?WHITE:MUTED});b.setTextColor(navColors);
            int iconId;
            switch(s){
                case "Cerca": iconId=R.drawable.ic_nav_search;break;
                case "Scopri": iconId=R.drawable.ic_nav_discover;break;
                case "Film": iconId=R.drawable.ic_nav_movies;break;
                case "Serie TV": iconId=R.drawable.ic_nav_series;break;
                case "Dirette": iconId=R.drawable.ic_nav_live;break;
                case "Preferiti": iconId=R.drawable.ic_nav_favorites;break;
                default: iconId=R.drawable.ic_nav_settings;
            }
            android.graphics.drawable.Drawable icon=getDrawable(iconId).mutate();icon.setTintList(navColors);
            GradientDrawable underline=bg(activeSection.equals(s)?MINT:Color.TRANSPARENT,1);underline.setSize(dp(20),dp(2));b.setCompoundDrawablePadding(dp(7));b.setCompoundDrawablesWithIntrinsicBounds(icon,null,null,underline);b.setContentDescription(s.equals("Scopri")?"Home":s);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(42));p.setMargins(0,0,dp(6),0);nav.addView(b,p);
        }
        menu.addView(nav);
        if(accountUI!=null&&accountUI.profiles.television()){
            LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams profileLayout=new LinearLayout.LayoutParams(dp(42),dp(42));profileLayout.rightMargin=dp(12);header.addView(accountUI.profiles.switcher(),profileLayout);
            header.addView(menu,new LinearLayout.LayoutParams(0,-2,1));root.addView(header);
        }else root.addView(menu);
        space(root,8);
        if(social!=null&&social.enabled()&&account.verified())nav.addView(button("Notifiche"+(social.unread>0?" · "+social.unread:""),()->social.screen(true)));
    }
    void home(){
        if(library!=null&&(section.equals("Scopri")||section.equals("Preferiti")))library.request(true);
        if(section.equals("Cerca")&&searchLastResults!=null){searchCatalog(searchLastQuery,searchLastResults);return;}
        screen="home";base();
        root.setPadding(dp(26),dp(8),dp(26),dp(12));
        addNavigation(section);
        ScrollView scroll=new CenteredScrollView(this);body=col();scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(section.equals("Dirette")){liveDirectory.render(body);return;}
        if(section.equals("Scopri")){
            discoverBody=body;discoverScroll=scroll;renderDiscover();loadDiscover(false);refreshSourceIndex(false,null);loadProgramHome(false);if(updates!=null)updates.maybeCheck();scroll.post(()->scroll.scrollTo(0,discoverScrollY));
            root.post(()->{if(root.findFocus()==null)nav.getChildAt(1).requestFocus();});return;
        }
        if(mediaSection()){
            renderMediaSection();
            nav.getChildAt(section.equals("Film")?2:3).requestFocus();
            refreshSourceIndex(false,()->loadDiscover(false));
            return;
        }
        if(section.equals("Cerca")){String query=prefs.getString("lastSearchQuery","");if(!query.isEmpty()){body.addView(button("⌕ "+query+" · Modifica ricerca",()->searchCatalog(query)),new LinearLayout.LayoutParams(-2,-2));space(body,12);}}
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(title(section.equals("Preferiti")?"La tua selezione":server().isEmpty()?"Da esplorare":catalogTitle,21),new LinearLayout.LayoutParams(0,-2,1));
        if(!history.isEmpty())heading.addView(button("‹ Indietro",this::previous));
        body.addView(heading);

        boolean nativeCatalog=!section.equals("Cerca")&&!section.equals("Preferiti")&&items.length()>0&&items.optJSONObject(0)!=null&&!items.optJSONObject(0).optString("scAction").isEmpty();
        boolean toonDirectory=!section.equals("Cerca")&&!section.equals("Preferiti")&&items.length()>0&&items.optJSONObject(0)!=null&&items.optJSONObject(0).optString("addonId").equals("plugin.video.nikod.toonitalia");
        boolean episodes=(nativeCatalog&&items.optJSONObject(0).optString("scAction").equals("episode"))||(!section.equals("Preferiti")&&toonEpisodes());
        boolean seasons=nativeCatalog&&items.optJSONObject(0).optString("scAction").equals("season");
        if(nativeCatalog){long id=items.optJSONObject(0).optLong("scTitleId");if(knownSeries.containsKey(id)){currentSeries=knownSeries.get(id);seriesSeasons=knownSeasons.get(id);}}
        if(nativeCatalog&&(seasons||episodes)&&currentSeries!=null){root.removeView(scroll);seriesScreen=new SeriesScreen(this,currentSeries,seriesSeasons,items,episodes);root.addView(seriesScreen.view,new LinearLayout.LayoutParams(-1,0,1));return;}
        if(toonDirectory&&episodes){
            try{JSONObject representative=null;for(int n=0;n<items.length();n++)if(items.optJSONObject(n)!=null&&items.optJSONObject(n).optBoolean("isPlayable")){representative=new JSONObject(items.getJSONObject(n).toString());break;}if(representative!=null){String name=representative.optString("seriesTitle");representative.put("title",name.isEmpty()?catalogTitle:name);representative.remove("description");root.removeView(scroll);seriesScreen=new SeriesScreen(this,representative,new JSONArray(),items,true);root.addView(seriesScreen.view,new LinearLayout.LayoutParams(-1,0,1));return;}}catch(Exception ignored){}
        }
        if(!seasons)body.addView(text(section.equals("Cerca")?"Risultati da tutti gli addon · La sorgente è indicata su ogni scheda":toonDirectory?"ToonItalia · OK per aprire · Tieni premuto OK per sorgenti e preferiti":nativeCatalog?episodes?"Scegli una puntata · OK per guardare":"StreamingCommunity":section.equals("Preferiti")?"I titoli che hai salvato":"Esplora il catalogo",12,MUTED));space(body,10);
        // Wrap rows on TV, allowing vertical navigation through large catalogues.
        JSONArray visible=section.equals("Preferiti")?favorites():items;
        int minimumCard=168;
        for(int n=0;n<visible.length();n++){JSONObject item=visible.optJSONObject(n);if(item!=null&&!posterItem(item))minimumCard=208;}
        int windowWidth=Build.VERSION.SDK_INT>=30?getWindowManager().getCurrentWindowMetrics().getBounds().width():getResources().getDisplayMetrics().widthPixels;
        int available=Math.max(1,windowWidth-root.getPaddingLeft()-root.getPaddingRight()),gap=dp(12);
        // Account for gaps only between cards, then distribute the remaining pixels evenly.
        int columns=Math.max(1,(available+gap)/(dp(minimumCard)+gap));
        int cardWidth=Math.max(1,(available-gap*(columns-1))/columns);
        int count=0;LinearLayout row=null;
        for(int i=0;i<visible.length();i++){
            JSONObject item=visible.optJSONObject(i);if(item==null)continue;
            if(isScSearch(item))try{item.put("title","StreamingCommunity · Scegli un titolo").put("tag","TITOLI, STAGIONI E PUNTATE");}catch(Exception ignored){}
            if(seasons){count++;continue;}
            if(episodes){if(item.optBoolean("isNotice"))body.addView(button("ⓘ Informazioni",()->openItem(item)));else if(item.optBoolean("isFolder"))body.addView(button(item.optString("title"),()->openItem(item)));else body.addView(episodeRow(item));count++;continue;}
            if(count%columns==0){row=new LinearLayout(this);row.setClipChildren(false);row.setClipToPadding(false);row.setPadding(0,dp(8),0,dp(8));body.addView(row);}
            View tile=card(item);LinearLayout.LayoutParams tileParams=new LinearLayout.LayoutParams(cardWidth,-2);
            tileParams.setMargins(0,0,(count%columns==columns-1)?0:gap,dp(12));row.addView(tile,tileParams);count++;
        }
        if(count==0)body.addView(text(section.equals("Preferiti")?"Nessun preferito. Aggiungi un contenuto dalla sua scheda.":"Nessun titolo trovato. Prova con un’altra ricerca.",16,MUTED));
        space(body,18);body.addView(text("Frecce per navigare · OK per scegliere · Indietro per tornare",11,MUTED));
        root.post(()->{if(root.findFocus()==null)nav.getChildAt(section.equals("Cerca")?0:section.equals("Preferiti")?5:1).requestFocus();});
    }
    boolean mediaSectionHasTitles;
    boolean mediaSection(){return section.equals("Film")||section.equals("Serie TV");}
    void renderMediaSection(){
        body.removeAllViews();
        boolean movies=section.equals("Film");
        body.addView(title(section,28));space(body,12);
        JSONArray rails=discoverFeed==null?null:discoverFeed.optJSONArray("rails");
        boolean hasTitles=false;
        for(String id:new String[]{"latest","trending"}){
            if(rails==null)break;
            for(int i=0;i<rails.length();i++){
                JSONObject rail=rails.optJSONObject(i);
                if(rail==null||!id.equals(rail.optString("id")))continue;
                JSONArray filtered=StreamingCommunityCatalog.filterByTag(rail.optJSONArray("items"),movies?"FILM":"SERIE TV");
                if(filtered.length()>0){discoverRail(rail.optString("title"),filtered,false);hasTitles=true;}
            }
        }
        mediaSectionHasTitles=hasTitles;
        if(!hasTitles){
            String status=server().isEmpty()?"Collega il server dalle Impostazioni."
                :!discoverError.isEmpty()?discoverError
                :discoverLoading||rails==null?"Caricamento dei titoli…":"Nessun titolo in queste raccolte.";
            body.addView(text(status,15,MUTED));
        }
        if(server().isEmpty())return;
        if(!discoverError.isEmpty())body.addView(button("Riprova",()->refreshSourceIndex(true,()->loadDiscover(true))));
        addMediaGenreRows(movies?"FILM":"SERIE TV");
        addGenreShelf();
        body.addView(title("ToonItalia",22));
        LinearLayout categories=new LinearLayout(this);
        if(movies)addToonCategory(categories,"Film di animazione","film-animazione");
        else{
            addToonCategory(categories,"Serie TV","serie-tv");
            addToonCategory(categories,"Anime in italiano","anime-ita");
            addToonCategory(categories,"Anime sottotitolati","anime-sub-ita");
        }
        body.addView(categories);
    }
    void addToonCategory(LinearLayout row,String label,String category){
        TextView entry=button(label,()->{
            JSONObject item=new JSONObject();
            try{item.put("title",label).put("url","plugin://plugin.video.nikod.toonitalia/?action=catalog&category="+category);}
            catch(JSONException impossible){throw new IllegalStateException(impossible);}
            action(item);
        });
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);params.rightMargin=dp(10);
        row.addView(entry,params);
    }
    void refreshMediaSection(){
        if(!screen.equals("home")||!mediaSection())return;
        if(!body.hasFocus()){renderMediaSection();return;}
        if(mediaSectionHasTitles)return;
        View active=nav.getChildAt(section.equals("Film")?2:3);
        renderMediaSection();active.requestFocus();
    }
    String safeMetadata(JSONObject item){try{return StreamingCommunityCatalog.publicMetadata(item).toString();}catch(Exception e){return "{}";}}
    void refreshSourceIndex(boolean force,Runnable after){refreshSourceIndex(force,false,after);}
    void refreshSourceIndex(boolean force,boolean poll,Runnable after){
        if(!force&&!poll&&System.currentTimeMillis()-sourceIndexUpdated<60000){if(after!=null)after.run();return;}
        if(after!=null)sourceIndexWaiters.add(after);if(sourceIndexLoading)return;sourceIndexLoading=true;
        worker.execute(()->{
            try{JSONObject index=api("/v1/sources/stream4me"+(force?"?refresh=1":""),null,poll?12000:65000);main.post(()->{
                if(!alive)return;
                try{applySourceIndex(index);sourceIndexWarning=index.optBoolean("usingLastValid");sourceIndexUpdated=System.currentTimeMillis();sourceIndexFailures=0;}catch(Exception e){sourceIndexWarning=true;sourceIndexFailures++;}
                finishSourceIndex();
            });}catch(Exception e){main.post(()->{if(!alive)return;sourceIndexWarning=true;sourceIndexFailures++;finishSourceIndex();});}
        });
    }
    void finishSourceIndex(){
        sourceIndexLoading=false;if(sourceDomainStatus!=null&&sourceDomainStatus.isAttachedToWindow())sourceDomainStatus.setText("StreamingCommunity: "+(providerOrigin().isEmpty()?"dominio non disponibile":Uri.parse(providerOrigin()).getHost())+(sourceIndexWarning?" · ultima copia valida":""));ArrayList<Runnable> ready=new ArrayList<>(sourceIndexWaiters);sourceIndexWaiters.clear();for(Runnable task:ready)task.run();
        if(screen.equals("home")&&mediaSection()&&providerOrigin().isEmpty()&&sourceIndexWarning){
            discoverError="Connessione alle sorgenti temporaneamente non disponibile.";
            refreshMediaSection();
        }
        if(screen.equals("home")&&section.equals("Scopri")){
            if(providerOrigin().isEmpty()){
                if(sourceIndexWarning)discoverError="Connessione alle sorgenti temporaneamente non disponibile.";
                renderDiscover();
                if(sourceIndexFailures>0&&sourceIndexFailures<=3)main.postDelayed(()->{if(alive&&screen.equals("home")&&section.equals("Scopri")&&providerOrigin().isEmpty())refreshSourceIndex(false,null);},15000);
            }else loadDiscover(false);
        }
    }
    void withSourceIndex(Runnable task){final long request=generation;refreshSourceIndex(false,()->{if(alive&&generation==request)task.run();});}
    JSONObject currentSource(JSONObject item){try{JSONObject copy=new JSONObject(item.toString());SourceDomains.migrate(copy,providerOrigin());return copy;}catch(Exception e){return item;}}
    void applySourceIndex(JSONObject index)throws Exception {
        String origin=SourceDomains.origin(index.optString("streamingCommunity"));if(origin.isEmpty())throw new IOException("Indice sorgenti non valido");
        String previous=providerOrigin();android.content.SharedPreferences.Editor edit=prefs.edit().putString("scOrigin",origin).putString("sourceIndexRevision",index.optString("revision"));
        if(!origin.equals(previous)){
            for(String key:new String[]{"favorites","playbackHistory","scLastTitle"}){String json=prefs.getString(key,"");if(json.isEmpty())continue;try{Object value=new JSONTokener(json).nextValue();SourceDomains.migrate(value,origin);edit.putString(key,value.toString());}catch(Exception ignored){}}
            edit.putString("scLastPage",SourceDomains.rebase(prefs.getString("scLastPage",""),origin)).remove("discoverFeed").remove("discoverUpdated");
            SourceDomains.migrate(items,origin);SourceDomains.migrate(addonRoot,origin);SourceDomains.migrate(currentSeries,origin);SourceDomains.migrate(seriesSeasons,origin);
            for(JSONArray directory:history)SourceDomains.migrate(directory,origin);
            for(JSONObject series:knownSeries.values())SourceDomains.migrate(series,origin);
            for(JSONArray seasons:knownSeasons.values())SourceDomains.migrate(seasons,origin);
            focusItem=SourceDomains.rebase(focusItem,origin);discoverFeed=null;discoverUpdated=0;
        }
        edit.apply();
        if(library!=null)library.originChanged();
        if(!origin.equals(previous)&&screen.equals("home")&&section.equals("Scopri")){renderDiscover();loadDiscover(true);}
    }
    String providerOrigin(){
        String configured=SourceDomains.origin(prefs.getString("scOrigin",""));if(!configured.isEmpty())return configured;
        try{Uri u=Uri.parse(new JSONObject(prefs.getString("scLastTitle","{}")).optString("url"));if(sourceHost(u.getHost()))return "https://"+u.getHost();}catch(Exception ignored){}
        for(int n=0;n<items.length();n++){JSONObject item=items.optJSONObject(n);if(item!=null&&isScSearch(item))return "https://"+Uri.parse(item.optString("url")).getHost();}return "";
    }
    void loadDiscover(boolean force){
        String origin=providerOrigin();if(sourceIndexLoading||server().isEmpty()||origin.isEmpty()||discoverLoading||(!force&&discoverFeed!=null&&discoverFeed.optJSONArray("rails")!=null&&System.currentTimeMillis()-discoverUpdated<600000))return;
        discoverLoading=true;discoverError="";final String ua=WebSettings.getDefaultUserAgent(this);
        worker.execute(()->{try{JSONObject page=scPage(origin+"/it",ua);JSONObject feed=StreamingCommunityCatalog.home(page,page.optString("_sourceOrigin",origin));if(feed.getJSONArray("rails").length()==0)throw new IOException("Nessuna raccolta disponibile");
            main.post(()->{if(!alive)return;discoverLoading=false;if(!origin.equals(providerOrigin())){if(screen.equals("home")&&(section.equals("Scopri")||mediaSection()))loadDiscover(true);return;}discoverFeed=feed;discoverUpdated=System.currentTimeMillis();prefs.edit().putString("discoverFeed",safeMetadata(feed)).putInt("discoverVersion",1).putLong("discoverUpdated",discoverUpdated).apply();if(screen.equals("home")&&section.equals("Scopri")&&discoverBody==body){boolean browsing=body.hasFocus();if(!browsing||force){renderDiscover();if(force)nav.getChildAt(1).requestFocus();}else{TextView update=button("Nuovi titoli disponibili · Aggiorna",()->{focusItem="";home();});body.addView(update,0);}}refreshMediaSection();enrichHero(feed);});
        }catch(Exception e){main.post(()->{if(!alive)return;discoverLoading=false;if(!origin.equals(providerOrigin())){if(screen.equals("home")&&(section.equals("Scopri")||mediaSection()))loadDiscover(true);return;}discoverError="Non riesco ad aggiornare i titoli. Puoi riprovare o usare Cerca.";if(screen.equals("home")&&section.equals("Scopri")&&discoverBody==body&&(!body.hasFocus()||force)){renderDiscover();if(force)nav.getChildAt(1).requestFocus();}refreshMediaSection();});}});
    }
    void enrichHero(JSONObject feed){
        final long revision=++heroEnrichmentGeneration;final String origin=providerOrigin(),ua=WebSettings.getDefaultUserAgent(this);final JSONArray titles=HeroSelection.topTen(feed);
        worker.execute(()->{
            for(int n=0;n<titles.length();n++){
                if(!alive||revision!=heroEnrichmentGeneration)return;JSONObject target=titles.optJSONObject(n);if(target==null||HeroPreviewResolver.allowed(target.optString("previewURL")))continue;
                String key=origin+":"+target.optLong("scTitleId");JSONObject ready=heroRecordCache.get(key);
                if(ready==null&&!heroLookups.add(key))continue;
                try{
                    if(ready==null){JSONObject props=scPage(target.optString("url"),ua);JSONObject record=props.getJSONObject("title");if(record.optLong("id")!=target.optLong("scTitleId"))continue;ready=StreamingCommunityCatalog.titleEntry(record,props,props.optString("_sourceOrigin",origin));if(!HeroPreviewResolver.allowed(ready.optString("previewURL")))continue;heroRecordCache.put(key,ready);}
                    final JSONObject enriched=ready;
                    main.post(()->{if(!alive||revision!=heroEnrichmentGeneration||discoverFeed!=feed)return;try{for(java.util.Iterator<String> keys=enriched.keys();keys.hasNext();){String field=keys.next();target.put(field,enriched.get(field));}if(screen.equals("home")&&section.equals("Scopri")&&heroCarousel!=null)heroCarousel.update(HeroSelection.candidates(feed));}catch(JSONException ignored){}});
                }catch(Exception ignored){}
            }
        });
    }
    void loadProgramHome(boolean force){
        if(server().isEmpty()||programHomeLoading)return;
        final String endpoint=server();final long revision=programHomeRevision;
        if(!force&&endpoint.equals(programHomeServer)&&System.currentTimeMillis()-programHomeUpdated<15*60*1000)return;
        programHomeLoading=true;
        worker.execute(()->{
            try{JSONObject feed=api("/v1/home/programfeed",null);main.post(()->{
                programHomeLoading=false;if(!alive||!server().equals(endpoint))return;
                if(revision!=programHomeRevision){if(screen.equals("home")&&section.equals("Scopri"))loadProgramHome(true);return;}
                boolean changed=!endpoint.equals(programHomeServer)||programHomeFeed==null||!programHomeFeed.toString().equals(feed.toString());
                programHomeServer=endpoint;programHomeFeed=feed;programHomeUpdated=System.currentTimeMillis();if(changed)renderProgramHome();
            });}catch(Exception e){main.post(()->{programHomeLoading=false;if(alive&&server().equals(endpoint)&&programHomeFeed==null&&programHomeSlot!=null&&programHomeSlot.isAttachedToWindow()){programHomeSlot.removeAllViews();programHomeSlot.addView(button("Program Feed · Riprova",()->loadProgramHome(true)));}});}
        });
    }
    void renderProgramHome(){
        if(programHomeSlot==null||!programHomeSlot.isAttachedToWindow())return;
        if(programHomeSlot.hasFocus()){programHomePendingRender=true;return;}
        programHomePendingRender=false;programHomeSlot.removeAllViews();
        if(programHomeFeed==null||!programHomeServer.equals(server())||!programHomeFeed.optBoolean("enabled"))return;
        LinearLayout previousBody=body;body=programHomeSlot;
        JSONArray proposals=programHomeFeed.optJSONArray("items");
        if(proposals!=null&&proposals.length()>0)discoverRail("Program Feed · Oggi",proposals,false);
        else{body.addView(title("Program Feed · Oggi",22));body.addView(text("Nessun evento futuro o in corso stimato nel palinsesto di oggi.",14,MUTED));space(body,20);}
        body=previousBody;
    }
    void renderDiscover(){
        if(heroCarousel!=null){heroCarousel.dispose();heroCarousel=null;}
        body.removeAllViews();if(server().isEmpty()){body.addView(title("La tua demo",32));body.addView(text("Scegli un film per provare il player.",16,MUTED));space(body,18);for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item!=null)body.addView(card(item));}return;}JSONObject featured=discoverFeed==null?null:discoverFeed.optJSONObject("hero");
        if(featured!=null)discoverHero(featured);
        else if(currentSeries!=null&&!currentSeries.optString("url").isEmpty())discoverHero(currentSeries);
        else{body.addView(text("IL TUO SPAZIO PER FILM E SERIE",11,MINT));body.addView(title("Cosa guardiamo stasera?",32));body.addView(button("Cerca un titolo",this::searchCatalog));space(body,20);}
        programHomeSlot=col();body.addView(programHomeSlot);programHomeSlot.post(this::renderProgramHome);
        continueShelf();
        JSONArray saved=favorites();if(saved.length()>0)discoverRail("La tua lista",saved,false);
        JSONArray rails=discoverFeed==null?null:discoverFeed.optJSONArray("rails");
        doomsdaySlot=null;
        // Keep Top 10 first among discovery rails, preserving the order of the others.
        if(rails!=null)for(int pass=0;pass<2;pass++)for(int i=0;i<rails.length();i++){
            JSONObject rail=rails.optJSONObject(i);if(rail==null)continue;
            boolean ranked=rail.optString("id").equals("top10");
            if(ranked==(pass==0)){discoverRail(rail.optString("title"),rail.optJSONArray("items"),ranked);if(rail.optString("id").equals("latest")&&doomsdaySlot==null)addHomeGenresAndDoomsday();}
        }
        if(doomsdaySlot==null)addHomeGenresAndDoomsday();
        addGenreShelf();
        if(rails==null||rails.length()==0){body.addView(text(discoverError.isEmpty()?providerOrigin().isEmpty()?"Preparazione automatica dei suggerimenti…":"Caricamento dei titoli…":discoverError,14,MUTED));if(!discoverError.isEmpty())body.addView(button("Riprova",()->refreshSourceIndex(true,()->loadDiscover(true))));}
        else{LinearLayout footer=new LinearLayout(this);footer.addView(text("Scopri qualcosa di nuovo, oppure riparti da dove eri rimasto.",12,MUTED),new LinearLayout.LayoutParams(0,-2,1));footer.addView(button("Aggiorna",()->{refreshSourceIndex(true,()->loadDiscover(true));loadProgramHome(true);}));body.addView(footer);if(!discoverError.isEmpty())body.addView(text(discoverError,12,MUTED));}
        if(server().isEmpty()&&(rails==null||rails.length()==0))for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item!=null)body.addView(card(item));}
        space(body,20);
    }
    void addHomeGenresAndDoomsday(){
        addMediaGenreRows("");
        addDoomsday();
    }
    final Map<String,JSONArray> mediaGenrePages=new HashMap<>();
    JSONObject mediaGenreFeed;
    void addMediaGenreRows(String mediaTag){
        JSONArray genres=discoverFeed==null?null:discoverFeed.optJSONArray("genres");
        String origin=providerOrigin();
        if(genres==null||origin.isEmpty())return;
        if(mediaGenreFeed!=discoverFeed){mediaGenrePages.clear();mediaGenreFeed=discoverFeed;}
        Map<String,JSONObject> byName=new HashMap<>();
        for(int i=0;i<genres.length();i++){
            JSONObject genre=genres.optJSONObject(i);
            if(genre!=null&&genre.optInt("id")>0)byName.put(genre.optString("name").toLowerCase(Locale.ROOT),genre);
        }
        boolean series=mediaTag.equals("SERIE TV");
        String[] names={"commedia",series?"action & adventure":"azione","dramma","crime","animazione","fantascienza","thriller","documentario"};
        LinearLayout genreRows=col();
        body.addView(genreRows);
        Map<String,List<Integer>> pending=new LinkedHashMap<>();
        for(String name:names){
            JSONObject genre=byName.get(name);
            List<Integer> ids=new ArrayList<>();
            if(genre!=null)ids.add(genre.optInt("id"));
            if(mediaTag.isEmpty()&&name.equals("azione")&&byName.containsKey("action & adventure")){
                ids.add(byName.get("action & adventure").optInt("id"));
            }
            if(!ids.isEmpty())pending.put(genre==null?"Azione":genre.optString("name"),ids);
        }
        loadMediaGenre(genreRows,new ArrayList<>(pending.entrySet()),0,origin,mediaTag,
            WebSettings.getDefaultUserAgent(this),mediaGenreFeed);
    }
    void loadMediaGenre(LinearLayout rows,List<Map.Entry<String,List<Integer>>> genres,int index,String origin,String mediaTag,String ua,JSONObject feed){
        if(index>=genres.size())return;
        Map.Entry<String,List<Integer>> genre=genres.get(index);
        Map<String,JSONArray> pages=new LinkedHashMap<>();
        for(int id:genre.getValue()){
            String url=origin+"/it/archive?genre%5B%5D="+id;
            pages.put(url,mediaGenrePages.get(url));
        }
        Runnable show=()->{
            JSONArray titles=new JSONArray();
            Set<Long> seen=new HashSet<>();
            for(JSONArray page:pages.values()){
                if(page==null)continue;
                for(int i=0;i<page.length();i++){
                    JSONObject item=page.optJSONObject(i);
                    if(item!=null&&seen.add(item.optLong("scTitleId")))titles.put(item);
                }
            }
            JSONArray visible=mediaTag.isEmpty()?StreamingCommunityCatalog.mixMoviesAndSeries(titles)
                :StreamingCommunityCatalog.filterByTag(titles,mediaTag);
            discoverRail(rows,genre.getKey(),visible,false);
            loadMediaGenre(rows,genres,index+1,origin,mediaTag,ua,feed);
        };
        if(!pages.containsValue(null)){show.run();return;}
        worker.execute(()->{
            for(Map.Entry<String,JSONArray> page:pages.entrySet()){
                if(page.getValue()!=null)continue;
                try{
                    JSONObject props=scPage(page.getKey(),ua);
                    page.setValue(StreamingCommunityCatalog.titles(props,props.optString("_sourceOrigin",origin)));
                }catch(Exception ignored){}
            }
            main.post(()->{
                if(!alive||feed!=mediaGenreFeed||!origin.equals(providerOrigin()))return;
                for(Map.Entry<String,JSONArray> page:pages.entrySet()){
                    if(page.getValue()!=null)mediaGenrePages.put(page.getKey(),page.getValue());
                }
                if(rows.isAttachedToWindow()&&screen.equals("home"))show.run();
            });
        });
    }
    void addGenreShelf(){
        JSONArray genres=discoverFeed==null?null:discoverFeed.optJSONArray("genres");
        String origin=providerOrigin();
        if(genres==null||origin.isEmpty())return;
        HorizontalScrollView scroll=tvShelf();
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=new LinearLayout(this);
        row.setClipChildren(false);row.setClipToPadding(false);
        for(int i=0;i<genres.length();i++){
            JSONObject genre=genres.optJSONObject(i);
            if(genre==null||genre.optInt("id")<=0||genre.optString("name").isEmpty())continue;
            String name=genre.optString("name");
            try{
                JSONObject item=StreamingCommunityCatalog.entry(name,
                    origin+"/it/archive?genre%5B%5D="+genre.optInt("id"),"collection");
                if(mediaSection())item.put("collectionMediaTag",section.equals("Film")?"FILM":"SERIE TV").put("title",section+" · "+name);
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);
                params.setMargins(0,dp(8),dp(10),dp(16));
                row.addView(button(name,()->scCatalog(item)),params);
            }catch(JSONException e){throw new IllegalStateException(e);}
        }
        if(row.getChildCount()==0)return;
        body.addView(title("Esplora per genere",22));
        scroll.addView(row);body.addView(scroll);
    }
    void addDoomsday(){doomsdaySlot=col();doomsdaySlot.setPadding(dp(16),dp(12),dp(16),dp(4));doomsdaySlot.setBackground(DoomTheme.panel(getResources().getDisplayMetrics().density));body.addView(doomsdaySlot);renderDoomsday();doomsday.load();}
    void showMarvelGuide(){rememberDiscover();screen="marvel";base();addNavigation("");root.addView(new MarvelGuide(this).view,new LinearLayout.LayoutParams(-1,0,1));}
    void renderDoomsday(){
        if(doomsdaySlot==null||!doomsdaySlot.isAttachedToWindow()||doomsdaySlot.hasFocus())return;
        doomsdaySlot.removeAllViews();LinearLayout previous=body;body=doomsdaySlot;
        body.addView(text("IL PERCORSO VERSO DOOMSDAY",10,DoomTheme.GREEN));
        discoverRail(DoomsdayCollection.LABEL,doomsday.items,false);body=previous;
    }
    ImageButton carouselArrow(boolean forward){
        ImageButton arrow=new ImageButton(this);arrow.setImageResource(forward?R.drawable.ic_carousel_next:R.drawable.ic_carousel_previous);arrow.setScaleType(ImageView.ScaleType.CENTER);arrow.setPadding(0,0,0,0);arrow.setFocusable(true);arrow.setClickable(true);
        arrow.setBackground(focus(Color.TRANSPARENT));
        arrow.setImageTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_focused},new int[]{android.R.attr.state_pressed},new int[]{}},new int[]{MINT,MINT,MUTED}));return arrow;
    }
    boolean homeTrailerAudio=true;
    void discoverHero(JSONObject item){
        FrameLayout outer=new FrameLayout(this),stage=new FrameLayout(this);outer.setTag("tv-focus-anchor");outer.setClipChildren(false);outer.addView(stage,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout pager=new LinearLayout(this);pager.setGravity(Gravity.CENTER_VERTICAL);ImageButton previous=carouselArrow(false),next=carouselArrow(true);TextView counter=text("",11,MUTED);previous.setContentDescription("Titolo precedente");next.setContentDescription("Titolo successivo");counter.setGravity(Gravity.CENTER);counter.setLetterSpacing(.04f);counter.setAlpha(.8f);pager.addView(previous,new LinearLayout.LayoutParams(dp(44),dp(44)));pager.addView(counter,new LinearLayout.LayoutParams(dp(44),-2));pager.addView(next,new LinearLayout.LayoutParams(dp(44),dp(44)));
        ImageButton sound=carouselArrow(true);sound.setImageResource(homeTrailerAudio?R.drawable.ic_audio_on:R.drawable.ic_audio_off);sound.setContentDescription(homeTrailerAudio?"Disattiva audio trailer":"Attiva audio trailer");sound.setOnClickListener(v->{homeTrailerAudio=!homeTrailerAudio;prefs.edit().putBoolean("homeTrailerAudio",homeTrailerAudio).apply();sound.setImageResource(homeTrailerAudio?R.drawable.ic_audio_on:R.drawable.ic_audio_off);sound.setContentDescription(homeTrailerAudio?"Disattiva audio trailer":"Attiva audio trailer");if(heroCarousel!=null)heroCarousel.setAudioEnabled(homeTrailerAudio);});LinearLayout.LayoutParams soundParams=new LinearLayout.LayoutParams(dp(44),dp(44));soundParams.leftMargin=dp(14);pager.addView(sound,soundParams);
        FrameLayout.LayoutParams pagerParams=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.RIGHT);pagerParams.rightMargin=dp(28);pagerParams.bottomMargin=dp(12);outer.addView(pager,pagerParams);tvFocus.secondary(pager);
        body.addView(outer,new LinearLayout.LayoutParams(-1,dp(440)));space(body,24);heroCarousel=new HeroCarousel(stage,this::buildHeroSlide,counter,previous,next);JSONArray candidates=HeroSelection.candidates(discoverFeed);if(candidates.length()==0)candidates.put(item);heroCarousel.setAudioEnabled(homeTrailerAudio);heroCarousel.setActive(opening==null||!opening.visible());heroCarousel.update(candidates);
    }
    HeroCarousel.Slide buildHeroSlide(JSONObject item,boolean preload,boolean immediate){
        HeroPreview previewPlayer=null;
        int viewport=getResources().getDisplayMetrics().widthPixels-dp(52);
        boolean compact=viewport<dp(720);int posterWidth=compact?96:112,posterHeight=posterWidth*3/2;
        FrameLayout hero=new FrameLayout(this);hero.setTag("tv-focus-anchor");hero.setClipChildren(false);hero.setClipToPadding(false);
        FrameLayout backdrop=new FrameLayout(this);backdrop.setBackground(bg(PANEL,14));backdrop.setClipToOutline(true);FrameLayout.LayoutParams backdropParams=new FrameLayout.LayoutParams(-1,dp(350));hero.addView(backdrop,backdropParams);
        String image=item.optString("backdrop");if(image.isEmpty())image=item.optString("thumb");if(image.isEmpty())image=item.optString("art");
        backdrop.addView(artwork(image,-1,350),new FrameLayout.LayoutParams(-1,-1));
        String preview=item.optString("previewURL");if(HeroPreviewResolver.allowed(preview)){
            TextureView trailer=new TextureView(this);trailer.setAlpha(0);trailer.setOpaque(false);trailer.setFocusable(false);trailer.setClickable(false);trailer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);backdrop.addView(trailer,new FrameLayout.LayoutParams(-1,-1));previewPlayer=new HeroPreview(this,backdrop,trailer,worker,preview,item.optString("previewReferer",providerOrigin()+"/it"),WebSettings.getDefaultUserAgent(this),preload,immediate);
        }
        View shade=new View(this);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{Color.argb(170,7,11,17),Color.argb(60,7,11,17),Color.TRANSPARENT}));backdrop.addView(shade,new FrameLayout.LayoutParams(-1,-1));
        View bottomShade=new View(this);bottomShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{Color.TRANSPARENT,BG}));backdrop.addView(bottomShade,new FrameLayout.LayoutParams(-1,dp(85),Gravity.BOTTOM));
        LinearLayout foreground=new LinearLayout(this);foreground.setGravity(Gravity.CENTER_VERTICAL);foreground.setPadding(dp(30),dp(120),dp(30),dp(24));foreground.setTranslationY(dp(30));foreground.setClipChildren(false);foreground.setClipToPadding(false);
        String poster=item.optString("art");if(poster.startsWith("https://")){
            FrameLayout cover=new FrameLayout(this);GradientDrawable border=bg(Color.rgb(35,43,51),10);border.setStroke(dp(1),Color.argb(70,255,255,255));cover.setBackground(border);cover.setPadding(dp(2),dp(2),dp(2),dp(2));cover.setElevation(dp(10));cover.setTranslationY(dp(26));cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            ImageView artwork=artwork(poster,posterWidth,posterHeight);artwork.setBackground(bg(PANEL,8));cover.addView(artwork,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout.LayoutParams coverParams=new LinearLayout.LayoutParams(dp(posterWidth+4),dp(posterHeight+4));coverParams.rightMargin=dp(compact?16:22);foreground.addView(cover,coverParams);
        }
        LinearLayout copy=col();copy.setGravity(Gravity.CENTER_VERTICAL);
        String heroLabel="IN EVIDENZA";JSONArray ranking=HeroSelection.topTen(discoverFeed);for(int rank=0;rank<ranking.length();rank++)if(ranking.optJSONObject(rank).optLong("scTitleId")==item.optLong("scTitleId")){heroLabel="TOP 10 · #"+(rank+1);break;}
        TextView eyebrow=text(heroLabel,10,MINT);eyebrow.setLetterSpacing(.16f);copy.addView(eyebrow);space(copy,8);
        TextView name=title(item.optString("title"),compact?26:30);name.setShadowLayer(dp(4),0,dp(2),Color.BLACK);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(name);space(copy,8);
        TextView metadata=text(item.optString("tag")+(item.optString("year").isEmpty()?"":"  ·  "+item.optString("year")),11,MUTED);metadata.setLetterSpacing(.06f);copy.addView(metadata);space(copy,8);
        TextView plot=text(item.optString("description"),12,WHITE);plot.setShadowLayer(dp(3),0,dp(1),Color.BLACK);plot.setMaxLines(2);plot.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(plot);space(copy,12);
        LinearLayout actions=new LinearLayout(this);TextView open=button("▶ Apri titolo",()->openItem(item));actions.addView(open);TextView favorite=button(isFavorite(item)?"✓ Nella mia lista":"＋ La mia lista",()->{toggleFavorite(item);home();});LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-2,-2);fp.leftMargin=dp(8);actions.addView(favorite,fp);for(TextView action:new TextView[]{open,favorite}){action.setTextSize(13);action.setMinHeight(dp(40));action.setPadding(dp(14),dp(10),dp(14),dp(10));}copy.addView(actions);
        int copyWidth=Math.min(dp(compact?285:340),viewport-dp(60+(poster.startsWith("https://")?posterWidth+4+(compact?16:22):0)));
        foreground.addView(copy,new LinearLayout.LayoutParams(Math.max(dp(220),copyWidth),-2));hero.addView(foreground,new FrameLayout.LayoutParams(-1,-1));return new HeroCarousel.Slide(hero,previewPlayer);
    }
    HorizontalScrollView tvShelf(){
        HorizontalScrollView shelf=new HorizontalScrollView(this);shelf.setClipChildren(false);shelf.setClipToPadding(false);shelf.setPadding(dp(10),dp(12),dp(10),dp(12));shelf.setHorizontalScrollBarEnabled(false);return shelf;
    }
    void discoverRail(String label,JSONArray list,boolean ranked){discoverRail(body,label,list,ranked);}
    void discoverRail(LinearLayout parent,String label,JSONArray list,boolean ranked){
        if(list==null||list.length()==0)return;LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);if(label.equals(DoomsdayCollection.LABEL)){FrameLayout logoFrame=new FrameLayout(this);ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.doomsday_logo);logo.setScaleType(ImageView.ScaleType.FIT_START);logo.setContentDescription("Avengers Doomsday");logoFrame.addView(logo,new FrameLayout.LayoutParams(dp(235),dp(90),Gravity.LEFT|Gravity.CENTER_VERTICAL));heading.addView(logoFrame,new LinearLayout.LayoutParams(0,dp(94),1));}else heading.addView(title(label,22),new LinearLayout.LayoutParams(0,-2,1));heading.addView(button("Vedi tutti",()->{if(label.equals(DoomsdayCollection.LABEL)){showMarvelGuide();return;}pushHistory();items=list;catalogTitle=label;section="Catalogo";focusItem="";home();}));if(label.equals(DoomsdayCollection.LABEL))heading.getChildAt(1).setBackground(DoomTheme.focus(getResources().getDisplayMetrics().density));parent.addView(heading);space(parent,8);
        HorizontalScrollView scroll=tvShelf();scroll.setClipToPadding(false);scroll.setPadding(dp(10),dp(12),dp(10),dp(12));scroll.setHorizontalScrollBarEnabled(false);LinearLayout row=new LinearLayout(this);row.setClipChildren(false);row.setClipToPadding(false);
        for(int n=0;n<Math.min(12,list.length());n++){JSONObject item=list.optJSONObject(n);if(item==null)continue;View tile=ranked?rankedCard(item,n+1):card(item);if(label.equals(DoomsdayCollection.LABEL))tile.setBackground(DoomTheme.focus(getResources().getDisplayMetrics().density));row.addView(tile);}
        scroll.addView(row);tvFocus.shelf(scroll,heading.getChildAt(1));if(!mediaSection()){scroll.setOnScrollChangeListener((View.OnScrollChangeListener)(v,x,y,oldX,oldY)->discoverRowOffsets.put(label,x));scroll.post(()->scroll.scrollTo(discoverRowOffsets.getOrDefault(label,0),0));}parent.addView(scroll);space(parent,20);
    }
    View rankedCard(JSONObject item,int rank){
        // Match iPad: an outlined number behind a 2:3 poster, with wider space for 10.
        int height=228,posterWidth=152,numberWidth=Math.round(height*(rank>=10?1.22f:.82f));
        int inset=Math.round(numberWidth*.78f);
        FrameLayout card=new FrameLayout(this);card.setPadding(dp(18),dp(18),dp(18),dp(18));focusCard(card,item);
        card.setBackground(new RankedFocusDrawable());
        card.setContentDescription("Numero "+rank+": "+item.optString("title"));
        View number=new View(this){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            final android.graphics.Path glyph=new android.graphics.Path();
            @Override protected void onDraw(android.graphics.Canvas canvas){
                super.onDraw(canvas);String label=String.valueOf(rank);paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));paint.setTextSize(100);
                glyph.reset();paint.getTextPath(label,0,label.length(),0,0,glyph);glyph.op(glyph,android.graphics.Path.Op.UNION);android.graphics.RectF bounds=new android.graphics.RectF();glyph.computeBounds(bounds,true);
                if(bounds.width()==0||bounds.height()==0)return;
                float stroke=getResources().getDisplayMetrics().density*2.5f,scale=Math.min((getWidth()-stroke*2)/bounds.width(),(getHeight()-stroke*2)/bounds.height());
                android.graphics.Matrix matrix=new android.graphics.Matrix();matrix.setScale(scale,scale);matrix.postTranslate((getWidth()-bounds.width()*scale)/2-bounds.left*scale,(getHeight()-bounds.height()*scale)/2-bounds.top*scale);
                android.graphics.Path fitted=new android.graphics.Path();glyph.transform(matrix,fitted);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(stroke);boolean selected=card.hasFocus()||card.isPressed();paint.setColor(selected?MINT:Color.rgb(97,97,97));if(selected)paint.setShadowLayer(dp(7),0,0,Color.argb(180,124,159,181));else paint.clearShadowLayer();canvas.drawPath(fitted,paint);paint.clearShadowLayer();paint.setStyle(android.graphics.Paint.Style.FILL);
            }
        };
        number.setLayerType(View.LAYER_TYPE_SOFTWARE,null);card.setOnFocusChangeListener((v,on)->{if(on)focusItem=item.optString("id");number.invalidate();});number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);card.addView(number,new FrameLayout.LayoutParams(dp(numberWidth),dp(height)));
        ImageView poster=artwork(item.optString("art"),posterWidth,height);poster.setBackground(bg(PANEL,2));poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams imageParams=new FrameLayout.LayoutParams(dp(posterWidth),dp(height));imageParams.leftMargin=dp(inset);card.addView(poster,imageParams);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(inset+posterWidth+36),dp(height+36));params.setMargins(0,0,dp(14),dp(12));card.setLayoutParams(params);return card;
    }
    void hero(JSONObject item){
        LinearLayout h=col();h.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.rgb(28,43,55),Color.rgb(22,35,46)}));h.setPadding(dp(28),dp(22),dp(28),dp(24));
        h.addView(text("IN EVIDENZA / "+item.optString("duration"),11,MINT));h.addView(title(item.optString("title"),30));
        TextView desc=text(item.optString("description"),14,WHITE);desc.setMaxLines(2);h.addView(desc);space(h,10);h.addView(button("▶ Scopri il film",()->openItem(item)),new LinearLayout.LayoutParams(-2,-2));body.addView(h);space(body,16);
    }
    void bindArtwork(ImageView image,String url,android.graphics.Bitmap bitmap){
        image.setImageBitmap(bitmap);if(image instanceof PosterImageView&&posterBadges!=null)posterBadges.inspect(url,bitmap,(PosterImageView)image);
    }
    ImageView artwork(String url,int width,int height){
        ImageView image=new PosterImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(bg(PANEL,8));image.setClipToOutline(true);image.setLayoutParams(new LinearLayout.LayoutParams(width<0?width:dp(width),dp(height)));image.setTag(url);
        android.graphics.Bitmap cached=artworkCache.get(url);if(cached!=null){bindArtwork(image,url,cached);return image;}if(!url.startsWith("https://"))return image;
        artworkWorker.execute(()->{
            android.graphics.Bitmap ready=artworkCache.get(url);if(ready!=null){main.post(()->{if(alive&&image.isAttachedToWindow())bindArtwork(image,url,ready);});return;}
            try{
                byte[] bytes=ArtworkDisk.load(getCacheDir(),url);
                android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);options.inSampleSize=1;
                while(options.outWidth/options.inSampleSize>(height>=230?1280:640)||options.outHeight/options.inSampleSize>(height>=230?1280:640))options.inSampleSize*=2;
                options.inJustDecodeBounds=false;android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
                if(bitmap!=null){artworkCache.put(url,bitmap);main.post(()->{if(alive&&url.equals(image.getTag())&&image.isAttachedToWindow())bindArtwork(image,url,bitmap);});}
            }catch(Exception ignored){}
        });return image;
    }
    void focusCard(View view,JSONObject item){
        view.setBackground(focus());view.setFocusable(true);view.setClickable(true);view.setContentDescription(item.optString("title"));view.setOnClickListener(v->openItem(item));view.setTag(item);view.setOnLongClickListener(v->{if(item.optString("addonId").equals("plugin.video.nikod.toonitalia")){toonActions(item);return true;}if(together.enabled()&&TogetherUI.metadata(item)!=null){new AlertDialog.Builder(this).setTitle(item.optString("title")).setItems(new String[]{"🍿 Guarda insieme"},(d,n)->together.watch(item)).show();return true;}return false;});
        view.setOnFocusChangeListener((v,on)->{v.animate().cancel();v.setScaleX(1f);v.setScaleY(1f);if(on)focusItem=item.optString("id");});
        if(screen.equals("home")&&!section.equals("Scopri")&&item.optString("id").equals(focusItem))view.post(()->{if(view.isAttachedToWindow())view.requestFocus();});
    }
    android.graphics.drawable.Drawable badgePlaceholder(String name){
        final String[] words=name.trim().split("\\s+");String letters=words.length>1?words[0].substring(0,1)+words[words.length-1].substring(0,1):name.substring(0,Math.min(2,name.length()));final String initials=letters.toUpperCase(Locale.ROOT);
        return new android.graphics.drawable.Drawable(){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(android.graphics.Canvas canvas){android.graphics.Rect r=getBounds();float x=r.exactCenterX(),y=r.exactCenterY();paint.setColor(Color.rgb(215,227,230));canvas.drawCircle(x,y,Math.min(r.width(),r.height())*.42f,paint);paint.setColor(Color.rgb(35,64,70));paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setTextSize(Math.min(r.width(),r.height())*.3f);canvas.drawText(initials,x,y-(paint.ascent()+paint.descent())/2,paint);}
            @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
            @Override public void setColorFilter(android.graphics.ColorFilter filter){paint.setColorFilter(filter);}
            @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        };
    }
    View sportsArtwork(JSONObject visual){
        LinearLayout panel=new LinearLayout(this);panel.setGravity(Gravity.CENTER);panel.setPadding(dp(10),dp(10),dp(10),dp(10));panel.setBackground(bg(Color.rgb(241,246,247),8));panel.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(100)));
        JSONArray participants=visual.optJSONArray("participants");if(participants==null)return panel;
        for(int n=0;n<Math.min(2,participants.length());n++){
            JSONObject participant=participants.optJSONObject(n);if(participant==null)continue;
            if(n==1&&visual.optString("kind").equals("match")){TextView versus=text("VS",11,Color.rgb(85,105,112));versus.setGravity(Gravity.CENTER);panel.addView(versus,new LinearLayout.LayoutParams(dp(28),-1));}
            ImageView logo=artwork(participant.optString("badge"),0,76);logo.setBackgroundColor(Color.TRANSPARENT);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setContentDescription(participant.optString("name"));logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if(logo.getDrawable()==null)logo.setImageDrawable(badgePlaceholder(participant.optString("name","Sport")));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(76),1);lp.setMargins(dp(3),0,dp(3),0);panel.addView(logo,lp);
        }
        return panel;
    }
    View card(JSONObject item){
        LinearLayout c=col();c.setPadding(dp(8),dp(8),dp(8),dp(10));focusCard(c,item);
        boolean poster=posterItem(item);int width=poster?168:208;
        String art=item.optString("art");JSONObject visual=item.optJSONObject("sportsArtwork");if(visual!=null)c.addView(sportsArtwork(visual));else if(art.startsWith("https://"))c.addView(artwork(art,-1,poster?218:100));
        else if(item.optString("addonId").contains("toonitalia")&&item.optString("action").equals("title")){ImageView placeholder=artwork("",-1,poster?218:100);c.addView(placeholder);toonArtwork.bind(item,placeholder,poster?218:100);}
        else{TextView icon=title(item.optString("symbol","N"),32);icon.setGravity(Gravity.CENTER);icon.setTextColor(MINT);icon.setBackground(new GradientDrawable(GradientDrawable.Orientation.BL_TR,new int[]{Color.rgb(30,60,64),PANEL}));c.addView(icon,new LinearLayout.LayoutParams(-1,dp(poster?218:100)));}
        space(c,7);TextView name=title(item.optString("title"),15);name.setLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);c.addView(name);TextView metadata=text(item.optString("tag")+(item.optString("year").isEmpty()?"":" · "+item.optString("year")),10,MUTED);metadata.setSingleLine(true);metadata.setEllipsize(android.text.TextUtils.TruncateAt.END);c.addView(metadata);if(section.equals("Cerca")){TextView provider=text(item.optString("searchProvider"),10,MINT);provider.setSingleLine(true);provider.setEllipsize(android.text.TextUtils.TruncateAt.END);c.addView(provider);}
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(width),-2);p.setMargins(0,0,dp(12),dp(12));c.setLayoutParams(p);return c;
    }
    View episodeRow(JSONObject item){
        JSONObject history=PlaybackHistory.find(playbackHistory(),item);boolean completed=history!=null&&history.optBoolean("completed");long resume=resumePosition(item),duration=history==null?0:history.optLong("duration");
        LinearLayout row=new LinearLayout(this);row.setClipChildren(false);row.setClipToPadding(false);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(18),dp(12));focusCard(row,item);
        int number=item.optInt("episodeNumber");String name=item.optString("episodeName",item.optString("title"));row.setContentDescription((number>0?"Episodio "+number+": ":"")+name+(completed?" · Guardato":resume>0?" · Riprendi da "+time(resume):""));
        TextView index=title(number>0?String.format(Locale.ROOT,"%02d",number):"▶",24);index.setTextColor(completed?MINT:MUTED);index.setGravity(Gravity.CENTER);row.addView(index,new LinearLayout.LayoutParams(dp(42),-1));
        FrameLayout preview=new FrameLayout(this);preview.setBackground(bg(PANEL,8));preview.setClipToOutline(true);String image=item.optString("thumb");if(image.isEmpty())image=item.optString("art");preview.addView(artwork(image,176,99),new FrameLayout.LayoutParams(-1,-1));
        TextView play=text(completed?"✓":"▶",16,WHITE);play.setGravity(Gravity.CENTER);play.setBackground(bg(Color.argb(145,0,0,0),18));preview.addView(play,new FrameLayout.LayoutParams(dp(36),dp(36),Gravity.CENTER));
        if(completed||resume>0){View track=new View(this);track.setBackgroundColor(Color.argb(100,255,255,255));preview.addView(track,new FrameLayout.LayoutParams(-1,dp(3),Gravity.BOTTOM));float ratio=completed?1f:duration>0?Math.min(1f,(float)resume/duration):0;View progress=new View(this);progress.setBackgroundColor(MINT);preview.addView(progress,new FrameLayout.LayoutParams(Math.round(dp(176)*ratio),dp(3),Gravity.BOTTOM));}
        row.addView(preview,new LinearLayout.LayoutParams(dp(176),dp(99)));LinearLayout copy=col();copy.setPadding(dp(20),0,dp(18),0);row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=title(name,18);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(title);TextView plot=text(item.optString("description"),12,MUTED);plot.setLines(2);plot.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(plot);space(copy,4);
        String tag=item.optString("tag");if(tag.equals("0 MIN"))tag="";String status=completed?"✓ Guardato":resume>0?"Riprendi da "+time(resume):"Da guardare";copy.addView(text((tag.isEmpty()?"":tag+"  ·  ")+status,11,completed||resume>0?MINT:MUTED));row.addView(text("›",24,MUTED));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(127));params.setMargins(0,dp(4),0,dp(10));row.setLayoutParams(params);return row;
    }
    JSONObject continuingSeries(JSONObject series){
        long id=series.optLong("scTitleId");String group=id>0?"sc:"+id:series.optString("addonId").contains("toonitalia")&&!series.optString("seriesKey").isEmpty()?"toon:"+series.optString("seriesKey"):"";
        JSONArray records=PlaybackHistory.continuing(playbackHistory());for(int n=0;n<records.length();n++){JSONObject record=records.optJSONObject(n),source=record==null?null:record.optJSONObject("source");if(source!=null&&!group.isEmpty()&&PlaybackHistory.group(source).equals(group)&&record.optLong("position")>0)return record;}return null;
    }
    android.content.SharedPreferences favoritesPreferences(){String uid=account==null?null:account.uid();return uid==null?prefs:getSharedPreferences("nicoflix_history_"+AccountLibraryEntry.hash(uid),0);}
    JSONArray favorites(){try{JSONArray saved=new JSONArray(favoritesPreferences().getString("favorites","[]"));SourceDomains.migrate(saved,providerOrigin());return saved;}catch(Exception e){return new JSONArray();}}
    boolean isFavorite(JSONObject item){if(item.optBoolean("localBrowserSession")&&currentSeries!=null)item=currentSeries;JSONArray saved=favorites();for(int i=0;i<saved.length();i++)if(saved.optJSONObject(i).optString("id").equals(item.optString("id")))return true;return false;}
    void toggleFavorite(JSONObject item){if(item.optBoolean("personalLive"))return;if(item.optBoolean("localBrowserSession")&&currentSeries!=null)item=currentSeries;JSONArray before=favorites(),after=new JSONArray();boolean found=false;for(int i=0;i<before.length();i++){JSONObject entry=before.optJSONObject(i);if(entry.optString("id").equals(item.optString("id"))){found=true;continue;}after.put(entry);}if(!found)try{after.put(StreamingCommunityCatalog.publicMetadata(item));}catch(Exception ignored){}favoritesPreferences().edit().putString("favorites",after.toString()).apply();}
    void searchCatalog(){searchCatalog("",null);}
    void searchCatalog(String initial){searchCatalog(initial,null);}
    void searchCatalog(String initial,JSONArray preset){
        if(server().isEmpty()){settings();return;}
        if(!screen.equals("search")&&!section.equals("Cerca")){searchBackSection=section;searchBackTitle=catalogTitle;searchBackItems=items;}
        rememberDiscover();screen="search";base();root.setPadding(dp(26),dp(8),dp(26),dp(12));addNavigation("Cerca");
        searchScreen=new SearchScreen(this,initial,preset,this::searchSuggestions,this::unifiedSearch);root.addView(searchScreen.view,new LinearLayout.LayoutParams(-1,0,1));refreshSourceIndex(false,null);
    }
    void cancelSearch(){unifiedSearchBusy=false;cancelJob();if(searchScreen!=null)searchScreen.setSearching(false);}
    void openSearchItem(JSONObject item,String query,JSONArray shown){
        if(unifiedSearchBusy){Toast.makeText(this,"Ricerca in corso: attendi o premi Annulla",Toast.LENGTH_SHORT).show();return;}
        searchLastQuery=query;searchLastResults=shown;String remembered=SearchMemory.clean(item.optString("title",query));
        JSONArray recent;try{recent=new JSONArray(prefs.getString("recentSearches","[]"));}catch(Exception ignored){recent=new JSONArray();}prefs.edit().putString("recentSearches",SearchMemory.remember(recent,remembered).toString()).apply();
        items=shown;section="Cerca";catalogTitle="Risultati per “"+query+"”";openItem(item);
    }
    void searchItemActions(JSONObject item,String query,JSONArray shown){
        if(unifiedSearchBusy)return;searchLastQuery=query;searchLastResults=shown;items=shown;section="Cerca";catalogTitle="Risultati per “"+query+"”";toonActions(item);
    }
    void searchSuggestions(String query,java.util.function.BiConsumer<JSONArray,Boolean> complete){
        final String origin=providerOrigin(),ua=WebSettings.getDefaultUserAgent(this);
        if(origin.isEmpty()){complete.accept(new JSONArray(),true);return;}
        worker.execute(()->{JSONArray found=new JSONArray();boolean failed=false;try{JSONObject props=scPage(origin+"/it/search?q="+Uri.encode(query),ua);found=StreamingCommunityCatalog.search(props,props.optString("_sourceOrigin",origin),query);}catch(Exception ignored){failed=true;}
            final JSONArray ready=found;final boolean unavailable=failed;main.post(()->{if(alive)complete.accept(ready,unavailable);});
        });
    }
    void unifiedSearch(String raw){
        final String query=SearchMemory.clean(raw);if(query.isEmpty())return;if(unifiedSearchBusy||!currentJob.isEmpty()){Toast.makeText(this,"Attendi il completamento dell’operazione in corso",Toast.LENGTH_SHORT).show();return;}
        JSONArray recent;try{recent=new JSONArray(prefs.getString("recentSearches","[]"));}catch(Exception ignored){recent=new JSONArray();}
        prefs.edit().putString("recentSearches",SearchMemory.remember(recent,query).toString()).putString("lastSearchQuery",query).apply();final SearchScreen source=searchScreen;
        withSourceIndex(()->{if(source==null||source==searchScreen)unifiedSearchResolved(query);});
    }
    void unifiedSearchResolved(String query){
        if(!currentJob.isEmpty())return;if(searchScreen==null)searchCatalog(query);
        final SearchScreen target=searchScreen;final long request=++generation;final String origin=providerOrigin(),ua=WebSettings.getDefaultUserAgent(this);
        final JSONArray[] results={new JSONArray(),new JSONArray()};final String[] errors={"",""};final int[] pending={2};
        unifiedSearchBusy=true;target.setSearching(true);
        for(int provider=0;provider<2;provider++){
            final int index=provider;
            worker.execute(()->{
                JSONArray found=new JSONArray();String failure="";
                try{
                    if(index==0){if(origin.isEmpty())throw new IOException("Dominio non disponibile");JSONObject page=scPage(origin+"/it/search?q="+Uri.encode(query),ua);found=StreamingCommunityCatalog.search(page,page.optString("_sourceOrigin",origin),query);}
                    else found=toonSearch(query,request);
                }catch(Exception e){failure=index==0?"StreamingCommunity non disponibile. Riprova tra poco.":"ToonItalia non disponibile. Riprova tra poco.";}
                final JSONArray ready=found;final String error=failure;
                main.post(()->{
                    if(!alive||generation!=request||searchScreen!=target)return;results[index]=ready;errors[index]=error;if(--pending[0]!=0)return;unifiedSearchBusy=false;
                    try{
                        JSONArray combined=UnifiedSearch.combine(results[0],results[1]);JSONArray cached;try{cached=new JSONArray(prefs.getString("searchTitles","[]"));}catch(Exception ignored){cached=new JSONArray();}prefs.edit().putString("searchTitles",SearchMemory.cacheTitles(cached,combined).toString()).apply();
                        for(String problem:errors)if(!problem.isEmpty())combined.put(new JSONObject().put("title",problem).put("isNotice",true));
                        searchLastQuery=query;searchLastResults=combined;target.showResults(query,combined);
                    }catch(Exception e){target.setSearching(false);Toast.makeText(this,"Non riesco a mostrare i risultati",Toast.LENGTH_SHORT).show();}
                });
            });
        }
    }
    JSONArray toonSearch(String query,long request)throws Exception {
        String job="";
        try{
            if(!alive||generation!=request)throw new IOException("Ricerca annullata");
            job=api("/v1/actions",new JSONObject().put("url","plugin://plugin.video.nikod.toonitalia/?action=search_results&q="+Uri.encode(query))).getString("job");
            if(!alive||generation!=request)throw new IOException("Ricerca annullata");
            currentJob=job;long deadline=System.currentTimeMillis()+60000;
            while(alive&&generation==request&&System.currentTimeMillis()<deadline){
                JSONObject state=api("/v1/jobs/"+job,null);String phase=state.optString("status");
                if(phase.equals("complete")){
                    JSONObject result=state.getJSONObject("result");if(!result.optString("kind").equals("directory"))throw new IOException("Risposta inattesa");
                    JSONArray list=result.optJSONArray("items");return list==null?new JSONArray():list;
                }
                if(phase.equals("error")||phase.equals("cancelled")||phase.equals("dialog"))throw new IOException("Ricerca non disponibile");
                Thread.sleep(400);
            }
            throw new IOException("Ricerca scaduta");
        }finally{if(!job.isEmpty()){cancelRemote(job);if(currentJob.equals(job))currentJob="";}}
    }
    void openItem(JSONObject item){if(item.optBoolean("personalLive")){liveDirectory.open(item);return;}if(item.optBoolean("isFolder")&&LiveDirectoryLayout.ROOT.equals(item.optString("url"))){liveDirectory.root();return;}if(!item.optString("collectionQuery").isEmpty()){searchCatalog(item.optString("collectionQuery"));unifiedSearch(item.optString("collectionQuery"));return;}rememberDiscover();focusItem=item.optString("id");if(item.optBoolean("isNotice")){new AlertDialog.Builder(this).setTitle(item.optString("title")).setMessage(item.optString("description")).setPositiveButton("OK",null).show();return;}if(item.optString("addonId").equals("plugin.video.nikod.toonitalia")&&item.optBoolean("isPlayable")){chooseEpisode(item);return;}if(item.optString("scAction").equals("episode")){chooseEpisode(item);return;}if(!item.optString("scAction").isEmpty()||isScSearch(item)){scCatalog(item);return;}if(item.optBoolean("isWeb")){openSourcePage(item);return;}if((item.optString("url").startsWith("plugin://")||item.optString("url").startsWith("/v1/route/"))){action(item);return;}details(item);}
    boolean posterItem(JSONObject item){return !item.optString("collectionQuery").isEmpty()||item.optString("scAction").equals("title")||(item.optString("addonId").equals("plugin.video.nikod.toonitalia")&&item.optString("action").equals("title"));}
    boolean toonEpisodes(){for(int n=0;n<items.length();n++){JSONObject item=items.optJSONObject(n);if(item!=null&&item.optString("addonId").equals("plugin.video.nikod.toonitalia")&&item.optBoolean("isPlayable"))return true;}return false;}
    void showAddons(){
        if(server().isEmpty()){section="Catalogo";localCatalog();home();return;}
        history.clear();titles.clear();historySections.clear();items=new JSONArray();
        try{items.put(new JSONObject().put("id","addon-s4me").put("title","Stream4me").put("url","plugin://plugin.video.s4me/").put("isPlugin",true).put("isFolder",true).put("symbol","S").put("tag","FILM, SERIE E DIRETTE"));items.put(new JSONObject().put("id","addon-toonitalia").put("title","ToonItalia").put("url","plugin://plugin.video.nikod.toonitalia/").put("isPlugin",true).put("isFolder",true).put("symbol","T").put("tag","ANIME, ANIMAZIONE E SERIE TV"));items.put(new JSONObject().put("id","addon-programfeed").put("title","Program Feed").put("url","plugin://plugin.video.nikod.programfeed/").put("isPlugin",true).put("isFolder",true).put("symbol","P").put("tag","PROGRAMMI E CANALI IN DIRETTA"));}catch(Exception ignored){}
        section="Catalogo";catalogTitle="I tuoi addon";focusItem="";home();
    }
    void toonFailure(JSONObject item,String message){new AlertDialog.Builder(this).setTitle("Sorgente ToonItalia non disponibile").setMessage(message).setPositiveButton("Scegli sorgente",(d,w)->toonActions(item)).setNegativeButton("Catalogo",null).show();}
    void toonActions(JSONObject item){
        JSONArray sources=item.optJSONArray("sources");ArrayList<String> labels=new ArrayList<>();labels.add(item.optBoolean("isPlayable")?"Guarda episodio · Automatico":"Apri");
        if(sources!=null)for(int n=0;n<sources.length();n++){String name=sources.optJSONObject(n).optString("name");int total=0,number=0;for(int k=0;k<sources.length();k++)if(sources.optJSONObject(k).optString("name").equals(name)){total++;if(k<=n)number++;}labels.add("Riproduci con "+name+(total>1?" · "+number:""));}
        labels.add(isFavorite(item)?"Rimuovi dai preferiti":"Aggiungi ai preferiti");
        new AlertDialog.Builder(this).setTitle(item.optString("title")).setItems(labels.toArray(new String[0]),(dialog,index)->{
            if(index==0){openItem(item);return;}if(index==labels.size()-1){toggleFavorite(item);Toast.makeText(this,isFavorite(item)?"Aggiunto ai preferiti":"Rimosso dai preferiti",Toast.LENGTH_SHORT).show();if(section.equals("Preferiti"))home();return;}
            try{JSONObject request=new JSONObject(item.toString()).put("url",sources.getJSONObject(index-1).getString("url"));long position=resumePosition(item);request.put("resumeAt",position);action(request);}catch(Exception e){showError("Sorgente non disponibile.");}
        }).setNegativeButton("Annulla",null).show();
    }
    boolean isScSearch(JSONObject item){
        Uri u=Uri.parse(item.optString("url"));return item.optBoolean("isWeb")&&sourceHost(u.getHost())&&u.getPath()!=null&&u.getPath().endsWith("/search");
    }
    JSONObject scPage(String url,String ua)throws Exception {
        try{return scPageRequest(url,ua);}
        catch(Exception original){
            JSONObject index;try{index=api("/v1/sources/stream4me?refresh=1",null);}catch(Exception unavailable){throw original;}
            String origin=SourceDomains.origin(index.optString("streamingCommunity")),updated=SourceDomains.rebase(url,origin);
            if(origin.isEmpty()||updated.equals(url))throw original;
            main.post(()->{if(alive)try{applySourceIndex(index);sourceIndexUpdated=System.currentTimeMillis();sourceIndexWarning=index.optBoolean("usingLastValid");}catch(Exception ignored){}});
            return scPageRequest(updated,ua);
        }
    }
    JSONObject scPageRequest(String url,String ua)throws Exception {
        BrowserSessionDataSource data=new BrowserSessionDataSource(ua,Collections.singletonMap("Accept","text/html"),Uri.parse(url).getHost());
        try{
            data.open(new androidx.media3.datasource.DataSpec(Uri.parse(url)));ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[8192];int n;
            while((n=data.read(bytes,0,bytes.length))!=-1){out.write(bytes,0,n);if(out.size()>2097152)throw new IOException("Catalogo troppo grande");}
            return StreamingCommunityCatalog.props(out.toString("UTF-8")).put("_sourceOrigin","https://"+Uri.parse(url).getHost());
        }finally{data.close();}
    }
    void scCatalog(JSONObject item){withSourceIndex(()->scCatalogResolved(currentSource(item)));}
    void scCatalogResolved(JSONObject item){
        final String url=item.optString("url"),ua=WebSettings.getDefaultUserAgent(this);Uri uri=Uri.parse(url);
        if(!"https".equals(uri.getScheme())||!sourceHost(uri.getHost())){showError("Catalogo non consentito");return;}
        final boolean replaceSeason=item.optString("scAction").equals("season")&&items.length()>0&&items.optJSONObject(0).optString("scAction").equals("episode");
        final long request=++generation;screen="loading";base();root.addView(title(item.optString("title","StreamingCommunity"),26));root.addView(text("Caricamento…",16,MUTED));root.addView(new ProgressBar(this));root.addView(button("Annulla",()->{generation++;home();}));
        worker.execute(()->{
            try{
                JSONObject props=scPage(url,ua);String origin=props.optString("_sourceOrigin","https://"+uri.getHost()),action=item.optString("scAction");
                if(action.equals("episode")){
                    StreamingCommunityCatalog.verifyEpisode(props,item.getLong("scTitleId"),item.getLong("scEpisodeId"));
                    JSONObject title=props.getJSONObject("title"),episode=props.getJSONObject("episode");
                    int season=episode.getJSONObject("season").getInt("number");String titleUrl=origin+"/it/titles/"+title.getLong("id")+"-"+title.getString("slug");
                    JSONObject seasonProps=scPage(titleUrl+"/season-"+season,ua);
                    JSONArray directory=StreamingCommunityCatalog.episodes(seasonProps,origin),seasons=StreamingCommunityCatalog.seasons(seasonProps,origin);
                    JSONObject prepared=new JSONObject(item.toString()).put("seriesTitle",title.getString("name")).put("seasonNumber",season).put("episodeNumber",episode.getInt("number"));
                    JSONObject identity=IntroTimestamps.verifiedIdentity(title,item.getLong("scTitleId"));
                    if(identity==null)identity=IntroTimestamps.verifiedIdentity(seasonProps.getJSONObject("title"),item.getLong("scTitleId"));
                    prepared.put("introIdentity",identity);
                    JSONObject next=PlaybackHistory.next(prepared,directory);
                    if(next==null){
                        JSONObject following=null;for(int n=0;n<seasons.length();n++){JSONObject candidate=seasons.getJSONObject(n);if(candidate.optInt("seasonNumber")>season&&(following==null||candidate.optInt("seasonNumber")<following.optInt("seasonNumber")))following=candidate;}
                        if(following!=null)try{next=PlaybackHistory.next(prepared,StreamingCommunityCatalog.episodes(scPage(following.getString("url"),ua),origin));}catch(Exception ignored){android.util.Log.i("NicoStreamPlayback","SC_NEXT_UNAVAILABLE");}
                    }
                    if(next!=null)prepared.put("nextEpisode",next);
                    JSONObject series=StreamingCommunityCatalog.decorate(StreamingCommunityCatalog.entry(title.getString("name"),titleUrl,"title").put("scTitleId",title.getLong("id")),seasonProps.getJSONObject("title"),seasonProps);
                    final JSONObject resolved=prepared;
                    runOnUiThread(()->{if(!alive||generation!=request)return;
                        boolean same=items.length()>0&&items.optJSONObject(0)!=null&&items.optJSONObject(0).optLong("scTitleId")==resolved.optLong("scTitleId")&&items.optJSONObject(0).optInt("seasonNumber")==season&&items.optJSONObject(0).optString("scAction").equals("episode");
                        if(!same){pushHistory();items=directory;catalogTitle=title.optString("name")+" · Stagione "+season;}
                        currentSeries=series;seriesSeasons=seasons;knownSeries.put(resolved.optLong("scTitleId"),series);knownSeasons.put(resolved.optLong("scTitleId"),seasons);section="Catalogo";focusItem=resolved.optString("id");
                        openSourcePage(resolved,true);
                    });return;
                }
                JSONArray list;JSONObject readyProps=props;String readyOrigin=origin;JSONArray availableSeasons=null;
                if(isScSearch(item))list=StreamingCommunityCatalog.search(props,origin,uri.getQueryParameter("q")==null?"":uri.getQueryParameter("q"));
                else if(action.equals("collection")){
                    list=StreamingCommunityCatalog.titles(props,origin);
                    String mediaTag=item.optString("collectionMediaTag");
                    if(!mediaTag.isEmpty())list=StreamingCommunityCatalog.filterByTag(list,mediaTag);
                }
                else if(action.equals("season")){
                    SeriesNavigation.verifySeason(props,item.optLong("scTitleId"),item.optInt("seasonNumber"));list=StreamingCommunityCatalog.episodes(props,origin);availableSeasons=StreamingCommunityCatalog.seasons(props,origin);
                }else if(props.getJSONObject("title").optString("type").equals("movie")){
                    JSONObject movie=new JSONObject(item.toString()).put("scAction","movie").put("url",origin+"/it/watch/"+props.getJSONObject("title").getLong("id"));
                    runOnUiThread(()->{if(alive&&generation==request)openSourcePage(movie,true);});return;
                }else{
                    availableSeasons=StreamingCommunityCatalog.seasons(props,origin);JSONObject initial=SeriesNavigation.initialSeason(availableSeasons,playbackHistory(),props.getJSONObject("title").getLong("id"));
                    if(initial!=null){JSONObject loaded=props.optJSONObject("loadedSeason");readyProps=loaded!=null&&loaded.optInt("number")==initial.optInt("seasonNumber")&&loaded.optJSONArray("episodes")!=null?props:scPage(initial.getString("url"),ua);readyOrigin=readyProps.optString("_sourceOrigin",origin);SeriesNavigation.verifySeason(readyProps,props.getJSONObject("title").getLong("id"),initial.optInt("seasonNumber"));list=StreamingCommunityCatalog.episodes(readyProps,readyOrigin);}else list=availableSeasons;
                }
                if(list.length()==0&&availableSeasons!=null&&availableSeasons.length()>0){JSONObject title=readyProps.getJSONObject("title");list.put(new JSONObject().put("title","Nessun episodio disponibile per questa stagione").put("description","Puoi scegliere un’altra stagione dal filtro sopra l’elenco.").put("isNotice",true).put("scAction","episode").put("scTitleId",title.getLong("id")).put("seasonNumber",readyProps.optJSONObject("loadedSeason")==null?0:readyProps.getJSONObject("loadedSeason").optInt("number")));}
                final JSONObject content=readyProps;final String contentOrigin=readyOrigin;final JSONArray directory=list,seasonOptions=availableSeasons;
                runOnUiThread(()->{
                    if(!alive||generation!=request)return;
                    if(seasonOptions!=null){try{currentSeries=StreamingCommunityCatalog.titleEntry(content.getJSONObject("title"),content,contentOrigin);seriesSeasons=seasonOptions;long seriesId=currentSeries.getLong("scTitleId");knownSeries.put(seriesId,currentSeries);knownSeasons.put(seriesId,seriesSeasons);prefs.edit().putString("scLastTitle",safeMetadata(currentSeries)).apply();}catch(Exception ignored){}}
                    if(!replaceSeason)pushHistory();focusItem="";items=directory;catalogTitle=seasonOptions!=null&&currentSeries!=null?currentSeries.optString("title"):item.optString("title");section="Catalogo";home();
                });
            }catch(Exception e){runOnUiThread(()->{if(!alive||generation!=request)return;home();new AlertDialog.Builder(this).setTitle("Catalogo non disponibile").setMessage(e.getMessage()).setPositiveButton("Apri pagina",(d,w)->openSourcePage(item)).setNegativeButton("Chiudi",null).show();});}
        });
    }
    void details(JSONObject item){
        selected=item;screen="details";base();ScrollView scroll=new ScrollView(this);LinearLayout content=col();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        content.addView(button("‹ Torna al catalogo",this::home),new LinearLayout.LayoutParams(-2,-2));space(content,28);
        LinearLayout layout=new LinearLayout(this);layout.setGravity(Gravity.TOP);content.addView(layout);
        String art=item.optString("art");if(art.startsWith("https://"))layout.addView(artwork(art,185,278));
        LinearLayout copy=col();copy.setPadding(dp(30),dp(8),dp(24),dp(24));layout.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        TextView eyebrow=text(item.optString("tag")+(item.optString("year").isEmpty()?"":" · "+item.optString("year")),12,MINT);eyebrow.setLetterSpacing(.08f);copy.addView(eyebrow);space(copy,8);
        copy.addView(title(item.optString("title"),38));space(copy,12);TextView description=text(item.optString("description"),16,MUTED);description.setMaxWidth(dp(650));copy.addView(description);space(copy,24);
        LinearLayout actions=new LinearLayout(this);copy.addView(actions);TextView play=button("▶ Guarda ora",()->play(item));actions.addView(play,new LinearLayout.LayoutParams(-2,-2));
        if(together.enabled()&&TogetherUI.metadata(item)!=null)actions.addView(button("🍿 Guarda insieme",()->together.watch(item)));
        TextView favorite=button(isFavorite(item)?"✓ Nella mia lista":"＋ La mia lista",()->{toggleFavorite(item);details(item);});LinearLayout.LayoutParams favoriteParams=new LinearLayout.LayoutParams(-2,-2);favoriteParams.leftMargin=dp(12);actions.addView(favorite,favoriteParams);play.requestFocus();
    }
    void action(JSONObject item){action(item,false);}
    void action(JSONObject item,boolean isRoot){
        ProgramLiveRecovery recovery=ProgramLiveRecovery.supports(item)?new ProgramLiveRecovery(item,""):null;
        if(recovery!=null){
            recovery.diagnosticStart=android.os.SystemClock.elapsedRealtime();
            logProgramLive(recovery,"opening","");
        }
        action(item,isRoot,recovery);
    }
    void action(JSONObject item,boolean isRoot,ProgramLiveRecovery recovery){
        if(!currentJob.isEmpty())return;
        final long request=++generation;
        screen="loading";base();liveRecovery=recovery;LinearLayout loading=col();loading.setGravity(Gravity.CENTER);root.addView(loading,new LinearLayout.LayoutParams(-1,0,1));
        loading.addView(text("NICOSTREAM",12,MINT));space(loading,16);loading.addView(title(item.optString("title","Preparazione del catalogo"),28));space(loading,20);
        ProgressBar spinner=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);spinner.setIndeterminate(true);spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MINT));loading.addView(spinner,new LinearLayout.LayoutParams(dp(220),dp(3)));space(loading,14);loading.addView(text(recovery==null||recovery.attempts==0?"Un momento, stiamo preparando i contenuti":"Riconnessione alla diretta…",14,MUTED));space(loading,24);loading.addView(button("Annulla",()->{cancelJob();home();}),new LinearLayout.LayoutParams(-2,-2));
        worker.execute(()->{
            String job="";String lastDialog="";
            try{
                job=api("/v1/actions",new JSONObject().put("url",item.optString("url"))).getString("job");
                if(!alive||generation!=request){cancelRemote(job);return;}
                currentJob=job;
                long deadline=System.currentTimeMillis()+(recovery==null?300000:25000);
                while(alive&&generation==request&&System.currentTimeMillis()<deadline){
                    JSONObject state=api("/v1/jobs/"+job,null);String phase=state.optString("status");
                    if(phase.equals("dialog")){
                        JSONObject dialog=state.getJSONObject("dialog");String id=dialog.getString("id");
                        if(!id.equals(lastDialog)){lastDialog=id;final String active=job;runOnUiThread(()->{if(alive&&generation==request){if(recovery==null)showRemoteDialog(active,dialog,request);else{cancelJob();retryProgramLive(recovery,"ADDON_DIALOG");}}});}
                    }else if(phase.equals("complete")){
                        JSONObject result=state.getJSONObject("result");
                        String jobId=job;
                        runOnUiThread(()->{
                            if(!alive||generation!=request)return;currentJob="";dismissDialog();if(item.optString("url").contains("android_settings=1")){programHomeUpdated=0;programHomeFeed=null;programHomeRevision++;}
                            if(result.optString("kind").equals("playback")){
                                if(recovery!=null){
                                    recovery.diagnosticJob=jobId;
                                    logProgramLive(recovery,"resolved","");
                                }
                                String resolvedTitle=result.optString("title");
                                if(recovery!=null&&!recovery.acceptTitle(resolvedTitle)){
                                    retryProgramLive(recovery,"EVENT_CHANGED");return;
                                }
                                try{JSONObject media=new JSONObject(item.toString());media.put("url",result.getString("url"));media.put("mime",result.optString("mime"));if(item.optBoolean("isLive"))media.put("resolvedLiveTitle",resolvedTitle);media.put("headers",result.optJSONObject("headers"));media.put("subtitles",result.optJSONArray("subtitles"));media.put("drm",result.optJSONObject("drm"));media.put("isPlugin",false);media.put("resumeSource",PlaybackHistory.source(item));if(item.optString("addonId").equals("plugin.video.nikod.toonitalia")){JSONObject next=PlaybackHistory.next(item,items);if(next!=null)media.put("nextEpisode",next);}if(item.has("resumeAt"))media.put("resumeAt",item.getLong("resumeAt"));play(media,recovery);}catch(Exception e){if(recovery!=null)retryProgramLive(recovery,"INVALID_PLAYBACK");else{showError(e.getMessage());home();}}
                            }else{
                                if(recovery!=null){retryProgramLive(recovery,"NO_PLAYBACK");return;}
                                if(isRoot){history.clear();titles.clear();historySections.clear();}else{pushHistory();}
                                items=result.optJSONArray("items");if(items==null)items=new JSONArray();
                                if(item.optString("addonId").contains("toonitalia")&&item.optString("action").equals("title")){
                                    toonArtwork.hydrate(item);
                                    for(int n=0;n<items.length();n++){JSONObject episode=items.optJSONObject(n);if(episode==null||!episode.optString("addonId").contains("toonitalia"))continue;
                                        try{for(String field:new String[]{"art","backdrop"})if(episode.optString(field).isEmpty()&&!item.optString(field).isEmpty())episode.put(field,item.getString(field));if(episode.optString("thumb").isEmpty())episode.put("thumb",item.optString("backdrop",item.optString("art")));}catch(Exception ignored){}
                                    }
                                }
                                catalogTitle=isRoot?"Stream4me":item.optString("title","Stream4me");if(isRoot)addonRoot=items;section=isRoot?"Scopri":item.optString("addonId").equals("plugin.video.nikod.programfeed")?"Dirette":"Catalogo";focusItem="";home();
                            }
                        });return;
                    }else if(phase.equals("error"))throw new IOException(state.optString("error","Errore addon"));
                    else if(phase.equals("cancelled")){runOnUiThread(()->{if(generation==request){currentJob="";dismissDialog();if(recovery!=null)retryProgramLive(recovery,"ADDON_CANCELLED");else home();}});return;}
                    Thread.sleep(600);
                }
                if(recovery==null)cancelRemote(job);
                if(alive&&generation==request)throw new IOException("L’addon ha impiegato troppo tempo. Riprova o scegli un’altra sorgente.");
            }catch(Exception e){
                if(recovery!=null)cancelRemote(job);
                String failedJob=job;
                final String message=e.getMessage();runOnUiThread(()->{if(alive&&generation==request){currentJob="";dismissDialog();if(recovery!=null){recovery.diagnosticJob=failedJob;retryProgramLive(recovery,resolutionReason(e));return;}home();if(item.optString("addonId").equals("plugin.video.nikod.toonitalia")&&item.optBoolean("isPlayable"))toonFailure(item,message);else showError(message);}});
            }
        });
    }
    void dismissDialog(){if(activeDialog!=null){activeDialog.setOnCancelListener(null);activeDialog.dismiss();activeDialog=null;}}
    void showRemoteDialog(String job,JSONObject dialog,long request){
        dismissDialog();String type=dialog.optString("type"),id=dialog.optString("id");
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(dialog.optString("title","Stream4me"));
        String message=dialog.optString("message");if(!message.isEmpty())b.setMessage(message);
        if(type.equals("input")){
            EditText input=new EditText(this);input.setSingleLine(true);input.setText(dialog.optString("default"));if(dialog.optBoolean("hidden"))input.setInputType(129);b.setView(input);
            b.setPositiveButton("Conferma",(d,w)->answer(job,id,input.getText().toString(),false));
            b.setNegativeButton("Annulla",(d,w)->answer(job,id,null,true));
        }else if(type.equals("select")||type.equals("multiselect")){
            JSONArray values=dialog.optJSONArray("options");String[] labels=new String[values==null?0:values.length()];for(int i=0;i<labels.length;i++)labels[i]=values.optString(i);
            if(type.equals("multiselect")){
                boolean[] checked=new boolean[labels.length];b.setMultiChoiceItems(labels,checked,(d,i,on)->checked[i]=on);b.setPositiveButton("Conferma",(d,w)->{JSONArray choices=new JSONArray();for(int i=0;i<checked.length;i++)if(checked[i])choices.put(i);answer(job,id,choices,false);});
            }else b.setItems(labels,(d,index)->answer(job,id,index,false));
            b.setNegativeButton("Annulla",(d,w)->answer(job,id,null,true));
        }else{
            b.setPositiveButton(type.equals("yesno")?"Sì":"OK",(d,w)->answer(job,id,true,false));
            if(type.equals("yesno"))b.setNegativeButton("No",(d,w)->answer(job,id,false,false));
        }
        b.setOnCancelListener(d->answer(job,id,null,true));activeDialog=b.create();activeDialog.show();
    }
    void answer(String job,String id,Object value,boolean cancelled){
        worker.execute(()->{try{api("/v1/jobs/"+job+"/answer",new JSONObject().put("id",id).put("value",value==null?JSONObject.NULL:value).put("cancelled",cancelled));}catch(Exception e){runOnUiThread(()->{if(alive)showError("Risposta non inviata. Verifica il collegamento alla VPS.");});}});
    }
    void cancelRemote(String job){if(job.isEmpty())return;try{api("/v1/jobs/"+job+"/cancel",new JSONObject().put("cancel",true));}catch(Exception ignored){}}
    void cancelJob(){generation++;String job=currentJob;currentJob="";dismissDialog();if(!job.isEmpty())worker.execute(()->cancelRemote(job));}
    void showError(String message){new AlertDialog.Builder(this).setTitle("Operazione non riuscita").setMessage(message==null?"Riprova dal catalogo.":message).setPositiveButton("OK",null).show();}
    void rememberDiscover(){if(section.equals("Scopri")&&discoverScroll!=null)discoverScrollY=discoverScroll.getScrollY();}
    void pushHistory(){rememberDiscover();history.push(items);titles.push(catalogTitle);historySections.push(section);}
    void previous(){if(!history.isEmpty()){items=history.pop();catalogTitle=titles.pop();section=historySections.isEmpty()?"Catalogo":historySections.pop();}focusItem="";home();}

    android.content.SharedPreferences historyPreferences(){return library==null?prefs:library.preferences();}
    JSONArray playbackHistory(){try{return new JSONArray(historyPreferences().getString("playbackHistory","[]"));}catch(Exception e){return new JSONArray();}}
    long resumePosition(JSONObject source){if(source==null)return 0;JSONObject entry=PlaybackHistory.find(playbackHistory(),source);return entry==null||entry.optBoolean("completed")?0:entry.optLong("position");}
    void savePlayback(boolean durable){
        if(social!=null&&player!=null&&player.getPlaybackState()==Player.STATE_ENDED)social.finish(true);
        if(player==null||playingSource==null||playingSource.optBoolean("isLive")||!playingStarted||player.getDuration()<=0||player.isCurrentMediaItemLive())return;
        try{JSONArray updated=PlaybackHistory.update(playbackHistory(),playingSource,player.getCurrentPosition(),player.getDuration(),episodeCompleted||player.getPlaybackState()==Player.STATE_ENDED,System.currentTimeMillis());android.content.SharedPreferences.Editor edit=historyPreferences().edit().putString("playbackHistory",updated.toString());if(durable)edit.commit();else edit.apply();if(library!=null)library.capture(updated.getJSONObject(0),durable);lastProgressSave=System.currentTimeMillis();}catch(Exception ignored){}
    }
    void chooseEpisode(JSONObject source){
        long position=resumePosition(source);if(position<=0){resumeSource(source,0);return;}
        new AlertDialog.Builder(this).setTitle(source.optString("episodeName",source.optString("title")))
            .setMessage("Vuoi continuare da "+time(position)+"?")
            .setPositiveButton("Riprendi",(d,w)->resumeSource(source,position))
            .setNeutralButton("Dall’inizio",(d,w)->resumeSource(source,0)).setNegativeButton("Annulla",null).show();
    }
    void resumeSource(JSONObject source,long position){
        try{JSONObject request=new JSONObject(source.toString()).put("resumeAt",position);if(!request.optString("scAction").isEmpty())scCatalog(request);else if(request.optString("url").startsWith("plugin://")||request.optString("url").startsWith("/v1/route/"))action(request);else play(request);}catch(Exception e){showError("Non riesco a riaprire questo titolo.");}
    }
    void startNext(JSONObject next){
        if(together.next(next))return;
        if(next==null)return;savePlayback(true);
        try{JSONObject fresh=PlaybackHistory.source(next).put("resumeAt",0);android.util.Log.i("NicoStreamPlayback","NEXT_EPISODE id="+fresh.optLong("scEpisodeId"));resumeSource(fresh,0);JSONArray queued=PlaybackHistory.update(playbackHistory(),fresh,0,0,false,System.currentTimeMillis());historyPreferences().edit().putString("playbackHistory",queued.toString()).apply();if(library!=null)library.capture(queued.getJSONObject(0),true);}catch(Exception e){home();showError("La puntata successiva non è disponibile.");}
    }
    void confirmRemoveContinue(JSONObject source,View card,View block){
        String title=source.optString("seriesTitle",source.optString("title"));
        new AlertDialog.Builder(this).setTitle("Rimuovere da Continua a guardare?")
            .setMessage(title+" non comparirà più in questa riga. Il punto di ripresa sarà conservato.")
            .setNegativeButton("Annulla",null).setPositiveButton("Rimuovi",(dialog,which)->{
                Set<String> hidden=new java.util.HashSet<>(historyPreferences().getStringSet("hiddenContinueGroups",java.util.Collections.emptySet()));hidden.add(PlaybackHistory.group(source));historyPreferences().edit().putStringSet("hiddenContinueGroups",hidden).apply();if(library!=null)library.visibility(source,true);
                if(card.getParent() instanceof LinearLayout){
                    LinearLayout shelf=(LinearLayout)card.getParent();int index=shelf.indexOfChild(card);
                    if(shelf.getChildCount()>1){View neighbor=shelf.getChildAt(index+1<shelf.getChildCount()?index+1:index-1);shelf.removeView(card);neighbor.requestFocus();neighbor.post(()->{if(neighbor.isAttachedToWindow())neighbor.requestFocus();});}
                    else{tvFocus.move(root,card,KeyEvent.KEYCODE_DPAD_DOWN);if(block.getParent() instanceof ViewGroup)((ViewGroup)block.getParent()).removeView(block);}
                    rememberDiscover();
                }
            }).show();
    }
    void continueShelf(){
        JSONArray entries=new JSONArray();Set<String> hidden=historyPreferences().getStringSet("hiddenContinueGroups",java.util.Collections.emptySet());JSONArray continuing=PlaybackHistory.continuing(playbackHistory());for(int n=0;n<continuing.length();n++){JSONObject entry=continuing.optJSONObject(n);if(entry!=null&&entry.optJSONObject("source")!=null&&!hidden.contains(PlaybackHistory.group(entry.optJSONObject("source"))))entries.put(entry);}if(entries.length()==0)return;
        LinearLayout block=col();body.addView(block);block.addView(title("Continua a guardare",22));space(block,8);HorizontalScrollView scroll=tvShelf();scroll.setHorizontalScrollBarEnabled(false);LinearLayout shelf=new LinearLayout(this);shelf.setClipChildren(false);shelf.setClipToPadding(false);
        for(int i=0;i<entries.length();i++){
            JSONObject entry=entries.optJSONObject(i),source=entry.optJSONObject("source");if(source==null)continue;long position=entry.optLong("position"),duration=entry.optLong("duration");
            LinearLayout card=col();card.setPadding(dp(10),dp(10),dp(10),dp(10));card.setBackground(focus());card.setFocusable(true);card.setClickable(true);card.setContentDescription("Riprendi "+source.optString("title"));card.setOnClickListener(v->resumeSource(source,position));card.setOnLongClickListener(v->{confirmRemoveContinue(source,card,block);return true;});
            String image=source.optString("thumb");if(image.isEmpty())image=source.optString("art");
            FrameLayout thumbnail=new FrameLayout(this);thumbnail.setBackground(bg(PANEL,8));thumbnail.setClipToOutline(true);thumbnail.addView(artwork(image,-1,135),new FrameLayout.LayoutParams(-1,-1));
            TextView play=text("▶",13,WHITE);play.setGravity(Gravity.CENTER);play.setBackground(bg(Color.argb(195,9,17,24),18));FrameLayout.LayoutParams playParams=new FrameLayout.LayoutParams(dp(34),dp(34),Gravity.BOTTOM|Gravity.RIGHT);playParams.rightMargin=dp(10);playParams.bottomMargin=dp(10);thumbnail.addView(play,playParams);thumbnail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);card.addView(thumbnail,new LinearLayout.LayoutParams(-1,dp(135)));space(card,6);
            String continuingTitle=source.optString("seriesTitle");if(continuingTitle.isEmpty())continuingTitle=source.optString("title");TextView name=title(continuingTitle,15);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(name,new LinearLayout.LayoutParams(-1,dp(28)));
            String episode=source.optInt("episodeNumber")>0?"Stagione "+source.optInt("seasonNumber")+" · Episodio "+source.optInt("episodeNumber"):"Riproduzione in corso";TextView metadata=text(episode,11,MUTED);metadata.setSingleLine(true);metadata.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(metadata,new LinearLayout.LayoutParams(-1,dp(23)));space(card,5);
            ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.argb(38,255,255,255)));progress.setMax(1000);progress.setProgress(duration>0?(int)(position*1000/duration):0);card.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
            TextView resume=text(position>0?"Riprendi da "+time(position):"Guarda ora",11,MINT);resume.setSingleLine(true);card.addView(resume,new LinearLayout.LayoutParams(-1,dp(24)));
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(260),dp(248));cp.setMargins(0,0,dp(14),0);shelf.addView(card,cp);
        }scroll.addView(shelf);block.addView(scroll);space(block,20);
    }
    final java.util.concurrent.ExecutorService diagnosticsWorker=new java.util.concurrent.ThreadPoolExecutor(
        1,1,0,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(32),
        new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    String resolutionReason(Exception error){
        String message=error.getMessage();
        return error instanceof java.net.SocketTimeoutException
            || message!=null&&message.toLowerCase(Locale.ROOT).contains("timed out")?"RESOLVE_TIMEOUT":"RESOLVE_FAILED";
    }
    void logProgramLive(ProgramLiveRecovery recovery,String event,String reason){
        if(recovery==null||!prefs.getBoolean("sharePlaybackDiagnostics",false))return;
        try{
            long elapsed=Math.max(0,android.os.SystemClock.elapsedRealtime()-recovery.diagnosticStart);
            JSONObject payload=new JSONObject().put("session",recovery.diagnosticSession).put("event",event)
                .put("reason",reason).put("attempt",recovery.attempts).put("elapsedMs",Math.min(elapsed,86400000))
                .put("version",BuildConfig.VERSION_NAME).put("sdk",Build.VERSION.SDK_INT).put("job",recovery.diagnosticJob);
            diagnosticsWorker.execute(()->{
                if(!prefs.getBoolean("sharePlaybackDiagnostics",false))return;
                try{api("/v1/diagnostics/playback",payload,4000);}catch(Exception ignored){}
            });
        }catch(JSONException ignored){}
    }
    ProgramLiveRecovery liveRecovery;
    void retryProgramLive(ProgramLiveRecovery recovery,String reason){
        if(liveRecovery!=recovery||recovery.pending)return;
        int delay=recovery.nextDelay();
        android.util.Log.i("NicoStreamPlayback","PROGRAM_LIVE "+reason+" attempt="+recovery.attempts);
        logProgramLive(recovery,delay<0?"failed":"retry",reason);
        if(delay<0){
            home();
            new AlertDialog.Builder(this).setTitle("Diretta interrotta")
                .setMessage("Non sono riuscito a riconnettermi alla stessa diretta.")
                .setPositiveButton("Riprova",(d,w)->action(recovery.source))
                .setNegativeButton("Catalogo",null).show();
            return;
        }
        if(player!=null){ExoPlayer interrupted=player;player=null;interrupted.release();}
        screen="loading";
        TextView status=text("Riconnessione alla diretta · "+recovery.attempts+"/3",18,WHITE);
        status.setGravity(Gravity.CENTER);
        root.removeAllViews();
        root.addView(status,new LinearLayout.LayoutParams(-1,0,1));
        View exit=button("‹ Catalogo",this::home);
        root.addView(exit);exit.requestFocus();
        recovery.pending=true;
        main.postDelayed(()->{
            if(!alive||liveRecovery!=recovery)return;
            recovery.pending=false;
            action(recovery.source,false,recovery);
        },delay);
    }
    void play(JSONObject item){play(item,null);}
    void play(JSONObject item,ProgramLiveRecovery recovery){
        if(item.optBoolean("personalLive")&&!PersonalLiveChannel.owned(item,account.uid())){liveDirectory.root();return;}
        screen="player";base();selected=item;
        JSONObject route=item.optJSONObject("resumeSource");
        if(recovery==null&&ProgramLiveRecovery.supports(route)){
            recovery=new ProgramLiveRecovery(route,item.optString("resolvedLiveTitle"));
        }
        final ProgramLiveRecovery live=recovery;
        liveRecovery=live;playingSource=item.optJSONObject("resumeSource");if(playingSource==null&&!item.optBoolean("localBrowserSession"))try{playingSource=PlaybackHistory.source(item);}catch(Exception ignored){}lastProgressSave=0;if(library!=null&&playingSource!=null)library.restoreVisible(playingSource);root.setPadding(0,0,0,0);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String url=item.optString("url");if(url.startsWith("/v1/media/"))url=server()+url;
        if(!(url.startsWith("https://")||url.startsWith("http://127.0.0.1:"))){if(live!=null){retryProgramLive(live,"INVALID_URL");return;}home();showError("Protocollo video non supportato");return;}
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);
        root.addView(frame,new LinearLayout.LayoutParams(-1,-1));
        // Composite browser-session video with its controls during the handoff and relayout.
        boolean compositeVideo=item.optBoolean("localBrowserSession")&&item.optJSONObject("drm")==null;
        final View surface=compositeVideo?new TextureView(this):new SurfaceView(this);
        frame.addView(surface,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        TextView loading=text("Caricamento di "+item.optString("title")+"…",18,WHITE);loading.setGravity(Gravity.CENTER);frame.addView(loading,new FrameLayout.LayoutParams(-1,-1));
        transport=col();transport.setPadding(dp(20),dp(10),dp(20),dp(12));transport.setBackgroundColor(Color.argb(235,9,17,24));transport.addView(title(item.optString("title"),18));
        clock=text("0:00",12,MUTED);transport.addView(clock);seek=new SeekBar(this);seek.setId(View.generateViewId());seek.setFocusable(true);seek.setContentDescription("Posizione nel video. Sinistra e destra spostano di 10 secondi.");seek.setMax(1000);transport.addView(seek);
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);
        controls.addView(button("‹ Catalogo",this::home));controls.addView(button("−10 s",()->{seekBy(-10000);}));
        pauseButton=button("Ⅱ Pausa",this::togglePlay);controls.addView(pauseButton);
        controls.addView(button("+10 s",()->{seekBy(10000);}));controls.addView(button("Audio / CC",this::tracks));if(item.optJSONObject("nextEpisode")!=null)controls.addView(button("Successiva ▶",()->startNext(item.optJSONObject("nextEpisode"))));if(item.optBoolean("localBrowserSession"))controls.addView(button("Player web",()->returnToSource(item)));transport.addView(controls);
        for(int n=0;n<controls.getChildCount();n++){
            View control=controls.getChildAt(n);control.setId(View.generateViewId());
            LinearLayout.LayoutParams spacing=new LinearLayout.LayoutParams(-2,-2);if(n>0)spacing.leftMargin=dp(10);control.setLayoutParams(spacing);
            if(control instanceof TextView){((TextView)control).setTextSize(14);control.setPadding(dp(14),dp(12),dp(14),dp(12));}
        }
        for(int n=0;n<controls.getChildCount();n++){
            View control=controls.getChildAt(n);control.setNextFocusLeftId(controls.getChildAt(Math.max(0,n-1)).getId());control.setNextFocusRightId(controls.getChildAt(Math.min(controls.getChildCount()-1,n+1)).getId());control.setNextFocusUpId(seek.getId());control.setNextFocusDownId(control.getId());
        }
        seek.setNextFocusDownId(pauseButton.getId());seek.setNextFocusUpId(seek.getId());
        transport.addView(text("↑ Barra temporale · ← → Scegli comando · OK Conferma",11,MUTED));
        frame.addView(transport,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        skipSegmentButton=button("",this::skipMarkedSegment);
        skipSegmentButton.setId(View.generateViewId());
        skipSegmentButton.setTextSize(14);
        skipSegmentButton.setPadding(dp(16),dp(10),dp(16),dp(10));
        skipSegmentButton.setVisibility(View.GONE);
        skipSegmentButton.setNextFocusDownId(pauseButton.getId());
        skipSegmentButton.setNextFocusUpId(seek.getId());
        FrameLayout.LayoutParams skipLayout=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.RIGHT);
        skipLayout.rightMargin=dp(24);skipLayout.bottomMargin=dp(24);
        frame.addView(skipSegmentButton,skipLayout);
        transport.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(view==transport)positionSkipSegment();
        });
        frame.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(skipSegmentButton!=null&&skipSegmentButton.getParent()==view)positionSkipSegment();
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){seeking=true;}public void onStopTrackingTouch(SeekBar s){if(player!=null&&player.getDuration()>0)player.seekTo(player.getDuration()*s.getProgress()/1000);seeking=false;showControls();}public void onProgressChanged(SeekBar s,int p,boolean user){}});
        ExoPlayer.Builder builder=new ExoPlayer.Builder(this);
        if(live!=null)builder.setLoadControl(new DefaultLoadControl.Builder()
            .setBufferDurationsMs(DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,3500)
            .build());
        if(item.optString("url").startsWith("/v1/media/")&&!prefs.getString("serverKey","").isEmpty()){
            final String endpoint=server(),key=prefs.getString("serverKey","");
            builder.setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this,()->new BrowserSessionDataSource(endpoint,key))));
        }
        if(item.optBoolean("localBrowserSession")){
            Map<String,String> captured=new HashMap<>();JSONObject h=item.optJSONObject("browserHeaders");
            if(h!=null){Iterator<String> keys=h.keys();while(keys.hasNext()){String k=keys.next();captured.put(k,h.optString(k));}}
            final String browserUa=item.optString("browserIdentity"), mediaHost=Uri.parse(url).getHost();
            builder.setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this,()->new BrowserSessionDataSource(browserUa,captured,mediaHost))));
        }
        player=builder.build();final ExoPlayer current=player;
        if(surface instanceof TextureView)player.setVideoTextureView((TextureView)surface);
        else player.setVideoSurfaceView((SurfaceView)surface);
        frame.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(player==current)sizePlaybackSurface(frame,surface,current.getVideoSize());
        });
        if(live==null&&!item.optBoolean("isLive"))introSkip=new IntroSkipSession(playingSource);
        if(live!=null)current.addAnalyticsListener(new AnalyticsListener(){
            @Override public void onLoadCompleted(EventTime time,LoadEventInfo info,MediaLoadData data){
                if(player==current&&data.dataType==C.DATA_TYPE_MEDIA&&info.bytesLoaded>0)
                    live.recordJumpMedia(info.elapsedRealtimeMs);
            }
        });
        player.addListener(new Player.Listener(){
            @Override public void onRenderedFirstFrame(){if(player!=current)return;if(!playingStarted)logProgramLive(live,"first_frame","");playingStarted=true;savePlayback(false);loading.setVisibility(View.GONE);android.util.Log.i("NicoStreamPlayback","FIRST_FRAME");}
            @Override public void onVideoSizeChanged(VideoSize size){
                frame.post(()->{if(player==current)sizePlaybackSurface(frame,surface,size);});
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){if(player==current&&playingStarted)savePlayback(false);}
            @Override public void onIsPlayingChanged(boolean isPlaying){if(player!=current)return;
                if(!isPlaying)savePlayback(true);
                else if(live!=null&&live.completeLiveJump()){
                    android.util.Log.i("NicoStreamPlayback","PROGRAM_LIVE_JUMP_RESUMED");
                    logProgramLive(live,"live_resumed","");
                }}
            @Override public void onPlaybackStateChanged(int state){if(player!=current)return;if(state==Player.STATE_ENDED){if(together.client.active()){savePlayback(true);JSONObject nextTogether=item.optJSONObject("nextEpisode");if(nextTogether!=null)together.next(nextTogether);else together.panel();return;}if(live!=null){retryProgramLive(live,"STREAM_ENDED");return;}savePlayback(true);JSONObject next=item.optJSONObject("nextEpisode");if(next!=null)startNext(next);else home();}else if(state==Player.STATE_BUFFERING)loading.setVisibility(View.VISIBLE);else if(state==Player.STATE_READY&&current.getCurrentPosition()>0)loading.setVisibility(View.GONE);}
            @Override public void onPlayerError(PlaybackException e){
                if(player!=current)return;
                if(live!=null&&e.errorCode==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                        &&current.getPlayWhenReady()&&live.beginLiveJump(android.os.SystemClock.elapsedRealtime())){
                    android.util.Log.i("NicoStreamPlayback","PROGRAM_LIVE_JUMP");
                    logProgramLive(live,"live_jump",e.getErrorCodeName());
                    current.seekToDefaultPosition();
                    current.prepare();
                    return;
                }
                if(live!=null&&ProgramLiveRecovery.retryable(e.errorCode)){
                    retryProgramLive(live,e.getErrorCodeName());return;
                }
                logProgramLive(live,"failed",e.getErrorCodeName());
                if(!item.optBoolean("personalLive"))android.util.Log.e("NicoStreamPlayback",e.getErrorCodeName(),e);
                if(item.optBoolean("personalLive")){home();new AlertDialog.Builder(MainActivity.this).setTitle("Canale non riproducibile").setMessage("La sorgente non ha accettato il video. Puoi riprovare o verificare l’indirizzo salvato.").setPositiveButton("OK",null).show();return;}
                if(item.optString("addonId").equals("plugin.video.nikod.toonitalia")){
                    JSONObject source=item.optJSONObject("resumeSource");home();toonFailure(source==null?item:source,"La sorgente non ha accettato la riproduzione. Puoi provare un altro server dell’episodio.");
                }else if(item.optBoolean("localBrowserSession")){
                    details(item);new AlertDialog.Builder(MainActivity.this).setTitle("Passaggio al player non riuscito")
                        .setMessage("La sorgente non ha accettato la riproduzione nativa. Puoi continuare nel player web della puntata.")
                        .setPositiveButton("Player web",(d,w)->returnToSource(item)).setNegativeButton("Catalogo",(d,w)->home()).show();
                }else{details(item);showError("Sorgente non riproducibile ("+e.getErrorCodeName()+"). Torna al catalogo e prova un’altra sorgente.");}
            }
        });
        surface.setOnClickListener(v->showControls());surface.setFocusable(false);
        MediaItem.Builder media=new MediaItem.Builder().setUri(url);String mime=item.optString("mime");if(!mime.isEmpty())media.setMimeType(mime);
        JSONObject drm=item.optJSONObject("drm");if(drm!=null&&drm.optString("scheme").equals("widevine")){
            if(!android.media.MediaDrm.isCryptoSchemeSupported(C.WIDEVINE_UUID)){details(item);showError("Questo emulatore non dispone di Widevine. Questa sorgente richiede un dispositivo Android compatibile.");return;}
            String license=drm.optString("licenseUrl");if(license.startsWith("/v1/license/"))license=server()+license;
            media.setDrmConfiguration(new MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID).setLicenseUri(license).setLicenseRequestHeaders(EngineAccess.sameOrigin(server(),license)?Collections.singletonMap("Authorization",EngineAccess.authorization(server(),license,prefs.getString("serverKey",""))):Collections.emptyMap()).setForceDefaultLicenseUri(true).setMultiSession(true).build());
        }
        JSONArray subs=item.optJSONArray("subtitles");if(subs!=null){ArrayList<MediaItem.SubtitleConfiguration> configs=new ArrayList<>();for(int i=0;i<subs.length();i++){String sub=subs.optString(i);if(sub.startsWith("/v1/media/"))sub=server()+sub;if(sub.startsWith("https://")||sub.startsWith("http://127.0.0.1:"))configs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub)).setMimeType(sub.contains(".vtt")?MimeTypes.TEXT_VTT:MimeTypes.APPLICATION_SUBRIP).setLabel("Sottotitoli "+(i+1)).build());}media.setSubtitleConfigurations(configs);}
        long resume=item.optBoolean("isLive")?0:item.optLong("resumeAt",resumePosition(playingSource));if(item.optBoolean("isLive"))player.setMediaItem(media.build());else player.setMediaItem(media.build(),Math.max(0,resume));if(resume>0)android.util.Log.i("NicoStreamPlayback","RESUME_REQUEST_MS="+resume);player.prepare();if(together.client.active())together.attach(player,frame);else player.play();showControls();pauseButton.requestFocus();
        final boolean[] playbackVerified={false};
        Runnable tick=new Runnable(){public void run(){if(!alive||player!=current)return;long duration=current.getDuration(),pos=current.getCurrentPosition();updateSkipSegment();long now=android.os.SystemClock.elapsedRealtime();if(live!=null&&current.getPlayWhenReady()&&live.liveJumpTimedOut(now)){retryProgramLive(live,"LIVE_JUMP_TIMEOUT");return;}if(live!=null&&live.update(now,current.isPlaying(),current.getPlayWhenReady()&&current.getPlaybackState()==Player.STATE_BUFFERING)){retryProgramLive(live,"BUFFER_TIMEOUT");return;}if(playingStarted&&System.currentTimeMillis()-lastProgressSave>=5000)savePlayback(false);if(playingStarted&&current.getVideoFormat()!=null&&pos>=5000&&!playbackVerified[0]){playbackVerified[0]=true;android.util.Log.i("NicoStreamPlayback","PROGRESS_MS="+pos+" VIDEO="+(current.getVideoFormat()!=null)+" AUDIO="+(current.getAudioFormat()!=null));}clock.setText(time(pos)+(duration>0?" / "+time(duration):" · DIRETTA"));if(duration>0&&!seeking)seek.setProgress((int)(pos*1000/duration));pauseButton.setText(current.isPlaying()?"Ⅱ Pausa":"▶ Riprendi");if(System.currentTimeMillis()>controlUntil&&current.isPlaying()&&!seeking&&!seek.hasFocus()){
            transport.setVisibility(View.GONE);positionSkipSegment();
        }main.postDelayed(this,500);}};main.post(tick);
        main.postDelayed(()->{if(live==null&&alive&&player==current&&current.getPlaybackState()==Player.STATE_BUFFERING&&current.getCurrentPosition()==0){details(item);showError("La sorgente non risponde. Prova un’altra sorgente dal catalogo.");}},45000);
    }
    void sizePlaybackSurface(FrameLayout frame,View surface,VideoSize size){
        if(size.width<=0||size.height<=0||frame.getWidth()<=0||frame.getHeight()<=0)return;
        float aspect=(float)size.width*size.pixelWidthHeightRatio/size.height;
        if(!Float.isFinite(aspect)||aspect<=0)return;
        int width=Math.min(frame.getWidth(),Math.round(frame.getHeight()*aspect));
        int height=Math.min(frame.getHeight(),Math.round(width/aspect));
        if(width<=0||height<=0)return;
        FrameLayout.LayoutParams layout=(FrameLayout.LayoutParams)surface.getLayoutParams();
        if(layout.width==width&&layout.height==height)return;
        surface.setLayoutParams(new FrameLayout.LayoutParams(width,height,Gravity.CENTER));
    }
    String time(long ms){long s=Math.max(0,ms/1000);return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    void togglePlay(){if(player!=null){if(player.isPlaying())player.pause();else player.play();showControls();}}
    void seekBy(long delta){
        if(player==null)return;long target=Math.max(0,player.getCurrentPosition()+delta),duration=player.getDuration();if(duration>0)target=Math.min(target,duration);player.seekTo(target);showControls();
    }
    void updateSkipSegment(){
        if(player==null||introSkip==null||skipSegmentButton==null)return;
        IntroTimestamps.Segment segment=introSkip.update(player.getCurrentPosition(),player.getDuration(),
                player.isCurrentMediaItemSeekable()&&!player.isCurrentMediaItemLive());
        if(segment!=null){
            boolean appeared=skipSegmentButton.getVisibility()!=View.VISIBLE||skipSegmentButton.getTag()!=segment;
            skipSegmentButton.setTag(segment);
            skipSegmentButton.setText(segment.label(selected!=null&&selected.optJSONObject("nextEpisode")!=null));
            skipSegmentButton.setVisibility(View.VISIBLE);
            positionSkipSegment();
            pauseButton.setNextFocusUpId(skipSegmentButton.getId());
            boolean television=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_TYPE_MASK)
                    ==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
            if(appeared&&television)skipSegmentButton.requestFocus();
        }else{
            if(skipSegmentButton.hasFocus()){showControls();pauseButton.requestFocus();}
            skipSegmentButton.setVisibility(View.GONE);
            skipSegmentButton.setTag(null);
            pauseButton.setNextFocusUpId(seek.getId());
        }
    }
    void positionSkipSegment(){
        if(skipSegmentButton==null||transport==null)return;
        FrameLayout.LayoutParams layout=(FrameLayout.LayoutParams)skipSegmentButton.getLayoutParams();
        int bottom=dp(24)+(transport.getVisibility()==View.VISIBLE?transport.getHeight():0);
        if(layout.bottomMargin!=bottom){
            layout.bottomMargin=bottom;
            skipSegmentButton.setLayoutParams(layout);
        }
    }
    void skipMarkedSegment(){
        if(player==null||introSkip==null||!player.isCurrentMediaItemSeekable()||player.isCurrentMediaItemLive())return;
        IntroTimestamps.Segment segment=introSkip.update(player.getCurrentPosition(),player.getDuration(),true);
        if(segment==null)return;
        JSONObject next=selected==null?null:selected.optJSONObject("nextEpisode");
        if(segment.kind.equals("credits")&&next!=null){
            episodeCompleted=true;
            startNext(next);
        }else{
            seekBy(segment.endMs-player.getCurrentPosition());
            updateSkipSegment();
        }
    }
    void showControls(){
        if(transport==null)return;
        boolean hidden=transport.getVisibility()!=View.VISIBLE;
        transport.setVisibility(View.VISIBLE);positionSkipSegment();controlUntil=System.currentTimeMillis()+6000;
        if(hidden){
            if(skipSegmentButton!=null&&skipSegmentButton.getVisibility()==View.VISIBLE)skipSegmentButton.requestFocus();
            else if(pauseButton!=null)pauseButton.requestFocus();
        }
    }
    void tracks(){
        if(player==null)return;showControls();Tracks all=player.getCurrentTracks();ArrayList<String> labels=new ArrayList<>();ArrayList<Runnable> actions=new ArrayList<>();
        labels.add("Disattiva sottotitoli");actions.add(()->player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build()));
        for(Tracks.Group group:all.getGroups()){
            if(group.getType()!=C.TRACK_TYPE_AUDIO&&group.getType()!=C.TRACK_TYPE_TEXT)continue;
            for(int i=0;i<group.length;i++){if(!group.isTrackSupported(i))continue;final int index=i;Format f=group.getTrackFormat(i);labels.add((group.getType()==C.TRACK_TYPE_AUDIO?"Audio: ":"CC: ")+(f.label!=null?f.label:f.language!=null?f.language:"Traccia "+(i+1)));actions.add(()->player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(group.getType(),false).setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),index)).build()));}
        }
        new AlertDialog.Builder(this).setTitle("Audio e sottotitoli").setItems(labels.toArray(new String[0]),(d,i)->{if(player!=null)actions.get(i).run();}).setNegativeButton("Chiudi",null).show();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(e.getKeyCode()==KeyEvent.KEYCODE_BACK&&screen.equals("home")&&getWindow().getDecorView().hasWindowFocus()){
            if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled())onBackPressed();
            return true;
        }
        if(opening!=null&&opening.visible()){if(e.getAction()==KeyEvent.ACTION_DOWN)opening.dismiss();return true;}
        if(screen.equals("search")&&e.getAction()==KeyEvent.ACTION_DOWN&&getWindow().getDecorView().hasWindowFocus()){
            if(searchScreen!=null&&searchScreen.move(getCurrentFocus(),e.getKeyCode()))return true;
            if(searchScreen!=null&&searchScreen.hasFocusWithin(nav)&&tvFocus.move(root,getCurrentFocus(),e.getKeyCode()))return true;
        }
        if(screen.equals("home")&&seriesScreen!=null&&e.getAction()==KeyEvent.ACTION_DOWN&&getWindow().getDecorView().hasWindowFocus()){
            if(seriesScreen.move(getCurrentFocus(),e.getKeyCode()))return true;
            if(seriesScreen.within(nav,getCurrentFocus())&&tvFocus.move(root,getCurrentFocus(),e.getKeyCode()))return true;
        }else if(screen.equals("home")&&e.getAction()==KeyEvent.ACTION_DOWN&&getWindow().getDecorView().hasWindowFocus()&&tvFocus.move(root,getCurrentFocus(),e.getKeyCode()))return true;
        if(screen.equals("home")&&e.getAction()==KeyEvent.ACTION_DOWN&&e.getKeyCode()==KeyEvent.KEYCODE_MENU){View focused=getCurrentFocus();if(focused!=null&&focused.getTag() instanceof JSONObject){JSONObject item=(JSONObject)focused.getTag();if(item.optString("addonId").equals("plugin.video.nikod.toonitalia")){toonActions(item);return true;}}}
        if(screen.equals("player")&&player!=null){
            int key=e.getKeyCode();
            // A key that only reveals controls must not activate the newly focused button on key-up/repeat.
            if(key==revealKey){if(e.getAction()==KeyEvent.ACTION_UP)revealKey=KeyEvent.KEYCODE_UNKNOWN;return true;}
            if(e.getAction()==KeyEvent.ACTION_DOWN){
                if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE){if(e.getRepeatCount()==0)togglePlay();return true;}
                if(key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD||key==KeyEvent.KEYCODE_MEDIA_REWIND){seekBy(key==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD?10000:-10000);return true;}
                boolean horizontal=key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT;
                boolean navigation=horizontal||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER;
                if(navigation&&transport!=null&&transport.getVisibility()!=View.VISIBLE
                        &&(skipSegmentButton==null||!skipSegmentButton.hasFocus())){showControls();revealKey=key;return true;}
                if(navigation)showControls();
                if(horizontal&&seek!=null&&seek.hasFocus()){seekBy(key==KeyEvent.KEYCODE_DPAD_RIGHT?10000:-10000);return true;}
                if(seek!=null&&seek.hasFocus()&&(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER)){
                    if(e.getRepeatCount()==0)pauseButton.requestFocus();revealKey=key;return true;
                }
                // Visible buttons use Android's normal focus navigation and OK activation.
            }
        }
        return super.dispatchKeyEvent(e);
    }
    boolean sourceHost(String host){
        if(host==null)return false;
        return host.toLowerCase(Locale.ROOT).matches("(?:www\\.)?streaming-?community[a-z0-9-]*\\.[a-z]{2,}") || host.equals("vixsrc.to") || host.equals("vixcloud.co") || host.equals("vixcloud.cc");
    }
    void openSourcePage(JSONObject item){openSourcePage(item,false);}
    void openSourcePage(JSONObject item,boolean automatic){withSourceIndex(()->openSourcePageResolved(currentSource(item),automatic));}
    void openSourcePageResolved(JSONObject item,boolean automatic){
        final boolean personal=item.optBoolean("personalLive");
        if(personal&&!PersonalLiveChannel.owned(item,account.uid())){liveDirectory.root();return;}
        Uri uri=Uri.parse(item.optString("url"));
        if(!"https".equals(uri.getScheme())||!(personal?PersonalLiveChannel.validAddress(uri.toString()):sourceHost(uri.getHost()))){showError("Pagina sorgente non consentita");return;}
        browserMediaCandidate=null;browserPage=uri.toString();
        screen="web";base();selected=item;automaticEpisode=automatic?item:null;root.setPadding(dp(14),dp(10),dp(14),dp(8));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(button("‹ Catalogo",this::home));
        TextView label=text("Pagina sorgente · sessione sul dispositivo",14,MUTED);bar.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        nativePlayerButton=button("Player dell’app",()->{if(browserMediaCandidate!=null)play(browserMediaCandidate);});
        nativePlayerButton.setEnabled(false);nativePlayerButton.setAlpha(.45f);bar.addView(nativePlayerButton);
        bar.addView(button("Ricarica",()->{if(personal)openSourcePageResolved(item,false);else refreshSourceIndex(true,()->openSourcePage(currentSource(item),automatic));}));root.addView(bar);
        webFrame=new FrameLayout(this);root.addView(webFrame,new LinearLayout.LayoutParams(-1,0,1));
        try{browser=new WebView(this);}catch(Exception e){home();showError("Il componente browser Android non è disponibile su questo dispositivo.");return;}
        browser.setBackgroundColor(BG);webFrame.addView(browser,new FrameLayout.LayoutParams(-1,-1));
        WebSettings settings=browser.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(!automatic);
        browserIdentity=settings.getUserAgentString();
        final WebView sourceBrowser=browser;
        final boolean streamingCommunitySession=!personal&&uri.getHost()!=null&&uri.getHost().toLowerCase(Locale.ROOT).matches("(?:www\\.)?streaming-?community[a-z0-9-]*\\.[a-z]{2,}");
        browser.setWebViewClient(new WebViewClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                observeSourceRequest(sourceBrowser,request,streamingCommunitySession,personal?item:null);return null;
            }
            @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap icon){
                browserPage=url;browserMediaCandidate=null;nativePlayerButton.setEnabled(false);nativePlayerButton.setAlpha(.45f);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                if(!request.isForMainFrame())return false;
                Uri target=request.getUrl();return !"https".equals(target.getScheme())||!(personal?PersonalLiveChannel.validAddress(target.toString()):sourceHost(target.getHost()));
            }
            @Override public void onPageFinished(WebView view,String url){
                label.setText("Pagina sorgente · "+Uri.parse(url).getHost());
                Uri pageUri=Uri.parse(url);String path=pageUri.getPath()==null?"":pageUri.getPath();
                if(!personal)android.util.Log.i("NicoStreamPlayback","SC_PAGE path="+path+" title="+view.getTitle());
                if(streamingCommunitySession&&(path.contains("/watch")||path.contains("/iframe/")))prefs.edit().putString("scLastPage",url).apply();
            }
            @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse response){if(request.isForMainFrame())label.setText("Il sito risponde HTTP "+response.getStatusCode());}
        });
        try{ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest request){
                observeSourceRequest(sourceBrowser,request,streamingCommunitySession,personal?item:null);return null;
            }
        });}catch(RuntimeException ignored){}
        browser.setWebChromeClient(new WebChromeClient(){
            @Override public void onShowCustomView(View view,CustomViewCallback callback){
                if(automatic||webCustomView!=null){callback.onCustomViewHidden();return;}
                webCustomView=view;webCustomCallback=callback;browser.setVisibility(View.GONE);bar.setVisibility(View.GONE);webFrame.addView(view,new FrameLayout.LayoutParams(-1,-1));
            }
            @Override public void onHideCustomView(){closeWebFullscreen();bar.setVisibility(View.VISIBLE);}
            @Override public void onPermissionRequest(PermissionRequest request){request.deny();}
        });
        if(automatic){
            // Normal browser loading continues behind an opaque native loading panel.
            bar.setVisibility(View.GONE);LinearLayout loading=col();loading.setBackgroundColor(BG);loading.setGravity(Gravity.CENTER);loading.addView(title(item.optString("title"),24));loading.addView(text("Avvio della puntata…",18,MUTED));loading.addView(new ProgressBar(this));loading.addView(button("Annulla",this::home));webFrame.addView(loading,new FrameLayout.LayoutParams(-1,-1));
            main.postDelayed(()->{if(browser!=sourceBrowser||automaticEpisode!=item)return;home();new AlertDialog.Builder(this).setTitle("La puntata richiede un passaggio sul sito").setMessage("Puoi aprire la pagina della puntata per continuare.").setPositiveButton("Apri pagina",(d,w)->openSourcePage(item)).setNegativeButton("Catalogo",null).show();},30000);
        }
        browser.loadUrl(uri.toString());if(!automatic)browser.requestFocus();
    }
    void observeSourceRequest(WebView sourceView,WebResourceRequest request,boolean scSession,JSONObject personalSource){
                Uri mediaUri=request.getUrl();String path=mediaUri.getPath()==null?"":mediaUri.getPath().toLowerCase(Locale.ROOT);
                String host=mediaUri.getHost()==null?"":mediaUri.getHost().toLowerCase(Locale.ROOT);
                boolean videoHost=host.equals("vixsrc.to")||host.endsWith(".vixsrc.to")||host.equals("vixcloud.co")||host.endsWith(".vixcloud.co")||host.equals("vixcloud.cc")||host.endsWith(".vixcloud.cc");
                String referringHost="";
                for(Map.Entry<String,String> h:request.getRequestHeaders().entrySet())if(h.getKey().equalsIgnoreCase("Referer"))referringHost=Uri.parse(h.getValue()).getHost();
                boolean observedMedia=path.endsWith(".m3u8")||path.endsWith(".mpd")||path.endsWith(".mp4")||path.contains("/playlist/");
                if(scSession&&observedMedia)android.util.Log.i("NicoStreamPlayback","SC_BROWSER_MEDIA host="+host+" refererHost="+referringHost);
                videoHost=videoHost||sourceHost(referringHost);
                if(((scSession&&videoHost)||(personalSource!=null&&PersonalLiveChannel.validAddress(mediaUri.toString())))&&"https".equals(mediaUri.getScheme())&&"GET".equals(request.getMethod())&&(path.endsWith(".m3u8")||path.endsWith(".mpd")||path.endsWith(".mp4")||path.contains("/playlist/"))){
                    final Map<String,String> headers=new HashMap<>(request.getRequestHeaders());
                    main.post(()->{
                        if(browser!=sourceView||!screen.equals("web")||browserMediaCandidate!=null||personalSource!=null&&!PersonalLiveChannel.owned(personalSource,account.uid()))return;
                        try{
                            JSONObject candidate=personalSource==null?new JSONObject():new JSONObject(personalSource.toString());if(personalSource==null)candidate.put("id","sc-local");candidate.put("url",mediaUri.toString());
                            if(personalSource==null){candidate.put("title",automaticEpisode!=null?automaticEpisode.optString("title"):sourceView.getTitle()==null?catalogTitle:sourceView.getTitle());candidate.put("tag","STREAMINGCOMMUNITY · PLAYER NATIVO");}
                            candidate.put("localBrowserSession",true);candidate.put("browserHeaders",new JSONObject(headers));candidate.put("browserIdentity",browserIdentity);
                            candidate.put("webSource",sourceView.getUrl());candidate.put("mime",(path.endsWith(".m3u8")||path.contains("/playlist/"))?MimeTypes.APPLICATION_M3U8:path.endsWith(".mpd")?MimeTypes.APPLICATION_MPD:MimeTypes.VIDEO_MP4);
                            if(automaticEpisode!=null){candidate.put("resumeSource",PlaybackHistory.source(automaticEpisode));candidate.put("resumeAt",automaticEpisode.optLong("resumeAt",resumePosition(automaticEpisode)));if(automaticEpisode.optJSONObject("nextEpisode")!=null)candidate.put("nextEpisode",automaticEpisode.getJSONObject("nextEpisode"));}
                            browserMediaCandidate=candidate;nativePlayerButton.setEnabled(true);nativePlayerButton.setAlpha(1f);nativePlayerButton.setText("▶ Player dell’app");
                            if(personalSource==null)android.util.Log.i("NicoStreamPlayback","SC_LOCAL_MEDIA_AVAILABLE host="+host+" type="+candidate.optString("mime"));
                            if(automaticEpisode!=null){android.util.Log.i("NicoStreamPlayback","SC_AUTO_NATIVE episode="+automaticEpisode.optLong("scEpisodeId"));automaticEpisode=null;play(candidate);}
                        }catch(Exception ignored){}
                    });
                }
    }
    void returnToSource(JSONObject media){
        try{JSONObject page=media.optBoolean("personalLive")?new JSONObject(media.toString()):new JSONObject();page.put("url",media.optString("webSource"));page.put("title",media.optString("title"));page.put("isWeb",true);if(page.optBoolean("personalLive"))openSourcePageResolved(page,false);else openSourcePage(page);}catch(Exception e){home();}
    }
    void closeWebFullscreen(){
        if(webCustomView!=null&&webFrame!=null){webFrame.removeView(webCustomView);webCustomView=null;}
        if(browser!=null)browser.setVisibility(View.VISIBLE);
        if(webCustomCallback!=null){webCustomCallback.onCustomViewHidden();webCustomCallback=null;}
        if(root!=null&&root.getChildCount()>0)root.getChildAt(0).setVisibility(View.VISIBLE);
    }
    void settings(){screen="settings";base();addNavigation("Impostazioni");root.addView(new SettingsScreen(this).view,new LinearLayout.LayoutParams(-1,0,1));}
    void editEngineAccess(){
        EditText key=new EditText(this);key.setSingleLine(true);key.setInputType(129);key.setSaveEnabled(false);key.setHint("Chiave privata NicoFlix");key.setText(prefs.getString("serverKey",""));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Accesso al dispositivo").setView(key).setPositiveButton("Salva",null).setNegativeButton("Annulla",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String value=key.getText().toString().trim();if(!value.matches("[a-f0-9]{64}")){key.setError("La chiave deve contenere 64 caratteri esadecimali");return;}prefs.edit().putString("serverKey",value).apply();dialog.dismiss();refreshSourceIndex(true,null);home();}));dialog.show();
    }

    void backFromDiscover(){
        View first=nav==null||nav.getChildCount()==0?null:nav.getChildAt(0);
        boolean atStart=first!=null&&first.hasFocus()&&(discoverScroll==null||discoverScroll.getScrollY()==0);
        if(!atStart){
            discoverScrollY=0;focusItem="";
            if(first!=null)first.requestFocus();
            if(discoverScroll!=null)discoverScroll.scrollTo(0,0);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Vuoi uscire da NicoFlix?")
            .setMessage("Puoi restare qui e continuare a guardare.")
            .setNegativeButton("Resta",(dialog,which)->{if(first!=null)first.requestFocus();})
            .setPositiveButton("Esci",(dialog,which)->finish()).show();
    }
    @Override public void onBackPressed(){if(marvelDetail&&(seriesScreen!=null||screen.equals("details"))){marvelDetail=false;showMarvelGuide();return;}if(screen.equals("search")&&marvelSearch){cancelSearch();marvelSearch=false;showMarvelGuide();return;}if(screen.equals("search")){cancelSearch();section=searchBackSection;catalogTitle=searchBackTitle;items=searchBackItems;home();}else if(screen.equals("web")){if(automaticEpisode!=null){automaticEpisode=null;home();}else if(webCustomView!=null)closeWebFullscreen();else if(browser!=null&&browser.canGoBack())browser.goBack();else home();}else if(screen.equals("loading")){cancelJob();home();}else if(screen.equals("player")){if(selected!=null&&(selected.optBoolean("localBrowserSession")||selected.optBoolean("personalLive")||selected.optString("addonId").equals("plugin.video.nikod.toonitalia")||selected.optString("addonId").equals("plugin.video.nikod.programfeed")))home();else details(selected);}else if(!screen.equals("home")){home();}else if(section.equals("Scopri")){backFromDiscover();}else if(!history.isEmpty()){previous();}else{section="Scopri";discoverScrollY=0;focusItem="";home();}}
    @Override protected void onPause(){if(library!=null)library.suspend();if(remoteTV!=null)remoteTV.suspend();main.removeCallbacks(sourceIndexPoll);if(liveRecovery!=null&&(liveRecovery.pending||screen.equals("loading"))){cancelJob();home();}if(opening!=null&&opening.visible())opening.dismiss();main.removeCallbacks(programHomeRefresh);if(seriesScreen!=null)seriesScreen.setActive(false);if(heroCarousel!=null)heroCarousel.setActive(false);savePlayback(true);super.onPause();if(player!=null)player.pause();if(browser!=null)browser.onPause();}
    @Override protected void onResume(){super.onResume();if(library!=null)library.resume();if(remoteTV!=null)remoteTV.resume();if(account!=null)account.maybeRefresh();main.removeCallbacks(sourceIndexPoll);main.post(sourceIndexPoll);main.removeCallbacks(programHomeRefresh);main.post(programHomeRefresh);if(seriesScreen!=null)seriesScreen.setActive(true);if(updates!=null)updates.onResume();if(heroCarousel!=null)heroCarousel.setActive(opening==null||!opening.visible());if(browser!=null)browser.onResume();}
    @Override protected void onNewIntent(android.content.Intent intent){super.onNewIntent(intent);setIntent(intent);if(social!=null&&intent.hasExtra("socialNotificationID")){social.pendingNotification=intent.getStringExtra("socialNotificationID");social.refresh(true);}}
    @Override protected void onDestroy(){if(accountUI!=null)accountUI.profiles.close();if(library!=null){savePlayback(true);library.close();}if(remoteTV!=null)remoteTV.close();if(social!=null)social.close();if(account!=null)account.close();if(together!=null)together.close();if(introSkip!=null){introSkip.close();introSkip=null;}if(toonArtwork!=null)toonArtwork.close();if(seriesScreen!=null){seriesScreen.close();seriesScreen=null;}if(searchScreen!=null){searchScreen.close();searchScreen=null;}if(posterBadges!=null)posterBadges.close();if(updates!=null)updates.close();if(heroCarousel!=null){heroCarousel.dispose();heroCarousel=null;}savePlayback(true);alive=false;cancelJob();if(browser!=null){try{ServiceWorkerController.getInstance().setServiceWorkerClient(null);}catch(RuntimeException ignored){}browser.destroy();browser=null;}if(player!=null){player.release();player=null;}main.removeCallbacksAndMessages(null);worker.shutdown();diagnosticsWorker.shutdownNow();artworkWorker.shutdownNow();artworkCache.evictAll();super.onDestroy();}
}
