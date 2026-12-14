package com.nicostream.demo;
import android.os.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import org.json.*;

final class TogetherPlayerAdapter implements AutoCloseable {
    final TogetherClient session;final ExoPlayer player;final Handler main=new Handler(Looper.getMainLooper());
    final int epoch;int readyEpoch;long suppressUntil,lastReadyAttempt;String lastStatus="",synchronization="In attesa del video";
    TogetherPlayerAdapter(TogetherClient s,ExoPlayer p){session=s;player=p;epoch=s.state==null?0:s.state.optInt("epoch");suppressUntil=SystemClock.elapsedRealtime()+1000;p.pause();p.addListener(listener);main.post(tick);}
    final Player.Listener listener=new Player.Listener(){
        @Override public void onPlayWhenReadyChanged(boolean play,int reason){if(SystemClock.elapsedRealtime()>suppressUntil&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)session.command(play?"play":"pause",null);}
        @Override public void onPositionDiscontinuity(Player.PositionInfo before,Player.PositionInfo after,int reason){if(SystemClock.elapsedRealtime()>suppressUntil&&reason==Player.DISCONTINUITY_REASON_SEEK&&session.controls())session.command("seek",TogetherClient.json("positionMs",after.positionMs));}
    };
    final Runnable tick=new Runnable(){public void run(){update();if(session.active())main.postDelayed(this,200);}};
    void status(String value){if(!lastStatus.equals(value)){lastStatus=value;session.command("status",TogetherClient.json("status",value));}}
    void update(){
        JSONObject s=session.state;if(s==null||s.optInt("epoch")!=epoch)return;
        if(!session.connected||!session.hasClock){synchronization="Riconnessione…";return;}
        long duration=player.getDuration();if(duration<=0){status("loading");return;}
        if(readyEpoch!=epoch){
            if(player.getPlaybackState()!=Player.STATE_READY){status("loading");return;}
            if(SystemClock.elapsedRealtime()-lastReadyAttempt>=1000){lastReadyAttempt=SystemClock.elapsedRealtime();session.command("ready",TogetherClient.json("durationMs",duration,"edition","streamingcommunity-official"));}
            JSONArray members=s.optJSONArray("members");if(members!=null)for(int i=0;i<members.length();i++){JSONObject m=members.optJSONObject(i);if(m.optString("id").equals(session.member)&&m.optString("status").equals("ready"))readyEpoch=epoch;}
            return;
        }
        if(player.getPlaybackState()==Player.STATE_BUFFERING){status("buffering");synchronization="Buffering";return;}
        status(player.isPlaying()?"playing":"ready");
        double now=session.serverNow(),start=s.optDouble("startAtMs"),target=TogetherSync.target(s.optDouble("positionMs"),s.optDouble("serverMs"),start,s.optBoolean("playing"),now,duration),drift=target-player.getCurrentPosition();
        boolean waiting=s.optBoolean("playing")&&start>now,playing=s.optBoolean("playing")&&!waiting;
        if(!playing&&player.getPlayWhenReady()){suppressUntil=SystemClock.elapsedRealtime()+150;player.pause();}
        if(Math.abs(drift)>(playing?1000:450)){suppressUntil=SystemClock.elapsedRealtime()+1000;player.seekTo((long)target);}
        if(playing){float speed=TogetherSync.rate(drift);if(player.getPlaybackParameters().speed!=speed)player.setPlaybackSpeed(speed);if(!player.getPlayWhenReady()){suppressUntil=SystemClock.elapsedRealtime()+150;player.play();}}
        synchronization=s.optDouble("nextAtMs")>now?"Prossimo episodio tra "+(int)Math.ceil((s.optDouble("nextAtMs")-now)/1000)+"…":s.optBoolean("held")?"In attesa dei partecipanti":waiting?"Si parte tra "+(int)Math.ceil((start-now)/1000)+"…":Math.abs(drift)<500?"Sincronizzato":"Sincronizzazione…";
    }
    public void close(){main.removeCallbacks(tick);player.removeListener(listener);}
}
