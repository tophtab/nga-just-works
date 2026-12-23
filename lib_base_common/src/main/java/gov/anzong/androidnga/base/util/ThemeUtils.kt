package gov.anzong.androidnga.base.util

import android.app.Activity
import android.util.TypedValue
import androidx.core.content.ContextCompat

object ThemeUtils {

    private var sAccentColor: Int = 0

    private var sPrimaryColor: Int = 0

    fun init(activity: Activity) {
        sPrimaryColor = resolveColorAttr(activity, android.R.attr.colorPrimary)
        sAccentColor = resolveColorAttr(activity, android.R.attr.colorAccent)
    }

    private fun resolveColorAttr(activity: Activity, attr: Int): Int {
        val typedValue = TypedValue()
        if (!activity.theme.resolveAttribute(attr, typedValue, true)) return 0
        return if (typedValue.resourceId != 0) {
            ContextCompat.getColor(activity, typedValue.resourceId)
        } else {
            typedValue.data
        }
    }

    fun getAccentColor(): Int {
        return sAccentColor
    }

    fun getPrimaryColor(): Int {
        return sPrimaryColor
    }
}
