package com.nicostream.demo;
import android.app.*;
import android.content.Context;
import com.google.firebase.*;
import com.google.firebase.messaging.FirebaseMessaging;
import org.json.JSONObject;
import java.io.*;
/** Restores Messaging configuration before a background FCM service starts. */
public final class NicoFlixApplication extends Application {
    @Override public void onCreate(){super.onCreate();
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel("nicoflix-social","Amici e Together",NotificationManager.IMPORTANCE_DEFAULT));
        try(InputStream in=getAssets().open("firebase-config.json")){
            ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buffer=new byte[2048];int count;while((count=in.read(buffer))!=-1)data.write(buffer,0,count);
            JSONObject config=new JSONObject(data.toString("UTF-8"));
            if(!config.optString("socialEnabled").equals("true")||!config.optString("pushEnabled").equals("true"))return;
            if(FirebaseApp.getApps(this).isEmpty())FirebaseApp.initializeApp(this,new FirebaseOptions.Builder().setApplicationId(config.getString("androidAppId")).setApiKey(config.getString("apiKey")).setGcmSenderId(config.getString("messagingSenderId")).setProjectId(config.getString("projectId")).build());
            FirebaseMessaging.getInstance().setAutoInitEnabled(getSharedPreferences("nico",Context.MODE_PRIVATE).getBoolean("socialPushEnabled",false));
        }catch(Exception ignored){/* In-app notifications and playback remain independent. */}
    }
}
