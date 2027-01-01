package gov.anzong.androidnga.ui.topic

import android.content.Context
import android.net.Uri
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.ui.reader.FavoriteBookmarkStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import sp.phone.mvp.model.convert.ErrorConvertFactory
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.mvp.model.thread.LegacyArticleCacheArchive
import sp.phone.param.TopicListParam
import sp.phone.util.StringUtils
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.Charset

sealed interface TopicRepoResult<out T> {
    data class Success<T>(val data: T) : TopicRepoResult<T>
    data class Failure(val message: String?) : TopicRepoResult<Nothing>
}

private val GBK: Charset = Charset.forName("GBK")

private val NO_MORE_PAGES_MARKERS = listOf(
    "无此页",
    "没有符合条件的结果",
    "找不到主题",
    "没有主题",
)

internal fun isNoMorePagesResponse(js: String?): Boolean {
    if (js.isNullOrBlank()) return false
    val payload = TopicConvertFactory.stripScriptWrapper(js)
    if (!payload.startsWith("{")) return false
    val root = try {
        JSON.parseObject(payload, JSONReader.Feature.DisableReferenceDetect)
    } catch (_: RuntimeException) {
        return false
    } ?: return false

    val messages = extractServerMessages(root)
    if (messages.isEmpty()) return false
    return messages.any { message ->
        NO_MORE_PAGES_MARKERS.any { marker -> message.contains(marker) }
    }
}

private fun extractServerMessages(root: JSONObject): List<String> {
    val messages = ArrayList<String>(4)
    fun collect(node: Any?) {
        when (node) {
            is String -> if (node.isNotBlank()) messages.add(node)
            is JSONObject -> {
                for (value in node.values) {
                    if (value is String && value.isNotBlank()) {
                        messages.add(value)
                    }
                }
            }
        }
    }
    collect(root.getJSONObject("data")?.get("__MESSAGE"))
    collect(root["error"])
    return messages
}

fun buildTopicListUrl(
    domain: String,
    page: Int,
    requestInfo: TopicListParam,
): String {
    val jsonUri = StringBuilder("$domain/thread.php?")
    if (requestInfo.authorId != 0) jsonUri.append("authorid=").append(requestInfo.authorId).append("&")
    if (requestInfo.searchPost != 0) jsonUri.append("searchpost=").append(requestInfo.searchPost).append("&")
    if (requestInfo.favor != 0) jsonUri.append("favor=").append(requestInfo.favor).append("&")
    if (requestInfo.content != 0) jsonUri.append("content=").append(requestInfo.content).append("&")

    val author = requestInfo.author
    if (!StringUtils.isEmpty(author)) {
        val nonNullAuthor = author!!
        if (nonNullAuthor.endsWith("&searchpost=1")) {
            val authorName = nonNullAuthor.substring(0, nonNullAuthor.length - 13)
            jsonUri.append("author=").append(URLEncoder.encode(authorName, GBK)).append("&searchpost=1&")
        } else {
            jsonUri.append("author=").append(URLEncoder.encode(nonNullAuthor, GBK)).append("&")
        }
    } else {
        if (requestInfo.stid != 0) {
            jsonUri.append("stid=").append(requestInfo.stid).append("&")
        } else if (requestInfo.fid != 0) {
            jsonUri.append("fid=").append(requestInfo.fid).append("&")
        }
        if (!StringUtils.isEmpty(requestInfo.key)) {
            jsonUri.append("key=").append(StringUtils.encodeUrl(requestInfo.key, "UTF-8")).append("&")
        }
        if (!StringUtils.isEmpty(requestInfo.fidGroup)) {
            jsonUri.append("fidgroup=").append(requestInfo.fidGroup).append("&")
        }
    }
    jsonUri.append("page=").append(page).append("&lite=js&noprefix")
    if (requestInfo.recommend == 1) {
        jsonUri.append("&recommend=1&order_by=postdatedesc&user=1")
    }
    return jsonUri.toString()
}

