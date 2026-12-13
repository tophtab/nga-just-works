package sp.phone.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import sp.phone.view.ClassicBoardSwipePolicy.Direction;

/** One classic-board gesture owner above both tabs and list; vertical handling stays native. */
public class ClassicBoardSwipeContainer extends CoordinatorLayout {
    private static final int IDLE = 0, PENDING = 1, HORIZONTAL = 2, VERTICAL = 3, CANCELLED = 4;
    private final int touchSlop;
    private Supplier<String> scopeProvider;
    private BiConsumer<String, Direction> onSwipe;
    private String downScope;
    private float downX, downY;
    private Direction gestureDirection = Direction.NONE;
    private int axis = IDLE;
    private boolean owning;

    public ClassicBoardSwipeContainer(Context context) { this(context, null); }
    public ClassicBoardSwipeContainer(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /** A null current scope disables board arbitration (including single-tab/account-stale views). */
    public void bindBoardSwipe(Supplier<String> scope, BiConsumer<String, Direction> callback) {
        resetGesture();
        scopeProvider = scope;
        onSwipe = callback;
    }

    public void detachBoardSwipe() {
        resetGesture();
        scopeProvider = null;
        onSwipe = null;
    }

    private String currentScope() { return scopeProvider == null ? null : scopeProvider.get(); }
    private void resetGesture() { axis = IDLE; owning = false; downScope = null; gestureDirection = Direction.NONE; }
    private void cancelCandidate() { axis = CANCELLED; downScope = null; }
    private boolean scopeUnchanged() { return downScope != null && downScope.equals(currentScope()); }
    private boolean scopeMatchesCurrentSelection() {
        return (axis == IDLE && downScope == null) || scopeUnchanged();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (onSwipe == null || !isEnabled()) {
            resetGesture();
            return super.onInterceptTouchEvent(event);
        }
        if (!scopeMatchesCurrentSelection()) cancelCandidate();
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            resetGesture();
            downScope = currentScope();
            if (downScope != null && event.getPointerCount() == 1) {
                axis = PENDING;
                downX = event.getX();
                downY = event.getY();
            }
            // Preserve CoordinatorLayout's DOWN bookkeeping for app-bar/native vertical behaviors.
            return super.onInterceptTouchEvent(event);
        }
        if (axis == IDLE && downScope == null) return super.onInterceptTouchEvent(event);
        if (event.getPointerCount() != 1 || action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_POINTER_UP) cancelCandidate();
        if (axis == HORIZONTAL ? !scopeUnchanged()
                : axis != IDLE && (!scopeUnchanged() || axis == CANCELLED)) cancelCandidate();
        // Once intercepted, let onTouchEvent consume the terminal UP/CANCEL so the callback
        // is emitted exactly once; resetting here would lose the UP before ViewGroup dispatches it.
        if (owning && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) return true;
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            resetGesture();
            return super.onInterceptTouchEvent(event);
        }
        if (action == MotionEvent.ACTION_MOVE && axis == PENDING) {
            float dx = event.getX() - downX, dy = event.getY() - downY;
            if (ClassicBoardSwipePolicy.direction(dx, dy, touchSlop) != Direction.NONE) {
                axis = HORIZONTAL;
                gestureDirection = ClassicBoardSwipePolicy.direction(dx, dy, touchSlop);
                owning = true;
                // Returning true makes ViewGroup cancel the current child and transfer the stream.
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            if (Math.abs(dy) > touchSlop) axis = VERTICAL;
        }
        if (owning) return true;
        return super.onInterceptTouchEvent(event);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!owning) return super.onTouchEvent(event);
        int action = event.getActionMasked();
        if (event.getPointerCount() != 1 || action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_POINTER_UP) cancelCandidate();
        // Captured streams can bypass interception; any observed revocation stays cancelled.
        if (!isEnabled() || !scopeUnchanged() || axis == CANCELLED) cancelCandidate();
        if (action == MotionEvent.ACTION_CANCEL) { resetGesture(); return true; }
        if (action == MotionEvent.ACTION_UP) {
            // Capturing the horizontal stream is only a candidate: retracting or crossing
            // the DOWN point must not commit the direction recorded at the first MOVE.
            Direction releasedDirection = ClassicBoardSwipePolicy.direction(
                    event.getX() - downX, event.getY() - downY, touchSlop);
            Direction direction = axis == HORIZONTAL && scopeUnchanged()
                    && gestureDirection == releasedDirection ? gestureDirection : Direction.NONE;
            String scope = downScope;
            BiConsumer<String, Direction> callback = onSwipe;
            resetGesture(); // clear before callback: selection may synchronously replace the owner/view
            if (direction != Direction.NONE && callback != null) callback.accept(scope, direction);
        }
        return true;
    }

    @Override public void requestDisallowInterceptTouchEvent(boolean disallow) {
        // ScrollableTabRow/RecyclerView may claim horizontal input before our slop is crossed.
        // Keep only the undecided/horizontal board stream inspectable; vertical disallow stays native.
        if (disallow && onSwipe != null && (axis == PENDING || axis == HORIZONTAL)) return;
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override public void onDetachedFromWindow() {
        detachBoardSwipe();
        super.onDetachedFromWindow();
    }
}