package sp.phone.task

import androidx.fragment.app.FragmentActivity
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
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
import sp.phone.util.StringUtils
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

open class PostCommentTask @JvmOverloads constructor(
    private val fid: Int,
    private val pid: Int,
    private val tid: Int,
    private val anonymode: Int,
    private val prefix: String?,
    @Suppress("UNUSED_PARAMETER") fragmentActivity: FragmentActivity?,
    private val notifier: OnPostCommentFinishedListener?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    interface OnPostCommentFinishedListener {
        fun OnPostCommentFinished(result: String?, success: Boolean)
    }

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val cancelled = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    @Volatile
    private var activeJob: Job? = null
    @Volatile
    private var success: Boolean = false

    fun execute(vararg params: String) {
        if (params.isEmpty() || cancelled.get() || !started.compareAndSet(false, true)) return
        val rawComment = params[0]
        val launched = scope.launch {
            val result = try {
                withContext(ioDispatcher) {
                    postComment(rawComment)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (cancelled.get()) return@launch
            if (success) {
                NLog.i("TSG", "DS")
            }
            notifier?.OnPostCommentFinished(result, success)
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
        return newlyCancelled
    }

    fun isCancelled(): Boolean = cancelled.get()

    private fun postComment(rawComment: String): String? {
        val comment = if (!StringUtils.isEmpty(prefix)) prefix + rawComment else rawComment
        val client = HttpPostClient(Utils.getNGAHost() + "post.php")
        client.setCookie(PhoneConfiguration.getInstance().cookie)
        val body = buildBody(comment)
        var ret: String? = null
        try {
            val conn = client.post_body(body)
            if (conn != null) {
                try {
                    val input = conn.inputStream
                    if (input != null) {
                        val html = input.use { IOUtils.toString(it, "gbk") }
                        ret = getPostResult(html)
                    }
                } finally {
                    conn.disconnect()
                }
            }
        } catch (_: IOException) {
        }
        return ret
    }

    private fun buildBody(comment: String): String = buildString {
        append("post_content=")
        append(StringUtils.encodeUrl(comment, "GBK"))
        append("&tid=").append(tid)
        append("&pid=").append(pid)
        append("&fid=").append(fid)
        append("&nojump=1")
        append("&step=2")
        append("&action=reply")
        append("&comment=1")
        append("&lite=htmljs")
        if (anonymode == 1) {
            append("&anony=1")
        }
    }

    protected open fun getPostResult(html: String?): String {
        val result = Response.decode(html)
        success = success || result.success
        return result.message
    }

    class Response private constructor(
        @JvmField val message: String,
        @JvmField val success: Boolean,
    ) {
        companion object {
            @JvmStatic
            fun decode(html: String?): Response {
                val js = StringUtils.getStringBetween(
                    html,
                    0,
                    "window.script_muti_get_var_store=",
                    "</script>",
                ).result
                if (StringUtils.isEmpty(js)) return Response("未知错误", false)
                return try {
                    val data = JSON.parseObject(js)["data"] as JSONObject
                    val message = data["__MESSAGE"] as JSONObject
                    val result = message.getString("1")
                    if (StringUtils.isEmpty(result)) {
                        Response("大概没权限,二哥滚粗", false)
                    } else if (message.getInteger("3") == 200) {
                        Response(
                            result.replace("发贴完毕", "贴条成功").trim(),
                            result.indexOf("发贴完毕") >= 0,
                        )
                    } else {
                        Response(result, false)
                    }
                } catch (_: Exception) {
                    Response("未知错误", false)
                }
            }
        }
    }
}
