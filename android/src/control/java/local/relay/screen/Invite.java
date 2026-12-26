package local.relay.screen;

// Invitations are parsed as data only. Never resolve a host name from a QR code.
final class Invite {
 static final long LIMIT=120000L;
 static boolean fresh(long scanned,long now){return scanned>=0&&now>=scanned&&now-scanned<LIMIT;}
 static boolean valid(String text){
  if(text==null||text.length()>232)return false;
  String[] f=text.split("[|]",-1);
  boolean control=f.length==7&&("usb".equals(f[6])||"control4".equals(f[6]))&&("720".equals(f[5])||"1080".equals(f[5]));
  if((f.length!=6&&!control)||!"relay3".equals(f[0])||!f[2].matches("[0-9]{5}")||
     !f[3].matches("[0-9a-f]{64}")||!f[4].matches("[0-9a-f]{64}")||
     !f[5].matches("720|1080|cam1080|cam2160"))return false;
  int port=Integer.parseInt(f[2]);
  if(port<49152||port>65535)return false;
  String[] pieces=f[1].split("[.]",-1);
  if(pieces.length!=4)return false;
  int[] ip=new int[4];
  for(int i=0;i<4;i++){
   if(!pieces[i].matches("0|[1-9][0-9]{0,2}"))return false;
   ip[i]=Integer.parseInt(pieces[i]);
   if(ip[i]>255)return false;
  }
  return ip[0]==10||(ip[0]==172&&ip[1]>=16&&ip[1]<=31)||(ip[0]==192&&ip[1]==168);
 }
 static boolean wireless(String q){return q!=null&&q.endsWith("|control4")&&valid(q);}
 static byte[] unhex(String text){
  if(!text.matches("[0-9a-f]{64}"))throw new IllegalArgumentException();
  byte[] bytes=new byte[32];
  for(int i=0;i<32;i++)bytes[i]=(byte)Integer.parseInt(text.substring(2*i,2*i+2),16);
  return bytes;
 }
}
