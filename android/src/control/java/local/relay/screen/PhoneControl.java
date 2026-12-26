package local.relay.screen;

import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;

public final class PhoneControl extends AccessibilityService {
 static volatile PhoneControl current;
 private final Handler main=new Handler(Looper.getMainLooper());
 private volatile StreamSession active;

 protected void onServiceConnected(){current=this;}
 public void onAccessibilityEvent(AccessibilityEvent unused){}
 public void onInterrupt(){StreamSession s=active;if(s!=null)s.close();}
 public boolean onUnbind(android.content.Intent i){
  if(current==this)current=null;
  onInterrupt();
  return super.onUnbind(i);
 }
 synchronized boolean attach(StreamSession s){
  if(current!=this||active!=null||s.stopped)return false;
  active=s;return true;
 }
 synchronized void detach(StreamSession s){if(active==s)active=null;}
 void post(StreamSession s,int op,int value,int[] points){
  long at=SystemClock.uptimeMillis();
  main.post(()->{
   if(current!=this||active!=s||s.stopped||Share.phase!=4)return;
   if(SystemClock.uptimeMillis()-at>500||getSystemService(KeyguardManager.class).isKeyguardLocked()
      ||!getSystemService(PowerManager.class).isInteractive()){s.close();return;}
   try{
    if(op=='G'){
     Rect r=getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
     if(!r.equals(s.bounds)){s.close();return;}
     Path path=new Path();
     float w=(r.width()-1)/65535f,h=(r.height()-1)/65535f;
     path.moveTo(points[0]*w,points[1]*h);
     if(points[0]!=points[2]||points[1]!=points[3])path.lineTo(points[2]*w,points[3]*h);
     dispatchGesture(new GestureDescription.Builder().addStroke(
       new GestureDescription.StrokeDescription(path,0,value)).build(),null,null);
    }else if(op=='N'){
     performGlobalAction(value==1?GLOBAL_ACTION_BACK:value==2?GLOBAL_ACTION_HOME:GLOBAL_ACTION_RECENTS);
    }else{
     InputMethod ime=getInputMethod();
     if(ime==null||!ime.getCurrentInputStarted())return;
     InputMethod.AccessibilityInputConnection editor=ime.getCurrentInputConnection();
     if(editor==null)return;
     if(op=='T')editor.commitText(String.valueOf((char)value),1,null);
     else{
      editor.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,value));
      editor.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,value));
     }
    }
   }catch(RuntimeException e){s.close();}
  });
 }
}
