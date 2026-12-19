package sp.phone.task

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared Coroutines transport helpers for Java tasks migrating off RxJava2 + RetrofitService.
 */
object TaskCoroutineBridge {

    private val sharedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun interface StringCallback {
        fun onSuccess(body: String)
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

    @JvmStatic
    @JvmOverloads
    fun <T> runAsync(
        work: BackgroundWork<T>,
        onResult: ResultCallback<T>,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = sharedScope.launch {
        try {
            val value = withContext(ioDispatcher) { work.run() }
            onResult.onResult(value)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError?.onError(t)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getStringWithHeaders(
        url: String,
        headers: Map<String, String>,
        onSuccess: StringCallback,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = sharedScope.launch {
        try {
            val body = withContext(ioDispatcher) {
                RetrofitHelper.getInstance().serviceKt.getString(url, headers)
            }
            onSuccess.onSuccess(body)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError?.onError(t)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun postForm(
        queryMap: Map<String, String>,
        fieldMap: Map<String, String>,
        onSuccess: StringCallback,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = sharedScope.launch {
        try {
            val body = withContext(ioDispatcher) {
                RetrofitHelper.getInstance().serviceKt.post(queryMap = queryMap, fieldMap = fieldMap)
            }
            onSuccess.onSuccess(body)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError?.onError(t)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun postWithCookie(
        fieldMap: Map<String, String>,
        cookie: String,
        onSuccess: StringCallback,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = sharedScope.launch {
        try {
            val body = withContext(ioDispatcher) {
                RetrofitHelper.getInstance().serviceKt.postString(
                    headerMap = mapOf("Cookie" to cookie),
                    fieldMap = fieldMap,
                )
            }
            onSuccess.onSuccess(body)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError?.onError(t)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun <T> getAndTransform(
        url: String,
        headers: Map<String, String>,
        transform: (String) -> T,
        onSuccess: (T) -> Unit,
        onError: ErrorCallback? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = sharedScope.launch {
        try {
            val value = withContext(ioDispatcher) {
                val raw = RetrofitHelper.getInstance().serviceKt.getString(url, headers)
                transform(raw)
            }
            onSuccess(value)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError?.onError(t)
        }
    }
}
