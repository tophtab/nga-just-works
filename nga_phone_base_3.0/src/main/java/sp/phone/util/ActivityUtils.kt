package sp.phone.util

import android.app.Activity
import android.app.Dialog
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.AppRouter
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.util.NLog
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.ui.fragment.TopicHistoryFragment
import sp.phone.ui.fragment.dialog.MiuixLegacyProgressFragment
import sp.phone.ui.fragment.dialog.SearchDialogFragment

class ActivityUtils private constructor() {

    private var df: DialogFragment? = null

    fun noticeSaying(context: Context?) {
        notice("", "", context)
    }

    fun noticeSayingWithProgressBar(context: Context?) {
        noticebar("", "", context)
    }

    fun noticeSaying(str: String?, context: Context?) {
        if (str != null && str.indexOf(";") != -1) {
            notice("", str.replace(";", "-----"), context)
        } else {
            notice("", str, context)
        }
    }

    fun noticeError(error: String?, context: Context?) {
        if (context != null) {
            HttpUtil.switchServer()
            notice(context.getString(R.string.error), error, context)
        }
    }

    private fun notice(title: String?, content: String?, c: Context?) {
        if (c == null) return
        NLog.d(TAG, "progress dialog")
        val b = Bundle().apply {
            putString("title", title)
            putString("content", content)
        }
        synchronized(lock) {
            try {
                val dialogFragment: DialogFragment = SayingDialogFragment().apply {
                    arguments = b
                }
                val fa = c as FragmentActivity
                val fm = fa.supportFragmentManager
                val ft = fm.beginTransaction()
                val prev = fm.findFragmentByTag(dialogTag)
                if (prev != null) {
                    ft.remove(prev)
                }
                ft.commit()
                dialogFragment.show(fm, dialogTag)
                this.df = dialogFragment
            } catch (e: Exception) {
                NLog.e(this.javaClass.simpleName, NLog.getStackTraceString(e))
            }
        }
    }

    private fun noticebar(title: String?, content: String?, c: Context?) {
        if (c == null) return
        NLog.d(TAG, "progress dialog")
        val b = Bundle().apply {
            putString("title", title)
            putString("content", content)
        }
        synchronized(lock) {
            try {
                val dialogFragment: DialogFragment = SayingDialogFragmentWithProgressBar().apply {
                    arguments = b
                }
                val fa = c as FragmentActivity
                val fm = fa.supportFragmentManager
                val ft = fm.beginTransaction()
                val prev = fm.findFragmentByTag(dialogTag)
                if (prev != null) {
                    ft.remove(prev)
                }
                ft.commit()
                dialogFragment.show(fm, dialogTag)
                this.df = dialogFragment
            } catch (e: Exception) {
                NLog.e(this.javaClass.simpleName, NLog.getStackTraceString(e))
            }
        }
    }

    fun noticebarsetprogress(i: Int) {
        NLog.d(TAG, "trying setprocess$i")
        val current = df
        if (current is SayingDialogFragmentWithProgressBar) {
            // Keep updates delivered before the fragment's first view is attached.
            current.setProgress(i)
        }
    }

    fun clear() {
        synchronized(lock) {
            this.df = null
        }
    }

    fun dismiss() {
        synchronized(lock) {
            NLog.d(TAG, "trying dissmiss dialog")
            val current = df
            val hostActivity = current?.activity
            if (hostActivity != null) {
                NLog.d(TAG, "dissmiss dialog")
                try {
                    val fm = hostActivity.supportFragmentManager
                    val ft = fm.beginTransaction()
                    val prev = fm.findFragmentByTag(dialogTag)
                    if (prev != null) {
                        ft.remove(prev)
                    }
                    ft.commit()
                } catch (e: Exception) {
                    NLog.e(this.javaClass.simpleName, NLog.getStackTraceString(e))
                }
                df = null
            } else {
                df = null
            }
        }
    }

    @Suppress("DEPRECATION")
    class SayingDialogFragmentWithProgressBar : MiuixLegacyProgressFragment() {

        private var progressDialog: ProgressDialog? = null

        override fun isHorizontalProgress(): Boolean = true

        override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
            val d = ProgressDialog(activity)
            progressDialog = d
            val b = arguments
            if (b != null) {
                val title = b.getString("title")
                val content = b.getString("content")
                if (!StringUtils.isEmpty(title)) {
                    d.setTitle(title)
                }
                if (!StringUtils.isEmpty(content)) {
                    d.setMessage(content)
                }
            }

            d.setCanceledOnTouchOutside(true)
            d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            d.isIndeterminate = false
            d.max = 100
            d.progress = getMiuixProgress()
            d.setCancelable(true)

