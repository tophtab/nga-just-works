import android.content.Context;
import android.view.MotionEvent;
import sp.phone.view.ClassicBoardSwipeContainer;
import sp.phone.view.ClassicBoardSwipePolicy;
import java.util.ArrayList;
import java.util.List;
public class ClassicSwipeBoundaryProbe {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static MotionEvent e(int a,float x,float y){return new MotionEvent(a,x,y,1);}
 static class Fixture {
  String scope="owner|root|selected"; int selected=1; List<ClassicBoardSwipePolicy.Direction> calls=new ArrayList<>();
  ClassicBoardSwipeContainer view=new ClassicBoardSwipeContainer(new Context(),null);
  Fixture(){view.bindBoardSwipe(()->scope,(s,d)->{calls.add(d);Integer t=ClassicBoardSwipePolicy.target(selected,3,d);if(t!=null)selected=t;});}
  boolean down(){return view.onInterceptTouchEvent(e(0,200,100));}
  boolean move(float x,float y){return view.onInterceptTouchEvent(e(2,x,y));}
  void up(float x,float y){view.onTouchEvent(e(1,x,y));}
  void swipe(float x){down();check(move(x,102),"horizontal MOVE must intercept");up(x,102);}
 }
 public static void main(String[] args){
  check(ClassicBoardSwipePolicy.direction(8,0,8)==ClassicBoardSwipePolicy.Direction.NONE,"slop strict");
  check(ClassicBoardSwipePolicy.direction(20,20,8)==ClassicBoardSwipePolicy.Direction.NONE,"diagonal tie");
  check(ClassicBoardSwipePolicy.target(0,3,ClassicBoardSwipePolicy.Direction.PREVIOUS)==null,"left edge");
  check(ClassicBoardSwipePolicy.target(2,3,ClassicBoardSwipePolicy.Direction.NEXT)==null,"right edge");
  check(ClassicBoardSwipePolicy.target(-1,3,ClassicBoardSwipePolicy.Direction.NEXT)==null,"invalid selection");
  check(ClassicBoardSwipePolicy.target(0,1,ClassicBoardSwipePolicy.Direction.NEXT)==null,"single board");
  Fixture f=new Fixture();f.swipe(100);check(f.selected==2,"left -> next");f.swipe(100);check(f.selected==2,"no wrap");f.swipe(300);check(f.selected==1,"right -> previous");check(f.calls.size()==3,"one callback per swipe");
  f=new Fixture();f.down();check(!f.move(202,140),"vertical passes");check(!f.move(500,141),"vertical locks before horizontal");f.up(500,141);check(f.calls.isEmpty(),"vertical no switch");
  f=new Fixture();f.down();check(!f.move(208,100),"slop no capture");f.view.onInterceptTouchEvent(e(1,208,100));check(f.calls.isEmpty(),"tap no callback");
  f=new Fixture();f.down();f.move(100,100);f.view.onTouchEvent(e(3,100,100));f.up(100,100);check(f.calls.isEmpty(),"cancel");
  f=new Fixture();f.down();f.move(100,100);f.view.onTouchEvent(new MotionEvent(5,100,100,2));f.up(100,100);check(f.calls.isEmpty(),"multitouch owned cancel");
  f=new Fixture();f.down();f.view.onInterceptTouchEvent(new MotionEvent(5,180,100,2));check(!f.move(100,100),"multitouch before intercept");f.up(100,100);check(f.calls.isEmpty(),"multitouch no callback");
  f=new Fixture();f.down();f.move(100,100);f.scope="new-owner|root|selected";f.up(100,100);check(f.calls.isEmpty(),"scope changed");
  f=new Fixture();f.down();f.move(100,100);f.view.detachBoardSwipe();f.up(100,100);check(f.calls.isEmpty(),"view destroy detach");
  f=new Fixture();f.down();f.move(100,100);final Fixture rebound=f;f.view.bindBoardSwipe(()->rebound.scope,(s,d)->rebound.calls.add(d));f.up(100,100);check(f.calls.isEmpty(),"same text scope rebind cancels old gesture");
  f=new Fixture();f.down();f.view.requestDisallowInterceptTouchEvent(true);check(f.view.disallowCalls==0,"header cannot disable pending parent axis arbitration");f.move(200,150);f.view.requestDisallowInterceptTouchEvent(true);check(f.view.disallowCalls==1,"vertical disallow forwarded");
  f=new Fixture();f.view.detachBoardSwipe();int n=f.view.interceptCalls;f.down();check(f.view.interceptCalls==n+1,"unbound exact super path");
  f=new Fixture();f.view.setEnabled(false);n=f.view.interceptCalls;f.down();check(f.view.interceptCalls==n+1,"disabled exact super path");
  System.out.println("PASS: real Java policy + exact intercept/touch methods; 16 gesture/edge/lifecycle scenarios (Android boundary stubs, not UI dispatch)");
 }
}