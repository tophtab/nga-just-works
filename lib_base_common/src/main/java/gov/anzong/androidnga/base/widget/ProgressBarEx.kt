package gov.anzong.androidnga.base.widget

import android.app.Activity
import android.graphics.Color
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import gov.anzong.androidnga.base.util.ThemeUtils
import net.steamcrafted.loadtoast.LoadToast

open class ProgressBarEx {

    private lateinit var mLoadToast: LoadToast

    constructor(activity: Activity) {
        setupWithActivity(activity)
    }

    constructor(fragment: Fragment) {
        setupWithFragment(fragment)
    }

    constructor(parentView: ViewGroup) {
        setupWithViewGroup(parentView)
    }

    private fun setupWithFragment(fragment: Fragment) {
        mLoadToast = LoadToast(fragment.requireActivity()).apply {
            setBackgroundColor(ThemeUtils.getAccentColor())
            setTextColor(Color.WHITE)
            setProgressColor(Color.WHITE)
        }

        try {
            val parentView = fragment.view!!.parent as ViewGroup
            val field = LoadToast::class.java.getDeclaredField("mParentView")
            field.isAccessible = true
            field.set(mLoadToast, parentView)
            mLoadToast.setTranslationY(parentView.top + parentView.height / 2)
        } catch (e: Exception) {
            when (e) {
                is NoSuchFieldException, is IllegalAccessException, is NullPointerException -> {
                    e.printStackTrace()
                    setupWithActivity(fragment.requireActivity())
                }
                else -> throw e
            }
        }
    }

    private fun setupWithActivity(activity: Activity) {
        mLoadToast = LoadToast(activity).apply {
            setBackgroundColor(ThemeUtils.getAccentColor())
            setTextColor(Color.WHITE)
            setProgressColor(Color.WHITE)
            setTranslationY(activity.resources.displayMetrics.heightPixels / 2)
        }
    }

    private fun setupWithViewGroup(parentView: ViewGroup) {
        mLoadToast = LoadToast(parentView.context).apply {
            setBackgroundColor(ThemeUtils.getAccentColor())
            setTextColor(Color.WHITE)
            setProgressColor(Color.WHITE)
        }

        try {
            val field = LoadToast::class.java.getDeclaredField("mParentView")
            field.isAccessible = true
            field.set(mLoadToast, parentView)
            mLoadToast.setTranslationY(parentView.top + parentView.height / 2)
        } catch (e: Exception) {
            when (e) {
                is NoSuchFieldException, is IllegalAccessException, is NullPointerException -> {
                    e.printStackTrace()
                    setupWithActivity(parentView.context as Activity)
                }
                else -> throw e
            }
        }
    }

    fun show(text: String?) {
        mLoadToast.setText(text)
        mLoadToast.show()
    }

    fun success() {
        mLoadToast.success()
    }

    fun error() {
        mLoadToast.error()
    }

    fun hide() {
        mLoadToast.hide()
    }
}
