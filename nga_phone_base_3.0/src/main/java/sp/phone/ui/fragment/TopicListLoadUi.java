package sp.phone.ui.fragment;

import android.view.View;
import android.widget.TextView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import gov.anzong.androidnga.R;
import sp.phone.ui.adapter.BaseAppendableAdapter;
import sp.phone.view.RecyclerViewEx;

/** Shared classic rendering for the board and simple-list hosts. No request state lives here. */
public final class TopicListLoadUi {
    private final View root;
    private final RecyclerViewEx list;
    private final boolean local;

    public TopicListLoadUi(View root, boolean local, Runnable retry) {
        this.root = root;
        this.local = local;
        list = root.findViewById(R.id.list);
        list.setEmptyView(root.findViewById(R.id.empty_view));
        SwipeRefreshLayout pull = root.findViewById(R.id.swipe_refresh);
        pull.setOnChildScrollUpCallback((parent, child) -> list.canScrollVertically(-1));
        root.findViewById(R.id.topic_retry).setOnClickListener(v -> retry.run());
        root.findViewById(R.id.topic_append_retry).setOnClickListener(v -> retry.run());
    }

    public static boolean canAppend(BaseAppendableAdapter<?, ?> adapter, int failedPage) {
        return failedPage == 0 && adapter.getItemCount() > 0 && adapter.hasNextPage();
    }

    public void render(boolean loading, boolean appending, int failedPage) {
        boolean empty = list.getAdapter().getItemCount() == 0;
        boolean failure = failedPage > 0 && !loading;
        int error = local ? R.string.topic_cache_failed : failedPage > 1
                ? R.string.miuix_topic_append_load_failed : R.string.miuix_topic_first_load_failed;
        root.<TextView>findViewById(R.id.topic_status_text).setText(failure ? error :
                local ? R.string.topic_cache_empty : R.string.topic_list_empty);
        show(R.id.loading_view, empty && loading);
        show(R.id.topic_status_text, !loading);
        show(R.id.topic_retry, empty && failure && !local);
        show(R.id.topic_footer, !empty && (appending || failure));
        show(R.id.topic_append_progress, appending);
        show(R.id.topic_append_retry, failure && !local);
        show(R.id.topic_footer_text, failure);
        if (failure) root.<TextView>findViewById(R.id.topic_footer_text).setText(error);
    }

    private void show(int id, boolean visible) {
        root.findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
