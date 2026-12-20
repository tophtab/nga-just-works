package com.justwen.androidnga.cloud

import android.content.Context
import com.justwen.androidnga.cloud.bugly.BuglyWrapper
import com.justwen.androidnga.cloud.umeng.UMengWrapper
import com.tencent.bugly.crashreport.CrashReport

/**
 * @author yangyihang
 */
object CloudServerManager {

    private var sCloudServer: ICloudSever? = null

    @JvmStatic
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

    @JvmStatic
    fun putCrashData(context: Context, key: String?, value: String?) {
        CrashReport.putUserData(context, key, value)
    }

    @JvmStatic
    fun pingBack(context: Context, event: String?) {
        sCloudServer?.pingBack(context, event)
    }

    @JvmStatic
    fun pingBack(context: Context, event: String?, map: Map<String, String>?) {
        sCloudServer?.pingBack(context, event, map)
    }

    @JvmStatic
    fun checkUpgrade() {
    }
}
