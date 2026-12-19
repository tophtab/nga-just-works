package sp.phone.task;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.http.OnHttpCallBack;
import sp.phone.mvp.model.convert.ForumNotificationFactory;
import sp.phone.mvp.model.entity.NotificationInfo;

/**
 * Coroutines-backed background notification poller for [sp.phone.common.NotificationController].
 */
public class ForumNotificationTask {

    private static final String NOTIFICATION_PATH = "nuke.php?__lib=noti&__output=8&__act=get_all";

    public ForumNotificationTask() {
    }

    /** Freeze the selected account's Cookie instead of reading a later global account in the interceptor. */
    public void queryNotification(@NonNull OnHttpCallBack<List<NotificationInfo>> callBack,
                                  @NonNull String cookie) {
        String url = Utils.getNGAHost() + NOTIFICATION_PATH;
        TaskCoroutineBridge.getAndTransform(
                url,
                Collections.singletonMap("Cookie", cookie),
                ForumNotificationFactory::buildOwnedNotificationList,
                list -> {
                    callBack.onSuccess(list);
                    return kotlin.Unit.INSTANCE;
                },
                error -> callBack.onError(error.getMessage()));
    }
}
