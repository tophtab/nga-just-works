package gov.anzong.androidnga.ui.reader

import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleRowKind

/** Narrow a missing reply's possible page range. Only an exact PID is a hit, never the estimate. */
internal class ReplyPageLocator(private val thread: ArticleQuery, private val pid: Int) {
    private val seen = mutableSetOf<Int>()
    private var low = 1
    private var high = Int.MAX_VALUE

    fun isValidResponse(data: ThreadData, requestedPage: Int, owner: String?, generation: Long): Boolean {
        val paging = data.pagingInfo ?: return false
        return paging.query == thread && paging.resolvedTid == thread.tid && paging.owner == owner &&
            paging.generation == generation && !paging.invalidMetadata &&
            paging.effectivePage == requestedPage && paging.effectivePage > 0 &&
            paging.totalPages?.let { it > 0 && paging.effectivePage <= it } != false &&
            data.rowList.orEmpty().none { it.pid == pid && it.tid != thread.tid }
    }

    /** Only called after the response has passed the same validation used for an exact hit. */
    fun next(data: ThreadData): Int? {
        val paging = data.pagingInfo ?: return null
        val page = paging.effectivePage
        if (page !in low..high || !seen.add(page) || seen.size > MAX_PROBES) return null
        val posts = data.rowList.orEmpty().filterNot { it.presentation?.kind == ArticleRowKind.COMMENT }
        if (posts.isEmpty() || posts.any { it.tid != thread.tid || it.pid < 0 || it.pid == pid }) return null
        // Some first pages contain just the OP. A pinned OP on a later page is not a range endpoint.
        val rows = posts.filter { it.pid > 0 }
        if (rows.isEmpty() && (page != 1 || posts.singleOrNull()?.lou != 0)) return null
        if (rows.zipWithNext().any { (a, b) -> a.pid >= b.pid }) return null
        val total = paging.totalPages ?: return null
        if (page > total) return null
        high = minOf(high, total)
        when {
            (rows.isEmpty() || pid > rows.last().pid) && page < total -> low = page + 1
            rows.isNotEmpty() && pid < rows.first().pid -> high = page - 1
            else -> return null
        }
        if (low > high) return null
        return low + (high - low) / 2
    }

    private companion object { const val MAX_PROBES = 10 }
}
