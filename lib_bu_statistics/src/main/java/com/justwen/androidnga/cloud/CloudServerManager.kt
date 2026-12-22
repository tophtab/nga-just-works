package com.justwen.androidnga.cloud

import android.content.Context
import com.justwen.androidnga.cloud.bugly.BuglyWrapper
import com.justwen.androidnga.cloud.umeng.UMengWrapper
import com.tencent.bugly.crashreport.CrashReport

/**
 * @author yangyihang
 */
object CloudServerManager {

    @Volatile
    private var sCloudServer: ICloudSever? = null

    fun init(context: Context) {
        try {
            BuglyWrapper.init(context)
        } catch (e: Throwable) {
            e.printStackTrace()
        }

        try {
            val server = UMengWrapper()
            sCloudServer = server
            server.init(context)
        } catch (e: Throwable) {
            e.printStackTrace()
            sCloudServer = null
        }
    }

    fun putCrashData(context: Context, key: String?, value: String?) {
        CrashReport.putUserData(context, key, value)
    }

    fun pingBack(context: Context, event: String?) {
        sCloudServer?.pingBack(context, event)
    }

    fun pingBack(context: Context, event: String?, map: Map<String, String>?) {
        sCloudServer?.pingBack(context, event, map)
    }

    fun checkUpgrade() {
    }
}
