package gov.anzong.androidnga.ui.notification

import com.justwen.androidnga.base.network.ApiResult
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
        parse = { body -> ApiResult.success(ForumNotificationFactory.buildRecentReplyList(body)) },
    )

    override suspend fun clearAllNotifications(): ApiResult<Unit> = apiSafeCall(
        request = { postUrl(hostProvider() + NOTIFICATION_DELETE_ALL_PATH) },
        parse = { ApiResult.success(Unit) },
    )

    companion object {
        const val NOTIFICATION_GET_ALL_PATH = "nuke.php?__lib=noti&__output=8&__act=get_all"
        const val NOTIFICATION_DELETE_ALL_PATH = "nuke.php?__lib=noti&raw=3&__act=del"
    }
}
