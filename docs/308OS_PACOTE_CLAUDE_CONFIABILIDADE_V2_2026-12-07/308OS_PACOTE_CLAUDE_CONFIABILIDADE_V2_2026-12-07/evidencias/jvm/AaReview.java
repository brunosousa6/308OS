import br.os308.shell.projection.*;
import br.os308.shell.media.*;
import br.os308.shell.vehicle.*;
import java.util.*;
public class AaReview {
 static class E implements EmbeddedAaProjection.Engine {
  boolean b; int mask; int keys;
  public boolean present(){return true;} public boolean bound(){return b;}
  public boolean bind(EmbeddedAaProjection t){b=true;return true;} public void unbind(){b=false;mask=0;}
  public void connectUsb(){} public void releaseUpdateHold(){} public void disconnect(){}
  public void suspendForReverse(boolean v){mask=v?mask|1:mask&~1;}
  public void suspendForCall(boolean v){mask=v?mask|2:mask&~2;}
  public void setNightMode(String s){} public void sendKey(int c){keys++;}
  public void attachSurface(android.view.Surface s,int w,int h,int d){} public void detachSurface(){}
  public void sendTouches(int a,int b,int[] i,float[] x,float[] y,int n){}
 }
 static class T implements EmbeddedAaProjection.Timing {long delay; public long now(){return 10000;} public void postDelayed(Runnable r,long d){delay=d;} public void cancel(Runnable r){} }
 static class Store implements NwdEqBaselineStore {String r;boolean fail=true;int saves;public String load(){return r;}public boolean save(String x){saves++;if(fail)return false;r=x;return true;}public void clear(){r=null;}}
 public static void main(String[] args){
  E e=new E();T tm=new T();EmbeddedAaProjection p=new EmbeddedAaProjection(e,tm);p.onSelected();p.connect();p.onBound();p.onEngineState(2,"");
  p.onReverse(true);System.out.println("reverse before sessionEnd engineMask="+e.mask);
  e.mask=0;p.onEngineSuspended(0);p.onEngineState(0,"ended");p.onEngineState(1,"new");p.onEngineState(2,"new");
  System.out.println("reverse after reconnect same binder engineMask="+e.mask+" shellSuspended="+p.isSuspended());
  p.onReverse(false);
  CallStateHub hub=new CallStateHub(()->10000L);hub.update(CallState.ACTIVE,1L);
  List<String> events=new ArrayList<>();hub.addListener(s->{events.add(s.state+" fresh="+s.fresh());p.onCallState(s.state,s.fresh());});
  hub.update(CallState.ACTIVE,10000L);hub.update(CallState.UNKNOWN,11000L);
  System.out.println("hub events="+events+" unknownDelay="+tm.delay+" expectedConfirmed="+EmbeddedAaProjection.UNKNOWN_CONFIRMED_HOLD_MS);
  Store st=new Store();NwdEqReference r=new NwdEqReference(st,"FW1");NwdEqBaseline b=new NwdEqBaseline();b.eq=0;b.bass=7;
  r.captureIfAbsent(b,1);st.fail=false;r.captureIfAbsent(b,2);
  System.out.println("EQ retry has="+r.has()+" persisted="+r.persisted()+" saves="+st.saves);
  Store st2=new Store();st2.fail=false;NwdEqReference r2=new NwdEqReference(st2,"FW1");r2.captureIfAbsent(b,1);r2.onRestore(1,1,null);
  System.out.println("EQ after sends before readback has="+r2.has()+" persisted="+r2.persisted());
 }
}