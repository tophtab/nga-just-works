package com.justwen.androidnga.cloud.umeng

import android.content.Context
import com.justwen.androidnga.cloud.BuildConfig
import com.justwen.androidnga.cloud.ICloudSever
import com.umeng.analytics.MobclickAgent
import com.umeng.commonsdk.UMConfigure

class UMengWrapper : ICloudSever {

    override fun init(context: Context) {
        val appResId = context.resources.getIdentifier("umeng_app_key", "string", context.packageName)
        if (appResId > 0) {
            UMConfigure.setLogEnabled(BuildConfig.DEBUG)
            UMConfigure.init(
                context,
                context.getString(appResId),
                "GooglePlay",
                UMConfigure.DEVICE_TYPE_PHONE,
                null
            )
            MobclickAgent.setCatchUncaughtExceptions(false)
            MobclickAgent.setPageCollectionMode(MobclickAgent.PageMode.AUTO)
        }
    }

    override fun pingBack(context: Context, event: String?) {
        if (!UMConfigure.getInitStatus()) {
            return
        }
        MobclickAgent.onEvent(context, event)
    }

    override fun pingBack(context: Context, event: String?, map: Map<String, String>?) {
        if (!UMConfigure.getInitStatus()) {
            return
        }
        MobclickAgent.onEvent(context, event, map)
    }
}
