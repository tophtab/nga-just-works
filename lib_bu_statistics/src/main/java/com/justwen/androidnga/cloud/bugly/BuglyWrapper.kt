package com.justwen.androidnga.cloud.bugly

import android.content.Context
import com.justwen.androidnga.cloud.BuildConfig
import com.tencent.bugly.crashreport.CrashReport

object BuglyWrapper {

    @JvmStatic
    fun init(context: Context) {
        if (!BuildConfig.DEBUG) {
            val id = context.resources.getIdentifier("bugly_app_id", "string", context.packageName)
            if (id > 0) {
                val strategy = CrashReport.UserStrategy(context)
                strategy.setAppChannel("GooglePlay")
                CrashReport.initCrashReport(context, context.getString(id), false, strategy)
            }
        }
    }
}
