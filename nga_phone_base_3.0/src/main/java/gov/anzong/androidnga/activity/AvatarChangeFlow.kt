package gov.anzong.androidnga.activity

import android.os.Looper
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.R

/** Direct system-picker route. No Avatar URL-entry Activity, storage permission or saved URI. */
object AvatarChangeFlow {
    private const val TAG = "avatar_change_picker"

    @JvmStatic
    fun start(activity: FragmentActivity?, onSuccess: Runnable?) {
        start(activity, onSuccess, null)
    }

    fun start(activity: FragmentActivity?, onSuccess: () -> Unit) {
        start(activity, Runnable(onSuccess), null)
    }

    // The retired Activity shim needs a completion callback for cancellation/failure as well.
    @JvmStatic
    fun start(activity: FragmentActivity?, onSuccess: Runnable?, onFinished: Runnable?) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            finish(onFinished)
            return
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            activity.runOnUiThread { start(activity, onSuccess, onFinished) }
            return
        }
        if (activity.supportFragmentManager.isStateSaved) {
            finish(onFinished)
            return
        }
        if (activity.supportFragmentManager.findFragmentByTag(TAG) != null) return
        val fragment = AvatarChangePickerFragment.newInstance(onSuccess, onFinished)
        // Synchronous attachment prevents two rapid entry clicks from launching duplicate pickers.
        try {
            activity.supportFragmentManager.beginTransaction().add(fragment, TAG).commitNow()
        } catch (_: IllegalStateException) {
            Toast.makeText(activity, R.string.avatar_change_picker_unavailable, Toast.LENGTH_SHORT).show()
            finish(onFinished)
        }
    }

    private fun finish(callback: Runnable?) {
        callback?.run()
    }
}
