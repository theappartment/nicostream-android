package com.nicostream.demo;
import android.app.*;import android.os.*;import android.content.*;import android.view.*;import org.json.*;import java.io.*;import java.lang.reflect.*;import java.util.concurrent.atomic.*;

/** Synthetic sessions, real encrypted store and remote-control UI; no Firebase writes. */
public class AccountProfilesInstrumentation extends PersonalChannelsInstrumentation {
 static class Remote implements FirebaseAccountSession.Transport {
  volatile int calls;String uid;
  public JSONObject request(String url,JSONObject body,boolean form,String bearer)throws Exception {
   calls++;
   if(form){uid=body.getString("refresh_token").startsWith("qa-profile-b")?"qa-profile-b":"qa-profile-a";return new JSONObject().put("id_token","synthetic-id").put("refresh_token",uid+"-rotated").put("user_id",uid);}
   return new JSONObject().put("users",new JSONArray().put(new JSONObject().put("localId",uid).put("email",uid+"@example.invalid").put("displayName",uid.endsWith("a")?"Alice":"Bruno").put("emailVerified",true)));
  }
 }
 View switcher(View view){if(view.getContentDescription()!=null&&view.getContentDescription().toString().startsWith("Cambia profilo, "))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=switcher(group.getChildAt(i));if(found!=null)return found;}}return null;}
 interface Condition{boolean ready()throws Exception;}
 void await(Condition c)throws Exception{for(int i=0;i<100;i++){AtomicBoolean ok=new AtomicBoolean();ui(()->ok.set(c.ready()));if(ok.get())return;Thread.sleep(100);}throw new AssertionError("Profile UI timeout");}
 @Override public void onStart(){Bundle result=new Bundle();String savedProfiles=null,savedRefresh=null;FirebaseAccountSession original=null;Field sessionField=null;try{
  app=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Thread.sleep(4500);store=new DevicePrivateStore(app);savedProfiles=store.read("account.profiles");savedRefresh=store.read("account.refresh");
  output=new File(app.getExternalFilesDir(null),"profiles-qa");output.mkdirs();Remote remote=new Remote();
  sessionField=NicoAccount.class.getDeclaredField("session");sessionField.setAccessible(true);original=(FirebaseAccountSession)sessionField.get(app.account);
  JSONObject profiles=new JSONObject();for(String uid:new String[]{"qa-profile-a","qa-profile-b"})profiles.put(uid,new JSONObject().put("email",uid+"@example.invalid").put("name",uid.endsWith("a")?"Alice":"Bruno").put("refresh",uid+"-refresh"));store.write("account.profiles",profiles.toString());store.remove("account.refresh");
  FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public-test-key");sessionField.set(app.account,session);
  ui(()->{app.cancelJob();app.social.close();app.social=null;app.library.close();app.library=new AndroidLibrary(app,store,(path,body)->new JSONObject());identity(null);app.accountUI.profiles.launch(true,()->{});});
  await(()->app.accountUI.profiles.dialog!=null&&app.accountUI.profiles.dialog.isShowing());
  ui(()->{View content=app.accountUI.profiles.dialog.getWindow().getDecorView();check(text(content,"Alice")&&text(content,"Bruno"),"Both saved profiles visible");check(app.accountUI.profiles.dialog.getWindow().getAttributes().width==-1&&app.accountUI.profiles.dialog.getWindow().getAttributes().height==-1,"Chooser fills screen");check(text(content,"Aggiungi account")&&text(content,"Ospite"),"Add account and Guest are present");check(app.account.uid()==null&&remote.calls==0,"No account restored before choice");check(content.findFocus()!=null&&content.findFocus().getContentDescription().toString().startsWith("Alice"),"First profile receives remote focus: "+content.findFocus());});
  screenshot("android-tv-chi-guarda");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();
  ui(()->check(app.accountUI.profiles.dialog.getWindow().getDecorView().findFocus().getContentDescription().toString().startsWith("Bruno"),"D-pad moves to second profile"));sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
  await(()->"qa-profile-b".equals(app.account.uid())&&app.accountUI.profiles.dialog==null);
  ui(()->{check(app.library.owner.equals("qa-profile-b"),"Selected profile owns history cache");check(app.account.profiles().size()==2,"Switch keeps other saved profile");app.accountUI.profiles.launch(true,()->{});});
  await(()->app.accountUI.profiles.dialog!=null);ui(()->{check(remote.calls==2,"New launch offers choice without restoring last account");app.accountUI.profiles.close();});
  session.logout();ui(()->{identity(null);app.accountUI.profiles.launch(true,()->{});});await(()->"qa-profile-a".equals(app.account.uid()));
  ui(()->{check(app.accountUI.profiles.dialog==null,"One remaining profile enters automatically");app.accountUI.screen();check(text(app.root,"Cambia profilo")&&text(app.root,"+ Aggiungi profilo"),"Settings exposes profile management");});
  ui(()->{app.section="Scopri";app.home();View selector=switcher(app.root);check(selector!=null&&selector.getContentDescription().toString().contains("Alice"),"Top-left switcher identifies active account");app.nav.getChildAt(0).requestFocus();});
  sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_LEFT);waitForIdleSync();ui(()->check(app.getCurrentFocus()==switcher(app.root),"D-pad left reaches fixed top-left switcher"));screenshot("android-tv-profile-switcher");sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->app.accountUI.profiles.dialog!=null);ui(()->{check(text(app.accountUI.profiles.dialog.getWindow().getDecorView(),"Alice"),"Top-left switch opens profile chooser");});
  sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();ui(()->check("Aggiungi account".contentEquals(app.accountUI.profiles.dialog.getWindow().getDecorView().findFocus().getContentDescription()),"Add account card reached with remote"));sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->app.accountUI.dialog!=null&&app.accountUI.dialog.isShowing());ui(()->{check(findEdit(app.accountUI.dialog.getWindow().getDecorView())!=null,"Add account opens login");app.accountUI.dialog.getButton(-2).performClick();});await(()->app.accountUI.profiles.dialog!=null);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);waitForIdleSync();ui(()->check(app.accountUI.profiles.dialog.getWindow().getDecorView().findFocus().getContentDescription().toString().startsWith("Ospite"),"Guest card reached with remote"));sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);await(()->app.account.uid()==null&&app.accountUI.profiles.dialog==null);ui(()->check(app.account.profiles().size()==1,"Guest keeps saved account available"));
  String ciphertext=app.getSharedPreferences("nicoflix_private",0).getString("account.profiles","");check(!ciphertext.contains("qa-profile-a-refresh")&&!ciphertext.contains("Alice"),"Saved profile data encrypted at rest");
  result.putInt("assertions",assertions);finish(Activity.RESULT_OK,result);
 }catch(Throwable failure){StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));result.putString("failure",trace.toString());finish(1,result);
 }finally{if(app!=null&&store!=null)try{if(savedProfiles==null)store.remove("account.profiles");else store.write("account.profiles",savedProfiles);if(savedRefresh==null)store.remove("account.refresh");else store.write("account.refresh",savedRefresh);if(original!=null)sessionField.set(app.account,original);ui(()->{app.accountUI.profiles.close();identity(null);app.library.close();app.library=new AndroidLibrary(app,store);});for(String uid:new String[]{"qa-profile-a","qa-profile-b"}){store.remove("library."+uid);app.getSharedPreferences("nicoflix_history_"+AccountLibraryEntry.hash(uid),0).edit().clear().commit();}}catch(Exception ignored){}}
 }
}
