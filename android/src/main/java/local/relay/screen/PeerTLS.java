package local.relay.screen;
import javax.net.ssl.*;
import java.security.*;
import java.security.cert.*;
final class PeerTLS {
 static SSLContext context(String pin)throws GeneralSecurityException{
  SSLContext ctx=SSLContext.getInstance("TLSv1.3");
  ctx.init(null,new TrustManager[]{verifier(pin)},null);
  return ctx;
 }
 static X509TrustManager verifier(String pin){
  return new X509TrustManager(){
   public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
   public void checkClientTrusted(X509Certificate[] chain,String auth)throws CertificateException{throw new CertificateException();}
   public void checkServerTrusted(X509Certificate[] chain,String auth)throws CertificateException{
    try{
     if(chain==null||chain.length!=1||!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded()),Invite.unhex(pin)))throw new CertificateException();
     chain[0].checkValidity();
    }catch(GeneralSecurityException e){throw new CertificateException(e);}
   }
  };
 }
}
