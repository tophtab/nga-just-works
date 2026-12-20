package sp.phone.ui.fragment.dialog

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs

/**
 * @author yangyihang
 */
open class AlertDialogFragment : DialogFragment() {

    private var mPositiveClickListener: DialogInterface.OnClickListener? = null

    private var mNegativeClickListener: DialogInterface.OnClickListener? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = arguments
        val title = args?.getString("title")
        val text = args?.getString("message")
        val miuixDialog = MiuixConfirmationDialogs.createDialog(
            this,
            title,
            text ?: "",
            getText(android.R.string.ok),
            getText(android.R.string.cancel),
            { dialog, which -> mPositiveClickListener?.onClick(dialog, which) },
            { dialog, which -> mNegativeClickListener?.onClick(dialog, which) },
        )
        if (miuixDialog != null) return miuixDialog

        var hostDialog: Dialog? = null
        val dialog = ClassicComposeDialogHost.createDialog(
            fragment = this,
            cancelable = isCancelable,
        ) { dismiss ->
            ClassicM3DialogCard(
                title = title,
                confirmText = stringResource(android.R.string.ok),
                dismissText = stringResource(android.R.string.cancel),
                onConfirm = {
                    val target = hostDialog ?: requireDialog()
                    mPositiveClickListener?.onClick(target, DialogInterface.BUTTON_POSITIVE)
                    dismiss()
                },
                onDismiss = {
                    val target = hostDialog ?: requireDialog()
                    mNegativeClickListener?.onClick(target, DialogInterface.BUTTON_NEGATIVE)
                    dismiss()
                },
            ) {
                if (!text.isNullOrEmpty()) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AlertDialogDefaults.textContentColor,
                    )
                }
            }
        }
        hostDialog = dialog
        return dialog
    }

    fun setPositiveClickListener(positiveClickListener: DialogInterface.OnClickListener?) {
        mPositiveClickListener = positiveClickListener
    }

    fun setNegativeClickListener(negativeClickListener: DialogInterface.OnClickListener?) {
        mNegativeClickListener = negativeClickListener
    }

    companion object {
        @JvmStatic
        fun create(title: String?, message: String?): AlertDialogFragment {
            val f = AlertDialogFragment()
            val args = Bundle()
            args.putString("title", title)
            args.putString("message", message)
            f.arguments = args
            return f
        }

        @JvmStatic
        fun create(text: String?): AlertDialogFragment {
            return create(null, text)
        }
    }
}
