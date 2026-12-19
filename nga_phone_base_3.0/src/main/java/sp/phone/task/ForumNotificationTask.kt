package sp.phone.task

import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.mvp.model.convert.ForumNotificationFactory
import sp.phone.mvp.model.entity.NotificationInfo

/**
 * Coroutines-backed background notification poller for [sp.phone.common.NotificationController].
 */
open class ForumNotificationTask {

    /** Freeze the selected account's Cookie instead of reading a later global account in the interceptor. */
    fun queryNotification(
        callBack: OnHttpCallBack<@JvmSuppressWildcards List<NotificationInfo>>,
        cookie: String,
    ) {
        val url = Utils.getNGAHost() + NOTIFICATION_PATH
        TaskCoroutineBridge.getAndTransform(
            url = url,
            headers = mapOf("Cookie" to cookie),
            transform = { ForumNotificationFactory.buildOwnedNotificationList(it) },
            onSuccess = { list -> callBack.onSuccess(list) },
            onError = { error -> callBack.onError(error.message) },
        )
    }

    companion object {
        private const val NOTIFICATION_PATH = "nuke.php?__lib=noti&__output=8&__act=get_all"
    }
}
