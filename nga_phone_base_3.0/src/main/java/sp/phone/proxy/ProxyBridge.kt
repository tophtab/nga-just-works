package sp.phone.proxy

import android.content.Context
import android.webkit.JavascriptInterface
import android.widget.Toast
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.util.NLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.io.IOUtils
import sp.phone.common.PhoneConfiguration
import sp.phone.param.HttpPostClient
import sp.phone.util.ActivityUtils
import sp.phone.util.StringUtils
import java.io.IOException

class ProxyBridge @JvmOverloads constructor(
    private val context: Context?,
    private val toast: Toast?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    @JavascriptInterface
    fun postURL(url: String?) {
        scope.launch {
            ActivityUtils.getInstance().noticeSaying("正在提交...", context)
            val rawResult = try {
                withContext(ioDispatcher) { executePost(url) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            ActivityUtils.getInstance().dismiss()
            val result = when {
                StringUtils.isEmpty(rawResult) -> "未知错误,请重试"
                rawResult.startsWith("操作成功") -> "操作成功"
                else -> rawResult
            }
            ToastUtils.show(result)
        }
    }

    fun cancel() {
        scope.coroutineContext.cancelChildren()
    }

    private fun executePost(param: String?): String {
        if (StringUtils.isEmpty(param)) {
            return "选择错误"
        }
        val requestUrl = Utils.getNGAHost() + "nuke.php?" + param
        val client = HttpPostClient(requestUrl)
        client.setCookie(PhoneConfiguration.getInstance().cookie)
        try {
            val conn = client.post_body(param) ?: return "网络错误"
            try {
                val code = conn.responseCode
                val input = when {
                    code >= 500 -> null
                    code >= 400 -> conn.errorStream
                    else -> conn.inputStream
                }
                if (input == null) {
                    return "二哥在用服务器下毛片"
                }
                var js = input.use { IOUtils.toString(it, "gbk") }
                    ?: return context?.getString(R.string.network_error) ?: "网络错误"
                js = js.replace("window.script_muti_get_var_store=".toRegex(), "")
                var data: JSONObject? = null
                var error: JSONObject? = null
                try {
                    data = decodeResultData(js, "data")
                    error = decodeResultData(js, "error")
                } catch (_: Exception) {
                    NLog.e("ProxyBridge", "can not parse :\n$js")
                }
                return selectResult(data, error)
            } finally {
                conn.disconnect()
            }
        } catch (_: IOException) {
            return ""
        }
    }

    companion object {
        @JvmStatic
        fun decodeResultData(payload: String, field: String): JSONObject? =
            JSON.parseObject(payload)[field] as JSONObject?

        @JvmStatic
        fun selectResult(data: JSONObject?, error: JSONObject?): String {
            val selected = data ?: error ?: return "请重新登录"
            val message = selected.getString("0")
            return if (StringUtils.isEmpty(message)) "二哥又开始乱搞了" else message
        }
    }
}
