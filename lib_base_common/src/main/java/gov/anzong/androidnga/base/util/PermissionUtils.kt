package gov.anzong.androidnga.base.util

import android.content.Context
import android.content.pm.PackageManager
import android.util.SparseArray
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager

/**
 * Runtime permission helper using a headless AndroidX Fragment (replaces legacy RxPermissions).
 */
object PermissionUtils {

    private const val HOST_TAG = "nga_permission_request_host"

    fun interface Callback {
        fun onResult(granted: Boolean)
    }

    @JvmStatic
    fun hasPermission(context: Context?, permission: String?): Boolean {
        return context != null && permission != null &&
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    @JvmStatic
    fun request(activity: FragmentActivity?, callback: Callback?, permission: String?) {
        if (activity == null || activity.isFinishing || activity.isDestroyed || permission == null) {
            deliver(callback, false)
            return
        }
        if (hasPermission(activity, permission)) {
            deliver(callback, true)
            return
        }
        dispatch(activity.supportFragmentManager, permission, callback)
    }

    @JvmStatic
    fun request(fragment: Fragment?, callback: Callback?, permission: String?) {
        if (fragment == null || !fragment.isAdded || permission == null) {
            deliver(callback, false)
            return
        }
        val context = fragment.context
        if (context == null) {
            deliver(callback, false)
            return
        }
        if (hasPermission(context, permission)) {
            deliver(callback, true)
            return
        }
        dispatch(fragment.childFragmentManager, permission, callback)
    }

    @JvmStatic
    fun requestAsync(fragment: Fragment?, callback: Callback?, permission: String?) {
        request(fragment, callback, permission)
    }

    private fun dispatch(fm: FragmentManager, permission: String, callback: Callback?) {
        if (fm.isDestroyed || fm.isStateSaved) {
            deliver(callback, false)
            return
        }
        val existing = fm.findFragmentByTag(HOST_TAG)
        val host = if (existing is PermissionHostFragment) {
            existing
        } else {
            PermissionHostFragment().also {
                fm.beginTransaction().add(it, HOST_TAG).commitNow()
            }
        }
        host.requestPermission(permission, callback)
    }

    private fun deliver(callback: Callback?, granted: Boolean) {
        callback?.onResult(granted)
    }

    class PermissionHostFragment : Fragment() {
        private val mPendingCallbacks = SparseArray<Callback>()
        private var mNextOffset = 0

        @Suppress("DEPRECATION")
        internal fun requestPermission(permission: String, callback: Callback?) {
            val requestCode = REQUEST_CODE_BASE + (mNextOffset++ % REQUEST_CODE_SPAN)
            val previous = mPendingCallbacks.get(requestCode)
            if (previous != null) {
                mPendingCallbacks.remove(requestCode)
                deliver(previous, false)
            }
            if (callback != null) {
                mPendingCallbacks.put(requestCode, callback)
            }
            requestPermissions(arrayOf(permission), requestCode)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in Java")
        override fun onRequestPermissionsResult(
            requestCode: Int,
            permissions: Array<String>,
            grantResults: IntArray
        ) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
            val callback = mPendingCallbacks.get(requestCode) ?: return
            mPendingCallbacks.remove(requestCode)
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            deliver(callback, granted)
        }

        override fun onDestroy() {
            mPendingCallbacks.clear()
            super.onDestroy()
        }

        companion object {
            private const val REQUEST_CODE_BASE = 0x4E00
            private const val REQUEST_CODE_SPAN = 0x0100
        }
    }
}
