package gov.anzong.androidnga.base.util

import android.content.Context
import android.content.pm.PackageManager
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
    fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    @JvmStatic
    fun request(activity: FragmentActivity?, callback: Callback?, permission: String) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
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
    fun request(fragment: Fragment?, callback: Callback?, permission: String) {
        if (fragment == null || !fragment.isAdded) {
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
    fun requestAsync(fragment: Fragment?, callback: Callback?, permission: String) {
        request(fragment, callback, permission)
    }

    private fun dispatch(fm: FragmentManager, permission: String, callback: Callback?) {
        if (fm.isStateSaved) {
            deliver(callback, false)
            return
        }
        var host = fm.findFragmentByTag(HOST_TAG) as? PermissionHostFragment
        if (host == null) {
            host = PermissionHostFragment()
            fm.beginTransaction().add(host, HOST_TAG).commitNow()
        }
        host.requestPermission(permission, callback)
    }

    private fun deliver(callback: Callback?, granted: Boolean) {
        callback?.onResult(granted)
    }

    class PermissionHostFragment : Fragment() {
        private var mPendingCallback: Callback? = null

        @Suppress("DEPRECATION")
        internal fun requestPermission(permission: String, callback: Callback?) {
            mPendingCallback = callback
            requestPermissions(arrayOf(permission), REQUEST_CODE)
        }

        @Suppress("DEPRECATION")
        @Deprecated("Deprecated in Java")
        override fun onRequestPermissionsResult(
            requestCode: Int,
            permissions: Array<String>,
            grantResults: IntArray
        ) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
            if (requestCode != REQUEST_CODE) {
                return
            }
            val callback = mPendingCallback
            mPendingCallback = null
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            deliver(callback, granted)
        }

        companion object {
            private const val REQUEST_CODE = 0x4E47
        }
    }
}
