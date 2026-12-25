package sp.phone.mvp.model

import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.thread.AppArticleParser
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleByteClient
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheReplay
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.mvp.model.thread.ArticleCacheWrite
import sp.phone.mvp.model.thread.ArticleErrors
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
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
                try {
                    normalParser(raw, operation.key.query, operation.page)
                } catch (failure: ArticleFailure) {
                    if (failure.kind != ArticleFailureKind.FORMAT) throw failure
                    throw ArticleErrors.damagedPayload(raw, operation, failure)
                }
            }
            parsed.pagingInfo = parsed.pagingInfo?.withRequest(operation.key.owner, operation.key.generation)
            parsed
        }.recoverCatching { error ->
            throw ArticleErrors.failure(error)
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
}
