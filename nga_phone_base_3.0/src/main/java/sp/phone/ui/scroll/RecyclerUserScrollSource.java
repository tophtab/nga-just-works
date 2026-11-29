package sp.phone.ui.scroll;

/** Tracks only RecyclerView dragging and its subsequent user-origin fling. */
public final class RecyclerUserScrollSource {
    private boolean userScroll;
    public void onDragStarted() { userScroll = true; }
    public void onSettling() { /* Keep only a preceding drag's provenance. */ }
    public void onIdle() { userScroll = false; }
    public void cancel() { userScroll = false; }
    public boolean isUserScroll() { return userScroll; }
}
