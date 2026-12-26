package local.relay.screen;
public class LensTests {
 static int passed;
 static void check(boolean ok){if(!ok)throw new AssertionError();passed++;}
 public static void main(String[] args){
  LensSettings lens=new LensSettings(50,800,-12,12,333,31);
  check(lens.report(false,true,true).equals("RC1,50,800,100,-12,12,0,333,31,0,0,1,1"));
  check(lens.set('Z',50));check(!lens.set('Z',49));check(lens.zoom==50);
  check(lens.set('Z',800));check(!lens.set('Z',801));
  check(lens.set('E',116));check(lens.ev==-12);check(!lens.set('E',141));
  check(lens.set('L',1));check(!lens.set('E',130));check(lens.set('L',0));
  for(int op:new int[]{'A','S','T','L'}){check(lens.set(op,1));check(!lens.set(op,2));}
  check(lens.flags==23);check(lens.set('R',0));check(lens.zoom==100&&lens.ev==0&&lens.flags==0);
  LensSettings fixed=new LensSettings(100,100,0,0,0,0);
  for(int op:new int[]{'Z','A','S','T','L','R','X','F'})check(!fixed.set(op,1));
  System.out.println(passed+" camera range, capability and reset checks passed");
 }
}
