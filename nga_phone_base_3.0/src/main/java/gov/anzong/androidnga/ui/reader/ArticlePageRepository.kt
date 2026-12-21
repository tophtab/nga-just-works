package gov.anzong.androidnga.ui.reader

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.ArticleListModel
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.presenter.ArticlePageCache
import sp.phone.param.ArticleListParam
import sp.phone.task.LikeTask
import sp.phone.util.StringUtils
import java.util.concurrent.ConcurrentHashMap

interface ArticleReaderEnvironment {
    fun isCompatEnabled(): Boolean
    fun isWebViewFallbackEnabled(): Boolean = true
    fun accountFingerprint(): String
    fun captureAccount(): ArticleAccount
    fun currentOwner(): String?
    fun userAgent(): String
    fun cookie(): String = ""
    fun isBlacklisted(authorId: String): Boolean = false
    fun toggleBlacklist(authorName: String?, authorId: String): Boolean = false
}

object DefaultArticleReaderEnvironment : ArticleReaderEnvironment {
    override fun isCompatEnabled(): Boolean = PreferenceUtils.getData(
        ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_show_with_app_api),
        false,
    )

    override fun isWebViewFallbackEnabled(): Boolean = PreferenceUtils.getData(
        ContextUtils.getString(gov.anzong.androidnga.common.R.string.pref_show_with_webview),
        true,
    )

    override fun accountFingerprint(): String = ArticleAccounts.fingerprint()
    override fun captureAccount(): ArticleAccount = ArticleAccounts.capture()
    override fun currentOwner(): String? = ArticleAccounts.currentOwner()
    override fun userAgent(): String = RetrofitHelper.getInstance().userAgent.orEmpty()
    override fun cookie(): String = UserManagerImpl.getInstance().cookie

    override fun isBlacklisted(authorId: String): Boolean =
        authorId.isNotBlank() && UserManagerImpl.getInstance().checkBlackList(authorId)

    override fun toggleBlacklist(authorName: String?, authorId: String): Boolean {
        val manager = UserManagerImpl.getInstance()
        return if (manager.checkBlackList(authorId)) {
            manager.removeFromBlackList(authorId)
            false
        } else {
            manager.addToBlackList(authorName.orEmpty(), authorId)
            true
        }
    }
}

data class VoteOutcome(val message: String, val delta: Int)

interface ArticlePageRepository {
    fun origin(): String = "https://bbs.nga.cn"
    suspend fun loadPage(param: ArticleListParam, page: Int, forceRefresh: Boolean): Result<ThreadData>
    suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> =
        Result.failure(UnsupportedOperationException("Scoped page loading is not configured"))

    suspend fun toggleBookmark(tid: Int, pid: Int, currentlyBookmarked: Boolean): Result<Boolean>
    suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<VoteOutcome>
    suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData? = null): Result<Unit>
}

class DefaultArticlePageRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ArticlePageRepository {
    private val articleListModel by lazy { ArticleListModel(ioDispatcher = ioDispatcher) }
    private val loadedPages = ConcurrentHashMap<Pair<Int, Int>, ThreadData>()

    override fun origin(): String = articleListModel.getOrigin()

    override suspend fun loadPage(param: ArticleListParam, page: Int, forceRefresh: Boolean): Result<ThreadData> {
        val pageParam = (param.clone() as ArticleListParam).apply { this.page = page.coerceAtLeast(1) }
        val result = if (pageParam.loadCache) articleListModel.loadCachePage(pageParam) else articleListModel.loadPage(pageParam)
        return result.onSuccess { if (pageParam.tid > 0) loadedPages[pageParam.tid to pageParam.page] = it }
    }

    override suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> =
        articleListModel.loadScopedPage(operation).onSuccess { data ->
            val tid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 } ?: operation.key.query.tid
            val effectivePage = data.pagingInfo?.effectivePage ?: operation.page
            if (tid > 0 && effectivePage > 0) loadedPages[tid to effectivePage] = data
        }

    override suspend fun toggleBookmark(tid: Int, pid: Int, currentlyBookmarked: Boolean): Result<Boolean> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val action = if (currentlyBookmarked) "del" else "add"
                val baseUrl = "${Utils.getNGAHost()}nuke.php?__lib=topic_favor&lite=js&noprefix&__act=topic_favor&action=$action&tid=$tid"
                val response = RetrofitHelper.getInstance().serviceKt.postUrl(if (pid > 0) "$baseUrl&pid=$pid" else baseUrl)
                if (response.contains("\"error\"")) {
                    val msg = StringUtils.getStringBetween(response, 0, "{\"0\":\"", "\"},\"time\"").result?.trim()?.ifEmpty { null }
                    throw IllegalStateException(msg ?: "收藏操作失败")
                }
                !currentlyBookmarked
            }
        }

    override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<VoteOutcome> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val fields = mapOf(
                    "__lib" to "topic_recommend", "__act" to "add", "raw" to "3", "__output" to "8",
                    "value" to (if (isUpvote) LikeTask.SUPPORT else LikeTask.OPPOSE).toString(),
                    "tid" to tid.toString(), "pid" to pid.toString(),
                )
                val cookie = UserManagerImpl.getInstance().cookie
                val headers = if (cookie.isNotBlank()) mapOf("Cookie" to cookie) else emptyMap()
                val payload = RetrofitHelper.getInstance().serviceKt.postString(headerMap = headers, fieldMap = fields)
                val delta = LikeTask.decodeDelta(payload)
                val message = runCatching { LikeTask.decodeResult(payload) }.getOrNull()?.trim()
                if (delta != null && !message.isNullOrEmpty()) VoteOutcome(message, delta)
                else throw IllegalStateException(message?.ifEmpty { null } ?: "投票失败")
            }
        }

    override suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData?): Result<Unit> {
        val pageParam = (param.clone() as ArticleListParam).apply { page = page.coerceAtLeast(1) }
        if (!ArticlePageCache.isCacheableContext(pageParam)) return Result.failure(IllegalArgumentException("当前页面不支持缓存"))
        val data = pageData
            ?: loadedPages[pageParam.tid to pageParam.page]
            ?: loadPage(pageParam, pageParam.page, forceRefresh = false).getOrElse { return Result.failure(it) }
        val cacheParam = ArticlePageCache.prepare(pageParam, data)
            ?: return Result.failure(IllegalStateException("页面数据不完整，无法缓存"))
        return articleListModel.cachePage(cacheParam, data)
    }
}
