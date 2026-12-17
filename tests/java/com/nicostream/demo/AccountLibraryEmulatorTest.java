package com.nicostream.demo;
import org.json.*;import org.junit.*;import static org.junit.Assert.*;import java.net.*;import java.io.*;import java.nio.file.*;

/** Real Firebase emulators and normal user tokens; never production users or messages. */
public class AccountLibraryEmulatorTest {
 final String project="demo-nicoflix-accounts",root="http://127.0.0.1:18080/v1/projects/demo-nicoflix-accounts/databases/(default)/documents";
 JSONObject http(String address,JSONObject body,String bearer)throws Exception {
  if(!address.startsWith("http://127.0.0.1:"))throw new IllegalArgumentException();HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setConnectTimeout(5000);c.setReadTimeout(10000);c.setRequestProperty("Content-Type","application/json");if(!bearer.isEmpty())c.setRequestProperty("Authorization","Bearer "+bearer);
  try{if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}}int code=c.getResponseCode();InputStream input=code<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream();if(input!=null)try(InputStream in=input){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)bytes.write(b,0,n);}JSONObject value=new JSONObject(bytes.size()==0?"{}":bytes.toString("UTF-8"));if(code==409||value.optJSONObject("error")!=null&&value.getJSONObject("error").optString("status").equals("FAILED_PRECONDITION"))throw new AccountLibraryReplica.Conflict();if(code>=400)throw new IOException("HTTP_"+code);return value;}finally{c.disconnect();}
 }
 JSONObject user(String email,boolean verified)throws Exception{
  JSONObject signup=http("http://127.0.0.1:19099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=test",new JSONObject().put("email",email).put("password","local-fixture-password").put("returnSecureToken",true),"");
  if(verified)http("http://127.0.0.1:19099/identitytoolkit.googleapis.com/v1/accounts:update?key=test",new JSONObject().put("localId",signup.getString("localId")).put("emailVerified",true),"owner");
  return http("http://127.0.0.1:19099/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=test",new JSONObject().put("email",email).put("password","local-fixture-password").put("returnSecureToken",true),"");
 }
 void put(String uid,JSONObject e,String token)throws Exception{http(root+":commit",new JSONObject().put("writes",new JSONArray().put(new JSONObject().put("update",new JSONObject().put("name","projects/"+project+"/databases/(default)/documents/users/"+uid+"/library/"+AccountLibraryEntry.documentID(e)).put("fields",AccountLibraryEntry.fields(e))))),token);}
 @Test public void appleAndroidBidirectionalResumeRemovalConflictAndAccountIsolation()throws Exception{
  Assume.assumeTrue("1".equals(System.getenv("NICOFLIX_FIREBASE_EMULATOR")));
  JSONObject a=user("android-"+System.nanoTime()+"@example.invalid",true),b=user("other-"+System.nanoTime()+"@example.invalid",true),unverified=user("unverified-"+System.nanoTime()+"@example.invalid",false);String uid=a.getString("localId"),token=a.getString("idToken");
  JSONObject apple=AccountLibraryEntry.decode(AccountLibraryTest.fixture().getJSONObject("progress").getJSONObject("fields"));put(uid,apple,token);
  AccountLibraryReplica.State android=new AccountLibraryReplica.State(uid,new JSONArray());AccountLibraryReplica.Transport transport=(path,body)->http(root+path,body,token);
  AccountLibraryReplica.sync(android,project,transport,()->true);assertEquals(450,android.entries().get(0).getDouble("position"),.001);
  android.put(AccountLibraryTest.entry(900,20));AccountLibraryReplica.sync(android,project,transport,()->true);
  JSONObject doc=http(root+"/users/"+uid+"/library/"+AccountLibraryEntry.documentID(apple),null,token);assertEquals(900,AccountLibraryEntry.decode(doc.getJSONObject("fields")).getDouble("position"),.001);
  JSONObject hidden=AccountLibraryEntry.decode(AccountLibraryTest.fixture().getJSONObject("visibility").getJSONObject("fields"));put(uid,hidden,token);android.put(AccountLibraryTest.entry(1500,50));AccountLibraryReplica.sync(android,project,transport,()->true);assertTrue(android.entries().stream().filter(e->e.optString("kind").equals("visibility")).findFirst().get().getBoolean("deleted"));
  JSONObject restored=new JSONObject(hidden.toString()).put("deleted",false).put("changedAt",60);android.put(restored);AccountLibraryReplica.sync(android,project,transport,()->true);
  final boolean[] conflict={false};android.put(AccountLibraryTest.entry(2600,70));AccountLibraryReplica.sync(android,project,(path,body)->{if(path.equals(":commit")&&!conflict[0]){conflict[0]=true;put(uid,AccountLibraryTest.entry(2700,80),token);}return http(root+path,body,token);},()->true);assertTrue(conflict[0]);
  JSONObject finalDoc=http(root+"/users/"+uid+"/library/"+AccountLibraryEntry.documentID(apple),null,token);assertEquals(2700,AccountLibraryEntry.decode(finalDoc.getJSONObject("fields")).getDouble("position"),.001);
  for(JSONObject denied:new JSONObject[]{b,unverified})try{http(root+"/users/"+uid+"/library?pageSize=100",null,denied.getString("idToken"));fail("Foreign or unverified account read history");}catch(IOException expected){assertTrue(expected.getMessage().contains("403"));}
  JSONObject output=new JSONObject().put("fields",finalDoc.getJSONObject("fields"));Path path=Paths.get("../../build/android-library/android-roundtrip.json");Files.write(path,output.toString(2).getBytes("UTF-8"));
 }
}
