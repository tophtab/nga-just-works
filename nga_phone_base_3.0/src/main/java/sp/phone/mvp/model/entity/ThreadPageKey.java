package sp.phone.mvp.model.entity;

import java.util.Objects;

import sp.phone.mvp.model.thread.ArticleCacheEntry;

/** Immutable snapshot of exactly the identity compared by ThreadPageInfo.equals. */
public final class ThreadPageKey {
    private final int tid;
    private final int pid;
    private final boolean cached;
    private final int cacheTid;
    private final String owner;
    private final String layoutId;

    private ThreadPageKey(ThreadPageInfo info) {
        tid = info.getTid();
        pid = info.getPid();
        ArticleCacheEntry entry = info.getCacheEntry();
        cached = entry != null;
        cacheTid = cached ? entry.tid : 0;
        owner = cached ? entry.owner : null;
        layoutId = cached ? entry.layoutId : null;
    }

    public static ThreadPageKey from(ThreadPageInfo info) {
        return new ThreadPageKey(Objects.requireNonNull(info));
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ThreadPageKey)) return false;
        ThreadPageKey key = (ThreadPageKey) other;
        return tid == key.tid && pid == key.pid && cached == key.cached && cacheTid == key.cacheTid
                && Objects.equals(owner, key.owner) && Objects.equals(layoutId, key.layoutId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tid, pid, cached, cacheTid, owner, layoutId);
    }
}
