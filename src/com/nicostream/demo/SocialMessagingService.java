package com.nicostream.demo;
import android.app.*;
import android.content.*;
import com.google.firebase.messaging.*;

public final class SocialMessagingService extends FirebaseMessagingService {
    @Override public void onNewToken(String token){try{new DevicePrivateStore(this).write("social.fcm",token);}catch(Exception ignored){}}
    @Override public void onMessageReceived(RemoteMessage message){
        String id=message.getData().get("notificationID");if(id==null||!id.matches("[a-f0-9]{64}"))return;
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);manager.createNotificationChannel(new NotificationChannel("nicoflix-social","Amici e Together",NotificationManager.IMPORTANCE_DEFAULT));
        Intent intent=new Intent(this,MainActivity.class).putExtra("socialNotificationID",id).setData(android.net.Uri.parse("nicoflix://notification/"+id)).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending=PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification notification=new Notification.Builder(this,"nicoflix-social").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("NicoFlix").setContentText("Hai una nuova notifica. Apri l’app per vederla.").setAutoCancel(true).setContentIntent(pending).build();
        try{manager.notify(id,0,notification);}catch(SecurityException ignored){}
    }
}
