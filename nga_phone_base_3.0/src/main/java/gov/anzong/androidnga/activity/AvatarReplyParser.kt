package gov.anzong.androidnga.activity

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject

/** Accept only the known NGA success message in the data envelope, not error or HTML text. */
object AvatarReplyParser {
    const val SUCCESS: String = "操作成功 你可能需要重新登录以显示新的头像"

    @JvmStatic
    fun isSuccess(body: String?): Boolean {
        if (body == null) return false
        var payload = body.replace("/*\$js\$*/", "").trim()
        val trailingComment = payload.indexOf("/*error fill content")
        if (trailingComment >= 0) payload = payload.substring(0, trailingComment).trim()
        val prefix = "window.script_muti_get_var_store="
        if (payload.startsWith(prefix)) payload = payload.substring(prefix.length).trim()
        if (payload.endsWith(";")) payload = payload.substring(0, payload.length - 1).trim()
        return try {
            val root: JSONObject = JSON.parseObject(payload) ?: return false
            if (root["error"] != null) return false
            val data = root["data"] as? JSONObject ?: return false
            SUCCESS == data["0"]
        } catch (_: RuntimeException) {
            false
        }
    }
}
