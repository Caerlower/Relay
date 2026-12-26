// One session per process. No persistent identity, wildcard bind or discovery.
#include <openssl/ssl.h>
#include <openssl/rand.h>
#include <openssl/x509.h>
#include <arpa/inet.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <sys/socket.h>
#include <signal.h>
#include <unistd.h>
#include <poll.h>
#include <time.h>
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#define CHECK(x) do { if(!(x)) return 1; } while(0)
static int local(uint32_t x){
 return (x>>24)==10 || (x>>20)==0xac1 || (x>>16)==0xc0a8;
}
static int exact(SSL *s, unsigned char *out,int n){
 while(n>0){ int r=SSL_read(s,out,n); if(r<=0) return 0; out+=r;n-=r; }return 1;
}
static void hex(unsigned char *p){for(int i=0;i<32;i++)printf("%02x",p[i]);}
static void watchdog(int sig){ if(getppid()==1) _exit(0); alarm(1); }
int main(int argc,char **argv){
 signal(SIGPIPE,SIG_IGN); signal(SIGALRM,watchdog);alarm(1);
 struct ifaddrs *list; CHECK(getifaddrs(&list)==0);
 struct sockaddr_in addr={.sin_family=AF_INET,.sin_len=sizeof(addr)};
 uint32_t mask=0;
 for(struct ifaddrs *i=list;i;i=i->ifa_next){
  if(!i->ifa_addr || i->ifa_addr->sa_family!=AF_INET || strcmp(i->ifa_name,"en0") || !(i->ifa_flags&IFF_RUNNING) || !i->ifa_netmask)continue;
  struct in_addr ip=((struct sockaddr_in*)i->ifa_addr)->sin_addr;
  if(local(ntohl(ip.s_addr))){addr.sin_addr=ip;mask=((struct sockaddr_in*)i->ifa_netmask)->sin_addr.s_addr;break;}
 }
 freeifaddrs(list); CHECK(mask && addr.sin_addr.s_addr);
 SSL_CTX *ctx=SSL_CTX_new(TLS_server_method()); CHECK(ctx);
 CHECK(SSL_CTX_set_min_proto_version(ctx,TLS1_3_VERSION));
 SSL_CTX_set_num_tickets(ctx,0);
 EVP_PKEY *key=EVP_PKEY_Q_keygen(NULL,NULL,"EC","prime256v1");CHECK(key);
 X509 *cert=X509_new();CHECK(cert);
 CHECK(X509_set_version(cert,2) && ASN1_INTEGER_set(X509_get_serialNumber(cert),1));
 CHECK(X509_gmtime_adj(X509_getm_notBefore(cert),-60) && X509_gmtime_adj(X509_getm_notAfter(cert),86400));
 X509_NAME *name=X509_get_subject_name(cert);
 CHECK(X509_NAME_add_entry_by_txt(name,"CN",MBSTRING_ASC,(unsigned char*)"Relay",-1,-1,0));
 CHECK(X509_set_issuer_name(cert,name) && X509_set_pubkey(cert,key) && X509_sign(cert,key,EVP_sha256()));
 CHECK(SSL_CTX_use_certificate(ctx,cert) && SSL_CTX_use_PrivateKey(ctx,key));
 unsigned char hash[32],secret[32],got[32];unsigned int len;
 CHECK(X509_digest(cert,EVP_sha256(),hash,&len) && len==32 && RAND_bytes(secret,32)==1);
 // The Mac initiates TCP. Its TLS server role proves the QR-pinned identity.
 struct sockaddr_in peer={.sin_family=AF_INET,.sin_len=sizeof(peer)};
 unsigned port=49152+arc4random_uniform(16384);
 peer.sin_port=htons(port);
 printf("relay3|%s|%u|",inet_ntoa(addr.sin_addr),port);hex(hash);printf("|");hex(secret);
 int inputMode=argc==3 && !strcmp(argv[2],"control4") && strncmp(argv[1],"cam",3);
 CHECK((argc==2 || inputMode) && (!strcmp(argv[1],"cam2160") || !strcmp(argv[1],"cam1080") || !strcmp(argv[1],"720") || !strcmp(argv[1],"1080")));
 printf("|%s\n",argv[1]);fflush(stdout);
 time_t deadline=time(NULL)+120;
 char target[32];CHECK(fgets(target,sizeof(target),stdin) && time(NULL)<deadline);
 target[strcspn(target,"\n")]=0;
 CHECK(inet_pton(AF_INET,target,&peer.sin_addr)==1);
 uint32_t dest=peer.sin_addr.s_addr;
 CHECK(local(ntohl(dest)) && dest!=addr.sin_addr.s_addr && !((dest^addr.sin_addr.s_addr)&mask));
 CHECK((dest&~mask)!=0 && (dest&~mask)!=~mask);

 int idx=if_nametoindex("en0"),ttl=1;
 for(int tries=0;tries<3 && time(NULL)<deadline;tries++){
  int c=socket(AF_INET,SOCK_STREAM,0);
  CHECK(c>=0 && idx && !setsockopt(c,IPPROTO_IP,IP_BOUND_IF,&idx,sizeof(idx)));
  CHECK(!setsockopt(c,IPPROTO_IP,IP_TTL,&ttl,sizeof(ttl)));
  CHECK(!bind(c,(struct sockaddr*)&addr,sizeof(addr)));
  struct timeval tv={5,0};
  CHECK(!setsockopt(c,SOL_SOCKET,SO_RCVTIMEO,&tv,sizeof(tv)) && !setsockopt(c,SOL_SOCKET,SO_SNDTIMEO,&tv,sizeof(tv)));
  if(connect(c,(struct sockaddr*)&peer,sizeof(peer))!=0){close(c);usleep(1500000);continue;}
  SSL *s=SSL_new(ctx);CHECK(s && SSL_set_fd(s,c));
  CHECK(SSL_accept(s)==1 && exact(s,got,32) && !CRYPTO_memcmp(secret,got,32) && time(NULL)<deadline);
  OPENSSL_cleanse(secret,32);OPENSSL_cleanse(got,32);
  CHECK(SSL_write(s,"OK",2)==2);puts("READY");fflush(stdout);
  unsigned char buf[65536];tv.tv_sec=20;setsockopt(c,SOL_SOCKET,SO_RCVTIMEO,&tv,sizeof(tv));
  int cameraMode=!strncmp(argv[1],"cam",3);
  unsigned char control[3];int used=0;
  time_t last=time(NULL);
  while(time(NULL)-last<20){
   struct pollfd events[2]={{c,POLLIN,0},{STDIN_FILENO,POLLIN,0}};
   int pending=SSL_pending(s);
   int count=poll(events,(cameraMode||inputMode)?2:1,pending?0:500);
   if(count<0)continue;
   if((cameraMode||inputMode) && (events[1].revents&POLLIN)){
    ssize_t gotBytes=read(STDIN_FILENO,control+used,3-used);
    if(gotBytes<=0)break;
    used+=(int)gotBytes;
    if(used==3){
     CHECK(control[0] && strchr(inputMode?"XYUVGTKN":"ZETLSAFR",control[0]) && SSL_write(s,control,3)==3);
     used=0;
    }
   }
   if((cameraMode||inputMode) && (events[1].revents&(POLLHUP|POLLERR|POLLNVAL)))break;
   if(!pending&&!events[0].revents)continue;
   int r=SSL_read(s,buf,sizeof(buf));if(r<=0)break;
   last=time(NULL);
   CHECK(fwrite(buf,1,r,stdout)==r && fflush(stdout)==0);}
  SSL_free(s);close(c);return 0;
 }
 return 2;
}
