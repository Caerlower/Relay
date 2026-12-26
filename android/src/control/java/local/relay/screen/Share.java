package local.relay.screen;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.graphics.Rect;
import android.view.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

public class Share extends Service {
 static volatile String message;
 static volatile boolean usingCamera;
 static volatile String digits="";static volatile int phase;static volatile long until;
 static boolean valid(String s){return Invite.valid(s);}
 private StreamSession screen;

 public IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent i,int flags,int id){
  if(i!=null&&"local.relay.STOP".equals(i.getAction())){
   if(screen!=null)screen.close();
   stopSelf();return START_NOT_STICKY;
  }
  if(screen!=null)return START_NOT_STICKY;
  String invite=i==null?null:i.getStringExtra("invite");
  if(!valid(invite)||invite.contains("|cam")||!i.hasExtra("grant")||!Invite.fresh(i.getLongExtra("scanned",-1),SystemClock.elapsedRealtime())){
   stopSelf();return START_NOT_STICKY;
  }
  if(Invite.wireless(invite)&&(!i.getBooleanExtra("approvedControl",false)||PhoneControl.current==null)){stopSelf();return START_NOT_STICKY;}
  usingCamera=false;
  NotificationManager nm=getSystemService(NotificationManager.class);
  nm.createNotificationChannel(new NotificationChannel("screen","Screen sharing",NotificationManager.IMPORTANCE_LOW));
  startForeground(1,new Notification.Builder(this,"screen").setSmallIcon(android.R.drawable.ic_menu_view)
   .setContentTitle(Invite.wireless(invite)?"Relay · Mac control active":"Relay · Screen sharing").setContentText("Tap to return to Relay and stop.")
   .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE))
   .addAction(new Notification.Action.Builder(null,"Stop sharing",PendingIntent.getService(this,1,
     new Intent(this,Share.class).setAction("local.relay.STOP"),PendingIntent.FLAG_IMMUTABLE)).build())
   .setOngoing(true).build(),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
  screen=new StreamSession(this,false,this::stopSelf);
  StreamSession current=screen;
  new Thread(()->current.stream(i),"Relay screen").start();
  return START_NOT_STICKY;
 }
 public void onDestroy(){

  if(screen!=null)screen.close();
  super.onDestroy();
 }
}
