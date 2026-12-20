package sp.phone.mvp.model

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.convert.ArticleConvertFactory
import sp.phone.mvp.model.convert.ErrorConvertFactory
import sp.phone.mvp.model.thread.AppArticleParser
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleByteClient
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheReplay
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.mvp.model.thread.ArticleCacheWrite
import sp.phone.mvp.model.thread.ArticleErrors
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.mvp.model.thread.NormalArticleParser
import sp.phone.param.ArticleListParam
import java.io.IOException

/**
 * Coroutines-backed article page loader and cache store.
 */
open class ArticleListModel(
    private val byteClient: ArticleByteClient = ArticleByteClient(),
    private val getStringWithHeaders: suspend (String, Map<String, String>) -> String = { url, headers ->
        RetrofitHelper.getInstance().serviceKt.getString(url, headers)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val normalParser: (String, ArticleQuery, Int) -> ThreadData = { raw, query, page ->
        NormalArticleParser().parse(raw, query, page)
    },
    private val appParser: (String, ArticleQuery, Int) -> ThreadData = { raw, query, page ->
        AppArticleParser().parse(raw, query, page)
    },
) {
    @Volatile
    private var cachedDomain: String? = null

    protected open fun getAvailableDomain(): String =
        cachedDomain ?: ForumUtils.getAvailableDomain().also { cachedDomain = it }

    open fun getOrigin(): String = getAvailableDomain()

    open suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> = withContext(ioDispatcher) {
        suspendRunCatching {
            val raw = byteClient.read(operation)
            val parsed = if (operation.source == ArticleSource.APP_API) {
                appParser(raw, operation.key.query, operation.page)
            } else {
                normalParser(raw, operation.key.query, operation.page)
            }
            parsed.pagingInfo = parsed.pagingInfo?.withRequest(operation.key.owner, operation.key.generation)
            parsed
        }.recoverCatching { error ->
            throw ArticleErrors.failure(error)
        }
    }

    open fun getUrl(param: ArticleListParam): String = buildString {
        append(getAvailableDomain())
        append("/read.php?&page=").append(param.page)
        append("&__output=8&noprefix&v2")
        if (param.tid != 0) append("&tid=").append(param.tid)
        if (param.pid != 0) append("&pid=").append(param.pid)
        if (param.authorId != 0) append("&authorid=").append(param.authorId)
    }

    suspend fun loadPage(
        param: ArticleListParam,
        header: Map<String, String> = emptyMap(),
    ): Result<ThreadData> = withContext(ioDispatcher) {
        suspendRunCatching {
            val raw = getStringWithHeaders(getUrl(param), header)
            val start = System.currentTimeMillis()
            val parsed = ArticleConvertFactory.getArticleInfo(raw)
            NLog.e(TAG, "time = ${System.currentTimeMillis() - start}")
            parsed ?: throw ErrorConvertFactory.getErrorMessage(raw)?.let(::Exception)
                ?: ServerException("NGA后台抽风了，请尝试右上角菜单中的使用内置浏览器打开")
        }.recoverCatching { error ->
            val msg = ArticleErrors.legacyMessage(error, ErrorConvertFactory.getErrorMessage(error))
            throw if (!msg.isNullOrBlank() && error.message != msg) IllegalStateException(msg, error) else error
        }
    }

    suspend fun cachePage(param: ArticleListParam, data: ThreadData): Result<Unit> = withContext(ioDispatcher) {
        suspendRunCatching {
            val snapshot = ArticleCacheWrite(
                ArticleCacheEntry.from(param),
                param.page,
                param.topicInfo.orEmpty(),
                data.rawData.orEmpty(),
                data.pagingInfo,
            )
            val fingerprint = ArticleAccounts.fingerprint()
            ArticleCacheStore(ContextUtils.getContext().filesDir).write(snapshot) {
                if (fingerprint != ArticleAccounts.fingerprint()) {
                    throw IllegalStateException("Account changed")
                }
                ArticleAccounts.currentOwner()
            }
            Unit
        }.recoverCatching {
            throw IllegalStateException("缓存失败！", it)
        }
    }

    suspend fun loadCachePage(param: ArticleListParam): Result<ThreadData> = withContext(ioDispatcher) {
        suspendRunCatching {
            val snapshot = param.clone() as ArticleListParam
            val entry = ArticleCacheEntry.from(snapshot)
            val stored = ArticleCacheStore(ContextUtils.getContext().filesDir)
                .read(entry, snapshot.page, ArticleAccounts.currentOwner())
            val parsed = ArticleCacheReplay().parse(stored)
            if (entry.owner != null && entry.owner != ArticleAccounts.currentOwner()) {
                throw IOException("Cache account changed")
            }
            parsed
        }.recoverCatching {
            throw IllegalStateException("读取缓存失败！", it)
        }
    }

    class ServerException(message: String) : Exception(message)

    companion object {
        private val TAG = ArticleListModel::class.java.simpleName
    }
}
