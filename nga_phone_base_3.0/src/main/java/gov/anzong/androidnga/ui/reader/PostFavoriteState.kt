package gov.anzong.androidnga.ui.reader

import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.ui.topic.isNoMorePagesResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.thread.ArticleErrors
import sp.phone.util.StringUtils

/** One account/reader snapshot. Key 0 is the thread; positive keys are individual replies.
 * A null index is unknown, never permission to add. */
data class ReaderBookmark(
    val pages: Map<Int, Int>? = null,
    val pending: Boolean = false,
    val failed: Boolean = false,
    val needsLogin: Boolean = false,
) {
    val page: Int? get() = pageFor(0)
    val enabled: Boolean get() = !pending && !needsLogin && (pages != null || failed)
    fun command(pid: Int): BookmarkCommand = when {
        needsLogin -> BookmarkCommand.Login
        failed -> BookmarkCommand.Retry
        pages == null -> BookmarkCommand.Loading
        pid in pages -> BookmarkCommand.Remove
        else -> BookmarkCommand.Add
    }
    fun pageFor(pid: Int): Int? = pages?.getOrDefault(pid, 0)
}

enum class BookmarkCommand { Add, Remove, Retry, Loading, Login }

private const val MAX_FAVORITE_PAGES = 100
private const val FAVORITE_SCAN_CONCURRENCY = 4

private data class ParsedFavoritePage(
    val ids: List<Pair<Int, Int>>,
    val totalRows: Int,
    val rowsPerPage: Int,
    val hasNext: Boolean,
)

private fun parseFavoritePage(page: Int, raw: String): ParsedFavoritePage? {
    val payload = TopicConvertFactory.stripScriptWrapper(raw)
    if (isNoMorePagesResponse(payload)) return null
    val data = TopicConvertFactory.decodeFavoritePage(payload)
    val topics = checkNotNull(data.__T)
    val count = data.__ROWS?.trim()?.toIntOrNull() ?: 0
    val perPage = data.__T__ROWS_PAGE
    check(topics.isNotEmpty() || count <= (page - 1L) * perPage)
    val ids = topics.values.map { row ->
        val linkedTid = row.tpcurl?.takeIf { it.contains("tid=") }?.let { StringUtils.getUrlParameter(it, "tid") }
        (linkedTid?.takeIf { it > 0 } ?: row.tid) to (row.__P?.pid ?: 0)
    }
    return ParsedFavoritePage(
        ids = ids,
        totalRows = count,
        rowsPerPage = perPage,
        hasNext = TopicConvertFactory.computeHasNextPage(data, page, topics.size),
    )
}

/** Read wire identities before blacklist/keyword filtering across all favorites pages. */
internal suspend fun loadFavoriteIndex(load: suspend (Int) -> String): Map<Int, Map<Int, Int>> {
    val seen = hashSetOf<List<Pair<Int, Int>>>()
    val index = mutableMapOf<Int, MutableMap<Int, Int>>()

    fun merge(page: Int, parsed: ParsedFavoritePage): Boolean {
        check(seen.add(parsed.ids)) { "收藏列表分页重复" }
        for ((topicId, pid) in parsed.ids) {
            if (topicId > 0 && pid >= 0) {
                index.getOrPut(topicId) { mutableMapOf() }.putIfAbsent(pid, page)
            }
        }
        return parsed.hasNext
    }

    val first = parseFavoritePage(1, load(1)) ?: return index
    if (!merge(1, first)) return index

    var nextPage = 2
    if (first.totalRows > 0 && first.rowsPerPage > 0) {
        val plannedEnd = ((first.totalRows.toLong() + first.rowsPerPage - 1L) / first.rowsPerPage)
            .coerceAtMost(MAX_FAVORITE_PAGES.toLong())
            .toInt()
        if (plannedEnd >= 2) {
            for (batch in (2..plannedEnd).chunked(FAVORITE_SCAN_CONCURRENCY)) {
                val fetched = coroutineScope {
                    batch.map { page -> async { page to suspendRunCatching { load(page) } } }.awaitAll()
                }.sortedBy { it.first }
                for ((page, rawResult) in fetched) {
                    val parsed = parseFavoritePage(page, rawResult.getOrThrow()) ?: return index
                    if (!merge(page, parsed)) return index
                }
            }
            nextPage = plannedEnd + 1
        }
    }

    for (page in nextPage..MAX_FAVORITE_PAGES) {
        val parsed = parseFavoritePage(page, load(page)) ?: return index
        if (!merge(page, parsed)) return index
    }
    error("未能确认收藏状态")
}

/** Read wire identities before blacklist/keyword filtering. Share the result across all floor menus. */
internal suspend fun findThreadBookmark(tid: Int, load: suspend (Int) -> String): Map<Int, Int> =
    loadFavoriteIndex(load)[tid].orEmpty()

internal fun bookmarkFields(tid: Int, pid: Int, removeFromPage: Int?) = buildMap {
    put("__lib", "topic_favor")
    put("__act", "topic_favor")
    put("__output", "8")
    if (removeFromPage != null) {
        put("action", "del")
        put("tidarray", if (pid > 0) "${tid}_$pid" else tid.toString())
        put("page", removeFromPage.toString())
    } else {
        put("action", "add")
        put("tid", tid.toString())
        if (pid > 0) put("pid", pid.toString())
    }
}

internal fun bookmarkReceipt(body: String): String {
    val marker = "/*\$js\$*/"
    val json = TopicConvertFactory.stripScriptWrapper(body).removePrefix(marker).removeSuffix(marker)
    val root = ArticleErrors.json(json)
    val data = root["data"] as? JSONObject ?: error("收藏操作失败")
    check(listOf("error", "__error").none { root.containsKey(it) || data.containsKey(it) })
    val message = (data["0"] as? String)?.trim().orEmpty()
    check(listOf("操作成功", "收藏成功", "取消收藏成功", "添加成功", "删除成功", "已成功收藏").any { message.startsWith(it) })
    return message
}
