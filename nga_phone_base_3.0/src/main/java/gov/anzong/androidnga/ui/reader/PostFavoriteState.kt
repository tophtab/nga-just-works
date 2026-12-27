package gov.anzong.androidnga.ui.reader

import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.ui.topic.isNoMorePagesResponse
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

/** Read wire identities before blacklist/keyword filtering. Share the result across all floor menus. */
internal suspend fun findThreadBookmark(tid: Int, load: suspend (Int) -> String): Map<Int, Int> {
    val seen = hashSetOf<List<Pair<Int, Int>>>()
    val pages = mutableMapOf<Int, Int>()
    for (page in 1..100) {
        val payload = TopicConvertFactory.stripScriptWrapper(load(page))
        if (isNoMorePagesResponse(payload)) return pages
        val data = TopicConvertFactory.decodeFavoritePage(payload)
        val topics = checkNotNull(data.__T)
        val count = data.__ROWS?.trim()?.toIntOrNull() ?: 0
        val perPage = data.__T__ROWS_PAGE
        check(topics.isNotEmpty() || count <= (page - 1L) * perPage)
        val ids = topics.values.map { row ->
            val linkedTid = row.tpcurl?.takeIf { it.contains("tid=") }?.let { StringUtils.getUrlParameter(it, "tid") }
            (linkedTid?.takeIf { it > 0 } ?: row.tid) to (row.__P?.pid ?: 0)
        }
        check(seen.add(ids)) { "收藏列表分页重复" }
        for ((topicId, pid) in ids) if (topicId == tid && pid >= 0) pages.putIfAbsent(pid, page)
        if (!TopicConvertFactory.computeHasNextPage(data, page, topics.size)) return pages
    }
    error("未能确认收藏状态")
}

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
