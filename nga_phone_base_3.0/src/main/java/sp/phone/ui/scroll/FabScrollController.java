package sp.phone.ui.scroll;

/** Presentation-only visibility policy; positive consumed Y means browsing downward. */
public final class FabScrollController implements AutoCloseable {
    public interface Listener { void onVisibilityChanged(boolean visible); }
    private final float thresholdPixels;
    private final boolean actionAvailable;
    private Listener listener;
    private Object owner;
    private boolean enabled;
    private boolean visible;
    private boolean closed;
    private float distance;
    private int direction;

    public FabScrollController(float thresholdPixels, boolean actionAvailable, Listener listener) {
        if (Float.isNaN(thresholdPixels) || Float.isInfinite(thresholdPixels) || thresholdPixels <= 0f) {
            throw new IllegalArgumentException("A finite positive threshold is required");
        }
        this.thresholdPixels = thresholdPixels;
        this.actionAvailable = actionAvailable;
        this.listener = listener;
        visible = actionAvailable;
    }

    public boolean isVisible() { return visible; }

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
        clearDistance();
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
        if (!userInput) {
            clearDistance();
            return;
        }
        if (consumedY == 0f) return;
        int nextDirection = consumedY > 0f ? 1 : -1;
        if (nextDirection != direction) {
            direction = nextDirection;
            distance = 0f;
        }
        distance = Math.min(thresholdPixels, distance + Math.abs(consumedY));
        if (distance >= thresholdPixels) setVisible(direction < 0);
    }

    private void clearDistance() { distance = 0f; direction = 0; }

    private void setVisible(boolean visible) {
        if (this.visible == visible) return;
        this.visible = visible;
        if (listener != null) listener.onVisibilityChanged(visible);
    }

    @Override public void close() {
        closed = true;
        owner = null;
        listener = null;
        clearDistance();
    }
}