class TopicListRepository(
    private val domainProvider: () -> String = { ForumUtils.getAvailableDomain() },
    private val getString: suspend (String) -> String = { url ->
        RetrofitHelper.getInstance().serviceKt.getString(url)
    },
    private val postForm: suspend (Map<String, String>) -> String = { fields ->
        RetrofitHelper.getInstance().serviceKt.post(fieldMap = fields)
    },
    private val filesDirProvider: () -> File = { ContextUtils.getContext().filesDir },
    private val convertFactory: TopicConvertFactory = TopicConvertFactory(),
    private val errorMapper: (Throwable) -> String? = { ErrorConvertFactory.getErrorMessage(it) },
    private val bodyErrorMapper: (String) -> String? = { ErrorConvertFactory.getErrorMessage(it) },
    private val favoriteStore: FavoriteBookmarkStore = FavoriteBookmarkStore.shared,
    private val currentOwnerProvider: () -> String? = { runCatching { ArticleAccounts.currentOwner() }.getOrNull() },
) {

    private inline fun <T> safeCall(
        onError: (Throwable) -> String? = { errorMapper(it) },
        block: () -> TopicRepoResult<T>,
    ): TopicRepoResult<T> = suspendRunCatching(block).getOrElse { TopicRepoResult.Failure(onError(it)) }

    suspend fun loadTopicList(page: Int, param: TopicListParam): TopicRepoResult<TopicListInfo> = safeCall {
        val js = getString(buildTopicListUrl(domainProvider(), page, param))
        val result = convertFactory.getTopicListInfo(js, page)
        when {
            result != null -> TopicRepoResult.Success(result)
            (page > 1 || param.favor != 0) && isNoMorePagesResponse(js) ->
                TopicRepoResult.Success(TopicListInfo().apply { setHasNextPage(false) })
            else -> TopicRepoResult.Failure(bodyErrorMapper(js))
        }
    }

    private class PageParseFailureException(val errorMessage: String?) : Exception()

    /**
     * Loads pages 1..[totalPage] concurrently with bounded concurrency and merges them atomically
     * in ascending page order. Any failed page cancels sibling requests and never publishes a
     * partially merged replacement ranking.
     */
    suspend fun loadTwentyFourList(
        param: TopicListParam,
        totalPage: Int,
    ): TopicRepoResult<TopicListInfo> = safeCall {
        if (totalPage <= 0) {
            return@safeCall TopicRepoResult.Success(TopicListInfo())
        }
        val domain = domainProvider()
        val semaphore = Semaphore(TWENTY_FOUR_FETCH_CONCURRENCY)
        val pages = try {
            coroutineScope {
                (1..totalPage).map { page ->
                    async {
                        semaphore.withPermit {
                            val js = getString(buildTopicListUrl(domain, page, param))
                            val parsed = convertFactory.getTopicListInfo(js, 0)
                                ?: throw PageParseFailureException(bodyErrorMapper(js))
                            page to parsed
                        }
                    }
                }.awaitAll()
            }.sortedBy { it.first }
        } catch (e: PageParseFailureException) {
            return@safeCall TopicRepoResult.Failure(e.errorMessage)
        }
        val merged = TopicListInfo()
        for ((_, pageInfo) in pages) {
            if (merged.name == null) {
                merged.name = pageInfo.name
                merged.subBoardList.addAll(pageInfo.subBoardList)
            }
            merged.curTime = maxOf(merged.curTime, pageInfo.curTime)
            merged.threadPageList.addAll(pageInfo.threadPageList)
        }
        TopicRepoResult.Success(merged)
    }

    suspend fun removeFavoriteTopic(info: ThreadPageInfo): TopicRepoResult<String> =
        safeCall(onError = { "移出收藏失败，请检查网络后重试" }) {
            val tidArray = if (info.pid != 0) "${info.tid}_${info.pid}" else info.tid.toString()
            val fields = linkedMapOf(
                "__lib" to "topic_favor",
                "__act" to "topic_favor",
                "__output" to "8",
                "action" to "del",
                "page" to info.page.toString(),
                "tidarray" to tidArray,
            )
            val ownerBefore = currentOwnerProvider()
            val response = postForm(fields)
            if (response.contains("操作成功")) {
                favoriteStore.invalidate(ownerBefore)
                currentOwnerProvider()?.takeIf { it != ownerBefore }?.let(favoriteStore::invalidate)
                TopicRepoResult.Success("操作成功！")
            } else {
                TopicRepoResult.Failure("操作失败!")
            }
        }

    fun loadCache(owner: String?): TopicRepoResult<TopicListInfo> = safeCall(onError = { "读取缓存失败！" }) {
        val list = TopicListInfo()
        for (record in ArticleCacheStore(filesDirProvider()).list(owner)) {
            list.addThreadPage(record.asThreadInfo())
        }
        TopicRepoResult.Success(list)
    }

    fun removeCacheTopic(info: ThreadPageInfo, owner: String?): TopicRepoResult<String> = safeCall(onError = { "删除失败！" }) {
        val entry = info.cacheEntry ?: throw IOException("Missing cache handle")
        ArticleCacheStore(filesDirProvider()).delete(entry, owner)
        TopicRepoResult.Success("删除成功！")
    }

    companion object {
        internal const val TWENTY_FOUR_FETCH_CONCURRENCY = 4
    }
}

object TopicCacheImporter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun importArchive(
        context: Context,
        uri: Uri,
        onSuccess: Runnable,
        onError: Runnable,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) {
        scope.launch {
            val succeeded = suspendRunCatching {
                withContext(ioDispatcher) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        LegacyArticleCacheArchive.importArchive(input, context.filesDir)
                    } ?: throw IOException("Missing archive")
                }
            }.isSuccess
            if (succeeded) onSuccess.run() else onError.run()
        }
    }
}
