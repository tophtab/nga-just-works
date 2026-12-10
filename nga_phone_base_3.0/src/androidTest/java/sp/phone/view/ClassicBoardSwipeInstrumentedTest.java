package sp.phone.view;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.BiConsumer;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real Android ViewGroup dispatch; no production class reference required on baseline HEAD. */
@RunWith(AndroidJUnit4.class)
public class ClassicBoardSwipeInstrumentedTest {
    static class Fixture {
        CoordinatorLayout parent;
        final List<String> calls = new ArrayList<>();
        String scope = "account-a|root-a|route-a";
        int clicks, cancels, selected = 1;
        long time;
        Fixture() {
            Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            try {
                Class<?> type = Class.forName("sp.phone.view.ClassicBoardSwipeContainer");
                parent = (CoordinatorLayout) type.getConstructor(Context.class).newInstance(context);
            } catch (ClassNotFoundException missingFeatureOnHead) {
                parent = new CoordinatorLayout(context);
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            FrameLayout content = new FrameLayout(context);
            View child = new View(context) {
                @Override public boolean onTouchEvent(MotionEvent event) {
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) cancels++;
                    // Model ScrollableTabRow/RecyclerView claiming its child stream.
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN)
                        getParent().requestDisallowInterceptTouchEvent(true);
                    return super.onTouchEvent(event);
                }
            };
            child.setOnClickListener(v -> clicks++);
            content.addView(child, new FrameLayout.LayoutParams(800,1000));
            SwipeRefreshLayout refresh = new SwipeRefreshLayout(context);
            refresh.addView(content);
            parent.addView(refresh);
            parent.measure(View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY));
            parent.layout(0,0,800,1000);
            try {
                Method bind = parent.getClass().getMethod("bindBoardSwipe", Supplier.class, BiConsumer.class);
                Supplier<String> owner = () -> scope;
                BiConsumer<String,Object> callback = (saved, direction) -> {
                    calls.add(direction.toString());
                    if (direction.toString().equals("NEXT") && selected < 2) selected++;
                    if (direction.toString().equals("PREVIOUS") && selected > 0) selected--;
                };
                bind.invoke(parent,owner,callback);
            } catch (NoSuchMethodException baselineHasNoGestureBinding) {
                // Exercise baseline dispatch then fail the behavioral assertion below.
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        }
        void event(int action,float x,float y) {
            if(action==MotionEvent.ACTION_DOWN) time=SystemClock.uptimeMillis();
            MotionEvent event=MotionEvent.obtain(time,time+20,action,x,y,0);
            parent.dispatchTouchEvent(event);event.recycle();
        }
        void swipe(float y, float end) {event(0,400,y);event(2,end,y+1);event(1,end,y+1);}
    }
    private void main(Runnable test) {InstrumentationRegistry.getInstrumentation().runOnMainSync(test);}
    @Test public void headerAndListBothDirectionsCancelChildAndDoNotWrap() {main(() -> {
        Fixture f=new Fixture();
        f.swipe(40,100);assertEquals("header left must select next",2,f.selected);
        f.swipe(40,100);assertEquals("last tab does not wrap",2,f.selected);
        f.swipe(600,100);assertEquals("list left selects next",2,f.selected);
        f.swipe(600,700);assertEquals("list right selects previous",1,f.selected);
        f.swipe(40,700);assertEquals(0,f.selected);
        f.swipe(40,700);assertEquals("first tab does not wrap",0,f.selected);
        assertEquals(6,f.calls.size());assertEquals(6,f.cancels);assertEquals(0,f.clicks);
    });}
    @Test public void verticalLockAndTapStayNative() {main(() -> {
        Fixture f=new Fixture();f.event(0,400,400);f.event(2,402,500);f.event(2,700,501);f.event(1,700,501);
        assertTrue(f.calls.isEmpty());
        Fixture tap=new Fixture();tap.event(0,400,40);tap.event(1,400,40);assertEquals(1,tap.clicks);assertTrue(tap.calls.isEmpty());
    });}
    @Test public void cancelScopeChangesAndDetachRejectOldGesture() {main(() -> {
        Fixture f=new Fixture();f.event(0,400,40);f.event(2,100,40);f.event(3,100,40);f.event(1,100,40);assertTrue(f.calls.isEmpty());
        for (String scope : new String[]{"account-b|root-a|route-a","account-a|root-b|route-a","account-a|root-a|route-b"}) {
            f=new Fixture();f.event(0,400,40);f.event(2,100,40);f.scope=scope;f.event(1,100,40);assertTrue(f.calls.isEmpty());
        }
        f=new Fixture();f.event(0,400,40);f.event(2,100,40);
        try { f.parent.getClass().getMethod("detachBoardSwipe").invoke(f.parent); }
        catch (NoSuchMethodException baseline) {} catch (ReflectiveOperationException error) {throw new AssertionError(error);}
        f.event(1,100,40);assertTrue(f.calls.isEmpty());
    });}
    @Test public void additionalPointerCancelsBeforeAndAfterCapture() {main(() -> {
        for(boolean captured : new boolean[]{false,true}) {
            Fixture f=new Fixture();f.event(0,400,40);if(captured) f.event(2,100,40);
            MotionEvent.PointerProperties[] properties={new MotionEvent.PointerProperties(),new MotionEvent.PointerProperties()};
            MotionEvent.PointerCoords[] coords={new MotionEvent.PointerCoords(),new MotionEvent.PointerCoords()};
            for(int i=0;i<2;i++){properties[i].id=i;properties[i].toolType=MotionEvent.TOOL_TYPE_FINGER;coords[i].x=100+i*50;coords[i].y=40;coords[i].pressure=1;coords[i].size=1;}
            MotionEvent multi=MotionEvent.obtain(f.time,f.time+30,MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,properties,coords,0,0,1,1,0,0,0,0);
            f.parent.dispatchTouchEvent(multi);multi.recycle();f.event(2,100,40);f.event(1,100,40);assertTrue(f.calls.isEmpty());
        }
    });}
}
