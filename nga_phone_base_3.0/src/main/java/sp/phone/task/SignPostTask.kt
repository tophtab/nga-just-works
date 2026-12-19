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
import java.io.UnsupportedEncodingException
import java.net.URLEncoder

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
        if (isRunning()) {
            return
        }
        var sign = postParam.sign.orEmpty()
        try {
            sign = URLEncoder.encode(sign, "gbk")
        } catch (_: UnsupportedEncodingException) {
        }
        val params = linkedMapOf(
            "__lib" to "set_sign",
            "__act" to "set",
            "raw" to "3",
            "lite" to "js",
            "charset" to "gbk",
            "uid" to postParam.uid.orEmpty(),
            "sign" to sign,
        )
        activeJob = scope.launch {
            try {
                val response = withContext(ioDispatcher) { postForm(params) }
                activeJob = null
                if (response.contains("操作成功")) {
                    callBack.onSuccess("修改成功！")
                } else {
                    callBack.onError(response)
                }
            } catch (e: CancellationException) {
                activeJob = null
                throw e
            } catch (t: Throwable) {
                activeJob = null
                callBack.onError(t.message ?: "修改失败")
            }
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
    }

    fun isRunning(): Boolean = activeJob?.isActive == true
}
