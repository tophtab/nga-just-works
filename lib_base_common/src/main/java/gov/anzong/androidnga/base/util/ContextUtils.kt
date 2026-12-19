package gov.anzong.androidnga.base.util

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.preference.PreferenceManager
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.DimenRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat

object ContextUtils {

    private var sApplication: Application? = null

    private var sResumedActivity: Activity? = null

    @JvmStatic
    fun getContext(): Context {
        return sResumedActivity ?: sApplication!!
    }

    @JvmStatic
    fun setApplication(application: Application) {
        sApplication = application
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                sResumedActivity = activity
            }

            override fun onActivityStarted(activity: Activity) {
            }

            override fun onActivityResumed(activity: Activity) {
                sResumedActivity = activity
            }

            override fun onActivityPaused(activity: Activity) {
                if (activity === sResumedActivity) {
                    sResumedActivity = null
                }
            }

            override fun onActivityStopped(activity: Activity) {
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
            }

            override fun onActivityDestroyed(activity: Activity) {
                if (activity === sResumedActivity) {
                    sResumedActivity = null
                }
            }
        })
    }

    @JvmStatic
    fun getApplication(): Application? {
        return sApplication
    }

    @JvmStatic
    fun getDrawable(@DrawableRes id: Int): Drawable? {
        return ContextCompat.getDrawable(getContext(), id)
    }

    @JvmStatic
    @ColorInt
    fun getColor(@ColorRes id: Int): Int {
        return ContextCompat.getColor(getContext(), id)
    }

    @JvmStatic
    fun getString(@StringRes id: Int): String {
        return getContext().getString(id)
    }

    @JvmStatic
    fun getDimension(@DimenRes id: Int): Int {
        return getContext().resources.getDimensionPixelSize(id)
    }

    @JvmStatic
    fun getResources(): Resources {
        return getContext().resources
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun getDefaultSharedPreferences(): SharedPreferences {
        return PreferenceManager.getDefaultSharedPreferences(getContext())
    }

    @JvmStatic
    fun getSharedPreferences(name: String): SharedPreferences {
        return getContext().getSharedPreferences(name, Context.MODE_PRIVATE)
    }
}
