package sp.phone.common

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import androidx.core.app.NotificationCompat
import com.justwen.androidnga.base.activity.ARouterConstants
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.RecentNotificationActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sp.phone.mvp.model.entity.NotificationInfo
import sp.phone.mvp.model.entity.RecentReplyInfo
import sp.phone.task.ForumNotificationTask

class NotificationController private constructor() {

    private var mNotificationTask: ForumNotificationTask? = null

    private val mConfiguration: PhoneConfiguration = PhoneConfiguration.getInstance()

    private var mLastQueryTime: Long = 0

    private val mOwnedBadge = OwnedNotificationBadge()
    private val mUnreadReplyCount = MutableStateFlow(0)
    val unreadReplyCount: StateFlow<Int> = mUnreadReplyCount.asStateFlow()

    private val mHandler = Handler(Looper.getMainLooper()) {
        queryNotification()
        false
    }

    private var mAccountPending: Boolean = false
    private val mSettleAccount = Runnable {
        mAccountPending = false
        syncAccount(UserManagerImpl.getInstance().activeUser)
    }

    @Volatile
    private var mChannelCreated = false

    init {
        // Observing a badge during the first composition must not initialize Retrofit,
        // a WebView User-Agent, or NotificationManager Binder IPC.
        syncAccount(UserManagerImpl.getInstance().activeUser)
        // This singleton intentionally observes for the application lifetime. Snapshot the selected
        // row immediately so even A -> B -> A in the same main-loop batch revokes both old request generations.
        AccountUserManager.observeActiveIndex { index ->
            val users = AccountUserManager.getUserList()
            syncAccount(
                if (index >= 0 && index < users.size) users[index] else null,
            )
            settleAccount()
        }
        AccountUserManager.observeUserList {
            syncAccount(UserManagerImpl.getInstance().activeUser)
            settleAccount()
        }
    }

    private fun settleAccount() {
        mAccountPending = true
        mHandler.removeCallbacks(mSettleAccount)
        mHandler.post(mSettleAccount)
    }

    private fun syncAccount(user: User?) {
        mOwnedBadge.select(
            user?.userId,
            user?.let { AccountUserManager.getCookie(it) },
        )
        publishBadge()
    }

    private fun publishBadge() {
        val count = mOwnedBadge.count()
        if (count != mUnreadReplyCount.value) {
            mUnreadReplyCount.value = count
        }
    }

    /** Local inbox entry only: do not call the server's delete-all endpoint. */
    fun clearBadgeForCurrentAccount() {
        syncAccount(UserManagerImpl.getInstance().activeUser)
        mOwnedBadge.clear()
        publishBadge()
    }

    private fun queryNotification() {
        if (mAccountPending) {
            // Defer this existing query, never schedule another poll.
            mHandler.post { queryNotification() }
            return
        }
        syncAccount(UserManagerImpl.getInstance().activeUser)
        val request = mOwnedBadge.begin() ?: return
        val task = mNotificationTask ?: ForumNotificationTask().also { mNotificationTask = it }
        task.queryNotification(
            object : OnHttpCallBack<List<NotificationInfo>> {
                override fun onError(text: String?) {
                    syncAccount(UserManagerImpl.getInstance().activeUser)
                    mOwnedBadge.error(request)
                }

                override fun onSuccess(data: List<NotificationInfo>) {
                    syncAccount(UserManagerImpl.getInstance().activeUser)
                    var unreadReplies = 0
                    for (info in data) {
                        if (info is RecentReplyInfo && info.isUnread) unreadReplies++
                    }
                    // Empty/zero successes clear this owner's badge too. Stale responses must not
                    // update either the new UI or the legacy global preferences/system notification.
                    if (mOwnedBadge.success(request, unreadReplies)) {
                        publishBadge()
                        showNotification(data)
                    }
                }
            },
            request.cookie(),
        )
    }

