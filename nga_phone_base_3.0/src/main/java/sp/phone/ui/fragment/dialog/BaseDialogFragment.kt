package sp.phone.ui.fragment.dialog

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.util.ToastUtils

/**
 * Created by Justwen on 2018/2/16.
 */
abstract class BaseDialogFragment : AppCompatDialogFragment(), View.OnClickListener {

    open fun showToast(toast: String?) {
        if (context != null) {
            ToastUtils.showToast(toast)
        }
    }

    open fun show(fm: FragmentManager) {
        show(fm, javaClass.simpleName)
    }

    protected open fun onPositiveClick(): Boolean {
        return false
    }

    override fun onResume() {
        val currentDialog = dialog
        if (currentDialog is AlertDialog) {
            currentDialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener(this)
        }
        super.onResume()
    }

    override fun onClick(v: View?) {
        if (onPositiveClick()) {
            dismiss()
        }
    }

    override fun onStart() {
        try {
            super.onStart()
        } catch (e: IllegalStateException) {
            NLog.d(e.message)
        }
    }

    companion object {
        @JvmStatic
        @Suppress("DEPRECATION")
        fun show(fm: FragmentManager, args: Bundle?, target: Class<*>) {
            try {
                val df = target.newInstance() as DialogFragment
                df.arguments = args
                df.show(fm, target.simpleName)
            } catch (e: IllegalAccessException) {
                e.printStackTrace()
            } catch (e: java.lang.InstantiationException) {
                e.printStackTrace()
            } catch (e: IllegalStateException) {
                e.printStackTrace()
            }
        }
    }
}
