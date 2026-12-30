package sp.phone.task

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sp.phone.mvp.model.convert.ForumNotificationFactory
import sp.phone.mvp.model.entity.NotificationInfo

/**
 * Coroutines-backed background notification poller for [sp.phone.common.NotificationController].
 */
open class ForumNotificationTask(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /** Freeze the selected account's Cookie instead of reading a later global account in the interceptor. */
    suspend fun queryNotification(cookie: String): Result<List<NotificationInfo>> = suspendRunCatching {
        withContext(ioDispatcher) {
            val url = Utils.getNGAHost() + NOTIFICATION_PATH
            val raw = RetrofitHelper.getInstance().serviceKt.getString(url, mapOf("Cookie" to cookie))
            ForumNotificationFactory.buildOwnedNotificationList(raw)
        }
    }

    companion object {
        private const val NOTIFICATION_PATH = "nuke.php?__lib=noti&__output=8&__act=get_all"
    }
}
