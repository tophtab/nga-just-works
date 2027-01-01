package sp.phone.task

import android.content.Context
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.NgaClientApp
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.util.StringUtils
import java.util.Calendar
import java.util.Date

/**
 * 签到（协程版，移除 RxJava2）。
 */
object CheckInTask {

    private const val CHECK_IN_PATH = "nuke.php?__lib=check_in&__act=check_in&lite=js"

    fun autoCheckIn(context: Context) {
        if (!PreferenceUtils.getData(
                context.getString(gov.anzong.androidnga.common.R.string.pref_auto_check_in),
                false,
            )
        ) {
            return
        }
        checkIn(true)
    }

    fun checkIn(auto: Boolean) {
        val cal1 = Calendar.getInstance()
        val cal2 = Calendar.getInstance()
        val checkInLastTime = PreferenceUtils.getData(
            PreferenceKey.CHECK_IN_LAST_TIME,
            System.currentTimeMillis() - 24 * 3600 * 1000L,
        )
        cal1.time = Date(checkInLastTime)
        cal2.time = Date()
        if (cal1.get(Calendar.DAY_OF_YEAR) != cal2.get(Calendar.DAY_OF_YEAR)) {
            NgaClientApp.appScope.launch {
                suspendRunCatching {
                    val result = withContext(Dispatchers.IO) {
                        RetrofitHelper.getInstance().serviceKt.postUrl(Utils.getNGAHost() + CHECK_IN_PATH)
                    }
                    val msg = StringUtils.getStringBetween(result, 0, "{\"0\":\"", "\"},\"time\"").result
                    if (msg != null && msg.contains("签到成功")) {
                        ToastUtils.info("签到成功")
                    }
                    if (msg != null && (msg.contains("签到成功") || msg.contains("今天已经签到"))) {
                        PreferenceUtils.putData(PreferenceKey.CHECK_IN_LAST_TIME, System.currentTimeMillis())
                    }
                }.onFailure { NLog.e("CheckInTask", it.message ?: it.javaClass.simpleName) }
            }
        } else if (!auto) {
            ToastUtils.info("今天已经签过到了！")
        }
    }
}
