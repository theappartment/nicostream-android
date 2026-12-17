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
    private final Map<String,LinearLayout> profileTiles=new HashMap<>();
    private Runnable opened=()->{};
    AccountProfilesUI(MainActivity app){this.app=app;}
    boolean television(){return (app.getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;}
    private String currentLabel(){for(FirebaseAccountSession.Profile profile:app.account.profiles())if(profile.uid.equals(app.account.uid()))return profile.label();return "Profili";}
    void labelsChanged(){
        if(app.root!=null){FrameLayout selector=app.root.findViewWithTag("nico-profile-switcher");if(selector!=null){updateAvatar(selector,currentProfile());selector.setContentDescription("Cambia profilo, "+currentLabel());}}
        for(FirebaseAccountSession.Profile profile:app.account.profiles()){
            LinearLayout tile=profileTiles.get(profile.uid);if(tile==null)continue;String label=profile.label();((TextView)tile.findViewWithTag("profile-name")).setText(label);updateAvatar(tile.findViewWithTag("profile-avatar"),profile);tile.setContentDescription(label+", profilo NicoFlix");
        }
    }
    private String initial(String label){return label.isEmpty()?"?":label.substring(0,label.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT);}
    private FirebaseAccountSession.Profile currentProfile(){for(FirebaseAccountSession.Profile profile:app.account.profiles())if(profile.uid.equals(app.account.uid()))return profile;return null;}
    private void updateAvatar(FrameLayout avatar,FirebaseAccountSession.Profile profile){
        TextView mark=avatar.findViewWithTag("profile-initial");ImageView image=avatar.findViewWithTag("profile-photo");mark.setText(initial(profile==null?"":profile.label()));android.graphics.Bitmap bitmap=null;
        if(profile!=null&&!profile.photo.isEmpty())try{byte[] bytes=java.util.Base64.getDecoder().decode(profile.photo);android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();bounds.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);if(bounds.outWidth>0&&bounds.outWidth<=256&&bounds.outHeight>0&&bounds.outHeight<=256)bitmap=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length);}catch(Exception ignored){}
        image.setImageBitmap(bitmap);image.setVisibility(bitmap==null?View.GONE:View.VISIBLE);mark.setVisibility(bitmap==null?View.VISIBLE:View.GONE);
        if(profile==null){mark.setText("");image.setImageResource(R.drawable.ic_nav_profile);image.setColorFilter(app.MINT);image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);image.setPadding(app.dp(9),app.dp(9),app.dp(9),app.dp(9));image.setVisibility(View.VISIBLE);}else{image.clearColorFilter();image.setPadding(0,0,0,0);image.setScaleType(ImageView.ScaleType.CENTER_CROP);}
    }
    private void addPhotoView(FrameLayout avatar){ImageView image=new ImageView(app);image.setTag("profile-photo");image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setVisibility(View.GONE);FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(-1,-1);layout.setMargins(app.dp(3),app.dp(3),app.dp(3),app.dp(3));avatar.addView(image,layout);avatar.setClipToOutline(true);}
    View switcher(){
        FrameLayout button=new FrameLayout(app);button.setBackground(circle(false));button.setFocusable(true);button.setFocusableInTouchMode(true);button.setClickable(true);button.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        TextView mark=app.text("",22,app.MINT);mark.setGravity(Gravity.CENTER);mark.setTag("profile-initial");button.addView(mark,new FrameLayout.LayoutParams(-1,-1));addPhotoView(button);updateAvatar(button,currentProfile());button.setContentDescription("Cambia profilo, "+currentLabel());button.setTag("nico-profile-switcher");button.setOnClickListener(v->open());return button;
    }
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
    private android.graphics.drawable.Drawable circle(boolean extra){
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        for(boolean focused:new boolean[]{true,false}){
            android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();shape.setShape(android.graphics.drawable.GradientDrawable.OVAL);shape.setColor(app.PANEL);shape.setStroke(app.dp(focused?3:1),focused?app.MINT:extra?app.MUTED:android.graphics.Color.TRANSPARENT);
            states.addState(focused?new int[]{android.R.attr.state_focused}:new int[]{},shape);
        }
        return states;
    }
    private LinearLayout tile(String label,String initial,String detail,boolean extra,boolean guest){
        LinearLayout tile=app.col();tile.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);tile.setPadding(app.dp(8),app.dp(8),app.dp(8),0);tile.setFocusable(true);tile.setFocusableInTouchMode(true);tile.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);tile.setClickable(true);
        FrameLayout avatar=new FrameLayout(app);avatar.setTag("profile-avatar");avatar.setBackground(circle(extra));avatar.setDuplicateParentStateEnabled(true);tile.addView(avatar,new LinearLayout.LayoutParams(app.dp(108),app.dp(108)));
        if(guest){ImageView icon=new ImageView(app);icon.setImageResource(R.drawable.ic_nav_profile);icon.setColorFilter(app.MINT);avatar.addView(icon,new FrameLayout.LayoutParams(app.dp(44),app.dp(44),Gravity.CENTER));}
        else{TextView mark=app.text(initial,extra?48:42,app.MINT);mark.setTag("profile-initial");mark.setGravity(Gravity.CENTER);avatar.addView(mark,new FrameLayout.LayoutParams(-1,-1));}
        if(!extra)addPhotoView(avatar);app.space(tile,12);TextView name=app.text(label,17,app.WHITE);name.setTag("profile-name");name.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);tile.addView(name,new LinearLayout.LayoutParams(-1,app.dp(44)));
        TextView subtitle=app.text(detail,13,app.MUTED);subtitle.setGravity(Gravity.CENTER);tile.addView(subtitle,new LinearLayout.LayoutParams(-1,app.dp(20)));
        tile.setOnFocusChangeListener((v,focused)->avatar.animate().scaleX(focused?1.06f:1).scaleY(focused?1.06f:1).setDuration(140).start());return tile;
    }
    private void append(LinearLayout row,View tile,List<View> actions){LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(app.dp(148),app.dp(204));layout.setMargins(app.dp(8),0,app.dp(8),0);row.addView(tile,layout);actions.add(tile);}
    void show(boolean startup){
        if(!app.alive)return;
        close();
        if(app.opening!=null)app.opening.dismiss();
        if(app.heroCarousel!=null)app.heroCarousel.setActive(false);
        LinearLayout body=app.col();body.setBackgroundColor(app.BG);body.setGravity(Gravity.CENTER_VERTICAL);body.setPadding(app.dp(24),app.dp(24),app.dp(24),app.dp(24));
        TextView title=app.title("Chi guarda?",36);title.setGravity(Gravity.CENTER);body.addView(title);app.space(body,10);
        TextView hint=app.text("Scegli il tuo profilo NicoFlix",16,app.MUTED);hint.setGravity(Gravity.CENTER);body.addView(hint);app.space(body,24);
        HorizontalScrollView scroll=new HorizontalScrollView(app);scroll.setHorizontalScrollBarEnabled(false);scroll.setFillViewport(true);
        LinearLayout row=new LinearLayout(app);row.setGravity(Gravity.CENTER_HORIZONTAL);row.setPadding(0,app.dp(16),0,app.dp(16));scroll.addView(row,new HorizontalScrollView.LayoutParams(-2,-2));body.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        TextView status=app.text("",14,app.MINT);status.setGravity(Gravity.CENTER);status.setMinHeight(app.dp(44));body.addView(status);
        List<View> actions=new ArrayList<>();
        for(FirebaseAccountSession.Profile profile:app.account.profiles()){
            String label=profile.label(),initial=initial(label);
            LinearLayout tile=tile(label,initial,profile.uid.equals(app.account.uid())?"In uso":"",false,false);
            tile.setContentDescription(profile.label()+", profilo NicoFlix");profileTiles.put(profile.uid,tile);updateAvatar(tile.findViewWithTag("profile-avatar"),profile);append(row,tile,actions);
            tile.setOnClickListener(v->{
                if(app.account.busy)return;
                status.setText("Accesso a "+profile.label()+"…");for(View action:actions)action.setEnabled(false);
                if(!profile.uid.equals(app.account.uid())&&app.together.client.active())app.together.client.leave();
                app.account.select(profile.uid,error->{if(!app.alive)return;if(error!=null){status.setText(error+". Riprova o aggiungi di nuovo questo profilo.");for(View action:actions)action.setEnabled(true);tile.requestFocus();return;}close();openHome();if(startup)opened.run();});
            });
        }
        LinearLayout add=tile("Aggiungi account","+","",true,false);add.setContentDescription("Aggiungi account");append(row,add,actions);
        add.setOnClickListener(v->{if(app.account.busy)return;close();app.accountUI.login(false,()->show(startup),()->{openHome();if(startup)opened.run();});});
        LinearLayout guest=tile("Ospite","","Senza account",true,true);guest.setContentDescription("Ospite, continua senza account");append(row,guest,actions);
        guest.setOnClickListener(v->{if(app.account.busy)return;for(View action:actions)action.setEnabled(false);if(app.together.client.active())app.together.client.leave();app.account.guest(error->{if(!app.alive)return;if(error!=null){status.setText(error);for(View action:actions)action.setEnabled(true);return;}close();openHome();if(startup)opened.run();});});
        AlertDialog current=new AlertDialog.Builder(app).setCancelable(!startup).create();dialog=current;
        current.setOnDismissListener(d->{if(dialog==current)dialog=null;if(app.heroCarousel!=null)app.heroCarousel.setActive(true);});
        current.show();
        android.view.Window window=current.getWindow();window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(app.BG));window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);window.setLayout(-1,-1);window.setContentView(body);
        body.post(()->{scroll.setFocusable(false);if(!actions.isEmpty())actions.get(0).requestFocus();});
    }
    private void openHome(){if(app.prefs.getString("serverKey","").isEmpty())app.settings();else{app.section="Scopri";app.home();}}
    void close(){profileTiles.clear();if(dialog!=null){AlertDialog old=dialog;dialog=null;old.dismiss();}}
}
