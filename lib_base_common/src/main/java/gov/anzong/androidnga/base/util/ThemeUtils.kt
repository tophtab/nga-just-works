package gov.anzong.androidnga.base.util

import android.app.Activity
import android.util.TypedValue
import androidx.core.content.ContextCompat

object ThemeUtils {

    private var sAccentColor: Int = 0

    private var sPrimaryColor: Int = 0

    fun init(activity: Activity) {
        val typedValue = TypedValue()
        activity.theme.resolveAttribute(android.R.attr.colorPrimary, typedValue, true)
        sPrimaryColor = ContextCompat.getColor(activity, typedValue.resourceId)

        activity.theme.resolveAttribute(android.R.attr.colorAccent, typedValue, true)
        sAccentColor = ContextCompat.getColor(activity, typedValue.resourceId)
    }

    fun getAccentColor(): Int {
        return sAccentColor
    }

    fun getPrimaryColor(): Int {
        return sPrimaryColor
    }
}
