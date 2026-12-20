package sp.phone.task

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.util.NLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared Coroutines transport helpers for Java and fire-and-forget tasks (replaces RxJava2).
 */
object TaskCoroutineBridge {

    internal val sharedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun interface StringCallback {
        fun onSuccess(body: String)
    }

    fun interface ValueCallback<T> {
        fun onSuccess(value: T)
    }

    fun interface Mapper<T> {
        fun map(body: String): T
    }

    fun interface ErrorCallback {
        fun onError(error: Throwable)
    }

    fun interface BackgroundWork<T> {
        @Throws(Exception::class)
        fun run(): T
    }

    fun interface ResultCallback<T> {
        fun onResult(result: T)
    }

    private fun <T> launchIo(
        ioDispatcher: CoroutineDispatcher,
        onError: ErrorCallback?,
        onSuccess: (T) -> Unit,
        block: suspend () -> T,
    ): Job = sharedScope.launch {
        val result = try {
            withContext(ioDispatcher) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError?.onError(e)
            return@launch
        }
        onSuccess(result)
    }

    internal fun launchFireAndForget(
        tag: String,
        block: suspend () -> Unit,
    ): Job = sharedScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NLog.e(tag, e.message ?: e.javaClass.simpleName)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun <T> runAsync(
        work: BackgroundWork<T>,
        onResult: ResultCallback<T>,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = launchIo(ioDispatcher, onError, onResult::onResult) {
        work.run()
    }

    @JvmStatic
    @JvmOverloads
    fun getStringWithHeaders(
        url: String,
        headers: Map<String, String>,
        onSuccess: StringCallback,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = launchIo(ioDispatcher, onError, onSuccess::onSuccess) {
        RetrofitHelper.getInstance().serviceKt.getString(url, headers)
    }

    @JvmStatic
    @JvmOverloads
    fun postForm(
        queryMap: Map<String, String>,
        fieldMap: Map<String, String>,
        onSuccess: StringCallback,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = launchIo(ioDispatcher, onError, onSuccess::onSuccess) {
        RetrofitHelper.getInstance().serviceKt.post(queryMap = queryMap, fieldMap = fieldMap)
    }

    @JvmStatic
    @JvmOverloads
    fun postWithCookie(
        fieldMap: Map<String, String>,
        cookie: String,
        onSuccess: StringCallback,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = launchIo(ioDispatcher, onError, onSuccess::onSuccess) {
        RetrofitHelper.getInstance().serviceKt.postString(
            headerMap = mapOf("Cookie" to cookie),
            fieldMap = fieldMap,
        )
    }

    @JvmStatic
    @JvmOverloads
    fun <T> getAndTransform(
        url: String,
        headers: Map<String, String>,
        mapper: Mapper<T>,
        onSuccess: ValueCallback<T>,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = launchIo(ioDispatcher, onError, onSuccess::onSuccess) {
        val raw = RetrofitHelper.getInstance().serviceKt.getString(url, headers)
        mapper.map(raw)
    }
}
