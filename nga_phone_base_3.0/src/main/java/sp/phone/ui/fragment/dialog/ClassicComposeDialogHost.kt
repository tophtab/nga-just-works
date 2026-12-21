package sp.phone.ui.fragment.dialog

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.classic.ClassicDialogSurface
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicDialogOutsideDismiss

/**
 * Hosts pure Compose Classic dialog content inside a single transparent [ComponentDialog] window.
 */
object ClassicComposeDialogHost {

    fun createDialog(
        fragment: DialogFragment,
        cancelable: Boolean = true,
        softInputResize: Boolean = false,
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ): ComponentDialog = createDialog(
        context = fragment.requireContext(),
        cancelable = cancelable,
        softInputResize = softInputResize,
        onDismiss = null,
        content = content,
    )

    fun createDialog(
        context: Context,
        cancelable: Boolean = true,
        softInputResize: Boolean = false,
        onDismiss: (() -> Unit)? = null,
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ): ComponentDialog {
        val dialog = ComponentDialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(cancelable)
        if (onDismiss != null) {
            dialog.setOnDismissListener { onDismiss() }
        }
        val composeView = ComposeView(context).apply {
            isSaveEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                ClassicTheme {
                    CompositionLocalProvider(
                        LocalClassicDialogOutsideDismiss provides if (cancelable) ({ dialog.dismiss() }) else null,
                    ) {
                        content { dialog.dismiss() }
                    }
                }
            }
        }
        dialog.setContentView(composeView)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
            )
            if (softInputResize) {
                @Suppress("DEPRECATION")
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        return dialog
    }
}

/**
 * Classic AppCompat / Material 2 AlertDialog surface rendered inside [ClassicComposeDialogHost].
 */
@Composable
fun ClassicM3DialogCard(
    title: String? = null,
    confirmText: String? = null,
    dismissText: String? = null,
    neutralText: String? = null,
    confirmEnabled: Boolean = true,
    scrollableBody: Boolean = true,
    onConfirm: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    onNeutral: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ClassicDialogSurface(
        title = title,
        confirmText = confirmText,
        dismissText = dismissText,
        neutralText = neutralText,
        confirmEnabled = confirmEnabled,
        scrollableBody = scrollableBody,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        onNeutral = onNeutral,
        content = content,
    )
}
