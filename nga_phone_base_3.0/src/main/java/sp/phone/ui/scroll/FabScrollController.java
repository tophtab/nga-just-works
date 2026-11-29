package sp.phone.ui.scroll;

/** Presentation-only visibility policy; positive consumed Y means browsing downward. */
public final class FabScrollController implements AutoCloseable, FabScrollPreferenceBinding.Target {

    public interface Listener { void onVisibilityChanged(boolean visible); }

    /** Same per-event pixel threshold the classic {@code ScrollAwareFabBehavior} uses. */
    private static final float SCROLL_AXIS_VERTICAL = 10f;

    private final boolean actionAvailable;
    private Listener listener;
    private Object owner;
    private boolean enabled;
    private boolean visible;
    private boolean closed;

    public FabScrollController(boolean actionAvailable, Listener listener) {
        this.actionAvailable = actionAvailable;
        this.listener = listener;
        visible = actionAvailable;
    }

    public boolean isVisible() { return visible; }

    @Override
    public void setEnabled(boolean enabled) {
        if (closed || this.enabled == enabled) return;
        this.enabled = enabled;
        reset();
    }

    /** Identity, not equality: a detached page may never mutate the active page's FAB. */
    public void setOwner(Object owner) {
        if (closed || this.owner == owner) return;
        this.owner = owner;
        reset();
    }

    public void reset() {
        if (closed) return;
        setVisible(actionAvailable);
    }

    public void onScroll(Object owner, float consumedY, boolean userInput, boolean atTop, boolean refreshing) {
        if (closed || owner == null || owner != this.owner) return;
        if (atTop || refreshing) {
            reset();
            return;
        }
        if (!enabled || !actionAvailable) return;
        if (Float.isNaN(consumedY) || Float.isInfinite(consumedY)) return;
        if (!userInput) return;
        // Each event stands alone: small deltas never accumulate into a hide.
        if (consumedY > SCROLL_AXIS_VERTICAL) setVisible(false);
        else if (consumedY < -SCROLL_AXIS_VERTICAL) setVisible(true);
    }

    private void setVisible(boolean visible) {
        if (this.visible == visible) return;
        this.visible = visible;
        if (listener != null) listener.onVisibilityChanged(visible);
    }

    @Override public void close() {
        closed = true;
        owner = null;
        listener = null;
    }
}
