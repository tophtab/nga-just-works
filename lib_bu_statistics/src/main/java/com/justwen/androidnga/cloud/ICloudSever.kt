package com.justwen.androidnga.cloud

import android.content.Context

interface ICloudSever {

    fun init(context: Context)

    fun pingBack(context: Context, event: String?)

    fun pingBack(context: Context, event: String?, map: Map<String, String>?)
}
