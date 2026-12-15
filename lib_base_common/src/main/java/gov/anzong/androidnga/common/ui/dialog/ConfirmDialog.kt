package gov.anzong.androidnga.common.ui.dialog

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity

/** Common-module entry point. Rendering is installed by the UI layer, never a reverse dependency. */
class ConfirmDialog() : DialogFragment() {
    private var mActionRunnable: Runnable? = null
    private var actionConsumed = false

    /** Kept for existing callers; the message is restorable without a constructor parameter. */
    constructor(message: CharSequence, action: Runnable) : this() {
        arguments = Bundle().apply { putCharSequence(MESSAGE, message) }
        mActionRunnable = action
    }

    fun interface DialogFactory {
        /** Return null for a classic host so its original AlertDialog is retained. */
        fun create(
            fragment: DialogFragment,
            title: CharSequence?,
            message: CharSequence,
            positiveText: CharSequence,
            negativeText: CharSequence,
            positive: DialogInterface.OnClickListener?,
            negative: DialogInterface.OnClickListener?,
        ): Dialog?
    }

    companion object {
        private const val MESSAGE = "message"
        private const val CONSUMED = "confirmation_consumed"
        @Volatile private var dialogFactory: DialogFactory? = null

        /** Install the stateless Miuix factory from the Application's UI initialization. */
        @JvmStatic
        fun installDialogFactory(factory: DialogFactory) {
            dialogFactory = factory
        }

        fun showConfirmDialog(activity: FragmentActivity, message: CharSequence, action: Runnable) {
            if (activity.isFinishing || activity.isDestroyed || activity.supportFragmentManager.isStateSaved) return
            try {
                ConfirmDialog(message, action).show(activity.supportFragmentManager, null)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionConsumed = savedInstanceState?.getBoolean(CONSUMED) ?: false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(CONSUMED, actionConsumed)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val message = arguments?.getCharSequence(MESSAGE) ?: ""
        val positive = DialogInterface.OnClickListener { _, _ ->
            if (!actionConsumed) {
                actionConsumed = true
                mActionRunnable?.run()
            }
        }
        dialogFactory?.create(this, null, message, getText(android.R.string.ok),
            getText(android.R.string.cancel), positive, null)?.let { return it }

        return AlertDialog.Builder(requireContext())
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, positive)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
    }
}
