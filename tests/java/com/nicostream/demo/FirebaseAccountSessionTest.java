package com.nicostream.demo;
import org.junit.Test;import static org.junit.Assert.*;import org.json.*;import java.util.*;
public class FirebaseAccountSessionTest {
 static class Remote implements FirebaseAccountSession.Transport{String lookupUID="alice";boolean disabled;List<String> endpoints=new ArrayList<>(),bearers=new ArrayList<>();public JSONObject request(String url,JSONObject body,boolean form,String bearer)throws Exception{endpoints.add(url);bearers.add(bearer);if(url.contains("accounts:lookup"))return new JSONObject().put("users",new JSONArray().put(new JSONObject().put("localId",lookupUID).put("email","a@example.org").put("emailVerified",true).put("disabled",disabled)));if(url.contains("/accounts/v1/"))return new JSONObject();if(form){assertEquals("refresh_token",body.getString("grant_type"));return new JSONObject().put("id_token","refreshed-id").put("refresh_token","rotated-refresh").put("user_id","alice");}assertEquals("password-secret",body.getString("password"));return new JSONObject().put("idToken","fresh-id").put("refreshToken","refresh-only").put("localId","alice");}}
 @Test public void loginPersistsOnlyRefreshAndRestoresVerifiedIdentity()throws Exception{PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();Remote remote=new Remote();FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public-key");assertEquals("alice",session.login("a@example.org","password-secret",false).uid);assertEquals("refresh-only",store.values.get("account.refresh"));assertFalse(store.values.toString().contains("password-secret"));assertFalse(store.values.toString().contains("fresh-id"));assertEquals(1,session.profiles().size());assertTrue(session.restore().verified);assertEquals("rotated-refresh",store.values.get("account.refresh"));session.logout();assertTrue(store.values.isEmpty());}
 @Test public void mismatchedOrDisabledIdentityCannotPersistSession()throws Exception{for(boolean disabled:new boolean[]{false,true}){PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();Remote remote=new Remote();remote.disabled=disabled;if(!disabled)remote.lookupUID="bob";try{new FirebaseAccountSession(store,remote,"public").login("a@example.org","password-secret",false);fail();}catch(Exception expected){}assertTrue(store.values.isEmpty());}}
 @Test public void verificationUsesOwnFirebaseTokenAndResetHasNoBearer()throws Exception{Remote remote=new Remote();FirebaseAccountSession session=new FirebaseAccountSession(new PersonalLiveChannelsTest.Memory(),remote,"public");session.login("a@example.org","password-secret",true);session.verifyEmail();assertTrue(remote.endpoints.get(2).endsWith("/accounts/v1/verify-email"));assertEquals("fresh-id",remote.bearers.get(2));session.reset("a@example.org");assertEquals("",remote.bearers.get(3));assertEquals("",remote.bearers.get(0));assertEquals("",remote.bearers.get(1));}
 @Test public void guestsDoNotContactFirebase()throws Exception{Remote remote=new Remote();assertNull(new FirebaseAccountSession(new PersonalLiveChannelsTest.Memory(),remote,"public").restore());assertTrue(remote.endpoints.isEmpty());}

 @Test public void libraryTokenIsBoundToCurrentUserAndRefreshesWhenExpired()throws Exception{Remote remote=new Remote();FirebaseAccountSession session=new FirebaseAccountSession(new PersonalLiveChannelsTest.Memory(),remote,"public");session.login("a@example.org","password-secret",false);assertEquals("fresh-id",session.libraryBearer("alice"));try{session.libraryBearer("bob");fail();}catch(Exception expected){}java.lang.reflect.Field expiry=FirebaseAccountSession.class.getDeclaredField("expiresAt");expiry.setAccessible(true);expiry.setLong(session,0);assertEquals("refreshed-id",session.libraryBearer("alice"));session.logout();try{session.libraryBearer("alice");fail();}catch(Exception expected){}}

 static class ProfilesRemote implements FirebaseAccountSession.Transport {
  String selected="alice",prefix="";boolean wrong,profileOffline;int calls;Runnable onProfileRead;
  public JSONObject request(String url,JSONObject body,boolean form,String bearer)throws Exception{calls++;
   if(url.contains("firestore.googleapis.com")){if(profileOffline)throw new java.io.IOException("offline");if(onProfileRead!=null)onProfileRead.run();String uid=url.substring(url.lastIndexOf('/')+1);assertEquals(uid+"-id",bearer);assertNull(body);return new JSONObject().put("fields",new JSONObject().put("nickname",new JSONObject().put("stringValue",prefix+uid)));}
   if(form){selected=body.getString("refresh_token").startsWith("bob")?"bob":"alice";return new JSONObject().put("id_token",selected+"-id").put("refresh_token",selected+"-rotated").put("user_id",selected);}
   if(url.contains("accounts:lookup"))return new JSONObject().put("users",new JSONArray().put(new JSONObject().put("localId",wrong?"intruder":selected).put("email",selected+"@example.org").put("displayName",selected).put("emailVerified",true)));
   selected=body.getString("email").split("@")[0];return new JSONObject().put("idToken",selected+"-id").put("refreshToken",selected+"-refresh").put("localId",selected);
  }
 }
 @Test public void twoSavedAccountsCanSwitchAfterProcessRestartWithoutPasswords()throws Exception{
  PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();ProfilesRemote remote=new ProfilesRemote();FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public");
  session.login("alice@example.org","secret-A",false);session.login("bob@example.org","secret-B",false);
  session.refreshProfileNames();assertEquals(2,session.profiles().size());assertEquals("bob",session.profiles().get(1).label());
  session=new FirebaseAccountSession(store,remote,"public");int before=remote.calls;assertEquals(2,session.profiles().size());assertEquals(before,remote.calls);
  assertEquals("alice",session.select("alice").uid);assertEquals("alice-id",session.libraryBearer("alice"));assertEquals("alice-rotated",store.values.get("account.refresh"));
  try{session.libraryBearer("bob");fail();}catch(Exception expected){}
  assertEquals("bob",session.select("bob").uid);assertEquals(2,session.profiles().size());
  for(String value:store.values.values()){assertFalse(value.contains("secret-A"));assertFalse(value.contains("secret-B"));assertFalse(value.contains("alice-id"));assertFalse(value.contains("bob-id"));}
 }
 @Test public void guestKeepsProfilesAndLogoutForgetsOnlySelectedProfile()throws Exception{
  PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();ProfilesRemote remote=new ProfilesRemote();FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public");session.login("alice@example.org","secret-A",false);session.login("bob@example.org","secret-B",false);
  session.suspend();assertNull(session.restore());assertEquals(2,session.profiles().size());
  session.select("alice");session.logout();assertEquals(1,session.profiles().size());assertEquals("bob",session.profiles().get(0).uid);assertNull(session.restore());
  try{session.select("alice");fail();}catch(Exception expected){}
  session.select("bob");session.logout();assertTrue(store.values.isEmpty());
 }
 @Test public void legacyRefreshMigratesAndWrongIdentityCannotSelectSavedProfile()throws Exception{
  PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();store.write("account.refresh","alice-legacy");ProfilesRemote remote=new ProfilesRemote();FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public");assertEquals("alice",session.restore().uid);assertEquals(1,session.profiles().size());
  String saved=store.read("account.profiles");remote.wrong=true;try{session.select("alice");fail();}catch(Exception expected){}assertEquals(saved,store.read("account.profiles"));try{session.libraryBearer("alice");fail();}catch(Exception expected){}
 }

 @Test public void actualSocialNicknameReplacesLegacyAuthNameWithoutShowingEmail()throws Exception{
  PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();store.write("account.profiles",new JSONObject().put("alice",new JSONObject().put("email","private@example.org").put("name","Different Auth Name").put("refresh","alice-refresh")).toString());ProfilesRemote remote=new ProfilesRemote();remote.prefix="Nick_";FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public");
  assertEquals("Profilo",session.profiles().get(0).label());session.refreshProfileNames();assertEquals("Nick_alice",session.profiles().get(0).label());try{session.bearer();fail();}catch(Exception expected){}
  remote.profileOffline=true;session.refreshProfileNames();assertEquals("Nick_alice",session.profiles().get(0).label());assertEquals("Nick_alice",new FirebaseAccountSession(store,remote,"public").profiles().get(0).label());
 }
 @Test public void backgroundNamesKeepActiveAccountAndUpdateRenamedNicknames()throws Exception{
  PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();ProfilesRemote remote=new ProfilesRemote();FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public");session.login("alice@example.org","a",false);session.login("bob@example.org","b",false);remote.prefix="User_";session.refreshProfileNames();assertEquals("bob-id",session.libraryBearer("bob"));assertEquals("User_alice",session.profiles().get(0).label());assertEquals("User_bob",session.profiles().get(1).label());
  remote.prefix="New_";session.refreshProfileNames();assertEquals("New_alice",session.profiles().get(0).label());assertEquals("bob-id",session.bearer());
 }
 @Test public void nicknameFetchCannotRecreateRemovedAccountOrExposeEmail()throws Exception{
  PersonalLiveChannelsTest.Memory store=new PersonalLiveChannelsTest.Memory();ProfilesRemote remote=new ProfilesRemote();FirebaseAccountSession session=new FirebaseAccountSession(store,remote,"public");session.login("alice@example.org","a",false);remote.onProfileRead=()->{try{session.logout();}catch(Exception e){throw new RuntimeException(e);}};session.refreshProfileNames();assertTrue(session.profiles().isEmpty());assertTrue(store.values.isEmpty());
  assertEquals("",FirebaseAccountSession.nickname("private@example.org"));assertEquals("",FirebaseAccountSession.nickname("bad\nname"));assertEquals("MasterNico",FirebaseAccountSession.nickname(" MasterNico "));
 }
}
