package sp.phone.task

import android.content.Context
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.NLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.io.IOUtils
import sp.phone.common.PhoneConfiguration
import sp.phone.param.HttpPostClient
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Created by Justwen on 2017/6/6.
 */
open class TopicPostTask @JvmOverloads constructor(
    @Suppress("UNUSED_PARAMETER") context: Context?,
    private val callBack: CallBack?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    interface CallBack {
        fun onArticlePostFinished(isSuccess: Boolean, result: String?)
    }

    private data class PostOutcome(val text: String, val hasError: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val cancelled = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    private val delivered = AtomicBoolean(false)
    @Volatile
    private var activeJob: Job? = null

    fun execute(vararg params: String) {
        if (cancelled.get() || !started.compareAndSet(false, true)) return
        val body = params.firstOrNull()
        val launched = scope.launch {
            val outcome = try {
                withContext(ioDispatcher) {
                    if (body == null) {
                        PostOutcome("parameter error", false)
                    } else {
                        postTopic(body)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NLog.e(LOG_TAG, NLog.getStackTraceString(e))
                PostOutcome("网络错误", true)
            }
            if (cancelled.get() || !delivered.compareAndSet(false, true)) return@launch
            deliverResult(outcome)
        }
        activeJob = launched
        if (cancelled.get()) {
            launched.cancel()
        }
        launched.invokeOnCompletion {
            if (activeJob === launched) {
                activeJob = null
            }
        }
    }

    @JvmOverloads
    fun cancel(mayInterruptIfRunning: Boolean = true): Boolean {
        val newlyCancelled = cancelled.compareAndSet(false, true)
        val current = activeJob
        activeJob = null
        current?.cancel()
        if (newlyCancelled && started.get() && delivered.compareAndSet(false, true)) {
            scope.launch {
                callBack?.onArticlePostFinished(false, null)
            }
        }
        return newlyCancelled
    }

    fun isCancelled(): Boolean = cancelled.get()

    private fun postTopic(body: String): PostOutcome {
        var ret = "网络错误"
        var hasError = false
        val client = HttpPostClient(Utils.getNGAHost() + "post.php?")
        client.setCookie(PhoneConfiguration.getInstance().cookie)
        try {
            val conn = client.post_body(body)
            if (conn != null) {
                try {
                    val code = conn.responseCode
                    val input = when {
                        code >= 500 -> {
                            hasError = true
                            ret = "二哥在用服务器下毛片"
                            null
                        }
                        code >= 400 -> {
                            hasError = true
                            conn.errorStream
                        }
                        else -> conn.inputStream
                    }
                    if (input != null) {
                        val html = input.use { IOUtils.toString(it, "gbk") }
                        ret = getReplyResult(html)
                    } else {
                        hasError = true
                    }
                } finally {
                    conn.disconnect()
                }
            } else {
                hasError = true
            }
        } catch (e: IOException) {
            hasError = true
            NLog.e(LOG_TAG, NLog.getStackTraceString(e))
        }
        return PostOutcome(ret, hasError)
    }

    private fun getReplyResult(html: String): String {
        var start = html.indexOf(RESULT_START_TAG)
        if (start == -1) return "发帖失败"
        start += RESULT_START_TAG.length
        val end = html.indexOf(RESULT_END_TAG, start)
        if (end < 0) return "发帖失败"
        return html.substring(start, end)
    }

    private fun deliverResult(outcome: PostOutcome) {
        var result = outcome.text
        var hasError = outcome.hasError
        if (!hasError) {
            var success = false
            for (successResult in SUCCESS_RESULTS) {
                if (result.contains(successResult)) {
                    success = true
                    result = successResult
                    break
                }
            }
            if (!success) {
                hasError = true
            }
        }
        callBack?.onArticlePostFinished(!hasError, result)
    }

    companion object {
        private val LOG_TAG = TopicPostTask::class.java.simpleName
        private const val RESULT_START_TAG = "<title>"
        private const val RESULT_END_TAG = "</title>"
        private val SUCCESS_RESULTS = arrayOf("发贴完毕", "@提醒每24小时不能超过50个")
    }
}
