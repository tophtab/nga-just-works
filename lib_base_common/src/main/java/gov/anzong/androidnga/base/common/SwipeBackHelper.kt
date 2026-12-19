package gov.anzong.androidnga.base.common

import android.app.Activity
import android.os.Build
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.IdRes
import me.imid.swipebacklayout.lib.SwipeBackLayout
import me.imid.swipebacklayout.lib.app.SwipeBackActivityHelper

open class SwipeBackHelper {

    private var mHelper: SwipeBackActivityHelper? = null

    fun onCreate(activity: Activity) {
        val helper = SwipeBackActivityHelper(activity)
        mHelper = helper
        helper.onActivityCreate()
        val swipeBackLayout = helper.swipeBackLayout
        val density = activity.resources.displayMetrics.density
        swipeBackLayout.setEdgeSize((EDGE_SIZE_DP * density + 0.5f).toInt())
        swipeBackLayout.setEdgeTrackingEnabled(SwipeBackLayout.EDGE_ALL)
        swipeBackLayout.addSwipeListener(TranslucentOnEdgeTouch(activity))
    }

    fun onPostCreate() {
        mHelper?.onPostCreate()
    }

    /**
     * onActivityCreate clears the decor background so the activity underneath shows through
     * while dragging, and attachToActivity then repaints the moved content root with the theme
     * windowBackground. That resource is #202020 at night while the rest of the app uses
     * background_color (#080C10), so the caller has to paint the content root itself.
     */
    fun setContentBackgroundColor(@ColorInt color: Int) {
        val contentRoot = mHelper?.swipeBackLayout?.getChildAt(0)
        contentRoot?.setBackgroundColor(color)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : View> findViewById(@IdRes id: Int): T? {
        return mHelper?.findViewById(id) as? T
    }

    /**
     * The library reveals the activity underneath by reflecting on the hidden
     * Activity#convertToTranslucent. That reflection has been blocked since Android 9 and
     * fails silently inside the library, so the dragged page exposes a black gap instead of
     * the previous screen. Activity#setTranslucent is the public replacement added in API 30.
     *
     * The theme already carries android:windowIsTranslucent, but that alone does not keep the
     * activity below drawn on current platforms; the explicit call does.
     */
    private class TranslucentOnEdgeTouch(
        private val mActivity: Activity
    ) : SwipeBackLayout.SwipeListener {

        override fun onScrollStateChange(state: Int, scrollPercent: Float) {
        }

        override fun onEdgeTouch(edgeFlag: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return
            }
            try {
                mActivity.setTranslucent(true)
            } catch (_: Exception) {
                // A refused conversion only costs the reveal, never the drag itself.
            }
        }

        override fun onScrollOverThreshold() {
        }
    }

    companion object {
        private const val EDGE_SIZE_DP = 10
    }
}
