package sp.phone.task

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.param.SignPostParam
import java.net.URLEncoder
import java.nio.charset.Charset

/**
 * 签名修改任务（协程版，移除 RxJava2）。
 */
class SignPostTask @JvmOverloads constructor(
    private val postForm: suspend (Map<String, String>) -> String = { fields ->
        RetrofitHelper.getInstance().serviceKt.post(fieldMap = fields)
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var activeJob: Job? = null

    fun execute(postParam: SignPostParam, callBack: OnHttpCallBack<String>) {
        if (isRunning()) return
        val params = linkedMapOf(
            "__lib" to "set_sign",
            "__act" to "set",
            "raw" to "3",
            "lite" to "js",
            "charset" to "gbk",
            "uid" to postParam.uid.orEmpty(),
            "sign" to URLEncoder.encode(postParam.sign.orEmpty(), Charset.forName("GBK")),
        )
        var launchedJob: Job? = null
        launchedJob = scope.launch {
            val response = try {
                withContext(ioDispatcher) { postForm(params) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                clearIfCurrent(launchedJob)
                callBack.onError(e.message ?: "修改失败")
                return@launch
            }
            clearIfCurrent(launchedJob)
            if (response.contains("操作成功")) {
                callBack.onSuccess("修改成功！")
            } else {
                callBack.onError(response)
            }
        }
        if (launchedJob.isActive) {
            activeJob = launchedJob
            launchedJob.invokeOnCompletion { clearIfCurrent(launchedJob) }
        }
    }

    private fun clearIfCurrent(job: Job?) {
        if (job != null && activeJob === job) {
            activeJob = null
        }
    }

    fun cancel() {
        val current = activeJob
        activeJob = null
        current?.cancel()
    }

    fun isRunning(): Boolean = activeJob?.isActive == true
}
