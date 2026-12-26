package local.relay.screen;
import java.io.IOException;
class InputTests {
 static void reject(String ops,int value)throws Exception{
  InputFrames f=new InputFrames();
  try{for(char op:ops.toCharArray())f.accept(op,value);}
  catch(IOException expected){return;}
  throw new AssertionError(ops);
 }
 public static void main(String[] args)throws Exception{
  InputFrames f=new InputFrames();
  for(int i=0;i<4;i++)if(f.accept("XYUV".charAt(i),i*100))throw new AssertionError();
  int[] old=f.snapshot();
  if(!f.accept('G',50)||!f.accept('T','a')||!f.accept('K',67)||!f.accept('N',2))throw new AssertionError();
  f.accept('X',65535);
  if(old[0]!=0||old[3]!=300)throw new AssertionError();
  reject("G",40);reject("XYK",67);reject("XYUVG",0);reject("XYUVG",1501);
  reject("N",4);reject("K",26);reject("T",0xd800);reject("Z",100);reject("X",-1);
  System.out.println("Input framing, bounds and command isolation passed");
 }
}
