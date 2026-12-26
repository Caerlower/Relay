package local.relay.screen;
import java.security.*;
import java.security.cert.*;
import javax.net.ssl.*;
import java.util.*;

public class SecurityChecks {
 static int passed;
 static void check(boolean ok){if(!ok)throw new AssertionError();passed++;}
 static void rejected(X509TrustManager verifier,X509Certificate[] chain)throws Exception{
  try{verifier.checkServerTrusted(chain,"EC");throw new AssertionError();}
  catch(CertificateException expected){passed++;}
 }
 public static void main(String[] args)throws Exception{
  String q="relay3|192.168.1.50|49152|"+"a".repeat(64)+"|"+"b".repeat(64)+"|cam2160";
  for(String mode:new String[]{"1080","720","cam1080","cam2160"})check(Invite.valid(q.replace("cam2160",mode)));
  for(String mode:new String[]{"1080|usb","720|usb","1080|control4","720|control4"})check(Invite.valid(q.replace("cam2160",mode)));
  for(String mode:new String[]{"cam1080|usb","cam2160|bt","1080|bt|usb","720|bt|","1080|usb|usb","720|other","1080|usb|"})check(!Invite.valid(q.replace("cam2160",mode)));
  String bt=q.replace("cam2160","1080|le:"+"b".repeat(32));
  check(!Invite.valid(bt));
  check(Invite.wireless(q.replace("cam2160","1080|control4")));
  check(!Invite.wireless(q.replace("cam2160","1080")));
  check(!Invite.wireless(q+"|control4"));
  check(!Invite.valid(bt+"b"));check(!Invite.valid(bt.replace("le:","bt:")));check(!Invite.valid(bt.replace("1080","cam1080")));
  for(String host:new String[]{"10.0.0.1","172.16.0.9","172.31.255.254"})check(Invite.valid(q.replace("192.168.1.50",host)));
  for(String host:new String[]{"localhost","example.org","::1","127.0.0.1","169.254.1.1","172.32.0.1","8.8.8.8","192.168.0.256","10.0.00.1","192.168.1","172.15.1.4"})check(!Invite.valid(q.replace("192.168.1.50",host)));
  for(String bad:new String[]{null,"",q+"|",q+"\n",q.replace("49152","65536"),q.replace("49152","49151"),q.replace("cam2160","audio"),q.replace("aaa","ZZZ"),q.replace("bbb","b")})check(!Invite.valid(bad));
  check(!Invite.fresh(-1,11));check(!Invite.fresh(100,50));check(Invite.fresh(100,120099));check(!Invite.fresh(100,120100));
  KeyStore store=KeyStore.getInstance("PKCS12");
  try(var in=new java.io.FileInputStream(args[0])){store.load(in,"test-only".toCharArray());}
  X509Certificate c=(X509Certificate)store.getCertificate("fixture");
  String pin=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(c.getEncoded()));
  X509TrustManager verifier=PeerTLS.verifier(pin);
  verifier.checkServerTrusted(new X509Certificate[]{c},"EC");passed++;
  rejected(verifier,null);rejected(verifier,new X509Certificate[0]);rejected(verifier,new X509Certificate[]{c,c});
  rejected(PeerTLS.verifier("0".repeat(64)),new X509Certificate[]{c});
  check(PeerTLS.context(pin).getProtocol().equals("TLSv1.3"));
  System.out.println(passed+" validation, expiry and certificate checks passed");
 }
}
