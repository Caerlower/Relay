package local.relay.screen;
import android.app.*;
import android.net.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.hardware.Camera;
import android.media.projection.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.concurrent.atomic.AtomicBoolean;

public class Main extends Activity {
 FrameLayout stage;
 android.graphics.drawable.Drawable art;
 android.graphics.drawable.GradientDrawable round(int color,int radius){
  android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
  d.setColor(color);d.setCornerRadius(dp(radius));return d;
 }
 Camera cam; TextView title,status,number,foot,tag; TextureView preview; Button primary,secondary; String invite;
 long scanned=-1;
 private StreamSession webcam;
 CameraPanel panel;CheckBox remote;
 void configurePreview(CameraSource source){
  if(state!=4||webcam==null)return;
  if(!source.previewOn){
   status.setVisibility(View.VISIBLE);status.setText("Preview on Mac only for this lens.");preview.setAlpha(0);return;
  }
  status.setVisibility(View.GONE);
  float w=preview.getWidth(),h=preview.getHeight();
  if(w<=0||h<=0)return;
  Matrix m=new Matrix();
  m.setScale(1280f/w,720f/h,w/2,h/2);
  m.postRotate(source.orientation,w/2,h/2);
  boolean side=source.orientation%180!=0;
  float factor=Math.min(w/(side?720:1280),h/(side?1280:720));
  m.postScale(source.front?-factor:factor,factor,w/2,h/2);
  preview.setTransform(m);preview.setAlpha(1);
 }
 private boolean resumed;
 private void stopCamera(){
  if(webcam!=null){webcam.close();webcam=null;}
  getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
 }
 boolean front; Button lens;
 boolean cameraMode(){return invite!=null&&invite.contains("|cam");}
 int state; View illustration; String address;
 final AtomicBoolean decoding=new AtomicBoolean();
 final Handler handler=new Handler(Looper.getMainLooper());
 final Runnable refresh=new Runnable(){public void run(){
  if(state==2 && !Invite.fresh(scanned,SystemClock.elapsedRealtime())){
   home();status.setText("Code expired. Scan a new QR code from your Mac.");
  }

  if(state==2&&Invite.wireless(invite)&&controlPrompt!=(PhoneControl.current!=null))setupControl();
  String update=Share.message;
  if(update!=null){
   Share.message=null;
   if(webcam!=null&&webcam.stopped)stopCamera();
   if(update.startsWith("Screen sharing over local Wi-Fi"))show(4,"Screen connected","Your Mac can control this phone. Go Home to use other apps. Stop sharing to end control.");
   else if(update.startsWith("Sharing with")) show(4,"Your screen is live","Switch to the app you want to show. Relay hides this screen in the mirror.");
   else if(update.startsWith("Click Connect")) show(3,"Ready to connect","Enter this number in Relay on your Mac to continue.");
   else {invite=null;show(0,"Connect to your Mac",update);}
  }
  if(state==4 && webcam!=null)panel.refresh(webcam);
  if(state==3 && Share.until>0)foot.setText("Waiting for your Mac  ·  "+Math.max(0,(Share.until-SystemClock.elapsedRealtime()+999)/1000)+"s");
  handler.postDelayed(this,state==4&&webcam!=null?100:400);
 }};
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 TextView label(int size,int color,boolean bold){
  TextView t=new TextView(this);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);t.setLineSpacing(dp(3),1);
  if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;
 }
 Button button(boolean main){
  Button b=new Button(this);b.setAllCaps(false);b.setTextSize(17);b.setTextColor(main?0xff061d37:0xffdceaff);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
  bg.setCornerRadius(dp(28));bg.setColor(main?0xffa7dbff:0xff202b3e);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x36a6ceff),bg,null));
  b.setTypeface(Typeface.create("sans-serif-medium",0));b.setMinHeight(dp(48));b.setElevation(0);
  return b;
 }
 void add(LinearLayout root,View view,int height,int gap){
  LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,height);layout.topMargin=dp(gap);root.addView(view,layout);
 }
 String ip(){
  ConnectivityManager cm=getSystemService(ConnectivityManager.class);Network wifi=cm.getActiveNetwork();
  NetworkCapabilities caps=cm.getNetworkCapabilities(wifi);LinkProperties lp=cm.getLinkProperties(wifi);
  if(caps!=null&&lp!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
   for(LinkAddress a:lp.getLinkAddresses())if(a.getAddress() instanceof java.net.Inet4Address&&a.getAddress().isSiteLocalAddress())return a.getAddress().getHostAddress();
  return null;
 }
 boolean controlPrompt;
 void setupControl(){
  boolean ready=PhoneControl.current!=null;
  controlPrompt=ready;
  title.setText(ready?"Allow control this time?":"Enable Relay Control");
  status.setText(ready?"The Mac at "+invite.split("[|]")[1]+" can see your screen, tap, swipe and type across apps until you stop sharing. Only approve your own Mac.":"Open Accessibility, choose Relay Control and turn it on. Return here to approve this session. This permission stays on until revoked.");
  number.setVisibility(View.INVISIBLE);
  primary.setText(ready?"Allow control and share":"Open Accessibility");
  foot.setText(ready?"Stop sharing on either device to end control.":"For viewing only, use Mirror on your Mac.");
 }
 void home(){scanned=-1;invite=null;address=ip();show(0,"Connect to your Mac",address==null?"Connect to the same private Wi-Fi as your Mac. Then tap Check Wi-Fi.":"On your Mac, choose Control, Mirror or Camera. Scan the code shown there.");}
 void show(int next,String heading,String body){
  state=next;primary.setEnabled(true);
  boolean liveCam=next==4&&Share.usingCamera&&webcam!=null;
  stage.setBackground(next==1||liveCam?round(Color.BLACK,26):art);
  stage.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(26));}});
  stage.setClipToOutline(true);
  stage.getLayoutParams().height=dp(next<=1?266:liveCam?270:172);
  stage.requestLayout();illustration.invalidate();
  boolean bright=next!=1&&next!=4&&(getResources().getConfiguration().uiMode&48)==16;
  ((View)stage.getParent().getParent()).setBackgroundColor(bright?0xfff3f6fc:0xff0b101b);
  int bars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
  getWindow().getInsetsController().setSystemBarsAppearance(bright?bars:0,bars);
  title.setTextColor(bright?0xff0a1930:Color.WHITE);
  status.setTextColor(bright?0xff42536b:0xffbdc9dd);
  foot.setTextColor(bright?0xff485973:0xffb8d2df);
  tag.setTextColor(bright?0xff095dc0:0xff9dd9ff);
  remote.setTextColor(bright?0xff142d52:0xffdceaff);
  remote.setButtonTintList(android.content.res.ColorStateList.valueOf(bright?0xff175cc0:0xffa7dbff));
  primary.setTextColor(bright?Color.WHITE:0xff061d37);
  if(!liveCam)panel.expand(false);
  if(next==1)preview.setTransform(new Matrix());
  if(liveCam)primary.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffffaba5));
  else primary.setBackgroundTintList(android.content.res.ColorStateList.valueOf(bright?0xff145cc9:0xffa7dbff));
  if(!liveCam)panel.refresh(null);
  remote.setVisibility(next==2&&cameraMode()?View.VISIBLE:View.GONE);
  if(next==0)remote.setChecked(false);
  status.setVisibility(liveCam?View.GONE:View.VISIBLE);
  title.setVisibility(liveCam?View.GONE:View.VISIBLE);
  tag.setText(new String[]{"RELAY","1   ·   SCAN","2   ·   APPROVE","3   ·   CONNECT","●   LIVE"}[next]);
  title.setText(heading);status.setText(body);
  preview.setAlpha(next==1?1:0);
  illustration.setVisibility(next<=1?View.VISIBLE:View.GONE);
  number.setVisibility(next==1||next==0?View.INVISIBLE:View.VISIBLE);
  number.setText(next==4?"✓":Share.digits);
  number.setAutoSizeTextTypeUniformWithConfiguration(14,Share.digits.length()>4?27:60,1,android.util.TypedValue.COMPLEX_UNIT_SP);number.setPadding(dp(12),0,dp(12),0);number.setMaxLines(1);number.setShadowLayer(dp(12),0,dp(2),0xff03112d);number.setTextSize(next==0?76:Share.digits.length()>4?27:60);
  foot.setText(next==1?"Only scan a code on your own Mac.":next==2?"Your number for Relay on Mac":next==3?"Waiting for your Mac…":next==4?"Encrypted  ·  Local Wi-Fi":"Encrypted  ·  Local Wi-Fi  ·  No audio");
  primary.setText(new String[]{address==null?"Check Wi-Fi":"Scan QR code","Cancel scan","Choose what to share","Cancel connection","Stop sharing"}[next]);
  lens.setVisibility(next==2&&cameraMode()?View.VISIBLE:View.GONE);
  if(next==2&&cameraMode()){
   String quality=invite.endsWith("2160")?"4K UHD":"1080p";
   title.setText("Share your camera");
   status.setText(quality+" to "+invite.split("[|]")[1]+" · Only lens video. Switching apps or locking your phone stops the camera.");
   primary.setText("Start camera");
   lens.setText(front?"Front camera · Switch to rear":"Rear camera · Switch to front");
  }
  if(next==4&&Share.usingCamera){
   number.setVisibility(View.INVISIBLE);
   tag.setText("●   LIVE    /    "+(webcam!=null&&webcam.allowRemote?"MAC CONTROLS ON":"PHONE CONTROLS"));
   if(webcam!=null)panel.refresh(webcam);
   title.setText("Camera live");status.setText("Keep Relay open and your phone sideways. Leaving this screen stops camera sharing.");primary.setText("Stop camera");
   foot.setText("Pinch to zoom  ·  Video only  ·  Keep Relay open");
  }
  secondary.setVisibility(next==2?View.VISIBLE:View.GONE);
 }
 public void onCreate(Bundle b){
  super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
  scroll.setBackgroundColor(0xff0b101b);
  scroll.setOnApplyWindowInsetsListener((v,insets)->{
   Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
   v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
  });
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setGravity(Gravity.CENTER);root.setPadding(dp(22),dp(22),dp(22),dp(22));
  tag=label(12,0xff9dd9ff,true);tag.setLetterSpacing(.16f);add(root,tag,-2,0);
  title=label(29,Color.WHITE,true);title.setLetterSpacing(-.035f);add(root,title,-2,16);
  status=label(16,0xffbdc9dd,false);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(root,status,-2,10);
  stage=new FrameLayout(this);
  art=getDrawable(getResources().getIdentifier("tide","drawable",getPackageName()));
  preview=new TextureView(this);stage.addView(preview,new FrameLayout.LayoutParams(-1,-1));
  preview.addOnLayoutChangeListener((v,l,t,r,bottom,ol,ot,or,ob)->{if(panel!=null&&panel.lens!=null)configurePreview(panel.lens);});
  illustration=new View(this){
   protected void onDraw(Canvas c){
    float u=Math.min(getWidth()/320f,getHeight()/270f);
    c.translate(getWidth()/2f,getHeight()/2f);c.scale(u,u);
    Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);pen.setStrokeCap(Paint.Cap.ROUND);
    if(state==1){
     pen.setColor(0xffabebff);pen.setStrokeWidth(4);
     for(int k=0;k<4;k++){c.drawLine(-103,-103,-73,-103,pen);c.drawLine(-103,-103,-103,-73,pen);c.rotate(90);}
     return;
    }
    pen.setColor(0xe6091837);c.drawRoundRect(-104,-62,74,55,13,13,pen);
    pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(3);pen.setColor(0xffd9f2ff);
    c.drawRoundRect(-104,-62,74,55,13,13,pen);c.drawLine(-113,63,82,63,pen);
    for(int k=0;k<4;k++){float x=-47+(k%2)*31,y=-32+(k/2)*31;c.drawRoundRect(x,y,x+20,y+20,4,4,pen);}
    pen.setStyle(Paint.Style.FILL);pen.setColor(0xff122b5b);c.drawRoundRect(35,-30,105,91,14,14,pen);
    pen.setStyle(Paint.Style.STROKE);pen.setColor(0xff91eaff);c.drawRoundRect(35,-30,105,91,14,14,pen);
    c.drawLine(61,82,79,82,pen);pen.setStrokeWidth(4);c.drawLine(55,27,66,38,pen);c.drawLine(66,38,86,16,pen);
   }
  };
  stage.addView(illustration,new FrameLayout.LayoutParams(-1,-1));
  number=label(60,Color.WHITE,true);number.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
  stage.addView(number,new FrameLayout.LayoutParams(-1,-1));add(root,stage,dp(220),22);
  panel=new CameraPanel(this);add(root,panel,-2,10);
  ScaleGestureDetector pinch=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
   float value;
   public boolean onScaleBegin(ScaleGestureDetector d){
    if(panel.lens==null||panel.report.isEmpty()||panel.minZoom==panel.maxZoom)return false;
    value=Float.parseFloat(panel.report.split(",")[3]);return true;
   }
   public boolean onScale(ScaleGestureDetector d){
    value=Math.max(panel.minZoom,Math.min(panel.maxZoom,value*d.getScaleFactor()));
    panel.send('Z',Math.round(value));return true;
   }
  });
  stage.setOnTouchListener((v,event)->{
   if(state!=4||webcam==null||panel.lens==null)return false;
   if(event.getActionMasked()==MotionEvent.ACTION_DOWN)v.getParent().requestDisallowInterceptTouchEvent(true);
   pinch.onTouchEvent(event);return true;
  });
  remote=new CheckBox(this);remote.setText("Allow camera controls from this Mac");remote.setMinHeight(dp(48));remote.setButtonTintList(android.content.res.ColorStateList.valueOf(0xffa7dbff));remote.setTextColor(0xffdceaff);remote.setFilterTouchesWhenObscured(true);add(root,remote,-2,8);
  foot=label(13,0xffb8d2df,false);add(root,foot,-2,12);
  lens=button(false);add(root,lens,dp(52),12);
  lens.setOnClickListener(v->{
   if(state!=2||invite==null)return;
   front=!front;show(2,"","");
  });
  primary=button(true);primary.setFilterTouchesWhenObscured(true);add(root,primary,dp(56),24);
  secondary=button(false);secondary.setText("Start over");add(root,secondary,dp(52),12);
  secondary.setOnClickListener(v->home());
  primary.setOnClickListener(v->{
   if(state==1){release();home();return;}
   if(state==2&&(!resumed||!hasWindowFocus()||!Invite.fresh(scanned,SystemClock.elapsedRealtime()))){home();return;}
   if(state==2&&Invite.wireless(invite)&&!controlPrompt&&PhoneControl.current!=null){setupControl();return;}
   if(state==2&&Invite.wireless(invite)&&PhoneControl.current==null){
    try{startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
    catch(ActivityNotFoundException e){status.setText("Open Settings → Accessibility → Relay Control.");}
    return;
   }
   if(state==2&&cameraMode()){
    if(!resumed||webcam!=null||Share.phase!=0)return;
    if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0){home();return;}
    Share.usingCamera=true;
    Share.message=null;
    Intent request=new Intent().putExtra("invite",invite).putExtra("scanned",scanned).putExtra("front",front);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    StreamSession current=new StreamSession(this,true,()->{});
    current.allowRemote=remote.isChecked();
    SurfaceTexture texture=preview.getSurfaceTexture();
    if(texture!=null){texture.setDefaultBufferSize(1280,720);current.previewSurface=new Surface(texture);}
    webcam=current;
    new Thread(()->current.stream(request),"Visible camera").start();
    show(3,"Preparing camera","Enter the number on your Mac when the camera is ready.");invite=null;return;
   }
   if(state==2){
    MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
    Intent prompt=Invite.wireless(invite)?manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):manager.createScreenCaptureIntent();
    startActivityForResult(prompt,2);return;
   }
   if(state>=3){if(webcam!=null)stopCamera();else stopService(new Intent(this,Share.class));home();return;}
   if(address==null||ip()==null){home();return;}
   if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0)requestPermissions(new String[]{android.Manifest.permission.CAMERA},1);
   else startCamera();
  });
  scroll.addView(root);setContentView(scroll);home();
  if(Share.phase==3)show(3,"Ready to connect","Enter this number on your Mac and click Connect.");
  if(Share.phase==4)show(4,"Your screen is live","Switch to the app you want to show.");
 }
 public void onRequestPermissionsResult(int id,String[] p,int[] results){
  super.onRequestPermissionsResult(id,p,results);
  if(results.length>0&&results[0]==0)preview.post(()->startCamera());else status.setText("Allow camera access while scanning. You can change this in Android settings.");
 }
 void release(){if(cam!=null){cam.setPreviewCallback(null);cam.release();cam=null;}preview.setAlpha(0);}
 void startCamera(){
  if(webcam!=null||Share.phase!=0||!resumed||cam!=null||isFinishing()||isDestroyed())return;
  if(!preview.isAvailable()){status.setText("Camera is starting. Tap Scan QR code again.");return;}
  show(1,"Scan your Mac","Fit the whole QR code inside the camera view.");
  try{
   preview.setAlpha(1);cam=Camera.open();cam.setDisplayOrientation(90);
   Camera.Parameters params=cam.getParameters();
   if(params.getSupportedFocusModes().contains("continuous-picture"))params.setFocusMode("continuous-picture");
   params.setPreviewFormat(ImageFormat.NV21);cam.setParameters(params);
   cam.setPreviewTexture(preview.getSurfaceTexture());
   Camera.Size dims=cam.getParameters().getPreviewSize();
   float ratio=(float)dims.height/dims.width,viewRatio=(float)preview.getWidth()/preview.getHeight();
   Matrix transform=new Matrix();transform.setScale(Math.max(1,ratio/viewRatio),Math.max(1,viewRatio/ratio),preview.getWidth()/2f,preview.getHeight()/2f);preview.setTransform(transform);
   cam.setPreviewCallback((bytes,c)->{
    if(bytes==null||!decoding.compareAndSet(false,true))return;
    Camera.Size size=c.getParameters().getPreviewSize();
    new Thread(()->{
     try{
      PlanarYUVLuminanceSource src=new PlanarYUVLuminanceSource(bytes,size.width,size.height,0,0,size.width,size.height,false);
      String text=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(src))).getText();
      if(Share.valid(text))runOnUiThread(()->{
       if(cam!=c||!resumed)return;release();invite=text;scanned=SystemClock.elapsedRealtime();
       String mac=text.split("[|]")[1];address=ip();
       if(address==null){home();return;}
       int split=address.lastIndexOf('.')+1;
       Share.digits=mac.startsWith(address.substring(0,split))?address.substring(split):address;
       if(Invite.wireless(invite)){
        show(2,"","");setupControl();
       }else if(invite.endsWith("|usb")){
        show(2,"Control with USB-C","Share with "+mac+" only if this is your Mac. Choose Entire screen. The USB keyboard and mouse can control the whole phone.");
        primary.setText("Share screen");foot.setText("Use a USB data cable · Unplug to stop input");
       }else show(2,"Choose your screen","Share with "+mac+" only if this is your Mac. Android will ask you to select an app or the entire screen.");
      });
     }catch(Exception ignored){}finally{decoding.set(false);}
    }).start();
   });cam.startPreview();
  }catch(Exception e){release();home();status.setText("Camera unavailable. Close other camera apps and try again.");}
 }
 protected void onActivityResult(int id,int result,Intent data){
  super.onActivityResult(id,result,data);
  
  if(id==2&&result==RESULT_OK&&data!=null&&invite!=null&&!cameraMode()&&Invite.fresh(scanned,SystemClock.elapsedRealtime())){
   Intent service=new Intent(this,Share.class).putExtra("invite",invite).putExtra("scanned",scanned).putExtra("grant",data);
   if(Invite.wireless(invite)){
    if(!controlPrompt||PhoneControl.current==null){home();return;}
    service.putExtra("approvedControl",true);
   }
   startForegroundService(service);
   show(3,"Getting ready","Keep this number handy while Relay prepares the connection.");
  }else {home();status.setText("Sharing cancelled. Scan the QR code to try again.");}
  invite=null;
 }
 protected void onResume(){
  super.onResume();resumed=true;if(state==2&&Invite.wireless(invite))setupControl();handler.post(refresh);
  if(state==0 && !java.util.Objects.equals(address,ip()))home();
 }
 public void onWindowFocusChanged(boolean focused){
  super.onWindowFocusChanged(focused);
  if(!focused && webcam!=null)stopCamera();
 }
 protected void onDestroy(){super.onDestroy();}
 protected void onPause(){resumed=false;stopCamera();release();if(state==1)home();handler.removeCallbacks(refresh);super.onPause();}
}
