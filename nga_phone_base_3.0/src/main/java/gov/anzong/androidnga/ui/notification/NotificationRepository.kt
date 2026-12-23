package gov.anzong.androidnga.ui.notification

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import com.justwen.androidnga.base.network.ApiResult
import com.justwen.androidnga.base.network.BusinessException
import com.justwen.androidnga.base.network.apiSafeCall
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import sp.phone.mvp.model.convert.ForumNotificationFactory
import sp.phone.mvp.model.entity.RecentReplyInfo

interface RecentNotificationDataSource {
    suspend fun fetchRecentReplies(): ApiResult<List<RecentReplyInfo>>
    suspend fun clearAllNotifications(): ApiResult<Unit>
}

class RecentNotificationRepository(
    private val hostProvider: () -> String = { Utils.getNGAHost() },
    private val getString: suspend (String) -> String = { url ->
        RetrofitHelper.getInstance().serviceKt.getString(url)
    },
    private val postUrl: suspend (String) -> String = { url ->
        RetrofitHelper.getInstance().serviceKt.postUrl(url)
    },
) : RecentNotificationDataSource {

    override suspend fun fetchRecentReplies(): ApiResult<List<RecentReplyInfo>> = apiSafeCall(
        request = { getString(hostProvider() + NOTIFICATION_GET_ALL_PATH) },
        parse = { body ->
            checkNgaError(body)
            ApiResult.success(ForumNotificationFactory.buildRecentReplyList(body))
        },
    )

    override suspend fun clearAllNotifications(): ApiResult<Unit> = apiSafeCall(
        request = { postUrl(hostProvider() + NOTIFICATION_DELETE_ALL_PATH) },
        parse = { body ->
            checkNgaError(body)
            ApiResult.success(Unit)
        },
    )

    private fun checkNgaError(rawBody: String) {
        val json = rawBody.removePrefix(SCRIPT_WRAPPER_PREFIX).trim()
        if (!json.startsWith("{")) return
        val root = runCatching {
            JSON.parseObject(json, JSONReader.Feature.AllowUnQuotedFieldNames)
        }.getOrNull() ?: return
        val errorObj = root["error"] ?: return
        val message = when (errorObj) {
            is JSONObject -> errorObj.getString("0") ?: errorObj.values.firstOrNull()?.toString()
            else -> errorObj.toString()
        }.orEmpty()
        throw BusinessException(message = message.ifBlank { "请求失败" })
    }

    companion object {
        private const val SCRIPT_WRAPPER_PREFIX = "window.script_muti_get_var_store="
        const val NOTIFICATION_GET_ALL_PATH = "nuke.php?__lib=noti&__output=8&__act=get_all"
        const val NOTIFICATION_DELETE_ALL_PATH = "nuke.php?__lib=noti&raw=3&__act=del"
    }
}
