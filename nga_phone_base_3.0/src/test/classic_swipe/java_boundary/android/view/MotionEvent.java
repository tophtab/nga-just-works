package android.view;
public class MotionEvent {
 public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
 private int action; private final int count; private final float x,y;
 public MotionEvent(int a,float x,float y,int n){action=a;this.x=x;this.y=y;count=n;}
 public int getActionMasked(){return action;} public int getPointerCount(){return count;}
 public float getX(){return x;} public float getY(){return y;}
 public static MotionEvent obtain(MotionEvent e){return new MotionEvent(e.action,e.x,e.y,e.count);}
 public void setAction(int a){action=a;} public void recycle(){}
}