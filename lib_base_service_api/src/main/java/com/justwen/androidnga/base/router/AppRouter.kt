package com.justwen.androidnga.base.router

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lightweight explicit Activity router replacing ARouter.
 * Zero reflection, zero annotation processing, zero bytecode weaving.
 */
object AppRouter {

    fun interface RouteInterceptor {
        /**
         * Returns true to continue navigation, or false to intercept/abort it.
         */
        fun shouldContinue(request: RouteRequest, context: Context?): Boolean
    }

    @Volatile
    private var appContext: Context? = null

    private val routes = ConcurrentHashMap<String, Class<out Activity>>()
    private val interceptors = CopyOnWriteArrayList<RouteInterceptor>()

    @JvmStatic
    fun init(context: Context) {
        appContext = context.applicationContext ?: context
    }

    @JvmStatic
    fun register(path: String, activityClass: Class<out Activity>) {
        routes[path] = activityClass
    }

    @JvmStatic
    fun addInterceptor(interceptor: RouteInterceptor) {
        if (!interceptors.contains(interceptor)) {
            interceptors.add(interceptor)
        }
    }

    @JvmStatic
    fun clearInterceptors() {
        interceptors.clear()
    }

    @JvmStatic
    fun resolve(path: String): Class<out Activity>? = routes[path]

    @JvmStatic
    fun build(path: String): RouteRequest = RouteRequest(path)

    @JvmStatic
    fun navigation(path: String) {
        build(path).navigation()
    }

    @JvmStatic
    fun navigation(context: Context?, path: String) {
        build(path).navigation(context)
    }

    internal fun dispatch(request: RouteRequest, context: Context?, requestCode: Int?) {
        for (interceptor in interceptors) {
            if (!interceptor.shouldContinue(request, context)) {
                return
            }
        }
        val targetClass = routes[request.path] ?: return
        val effectiveContext = context ?: appContext ?: return
        val intent = Intent(effectiveContext, targetClass).apply {
            putExtras(request.extras)
            if (effectiveContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        if (requestCode != null && effectiveContext is Activity) {
            effectiveContext.startActivityForResult(intent, requestCode)
        } else {
            effectiveContext.startActivity(intent)
        }
    }
}

class RouteRequest internal constructor(val path: String) {

    internal val extras: Bundle = Bundle()

    fun withString(key: String, value: String?): RouteRequest = apply {
        extras.putString(key, value)
    }

    fun withInt(key: String, value: Int): RouteRequest = apply {
        extras.putInt(key, value)
    }

    fun withBoolean(key: String, value: Boolean): RouteRequest = apply {
        extras.putBoolean(key, value)
    }

    fun withLong(key: String, value: Long): RouteRequest = apply {
        extras.putLong(key, value)
    }

    fun withParcelable(key: String, value: Parcelable?): RouteRequest = apply {
        extras.putParcelable(key, value)
    }

    fun navigation() {
        AppRouter.dispatch(this, null, null)
    }

    fun navigation(context: Context?) {
        AppRouter.dispatch(this, context, null)
    }

    fun navigation(activity: Activity?, requestCode: Int) {
        AppRouter.dispatch(this, activity, requestCode)
    }
}
