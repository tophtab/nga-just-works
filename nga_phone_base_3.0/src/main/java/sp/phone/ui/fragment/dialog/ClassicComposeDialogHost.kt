package sp.phone.ui.fragment.dialog

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import com.justwen.androidnga.ui.compose.theme.AppM3Theme

/**
 * Hosts pure Compose Material 3 dialog content inside a single transparent [ComponentDialog]
 * window. Using [ComponentDialog] guarantees [androidx.lifecycle.LifecycleOwner],
 * [androidx.savedstate.SavedStateRegistryOwner], and [androidx.activity.OnBackPressedDispatcherOwner]
 * are installed on the dialog's decor view before [ComposeView] attaches.
 */
object ClassicComposeDialogHost {

    @JvmStatic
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

    @JvmStatic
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
                AppM3Theme {
                    content { dialog.dismiss() }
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
 * Standard Material 3 AlertDialog surface card rendered inside [ClassicComposeDialogHost].
 * Keeps a single native dialog window (avoiding double-window nesting) while matching M3
 * dialog shape, typography, spacing, scrollable content, and action button bar.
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .widthIn(min = 280.dp, max = 560.dp),
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        tonalElevation = AlertDialogDefaults.TonalElevation,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { heading() },
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            val bodyModifier = if (scrollableBody) {
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier.fillMaxWidth()
            }
            Column(
                modifier = bodyModifier,
                content = content,
            )
            if (confirmText != null || dismissText != null || neutralText != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (neutralText != null && onNeutral != null) {
                        TextButton(onClick = onNeutral) {
                            Text(text = neutralText)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (dismissText != null && onDismiss != null) {
                        TextButton(onClick = onDismiss) {
                            Text(text = dismissText)
                        }
                    }
                    if (dismissText != null && confirmText != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (confirmText != null && onConfirm != null) {
                        TextButton(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                        ) {
                            Text(text = confirmText)
                        }
                    }
                }
            }
        }
    }
}
