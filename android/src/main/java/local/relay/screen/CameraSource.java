package local.relay.screen;

import android.annotation.SuppressLint;
import android.content.Context;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.*;
import android.os.*;
import android.util.*;
import android.view.Surface;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class CameraSource implements AutoCloseable {
 final CameraManager manager;
 final String id;
 final int width,height,bitrate;
 final String codec;
 final HandlerThread worker=new HandlerThread("Relay camera");
 final AtomicBoolean closed=new AtomicBoolean();
 volatile CameraDevice device;
 volatile CameraCaptureSession session;
 volatile boolean failed;
 CameraSource(Context context,boolean front,boolean uhd)throws Exception {
  manager=context.getSystemService(CameraManager.class);
  width=uhd?3840:1920;height=uhd?2160:1080;bitrate=uhd?36000000:12000000;
  this.front=front;
  id=findLens(front);
  if(id==null)throw new IOException("This lens cannot output that size. Try the rear camera or 1080p.");
  CameraCharacteristics info=manager.getCameraCharacteristics(id);
  Range<Float> ratios=info.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
  Range<Integer> ev=info.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
  Rational step=info.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
  int caps=0;
  if(Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)))caps|=1;
  if(Boolean.TRUE.equals(info.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE)))caps|=2;
  if(contains(info.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES),1)&&!uhd)caps|=4;
  if(findLens(!front)!=null)caps|=8;
  if(contains(info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES),CaptureRequest.CONTROL_AF_MODE_AUTO))caps|=16;
  hasZoom=ratios!=null;
  settings=new LensSettings(ratios==null?100:(int)Math.ceil(ratios.getLower()*100.0f),ratios==null?100:(int)Math.floor(ratios.getUpper()*100.0f),
     ev==null?0:ev.getLower(),ev==null?0:ev.getUpper(),step==null?0:Math.round(step.floatValue()*1000),caps);
  Integer angle=info.get(CameraCharacteristics.SENSOR_ORIENTATION);orientation=angle==null?90:angle;
  Size[] previews=info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(android.graphics.SurfaceTexture.class);
  canPreview=previews!=null&&Arrays.asList(previews).contains(new Size(1280,720));
  String encoder=null;
  for(MediaCodecInfo encoderInfo:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
   if(!encoderInfo.isEncoder()||!encoderInfo.isHardwareAccelerated()||!Arrays.asList(encoderInfo.getSupportedTypes()).contains("video/avc"))continue;
   MediaCodecInfo.CodecCapabilities encoderCaps=encoderInfo.getCapabilitiesForType("video/avc");
   MediaCodecInfo.VideoCapabilities video=encoderCaps.getVideoCapabilities();
   if(video.areSizeAndRateSupported(width,height,30)&&video.getBitrateRange().contains(bitrate)&&Arrays.stream(encoderCaps.colorFormats).anyMatch(x->x==MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)){encoder=encoderInfo.getName();break;}
  }
  if(encoder==null)throw new IOException("Hardware encoding unavailable at this quality. Try 1080p.");
  codec=encoder;
 }
 final boolean front,hasZoom,canPreview;
 final int orientation;
 final LensSettings settings;
 volatile String report="";
 volatile boolean previewOn;
 private boolean remote;
 private Handler handler;
 private CaptureRequest.Builder builder;
 private Surface target,preview;
 private final CountDownLatch ready=new CountDownLatch(1),released=new CountDownLatch(1);
 private static boolean contains(int[] values,int value){return values!=null&&Arrays.stream(values).anyMatch(x->x==value);}
 String findLens(boolean front)throws Exception {
  
  for(String candidate:manager.getCameraIdList()){
   CameraCharacteristics ch=manager.getCameraCharacteristics(candidate);
   if(!Objects.equals(ch.get(CameraCharacteristics.LENS_FACING),front?CameraCharacteristics.LENS_FACING_FRONT:CameraCharacteristics.LENS_FACING_BACK))continue;
   StreamConfigurationMap map=ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
   if(map==null)continue;
   Size[] sizes=map.getOutputSizes(MediaCodec.class);
   if(sizes!=null&&Arrays.asList(sizes).contains(new Size(width,height))){return candidate;}
  }
  return null;
 }
 private void report(){report=settings.report(front,remote,previewOn);}
 private void apply()throws Exception{
  if(closed.get()||session==null)return;
  if(hasZoom)builder.set(CaptureRequest.CONTROL_ZOOM_RATIO,settings.zoom/100f);
  if(settings.maxEV>settings.minEV)builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,settings.ev);
  if((settings.capabilities&1)!=0)builder.set(CaptureRequest.FLASH_MODE,(settings.flags&1)!=0?CaptureRequest.FLASH_MODE_TORCH:CaptureRequest.FLASH_MODE_OFF);
  if((settings.capabilities&2)!=0)builder.set(CaptureRequest.CONTROL_AE_LOCK,(settings.flags&2)!=0);
  if((settings.capabilities&4)!=0)builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,(settings.flags&4)!=0?1:0);
  session.setRepeatingRequest(builder.build(),null,handler);
  report();
 }
 void change(int op,int value){
  if(closed.get()||handler==null)return;
  handler.post(()->{
   if(closed.get()||session==null)return;
   int prevZoom=settings.zoom,prevEV=settings.ev,prevFlags=settings.flags;
   if(!settings.set(op,value))return;
   try{
    if(op=='A'||(op=='R'&&(prevFlags&16)!=0)){
     builder.set(CaptureRequest.CONTROL_AF_TRIGGER,(settings.flags&16)!=0?CaptureRequest.CONTROL_AF_TRIGGER_START:CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);
     session.capture(builder.build(),null,handler);
     builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
    }
    apply();
   }catch(Exception error){
    settings.zoom=prevZoom;settings.ev=prevEV;settings.flags=prevFlags;
    try{builder.set(CaptureRequest.CONTROL_AF_TRIGGER,0);apply();}catch(Exception fatal){failed=true;}
   }
  });
 }
 private void configure(boolean dual){
  if(closed.get())return;
  try{
   builder=device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
   builder.addTarget(target);
   if(dual)builder.addTarget(preview);
   CameraCharacteristics info=manager.getCameraCharacteristics(id);
   Range<Integer>[] ranges=info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
   if(ranges!=null&&Arrays.asList(ranges).contains(new Range<Integer>(30,30)))builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,new Range<Integer>(30,30));
   device.createCaptureSession(dual?Arrays.asList(target,preview):Collections.singletonList(target),new CameraCaptureSession.StateCallback(){
    public void onConfigured(CameraCaptureSession capture){
     synchronized(CameraSource.this){
      if(closed.get()){capture.close();return;}
      session=capture;previewOn=dual;
      try{apply();}catch(Exception e){failed=true;}
      ready.countDown();
     }
    }
    public void onConfigureFailed(CameraCaptureSession capture){
     capture.close();if(dual&&!closed.get())configure(false);else{failed=true;ready.countDown();}
    }
   },handler);
  }catch(Exception e){if(dual&&!closed.get())configure(false);else{failed=true;ready.countDown();}}
 }
 @SuppressLint("MissingPermission")
 void start(Surface video,Surface display,boolean allowRemote)throws Exception {
  synchronized(this){
   if(closed.get())throw new IOException("Camera stopped");
   target=video;preview=display;remote=allowRemote;
   worker.start();handler=new Handler(worker.getLooper());
   manager.openCamera(id,new CameraDevice.StateCallback(){
    public void onOpened(CameraDevice camera){
     device=camera;
     if(closed.get()){camera.close();return;}
     configure(canPreview&&preview!=null&&preview.isValid());
    }
    public void onClosed(CameraDevice camera){released.countDown();worker.quitSafely();}
    public void onDisconnected(CameraDevice camera){failed=true;camera.close();ready.countDown();}
    public void onError(CameraDevice camera,int error){failed=true;camera.close();ready.countDown();}
   },handler);
  }
  if(!ready.await(6,TimeUnit.SECONDS)||failed||closed.get())throw new IOException("Camera unavailable. Try 1080p.");
 }
 void releaseForSwitch()throws InterruptedException {close();released.await(1200,TimeUnit.MILLISECONDS);}
 public synchronized void close(){
  if(!closed.compareAndSet(false,true))return;
  ready.countDown();
  if(session!=null)session.close();
  if(device!=null)device.close();
  if(handler!=null)handler.postDelayed(()->worker.quitSafely(),2000);
 }
}