    fun checkNotificationDelay() {
        if (!mAccountPending) syncAccount(UserManagerImpl.getInstance().activeUser)
        if (mConfiguration.isNotificationEnabled() &&
            UserManagerImpl.getInstance().hasValidUser() &&
            System.currentTimeMillis() - mLastQueryTime > DELAY_TIME
        ) {
            mLastQueryTime = System.currentTimeMillis()
            mHandler.sendEmptyMessage(0)
        }
    }

    private fun showNotification(infoList: List<NotificationInfo>) {
        if (infoList.isEmpty() || !infoList[0].isUnread) {
            return
        }
        var hasMessage = false
        val recentReplyList = ArrayList<RecentReplyInfo>()
        for (info in infoList) {
            if (info is RecentReplyInfo) {
                recentReplyList.add(info)
            } else {
                hasMessage = true
            }
        }

        if (hasMessage) {
            showMessageNotification()
        }

        if (recentReplyList.isNotEmpty()) {
            @Suppress("DEPRECATION")
            PreferenceManager.getDefaultSharedPreferences(ContextUtils.getContext())
                .edit()
                .putInt(PreferenceKey.KEY_REPLY_COUNT, recentReplyList.size)
                .apply()
            showReplyNotification(recentReplyList)
        }
    }

    private fun showReplyNotification(infoList: ArrayList<RecentReplyInfo>) {
        val id = infoList[0].pidStr!!.toInt()
        val context = ContextUtils.getContext()

        val intent = Intent(context, RecentNotificationActivity::class.java)
        intent.putParcelableArrayListExtra("unread", infoList)

        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = buildNotification(context)
        builder.setContentIntent(pending)
            .setTicker("有新的被喷提醒，请查看")
            .setContentTitle("有新的被喷提醒，请查看")
            .setContentText("有新的被喷提醒，请查看")

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(id, builder.build()) // 通过通知管理器发送通知
    }

    private fun showMessageNotification() {
        val context = ContextUtils.getContext()

        val intent = Intent()
        intent.setClassName(context, ARouterConstants.ACTIVITY_MESSAGE_LIST_NAME)

        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = buildNotification(context)
        builder.setContentIntent(pending)
            .setTicker("有新的短消息，请查看")
            .setContentTitle("有新的短消息，请查看")
            .setContentText("有新的短消息，请查看")

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(1000, builder.build()) // 通过通知管理器发送通知
    }

    private fun buildNotification(context: Context): NotificationCompat.Builder {
        ensureNotificationChannel(context)
        val builder = NotificationCompat.Builder(context, NOTIFICATION_ID)
        builder.setLights(Color.parseColor("#fff0cd"), 2333, 0)
            .setSmallIcon(R.drawable.nga_bg) // 设置图标
            .setWhen(System.currentTimeMillis()) // 发送时间
            .setDefaults(
                if (mConfiguration.isNotificationSoundEnabled()) {
                    Notification.DEFAULT_ALL
                } else {
                    Notification.DEFAULT_LIGHTS
                },
            ) // 设置默认的提示音，振动方式，灯光
            // 打开程序后图标消失
            .setAutoCancel(true)
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
        return builder
    }

    private fun ensureNotificationChannel(context: Context) {
        if (mChannelCreated) return
        synchronized(this) {
            if (mChannelCreated) return
            createNotificationChannel(context)
            mChannelCreated = true
        }
    }

    private fun createNotificationChannel(context: Context) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val id = NOTIFICATION_ID
        val name: CharSequence = NOTIFICATION_NAME
        val importance = NotificationManager.IMPORTANCE_HIGH

        val channel = NotificationChannel(id, name, importance)
        channel.enableLights(true) // 是否在桌面icon右上角展示小红点
        channel.lightColor = Color.GREEN // 小红点颜色
        channel.setShowBadge(true) // 是否在久按桌面图标时显示此渠道的通知
        notificationManager.createNotificationChannel(channel)
    }

    private object SingleTonHolder {
        val sInstance: NotificationController = NotificationController()
    }

    companion object {
        private const val NOTIFICATION_ID = "NGA"
        private const val NOTIFICATION_NAME = "NGA_CLIENT"
        private const val DELAY_TIME = 30 * 1000

        fun getInstance(): NotificationController = SingleTonHolder.sInstance
    }
}
