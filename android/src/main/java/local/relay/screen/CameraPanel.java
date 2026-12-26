package local.relay.screen;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

final class CameraPanel extends LinearLayout {
 final Main host;
 boolean expanded;
 final Button adjust;
 final TextView zoomValue,lightValue;
 final SeekBar zoom,light;
 final LinearLayout presets,options;
 final Button flip,torch,lock,stable,focus;
 StreamSession stream;
 CameraSource lens;
 String report="";
 int minZoom=100,maxZoom=100,minEV,maxEV,flags,step;
 CameraPanel(Main owner){
  super(owner);host=owner;setOrientation(VERTICAL);
  zoomValue=host.label(15,0xffa7dbff,true);host.add(this,zoomValue,-2,0);
  zoom=bar("Zoom",'Z');presets=row();
  LinearLayout tools=row();flip=key(tools,"Flip",'F',0);adjust=item(tools,"Adjust ＋");key(tools,"Reset",'R',0);
  lightValue=host.label(14,0xffdceaff,true);host.add(this,lightValue,-2,9);
  light=bar("Exposure compensation",'E');
  options=row();torch=key(options,"Torch",'T',1);lock=key(options,"AE lock",'L',2);focus=key(options,"AF lock",'A',16);
  stable=key(options,"Stabilize",'S',4);
  adjust.setOnClickListener(v->expand(!expanded));expand(false);
  setVisibility(GONE);
 }
 void expand(boolean show){
  expanded=show;adjust.setText(show?"Adjust −":"Adjust ＋");
  for(View v:new View[]{lightValue,light,options})v.setVisibility(show?VISIBLE:GONE);
 }
 LinearLayout row(){
  LinearLayout r=new LinearLayout(host);r.setGravity(Gravity.CENTER);host.add(this,r,-2,7);return r;
 }
 Button item(LinearLayout r,String label){
  Button b=host.button(false);b.setText(label);b.setTextSize(13);b.setPadding(0,0,0,0);b.setFilterTouchesWhenObscured(true);
  LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,host.dp(48),1);params.setMargins(host.dp(2),0,host.dp(2),0);r.addView(b,params);return b;
 }
 Button key(LinearLayout r,String text,int command,int bit){
  Button b=item(r,text);b.setOnClickListener(v->send(command,bit==0?0:((flags&bit)==0?1:0)));return b;
 }
 void send(int op,int val){if(stream!=null&&!stream.stopped)stream.command(op,val);}
 SeekBar bar(String label,int op){
  SeekBar slider=new SeekBar(host);slider.setContentDescription(label);
  android.content.res.ColorStateList blue=android.content.res.ColorStateList.valueOf(0xff95d4ff);
  slider.setThumbTintList(blue);slider.setProgressTintList(blue);host.add(this,slider,host.dp(48),0);
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar s){}
   public void onStopTrackingTouch(SeekBar s){report="";}
   public void onProgressChanged(SeekBar s,int n,boolean user){
    if(!user)return;
    if(op=='Z'){
     int value=(int)Math.round(minZoom*Math.pow(maxZoom/(double)minZoom,n/1000.0));
     zoomValue.setText(zoomText(value));send(op,value);
    }else{lightValue.setText(evText(n+minEV));send(op,128+n+minEV);}
   }
  });return slider;
 }
 String zoomText(int value){return String.format(Locale.US,"Zoom   %.2f×",value/100.0);}
 String evText(int value){return String.format(Locale.US,"Exposure   %+.1f EV",value*step/1000.0);}
 void mark(Button b,int cap,int bit){b.setVisibility((cap&bit)!=0?VISIBLE:GONE);b.setTextColor((flags&bit)!=0?0xffa7dbff:0xffe4ebfa);b.setSelected((flags&bit)!=0);b.setStateDescription((flags&bit)!=0?"On":"Off");}
 void refresh(StreamSession active){
  stream=active;
  if(active==null||active.stopped||active.source==null||active.source.report.isEmpty()){setVisibility(GONE);lens=null;return;}
  setVisibility(VISIBLE);
  CameraSource current=active.source;
  if(lens==current&&report.equals(current.report))return;
  boolean changed=lens!=current;
  lens=current;report=current.report;String[] f=report.split(",");
  minZoom=Integer.parseInt(f[1]);maxZoom=Integer.parseInt(f[2]);int value=Integer.parseInt(f[3]);
  minEV=Integer.parseInt(f[4]);maxEV=Integer.parseInt(f[5]);int compensation=Integer.parseInt(f[6]);
  step=Integer.parseInt(f[7]);int caps=Integer.parseInt(f[8]);flags=Integer.parseInt(f[9]);
  if(changed){
   presets.removeAllViews();
   for(int amount:new int[]{50,100,200,300,500}){
    if(amount<minZoom||amount>maxZoom)continue;
    Button b=item(presets,amount==50?"0.5×":(amount/100)+"×");b.setTag(amount);b.setOnClickListener(v->send('Z',amount));
   }
   host.configurePreview(lens);
  }
  for(int i=0;i<presets.getChildCount();i++){
   Button b=(Button)presets.getChildAt(i);
   boolean on=(int)b.getTag()==value;b.setSelected(on);
   b.setTextColor(on?0xff071c35:0xffebf4ff);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(on?0xffa7dbff:0xff162139));
  }
  zoom.setEnabled(maxZoom>minZoom);
  if(!zoom.isPressed()){
   zoom.setMax(1000);zoom.setProgress(maxZoom==minZoom?0:(int)Math.round(Math.log(value/(double)minZoom)/Math.log(maxZoom/(double)minZoom)*1000));
   zoomValue.setText(zoomText(value));
  }
  if(!light.isPressed()){light.setMax(maxEV-minEV);light.setProgress(compensation-minEV);lightValue.setText(evText(compensation));}
  light.setEnabled(maxEV>minEV&&(flags&2)==0);
  mark(torch,caps,1);mark(lock,caps,2);mark(stable,caps,4);mark(focus,caps,16);
  flip.setEnabled((caps&8)!=0);flip.setText(lens.front?"Use rear":"Use front");
 }
}
