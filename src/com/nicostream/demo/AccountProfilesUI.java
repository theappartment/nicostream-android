package com.nicostream.demo;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Local, encrypted saved accounts; each profile retains its own cloud identity. */
final class AccountProfilesUI {
    final MainActivity app;
    AlertDialog dialog;
    private Runnable opened=()->{};
    AccountProfilesUI(MainActivity app){this.app=app;}
    boolean television(){return (app.getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;}
    void launch(boolean fresh,Runnable finished){
        opened=finished;
        app.account.loadProfiles(error->{
            if(!app.alive)return;
            if(error!=null){app.accountUI.message(error);app.account.restore(e->finished.run());return;}
            List<FirebaseAccountSession.Profile> profiles=app.account.profiles();
            if(fresh&&television()&&profiles.size()>1){show(true);return;}
            if(profiles.size()==1)app.account.select(profiles.get(0).uid,e->{if(e!=null)app.accountUI.message(e);finished.run();});
            else app.account.restore(e->finished.run());
        });
    }
    void open(){app.account.loadProfiles(error->{if(!app.alive)return;if(error!=null){app.accountUI.message(error);return;}show(false);});}
    void show(boolean startup){
        if(!app.alive)return;
        close();
        if(app.opening!=null)app.opening.dismiss();
        if(app.heroCarousel!=null)app.heroCarousel.setActive(false);
        LinearLayout body=app.col();body.setPadding(app.dp(24),app.dp(12),app.dp(24),app.dp(20));
        body.addView(app.text("Scegli il tuo account NicoFlix. Cronologia e consigli restano personali.",16,app.MUTED));
        HorizontalScrollView scroll=new HorizontalScrollView(app);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=new LinearLayout(app);row.setPadding(0,app.dp(20),0,app.dp(20));scroll.addView(row);body.addView(scroll);
        TextView status=app.text("",14,app.MINT);
        List<View> actions=new ArrayList<>();
        for(FirebaseAccountSession.Profile profile:app.account.profiles()){
            LinearLayout tile=app.col();tile.setGravity(Gravity.CENTER);tile.setPadding(app.dp(16),app.dp(20),app.dp(16),app.dp(20));tile.setBackground(app.focus());tile.setFocusable(true);tile.setFocusableInTouchMode(true);tile.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);tile.setClickable(true);
            TextView avatar=app.text(profile.label().isEmpty()?"?":profile.label().substring(0,1).toUpperCase(Locale.ROOT),38,app.MINT);avatar.setGravity(Gravity.CENTER);tile.addView(avatar,new LinearLayout.LayoutParams(-1,app.dp(64)));
            TextView name=app.text(profile.label(),17,app.WHITE);name.setGravity(Gravity.CENTER);name.setMaxLines(2);tile.addView(name,new LinearLayout.LayoutParams(-1,app.dp(48)));
            TextView detail=app.text(profile.uid.equals(app.account.uid())?"In uso":"Accedi",13,app.MUTED);detail.setGravity(Gravity.CENTER);tile.addView(detail);
            tile.setContentDescription(profile.label()+", profilo NicoFlix");
            LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(app.dp(190),app.dp(184));layout.rightMargin=app.dp(16);row.addView(tile,layout);actions.add(tile);
            tile.setOnClickListener(v->{
                if(app.account.busy)return;
                status.setText("Accesso a "+profile.label()+"…");for(View action:actions)action.setEnabled(false);
                if(!profile.uid.equals(app.account.uid())&&app.together.client.active())app.together.client.leave();
                app.account.select(profile.uid,error->{if(!app.alive)return;if(error!=null){status.setText(error+". Riprova o aggiungi di nuovo questo profilo.");for(View action:actions)action.setEnabled(true);tile.requestFocus();return;}close();openHome();if(startup)opened.run();});
            });
        }
        body.addView(status);
        TextView add=app.button("+ Aggiungi profilo",()->{if(app.account.busy)return;close();app.accountUI.login(false,()->show(startup),()->{openHome();if(startup)opened.run();});});body.addView(add);actions.add(add);
        TextView guest=app.button("Continua senza account",()->{if(app.account.busy)return;for(View action:actions)action.setEnabled(false);if(app.together.client.active())app.together.client.leave();app.account.guest(error->{if(!app.alive)return;if(error!=null){status.setText(error);for(View action:actions)action.setEnabled(true);return;}close();openHome();if(startup)opened.run();});});body.addView(guest);actions.add(guest);
        AlertDialog current=new AlertDialog.Builder(app).setTitle("Chi guarda?").setView(body).setCancelable(!startup).create();dialog=current;
        current.setOnDismissListener(d->{if(dialog==current)dialog=null;if(app.heroCarousel!=null)app.heroCarousel.setActive(true);});
        current.setOnShowListener(d->scroll.post(()->{scroll.setFocusable(false);if(!actions.isEmpty())actions.get(0).requestFocus();}));current.show();
    }
    private void openHome(){if(app.prefs.getString("serverKey","").isEmpty())app.settings();else{app.section="Scopri";app.home();}}
    void close(){if(dialog!=null){AlertDialog old=dialog;dialog=null;old.dismiss();}}
}
