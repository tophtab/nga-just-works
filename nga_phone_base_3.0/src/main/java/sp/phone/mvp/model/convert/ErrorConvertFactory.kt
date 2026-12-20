package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import java.net.UnknownHostException

/**
 * Created by Justwen on 2017/11/23.
 */
object ErrorConvertFactory {

    @JvmStatic
    fun getErrorMessage(js: String?): String? {
        return when {
            js.isNullOrEmpty() -> ContextUtils.getString(R.string.network_error)
            js.contains("未登录") -> "请重新登录"
            js.contains("无此页") -> ContextUtils.getString(R.string.last_page_prompt)
            else -> try {
                val payload = TopicConvertFactory.stripScriptWrapper(js)
                var obj = JSON.parse(payload) as JSONObject
                obj = obj["data"] as JSONObject
                obj = obj["__MESSAGE"] as JSONObject
                obj.getString("1")
            } catch (_: Exception) {
                null
            }
        }
    }

    @JvmStatic
    fun getErrorMessage(throwable: Throwable?): String? {
        return if (throwable is UnknownHostException) {
            ContextUtils.getString(R.string.network_error)
        } else {
            throwable?.message
        }
    }
}
