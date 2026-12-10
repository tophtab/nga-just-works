package androidx.coordinatorlayout.widget;
import android.content.Context; import android.util.AttributeSet; import android.view.MotionEvent; import android.view.ViewParent;
public class CoordinatorLayout { public int interceptCalls,touchCalls,disallowCalls; private boolean enabled=true;
 public CoordinatorLayout(Context c,AttributeSet a){} public boolean isEnabled(){return enabled;}public void setEnabled(boolean e){enabled=e;}
 public boolean onInterceptTouchEvent(MotionEvent e){interceptCalls++;return false;}
 public boolean onTouchEvent(MotionEvent e){touchCalls++;return false;}
 public void requestDisallowInterceptTouchEvent(boolean b){disallowCalls++;}
 public ViewParent getParent(){return null;} protected void onDetachedFromWindow(){}
}