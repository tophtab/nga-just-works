package sp.phone.mvp.model.thread;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import sp.phone.http.bean.ThreadData;
import sp.phone.http.bean.ThreadRowInfo;
import sp.phone.mvp.model.convert.ReplyContextRenderer;
import sp.phone.param.ArticleListParam;
import sp.phone.replycontext.ReplyContextBody;
import sp.phone.replycontext.ReplyHeaderReference.Target;

/** Read-only bounded lookup in existing, explicitly account-owned article cache layouts. */
public final class ReplyContextCachedPages {
    public static final int MAX_CACHED_PAGES = 4;
    private static final int MAX_CACHED_TOPICS = 4;
    private ReplyContextCachedPages() { }

    public static Map<Target, ReplyContextBody> load(File filesDir, ThreadData original, ArticleListParam request,
                                                    String owner, Set<Target> targets, BooleanSupplier current) {
        Map<Target, ReplyContextBody> result = new LinkedHashMap<>();
        if (!ArticleCacheEntry.validOwner(owner) || !current.getAsBoolean() || original.getPagingInfo() == null) return result;
        // Unowned legacy files cannot prove that a different cached page belongs to this reader.
        if (request.loadCache && (request.cacheOwner == null || !owner.equals(request.cacheOwner))) return result;
        String layout = request.loadCache ? request.cacheLayoutId : original.getPagingInfo().pageSize == null ? null
                : original.getPagingInfo().source.format + "-" + original.getPagingInfo().pageSize;
        if (layout == null) return result;
        ArticleCacheStore store = new ArticleCacheStore(filesDir);
        Map<Integer, ArticleCacheEntry> entries = new LinkedHashMap<>();
        Map<Integer, List<Integer>> available = new LinkedHashMap<>();
        for (Target target : targets) {
            if (entries.containsKey(target.tid)) continue;
            if (entries.size() >= MAX_CACHED_TOPICS || !current.getAsBoolean()) break;
            try {
                ArticleCacheEntry entry = new ArticleCacheEntry(target.tid, owner, layout);
                entries.put(target.tid, entry);
                available.put(target.tid, store.pages(entry, owner));
            } catch (Exception ignored) { /* Missing/invalid cache is simply unavailable. */ }
        }
        // First exact header page hints, then current-page coordinate, then a few cached pages.
        Map<Integer, LinkedHashSet<Integer>> candidates = new LinkedHashMap<>();
        for (Integer tid : entries.keySet()) candidates.put(tid, new LinkedHashSet<>());
        for (Target target : targets) {
            List<Integer> pages = available.get(target.tid);
            if (pages != null && pages.contains(target.pageHint)) candidates.get(target.tid).add(target.pageHint);
        }
        for (Map.Entry<Integer, List<Integer>> entry : available.entrySet()) {
            if (entry.getValue().contains(request.page)) candidates.get(entry.getKey()).add(request.page);
        }
        int read = 0;
        List<CachePage> order = new ArrayList<>();
        int hints = 0;
        for (Set<Integer> values : candidates.values()) hints = Math.max(hints, values.size());
        for (int i = 0; i < hints; i++) for (Map.Entry<Integer, LinkedHashSet<Integer>> entry : candidates.entrySet()) {
            List<Integer> pages = new ArrayList<>(entry.getValue());
            if (i < pages.size()) order.add(new CachePage(entry.getKey(), pages.get(i)));
        }
        for (Map.Entry<Integer, List<Integer>> entry : available.entrySet()) {
            List<Integer> pages = new ArrayList<>(entry.getValue()); Collections.sort(pages);
            for (Integer page : pages) if (!candidates.get(entry.getKey()).contains(page)) order.add(new CachePage(entry.getKey(), page));
        }
        for (CachePage candidate : order) {
            if (read >= MAX_CACHED_PAGES || !current.getAsBoolean()) break;
            boolean needed = false;
            for (Target target : targets) if (target.tid == candidate.tid && !result.containsKey(target)) needed = true;
            if (!needed) continue;
            read++;
            try {
                ThreadData page = new ArticleCacheReplay().parse(store.read(entries.get(candidate.tid), candidate.page, owner));
                if (!current.getAsBoolean()) return Collections.emptyMap();
                for (Target target : targets) if (target.tid == candidate.tid && !result.containsKey(target)
                        && ReplyContextRenderer.hasExactRow(page, target)) {
                    ThreadRowInfo parent = ReplyContextRenderer.find(page, target);
                    result.put(target, ReplyContextRenderer.render(page, parent, target));
                }
            } catch (Exception ignored) { /* Never fabricate missing/deleted/protected text. */ }
        }
        return current.getAsBoolean() ? result : Collections.emptyMap();
    }

    private static final class CachePage {
        final int tid; final int page;
        CachePage(int tid, int page) { this.tid = tid; this.page = page; }
    }
}
