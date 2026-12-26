package local.relay.screen;

// Fixed-size, range-checked camera commands. No system or screen controls.
final class LensSettings {
 final int minZoom,maxZoom,minEV,maxEV,evStep,capabilities;
 static final int TORCH=1, LOCK=2, STABILIZE=4, FLIP=8, FOCUS=16;
 int zoom=100,ev=0,flags=0;
 LensSettings(int min,int max,int low,int high,int step,int caps){
  minZoom=Math.max(1,Math.min(100,min));maxZoom=Math.max(100,Math.min(10000,max));
  minEV=Math.max(-127,Math.min(0,low));maxEV=Math.min(127,Math.max(0,high));
  evStep=step;capabilities=caps;
 }
 boolean set(int op,int n){
  switch(op){
   case 'Z': if(n<minZoom||n>maxZoom)return false;zoom=n;return true;
   case 'E': if(n-128<minEV||n-128>maxEV||(flags&LOCK)!=0)return false;ev=n-128;return true;
   case 'R': if(n!=0)return false;zoom=100;ev=flags=0;return true;
   case 'T':case 'L':case 'S':case 'A':
    int bit=op=='T'?TORCH:op=='L'?LOCK:op=='S'?STABILIZE:FOCUS;
    if((capabilities&bit)==0||(n!=0&&n!=1))return false;
    flags=n==1?flags|bit:flags&~bit;return true;
   default:return false;
  }
 }
 String report(boolean front,boolean remote,boolean preview){
  return "RC1,"+minZoom+","+maxZoom+","+zoom+","+minEV+","+maxEV+","+ev+","+evStep+","+capabilities+","+flags+","+(front?1:0)+","+(remote?1:0)+","+(preview?1:0);
 }
}
