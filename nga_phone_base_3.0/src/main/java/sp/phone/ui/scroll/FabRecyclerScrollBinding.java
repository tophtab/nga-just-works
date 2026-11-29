package sp.phone.ui.scroll;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/** View-scoped adapter: only a drag and its user-origin fling supply consumed scroll. */
public final class FabRecyclerScrollBinding extends RecyclerView.OnScrollListener implements AutoCloseable {
    public interface Callback {
        void onScroll(float consumedY, boolean userInput, boolean atTop);
    }

    private RecyclerView view;
    private Callback callback;
    private final RecyclerUserScrollSource source = new RecyclerUserScrollSource();

    public FabRecyclerScrollBinding(RecyclerView view, Callback callback) {
        this.view = view;
        this.callback = callback;
        view.addOnScrollListener(this);
    }

    @Override public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int state) {
        if (state == RecyclerView.SCROLL_STATE_DRAGGING) source.onDragStarted();
        else if (state == RecyclerView.SCROLL_STATE_SETTLING) source.onSettling();
        else source.onIdle();
    }

    @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
        if (callback == null) return;
        // Layout-only callbacks have dy=0. Adapter/layout changes must not borrow a fling.
        boolean userInput = dy != 0 && source.isUserScroll() && !recyclerView.hasPendingAdapterUpdates();
        callback.onScroll(dy, userInput, !recyclerView.canScrollVertically(-1));
    }

    /** Call before app-driven position changes or refresh, including interrupted flings. */
    public void cancelUserScroll() { source.cancel(); }

    @Override public void close() {
        if (view != null) view.removeOnScrollListener(this);
        view = null;
        callback = null;
        source.cancel();
    }
}
