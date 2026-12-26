package local.relay.screen;
import java.io.*;
final class InputFrames {
 private int next;
 private final int[] point=new int[4];
 boolean accept(int op,int v)throws IOException{
  if(v<0||v>65535)throw new IOException();
  if(next<4&&op=="XYUV".charAt(next)){
   point[next++]=v;return false;
  }
  if(next==4&&op=='G'&&v>=30&&v<=1500){next=0;return true;}
  if(next!=0)throw new IOException();
  if(op=='T'&&!Character.isISOControl(v)&&!Character.isSurrogate((char)v))return true;
  if(op=='K'&&(v==67||v==66||v==61||v>=19&&v<=22))return true;
  if(op=='N'&&v>=1&&v<=3)return true;
  throw new IOException();
 }
 int[] snapshot(){return point.clone();}
}
