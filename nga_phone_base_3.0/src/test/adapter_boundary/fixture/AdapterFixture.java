package fixture;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import androidx.recyclerview.widget.RecyclerView;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.ThreadPageKey;
import sp.phone.mvp.model.thread.ArticleCacheEntry;
import sp.phone.ui.adapter.BaseAppendableAdapter;
import sp.phone.ui.adapter.TopicListAdapter;
import sp.phone.view.RecyclerViewEx;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class AdapterFixture {
    public static void workload() {
        TopicListAdapter adapter = new TopicListAdapter(new Context());
        List<ThreadPageInfo> old = new ArrayList<>();
        for (int i = 1; i <= 1000; i++) old.add(new CountingInfo(i));
        adapter.setData(old);
        List<ThreadPageInfo> page = new ArrayList<>();
        for (int i = 1001; i <= 1020; i++) page.add(new CountingInfo(i));
        CountingInfo.equalsCalls = 0;
        CountingInfo.identityReads = 0;
        adapter.setData(page);
        equal(1020, adapter.getItemCount(), "all incoming rows are kept");
        System.out.println("old=1000 new=20 equals=" + CountingInfo.equalsCalls
                + " identityReads=" + CountingInfo.identityReads);
        require(CountingInfo.equalsCalls <= 40 && CountingInfo.identityReads <= 80,
                "append must not rescan old rows: equals=" + CountingInfo.equalsCalls
                        + " identityReads=" + CountingInfo.identityReads);
    }

    public static void removeAndReinsert() {
        TopicListAdapter adapter = new TopicListAdapter(new Context());
        ThreadPageInfo topic = info(5, 0, null);
        ThreadPageInfo reply = info(5, 7, null);
        ThreadPageInfo cacheA = info(5, 0, new ArticleCacheEntry(5, "42", "read_php-20"));
        ThreadPageInfo cacheB = info(5, 0, new ArticleCacheEntry(5, "43", "read_php-20"));
        adapter.setData(Arrays.asList(topic, reply, cacheA, cacheB));
        adapter.removeItem(info(5, 0, new ArticleCacheEntry(5, "42", "read_php-20")));
        equal(3, adapter.getItemCount(), "equals-based cache removal targets one row");
        ThreadPageInfo reinserted = info(5, 0, new ArticleCacheEntry(5, "42", "read_php-20"));
        adapter.setData(List.of(reinserted));
        equal(4, adapter.getItemCount(), "removed identity may be appended again");
        require(adapter.getItem(3) == reinserted && adapter.getItem(2) == cacheB,
                "retained identities and append order stay unchanged");
    }

    public static void duplicateRemoval() {
        KeyedProbe adapter = new KeyedProbe();
        adapter.setData(new ArrayList<>(List.of(info(9, 0, null), info(9, 0, null))));
        adapter.removeItem(0);
        adapter.appendData(List.of(info(9, 0, null)));
        equal(1, adapter.getItemCount(), "one surviving duplicate still owns its identity");
        adapter.removeItem(0);
        adapter.appendData(List.of(info(9, 0, null)));
        equal(1, adapter.getItemCount(), "last duplicate removal releases its identity");
    }

    public static void mutableRemoval() {
        TopicListAdapter adapter = new TopicListAdapter(new Context());
        ThreadPageInfo original = info(60, 0, null);
        adapter.setData(List.of(original));
        original.setTid(61);
        adapter.removeItem(0);
        adapter.setData(List.of(info(60, 0, null)));
        equal(1, adapter.getItemCount(), "deletion releases the snapshot key even if its DTO changed");
    }

    public static void incrementalNotification() {
        TopicListAdapter adapter = new TopicListAdapter(new Context());
        adapter.setData(List.of(info(1, 0, null), info(2, 0, null)));
        List<String> notifications = new ArrayList<>();
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override public void onChanged() { notifications.add("full"); }
            @Override public void onItemRangeInserted(int start, int count) {
                notifications.add("insert:" + start + ":" + count);
                equal(4, adapter.getItemCount(), "observer sees the completed list");
                equal(3, adapter.getNextPage(), "observer sees the completed page receipt");
            }
        });
        adapter.setData(List.of(info(2, 0, null), info(3, 0, null), info(3, 0, null), info(4, 0, null)));
        equal(List.of("insert:2:2"), notifications, "append reports only the real new range");
    }

    public static void classicEmptyObserver() {
        RecyclerViewEx list = new RecyclerViewEx(new Context());
        View empty = new View();
        TopicListAdapter adapter = new TopicListAdapter(new Context());
        list.setEmptyView(empty);
        list.setAdapter(adapter);
        equal(View.VISIBLE, empty.getVisibility(), "empty state initially visible");
        adapter.setData(List.of(info(1, 0, null)));
        equal(View.GONE, empty.getVisibility(), "range insert hides classic empty state");
        equal(View.VISIBLE, list.getVisibility(), "range insert shows classic list");
        adapter.removeItem(0);
        equal(View.VISIBLE, empty.getVisibility(), "range removal restores classic empty state");
        equal(View.GONE, list.getVisibility(), "last removal hides classic list");
        adapter.clear();
        equal(View.VISIBLE, empty.getVisibility(), "full clear remains compatible");
    }

    public static void genericCompatibility() {
        CompatibilityFixture.equalsContract();
    }

    private static ThreadPageInfo info(int tid, int pid, ArticleCacheEntry cache) {
        ThreadPageInfo info = new ThreadPageInfo();
        info.setTid(tid);
        info.setPid(pid);
        info.setCacheEntry(cache);
        return info;
    }

    private static final class KeyedProbe extends BaseAppendableAdapter<ThreadPageInfo, RecyclerView.ViewHolder> {
        KeyedProbe() { super(new Context()); }
        @Override protected Object getItemKey(ThreadPageInfo item) { return ThreadPageKey.from(item); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) { return new RecyclerView.ViewHolder(new View()); }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {}
    }

    private static final class CountingInfo extends ThreadPageInfo {
        static int equalsCalls, identityReads;
        CountingInfo(int tid) { setTid(tid); }
        @Override public int getTid() { identityReads++; return super.getTid(); }
        @Override public boolean equals(Object other) { equalsCalls++; return super.equals(other); }
    }

    private static void equal(Object expected, Object actual, String reason) {
        require(java.util.Objects.equals(expected, actual), reason + ": expected=" + expected + " actual=" + actual);
    }

    private static void require(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
