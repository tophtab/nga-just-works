package sp.phone.mvp.model.thread

import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.convert.ReplyContextRenderer
import sp.phone.param.ArticleListParam
import sp.phone.replycontext.ReplyContextBody
import sp.phone.replycontext.ReplyHeaderReference.Target
import java.io.File
import java.util.function.BooleanSupplier

/** Read-only bounded lookup in existing, explicitly account-owned article cache layouts. */
object ReplyContextCachedPages {
    const val MAX_CACHED_PAGES = 4
    private const val MAX_CACHED_TOPICS = 4

    @JvmStatic
    fun load(
        filesDir: File,
        original: ThreadData,
        request: ArticleListParam,
        owner: String?,
        targets: Set<Target>,
        current: BooleanSupplier,
    ): Map<Target, ReplyContextBody> {
        val result = LinkedHashMap<Target, ReplyContextBody>()
        val pagingInfo = original.pagingInfo
        if (owner == null || !ArticleCacheEntry.validOwner(owner) || !current.asBoolean || pagingInfo == null) {
            return result
        }
        // Unowned legacy files cannot prove that a different cached page belongs to this reader.
        if (request.loadCache && (request.cacheOwner == null || owner != request.cacheOwner)) {
            return result
        }
        val layout = if (request.loadCache) {
            request.cacheLayoutId
        } else if (pagingInfo.pageSize == null) {
            null
        } else {
            "${pagingInfo.source.format}-${pagingInfo.pageSize}"
        }
        if (layout == null) return result

        val store = ArticleCacheStore(filesDir)
        val entries = LinkedHashMap<Int, ArticleCacheEntry>()
        val available = LinkedHashMap<Int, List<Int>>()
        for (target in targets) {
            if (entries.containsKey(target.tid)) continue
            if (entries.size >= MAX_CACHED_TOPICS || !current.asBoolean) break
            try {
                val entry = ArticleCacheEntry(target.tid, owner, layout)
                entries[target.tid] = entry
                available[target.tid] = store.pages(entry, owner)
            } catch (_: Exception) {
                // Missing/invalid cache is simply unavailable.
            }
        }
        // First exact header page hints, then current-page coordinate, then a few cached pages.
        val candidates = LinkedHashMap<Int, LinkedHashSet<Int>>()
        for (tid in entries.keys) {
            candidates[tid] = LinkedHashSet()
        }
        for (target in targets) {
            val pages = available[target.tid]
            if (pages != null && pages.contains(target.pageHint)) {
                candidates[target.tid]?.add(target.pageHint)
            }
        }
        for ((tid, pages) in available) {
            if (pages.contains(request.page)) {
                candidates[tid]?.add(request.page)
            }
        }
        var read = 0
        val order = ArrayList<CachePage>()
        var hints = 0
        for (values in candidates.values) {
            hints = maxOf(hints, values.size)
        }
        for (i in 0 until hints) {
            for ((tid, valueSet) in candidates) {
                val pages = ArrayList(valueSet)
                if (i < pages.size) {
                    order.add(CachePage(tid, pages[i]))
                }
            }
        }
        for ((tid, valueList) in available) {
            val pages = ArrayList(valueList).apply { sort() }
            val candidatePages = candidates[tid]
            for (page in pages) {
                if (candidatePages == null || !candidatePages.contains(page)) {
                    order.add(CachePage(tid, page))
                }
            }
        }
        for (candidate in order) {
            if (read >= MAX_CACHED_PAGES || !current.asBoolean) break
            val needed = targets.any { it.tid == candidate.tid && !result.containsKey(it) }
            if (!needed) continue
            read++
            try {
                val entry = entries[candidate.tid] ?: continue
                val page = ArticleCacheReplay().parse(store.read(entry, candidate.page, owner))
                if (!current.asBoolean) return emptyMap()
                for (target in targets) {
                    if (target.tid == candidate.tid && !result.containsKey(target) &&
                        ReplyContextRenderer.hasExactRow(page, target)
                    ) {
                        val parent = ReplyContextRenderer.find(page, target)
                        if (parent != null) {
                            val rendered = ReplyContextRenderer.render(page, parent, target)
                            if (rendered != null) {
                                result[target] = rendered
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Never fabricate missing/deleted/protected text.
            }
        }
        return if (current.asBoolean) result else emptyMap()
    }

    private class CachePage(val tid: Int, val page: Int)
}
