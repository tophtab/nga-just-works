package sp.phone.mvp.model

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.contract.ArticleListContract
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
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.mvp.model.thread.NormalArticleParser
import sp.phone.param.ArticleListParam
import java.io.IOException

/**
 * Coroutines-backed article page loader and cache store replacing RxJava2 + RxLifecycle2.
 */
open class ArticleListModel @JvmOverloads constructor(
    private val byteClient: ArticleByteClient = ArticleByteClient(),
    private val getStringWithHeaders: suspend (String, Map<String, String>) -> String = { url, headers ->
        RetrofitHelper.getInstance().serviceKt.getString(url, headers)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : BaseModel(), ArticleListContract.Model {

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    override fun detach() {
        scope.coroutineContext.cancelChildren()
        super.detach()
    }

    open fun getOrigin(): String = availableDomain

    /** Ordinary prefetch keeps the loadPage entry; only the enabled scoped chain uses byte I/O. */
    open fun loadPage(
        param: ArticleListParam,
        operation: ArticleOperation,
        callback: OnHttpCallBack<ThreadData>,
    ) {
        if (operation.source != ArticleSource.READ_PHP) {
            throw IllegalArgumentException("Ordinary source required")
        }
        loadScopedPage(operation, callback)
    }

    open fun loadScopedPage(
        operation: ArticleOperation,
        callback: OnHttpCallBack<ThreadData>,
    ) {
        scope.launch {
            try {
                val data = withContext(ioDispatcher) {
                    val raw = byteClient.read(operation)
                    val parsed = if (operation.source == ArticleSource.APP_API) {
                        AppArticleParser().parse(raw, operation.key.query, operation.page)
                    } else {
                        NormalArticleParser().parse(raw, operation.key.query, operation.page)
                    }
                    parsed.setPagingInfo(
                        parsed.pagingInfo.withRequest(operation.key.owner, operation.key.generation),
                    )
                    parsed
                }
                callback.onSuccess(data)
            } catch (e: CancellationException) {
                throw e
            } catch (error: Throwable) {
                val failure = ArticleErrors.failure(error)
                callback.onError(failure.message, failure)
            }
        }
    }

    open fun getUrl(param: ArticleListParam): String {
        val url = StringBuilder(availableDomain)
            .append("/read.php?&page=").append(param.page)
            .append("&__output=8&noprefix&v2")
        if (param.tid != 0) url.append("&tid=").append(param.tid)
        if (param.pid != 0) url.append("&pid=").append(param.pid)
        if (param.authorId != 0) url.append("&authorid=").append(param.authorId)
        return url.toString()
    }

    override fun loadPage(param: ArticleListParam, callBack: OnHttpCallBack<ThreadData>) {
        loadPage(param, null, callBack)
    }

    override fun loadPage(
        param: ArticleListParam,
        header: Map<String, String>?,
        callBack: OnHttpCallBack<ThreadData>,
    ) {
        val url = getUrl(param)
        val requestHeaders = header?.let { LinkedHashMap(it) } ?: emptyMap()
        scope.launch {
            try {
                val data = withContext(ioDispatcher) {
                    val raw = getStringWithHeaders(url, requestHeaders)
                    val start = System.currentTimeMillis()
                    val parsed = ArticleConvertFactory.getArticleInfo(raw)
                    NLog.e(TAG, "time = " + (System.currentTimeMillis() - start))
                    if (parsed == null) {
                        val errorMsg = ErrorConvertFactory.getErrorMessage(raw)
                        if (errorMsg != null) {
                            throw Exception(errorMsg)
                        } else {
                            throw ServerException("NGA后台抽风了，请尝试右上角菜单中的使用内置浏览器打开")
                        }
                    }
                    parsed
                }
                callBack.onSuccess(data)
            } catch (e: CancellationException) {
                throw e
            } catch (throwable: Throwable) {
                callBack.onError(
                    ArticleErrors.legacyMessage(throwable, ErrorConvertFactory.getErrorMessage(throwable)),
                    throwable,
                )
            }
        }
    }

    override fun cachePage(
        param: ArticleListParam,
        data: ThreadData,
        callback: OnHttpCallBack<String>,
    ) {
        val snapshot = try {
            ArticleCacheWrite(
                ArticleCacheEntry.from(param),
                param.page,
                param.topicInfo,
                data.rawData,
                data.pagingInfo,
            )
        } catch (_: RuntimeException) {
            callback.onError("缓存失败！")
            return
        }
        val fingerprint = ArticleAccounts.fingerprint()
        scope.launch {
            try {
                val message = withContext(ioDispatcher) {
                    ArticleCacheStore(ContextUtils.getContext().filesDir).write(snapshot) {
                        if (fingerprint != ArticleAccounts.fingerprint()) {
                            throw IllegalStateException("Account changed")
                        }
                        ArticleAccounts.currentOwner()
                    }
                    "缓存成功！"
                }
                if (fingerprint == ArticleAccounts.fingerprint()) {
                    callback.onSuccess(message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (fingerprint == ArticleAccounts.fingerprint()) {
                    callback.onError("缓存失败！")
                }
            }
        }
    }

    override fun loadCachePage(param: ArticleListParam, callback: OnHttpCallBack<ThreadData>) {
        val snapshot = param.clone() as ArticleListParam
        scope.launch {
            try {
                val data = withContext(ioDispatcher) {
                    val entry = ArticleCacheEntry.from(snapshot)
                    val stored = ArticleCacheStore(ContextUtils.getContext().filesDir)
                        .read(entry, snapshot.page, ArticleAccounts.currentOwner())
                    val parsed = ArticleCacheReplay().parse(stored)
                    if (entry.owner != null && entry.owner != ArticleAccounts.currentOwner()) {
                        throw IOException("Cache account changed")
                    }
                    parsed
                }
                callback.onSuccess(data)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                callback.onError("读取缓存失败！")
            }
        }
    }

    class ServerException(message: String) : Exception(message)

    companion object {
        private val TAG = ArticleListModel::class.java.simpleName
    }
}
