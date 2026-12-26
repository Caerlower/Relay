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

import static local.relay.screen.Share.*;
final class StreamSession {
 private final Context context;
 private final boolean usingCamera;
 private final Runnable finished;
 volatile CameraSource source;
 volatile Surface previewSurface;
 volatile boolean allowRemote,switching;
 private volatile boolean flip;
 private long lastFlip=-2000;
 synchronized void command(int op,int value){
  CameraSource active=source;
  if(stopped||!usingCamera||active==null||phase!=4||switching)return;
  if(op=='F'&&value==0&&(active.settings.capabilities&8)!=0){
   long now=SystemClock.elapsedRealtime();
   if(now-lastFlip>=1500){lastFlip=now;flip=true;}
  }else active.change(op,value);
 }
 Rect bounds;
 private volatile PhoneControl control;
 private void readControls(SSLSocket tls){
  try{
   DataInputStream input=new DataInputStream(tls.getInputStream());
   long window=SystemClock.elapsedRealtime();int count=0;
   InputFrames frames=new InputFrames();
   while(!stopped){
    int op=input.read();
    if(op<0||control==null&&(!allowRemote||!usingCamera||"ZETLSAFR".indexOf(op)<0))break;
    int value=input.readUnsignedShort();
    long now=SystemClock.elapsedRealtime();
    if(now-window>=1000){window=now;count=0;}
    if(++count>100)break;
    if(control!=null){
     if(frames.accept(op,value))control.post(this,op,value,frames.snapshot());
    }else command(op,value);
   }
  }catch(IOException ignored){}finally{close();}
 }
 private void switchLens(Surface video)throws Exception{
  switching=true;flip=false;
  CameraSource previous=source;
  try{
   CameraSource next;
   try{next=new CameraSource(context,!previous.front,previous.height==2160);}
   catch(Exception e){return;}
   previous.releaseForSwitch();
   if(stopped)return;
   source=next;
   try{if(!stopped)next.start(video,previewSurface,allowRemote);}
   catch(Exception error){
    next.releaseForSwitch();if(stopped)return;
    source=new CameraSource(context,previous.front,previous.height==2160);
    if(!stopped)source.start(video,previewSurface,allowRemote);
   }
  }finally{switching=false;}
 }
 volatile boolean stopped;
 volatile Socket socket;
 volatile ServerSocket listener;
 volatile MediaProjection projection;
 private ConnectivityManager.NetworkCallback networkGuard;
 private synchronized void watch(ConnectivityManager cm,Network expected,InetAddress own) throws IOException {
  if(stopped)throw new IOException();
  networkGuard=new ConnectivityManager.NetworkCallback(){
   public void onLost(Network n){if(expected.equals(n))close();}
   public void onAvailable(Network n){if(!expected.equals(n))close();}
   public void onCapabilitiesChanged(Network n,NetworkCapabilities c){
    if(!expected.equals(n)||!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))close();
   }
   public void onLinkPropertiesChanged(Network n,LinkProperties links){
    if(!expected.equals(n)||links.getLinkAddresses().stream().noneMatch(a->own.equals(a.getAddress())))close();
   }
  };
  cm.registerDefaultNetworkCallback(networkGuard);
  if(!expected.equals(cm.getActiveNetwork()))throw new IOException();
 }

 StreamSession(Context context,boolean camera,Runnable finished){
  this.context=context;this.usingCamera=camera;this.finished=finished;
 }
 SSLSocket connect(String[] f,long scanned)throws Exception{
  InetAddress ip=InetAddresses.parseNumericAddress(f[1]);
  ConnectivityManager cm=context.getSystemService(ConnectivityManager.class);Network wifi=cm.getActiveNetwork();
  NetworkCapabilities caps=cm.getNetworkCapabilities(wifi);LinkProperties lp=cm.getLinkProperties(wifi);
  if(caps==null||lp==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))throw new IOException();
  InetAddress own=null;
  for(LinkAddress a:lp.getLinkAddresses()){
   if(a.getAddress() instanceof Inet4Address&&a.getAddress().isSiteLocalAddress()&&a.getPrefixLength()>0&&new IpPrefix(a.getAddress(),a.getPrefixLength()).contains(ip))own=a.getAddress();
  }
  if(own==null||ip.equals(own)||stopped)throw new IOException();
  watch(cm,wifi,own);
  Socket raw;
  try(ServerSocket server=new ServerSocket()){
   listener=server;
   if(stopped)throw new IOException();
   server.bind(new InetSocketAddress(own,Integer.parseInt(f[2])),1);
   long deadline=Math.min(SystemClock.elapsedRealtime()+90000,scanned+Invite.LIMIT);
   phase=3;until=deadline;message="Click Connect on your Mac ("+f[1]+").";
   while(true){
    long left=deadline-SystemClock.elapsedRealtime();if(left<=0||stopped)throw new IOException();
    server.setSoTimeout((int)left);
    raw=server.accept();
    if(ip.equals(raw.getInetAddress()))break;
    raw.close();
   }
  }
  listener=null;socket=raw;if(stopped)throw new IOException();
  raw.setSoTimeout(6000);raw.setTcpNoDelay(true);
  SSLContext ctx=PeerTLS.context(f[3]);
  SSLSocket tls=(SSLSocket)ctx.getSocketFactory().createSocket(raw,f[1],Integer.parseInt(f[2]),true);
  tls.setUseClientMode(true);tls.setEnabledProtocols(new String[]{"TLSv1.3"});tls.startHandshake();
  if(!"TLSv1.3".equals(tls.getSession().getProtocol()))throw new IOException();
  if(stopped||!Invite.fresh(scanned,SystemClock.elapsedRealtime()))throw new IOException();
  tls.getOutputStream().write(Invite.unhex(f[4]));DataInputStream in=new DataInputStream(tls.getInputStream());
  if(in.readUnsignedShort()!=0x4f4b)throw new IOException();
  return tls;
 }
 void stream(Intent intent){
  MediaCodec codec=null;VirtualDisplay display=null;Surface surface=null;
  try{
   String q=intent.getStringExtra("invite");if(stopped||!valid(q)||usingCamera!=q.contains("|cam"))throw new IOException();String[] f=q.split("[|]");
   if(usingCamera)source=new CameraSource(context,intent.getBooleanExtra("front",false),f[5].equals("cam2160"));
   long scanned=intent.getLongExtra("scanned",-1);
   if(!Invite.fresh(scanned,SystemClock.elapsedRealtime()))throw new IOException();
   SSLSocket tls=connect(f,scanned);if(stopped||!Invite.fresh(scanned,SystemClock.elapsedRealtime()))return;
   OutputStream out=tls.getOutputStream();tls.setSoTimeout(0);

   int w,h,rate;
   if(source!=null){w=source.width;h=source.height;rate=source.bitrate;}
   else {
   projection=context.getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,intent.getParcelableExtra("grant",Intent.class));
   projection.registerCallback(new MediaProjection.Callback(){public void onStop(){close();}},new Handler(Looper.getMainLooper()));
   Rect r=context.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
   bounds=new Rect(r);
   int limit=Integer.parseInt(f[5]);double factor=Math.min(1.0,(double)limit/Math.min(r.width(),r.height()));
   w=(int)(r.width()*factor)/2*2;h=(int)(r.height()*factor)/2*2;
   rate=limit==1080?12000000:5000000;
   }
   MediaFormat fmt=MediaFormat.createVideoFormat("video/avc",w,h);
   fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
   fmt.setInteger(MediaFormat.KEY_FRAME_RATE,30);fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
   fmt.setInteger(MediaFormat.KEY_BIT_RATE,rate);
   if(source==null)fmt.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER,250000L);
   codec=source!=null?MediaCodec.createByCodecName(source.codec):MediaCodec.createEncoderByType("video/avc");codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
   surface=codec.createInputSurface();codec.start();
   if(stopped)return;
   if(source!=null){if(stopped)return;source.start(surface,previewSurface,allowRemote);if(stopped)return;}
   else display=projection.createVirtualDisplay("Relay",w,h,context.getResources().getConfiguration().densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null);
   if(Invite.wireless(q)){
    control=PhoneControl.current;
    if(!intent.getBooleanExtra("approvedControl",false)||control==null||!control.attach(this))throw new IOException();
   }
   synchronized(this){if(stopped)return;phase=4;until=0;message=Invite.wireless(q)?"Screen sharing over local Wi-Fi · Check input on your Mac":"Sharing with "+f[1]+" over local Wi-Fi · TLS 1.3";}
   new Thread(()->readControls(tls),"Relay connection").start();
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();byte[] buf=new byte[65536];
   String lastReport="";
   while(!stopped){
    if(flip&&source!=null){
     switchLens(surface);if(stopped)return;
     Bundle request=new Bundle();request.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME,0);
     codec.setParameters(request);lastReport="";
    }
    if(source!=null&&!lastReport.equals(source.report)){
     lastReport=source.report;
     // Private non-video NAL. Relay strips this before decoding or publishing.
     out.write(new byte[]{0,0,0,1,30});out.write(lastReport.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
     out.write(new byte[]{0,0,0,1});
    }
    if(source!=null&&source.failed)throw new IOException("Camera disconnected. Close other camera apps and try again.");
    int index=codec.dequeueOutputBuffer(info,100000);
    if(index<0)continue;
    ByteBuffer data=codec.getOutputBuffer(index);
    while(data.hasRemaining()){int n=Math.min(buf.length,data.remaining());data.get(buf,0,n);out.write(buf,0,n);}
    out.write(new byte[]{0,0,0,1,9,16,0,0,0,1});codec.releaseOutputBuffer(index,false);
   }
  }catch(Exception e){if(!stopped)message=usingCamera?(e instanceof IOException&&e.getMessage()!=null&&e.getMessage().contains("Try ")?e.getMessage():"Camera connection ended. Check Wi-Fi, close other camera apps and try 1080p."):projection==null?"Secure connection failed. Check Wi-Fi and create a new QR code.":"Encoder stopped. Try 720p.";}
  finally{
   close();
   if(display!=null)display.release();if(surface!=null)surface.release();if(codec!=null)codec.release();
  }
 }
 void closeSocket(){try{if(listener!=null)listener.close();}catch(Exception ignored){}try{if(socket!=null)socket.close();}catch(Exception ignored){}}

 synchronized void close(){
  boolean first=!stopped;
  stopped=true;

  if(control!=null)control.detach(this);
  closeSocket();
  if(networkGuard!=null){
   try{context.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkGuard);}catch(IllegalArgumentException ignored){}
   networkGuard=null;
  }
  if(source!=null)source.close();
  if(previewSurface!=null){previewSurface.release();previewSurface=null;}
  if(projection!=null){MediaProjection current=projection;projection=null;current.stop();}
  if(first){
   phase=0;until=0;
   if(message==null||message.startsWith("Screen sharing over")||message.startsWith("Sharing")||message.startsWith("Click Connect"))
    message=usingCamera?"Camera stopped. Keep Relay open while using the webcam.":"Screen sharing stopped.";
   finished.run();
  }
 }
}