            setStyle(STYLE_NO_FRAME, android.R.style.Theme)
            return d
        }

        fun setProgress(i: Int) {
            setMiuixProgress(i)
            progressDialog?.progress = i
        }
    }

    @Suppress("DEPRECATION")
    class SayingDialogFragment : MiuixLegacyProgressFragment() {

        override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
            val dialog = ProgressDialog(activity)
            val b = arguments
            if (b != null) {
                val title = b.getString("title")
                val content = b.getString("content")
                if (!StringUtils.isEmpty(title)) {
                    dialog.setTitle(title)
                }
                if (!StringUtils.isEmpty(content)) {
                    dialog.setMessage(content)
                }
            }

            dialog.setCanceledOnTouchOutside(true)
            dialog.setProgressStyle(ProgressDialog.STYLE_SPINNER)
            dialog.isIndeterminate = true
            dialog.setCancelable(true)

            setStyle(STYLE_NO_FRAME, android.R.style.Theme)
            return dialog
        }
    }

    companion object {
        const val dialogTag: String = "saying"
        internal val TAG: String = ActivityUtils::class.java.simpleName

        @JvmField
        internal var instance: ActivityUtils? = null

        @JvmField
        internal val lock: Any = Any()

        const val REQUEST_CODE_LOGIN: Int = 1
        const val REQUEST_CODE_SETTING: Int = 2
        const val REQUEST_CODE_TOPIC_POST: Int = 3
        const val REQUEST_CODE_JUMP_PAGE: Int = 4
        const val REQUEST_CODE_SUB_BOARD: Int = 4

        @JvmStatic
        fun showToast(context: Context?, resId: Int) {
            if (context != null) {
                ToastUtils.showToast(resId)
            }
        }

        @JvmStatic
        fun showToast(context: Context?, res: String?) {
            if (context != null && res != null) {
                ToastUtils.showToast(res)
            }
        }

        @JvmStatic
        fun showToast(res: String?) {
            showToast(ContextUtils.getContext(), res)
        }

        @JvmStatic
        fun showToast(resId: Int) {
            showToast(ContextUtils.getContext(), resId)
        }

        @JvmStatic
        fun getInstance(): ActivityUtils {
            if (instance == null) {
                instance = ActivityUtils()
            }
            return instance!!
        }

        @JvmStatic
        fun startLoginActivity(context: Context?) {
            if (context is Activity) {
                AppRouter.build(ARouterConstants.ACTIVITY_LOGIN).navigation(context, 1)
            }
        }

        @JvmStatic
        fun startFavoriteTopicActivity(context: Context?) {
            if (!UserManagerImpl.getInstance().hasValidUser()) {
                startLoginActivity(context)
            } else if (context != null) {
                val intent = Intent(context, PhoneConfiguration.getInstance().topicActivityClass)
                intent.putExtra("favor", 1)
                context.startActivity(intent)
            }
        }

        @JvmStatic
        fun startRecommendTopicActivity(context: Context?, intent: Intent) {
            if (!UserManagerImpl.getInstance().hasValidUser()) {
                startLoginActivity(context)
            } else if (context != null) {
                intent.setClass(context, PhoneConfiguration.getInstance().topicActivityClass)
                context.startActivity(intent)
            }
        }

        @JvmStatic
        fun startTwentyFourActivity(context: Context?, intent: Intent) {
            if (!UserManagerImpl.getInstance().hasValidUser()) {
                startLoginActivity(context)
            } else if (context != null) {
                intent.setClass(context, PhoneConfiguration.getInstance().topicActivityClass)
                context.startActivity(intent)
            }
        }

        @JvmStatic
        fun startSearchDialog(activity: AppCompatActivity?, bundle: Bundle?) {
            if (activity == null) return
            if (!UserManagerImpl.getInstance().hasValidUser()) {
                startLoginActivity(activity)
                return
            }
            val df: DialogFragment = SearchDialogFragment().apply {
                arguments = bundle
            }
            val tag = SearchDialogFragment::class.java.simpleName
            val fm = activity.supportFragmentManager
            val ft = fm.beginTransaction()
            val prev = fm.findFragmentByTag(tag)
            if (prev != null) {
                ft.remove(prev)
            }
            try {
                df.show(ft, tag)
            } catch (_: Exception) {
            }
        }

        @JvmStatic
        fun startHistoryTopicActivity(context: Context?) {
            if (context == null) return
            val intent = Intent(context, LauncherSubActivity::class.java)
            intent.putExtra("fragment", TopicHistoryFragment::class.java.name)
            context.startActivity(intent)
        }
    }
}
