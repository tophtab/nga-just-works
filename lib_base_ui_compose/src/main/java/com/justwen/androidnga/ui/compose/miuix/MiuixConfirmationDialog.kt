package com.justwen.androidnga.ui.compose.miuix

import android.app.Dialog
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import gov.anzong.androidnga.common.ui.dialog.ConfirmDialog
import java.util.WeakHashMap
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** Shared confirmation surface. Only the body scrolls; the localized action row stays reachable. */
@Composable
fun MiuixConfirmationDialog(
    show: Boolean,
    title: String?,
    message: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onNegative: () -> Unit,
    onCancel: () -> Unit,
    onDismissFinished: () -> Unit = {},
    confirmEnabled: Boolean = true,
    emphasizeMessage: Boolean = false,
) {
    val contentState = remember { ConfirmationContentState() }
    val requested = ConfirmationContent(title, message, confirmText, cancelText)
    val displayed = if (show) requested else contentState.content ?: requested
    val currentShow by rememberUpdatedState(show)
    val currentDismissFinished by rememberUpdatedState(onDismissFinished)
    // Compose callers may clear their pending record when show becomes false. Keep its
    // display copy through the exit, then release it without delaying the original action.
    SideEffect { if (show) contentState.retain(requested) }
    WindowDialog(
        show = show,
        modifier = Modifier.testTag("miuix_confirmation_floating_surface")
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        maxWidth = 640.dp,
        largeScreen = false,
        defaultWindowInsetsPadding = true,
        onDismissRequest = onCancel,
        onDismissFinished = {
            if (!currentShow) {
                contentState.finish()
                currentDismissFinished()
            }
        },
    ) {
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .testTag("miuix_confirmation_scroll").verticalScroll(rememberScrollState())) {
                    if (!displayed.title.isNullOrBlank()) {
                        Text(displayed.title, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                            .semantics { heading() }, style = MiuixTheme.textStyles.title4,
                            fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                    }
                    Text(displayed.message, style = MiuixTheme.textStyles.body1,
                        color = if (emphasizeMessage) MiuixTheme.colorScheme.onSurface
                        else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                Spacer(Modifier.height(24.dp))
                MiuixDialogButtons(confirmText = displayed.confirmText, dismissText = displayed.cancelText,
                    onDismiss = onNegative, onConfirm = onConfirm, confirmEnabled = show && confirmEnabled)
            }
        }
    }
}

internal data class ConfirmationContent(val title: String?, val message: String, val confirmText: String, val cancelText: String)

/** Only an exit display copy; never an action, route, or persisted pending operation. */
internal class ConfirmationContentState {
    var content by mutableStateOf<ConfirmationContent?>(null)
        private set
    fun retain(value: ConfirmationContent) { content = value }
    fun finish() { content = null }
}

internal class MiuixConfirmationState(
    private val onConfirm: Runnable,
    private val onNegative: Runnable?,
) {
    val decision = ConfirmationDecision()
    var show by mutableStateOf(true)
        private set

    fun confirm() {
        if (!decision.choose(ConfirmationDecision.Action.CONFIRM)) return
        show = false
        onConfirm.run()
    }

    fun negative() {
        if (!decision.choose(ConfirmationDecision.Action.NEGATIVE)) return
        show = false
        onNegative?.run()
    }

    fun cancel() {
        if (!decision.choose(ConfirmationDecision.Action.CANCEL)) return
        show = false
    }

    fun dispose() {
        decision.dispose()
        show = false
    }
}

/** Non-Compose Java/Kotlin API. Classic callers keep their existing AlertDialog builders. */
object MiuixConfirmationDialogs {
    private val active = WeakHashMap<LifecycleOwner, MiuixConfirmationWindow>()

    /** One application initialization connection, avoiding a common -> Compose dependency cycle. */
    @JvmStatic
    fun install() {
        ConfirmDialog.installDialogFactory { fragment, title, message, positiveText, negativeText, positive, negative ->
            createDialog(fragment, title, message, positiveText, negativeText, positive, negative)
        }
    }

    /** DialogFragment retains its original lifecycle, cancellation and DialogInterface identity. */
    @JvmStatic
    fun createDialog(
        fragment: DialogFragment,
        title: CharSequence?,
        message: CharSequence,
        positiveText: CharSequence,
        negativeText: CharSequence,
        positive: DialogInterface.OnClickListener?,
        negative: DialogInterface.OnClickListener?,
    ): Dialog? {
        val activity = fragment.requireActivity()
        if (!isMiuixHost(activity)) return null
        return MiuixConfirmationWindow(activity, fragment, title, message, positiveText, negativeText, positive, negative,
            dismissOnOwnerStop = false).apply {
                setCancelable(fragment.isCancelable)
                setCanceledOnTouchOutside(fragment.isCancelable)
            }
    }

    /**
     * Returns false only for a classic host. A Miuix request on a stopped/destroyed owner is
     * consumed without showing anything; it must not fall back to a second classic window.
     */
    @JvmStatic
    @JvmOverloads
    fun show(
        fragment: Fragment,
        owner: LifecycleOwner,
        title: CharSequence?,
        message: CharSequence,
        positiveText: CharSequence,
        negativeText: CharSequence,
        positive: DialogInterface.OnClickListener?,
        negative: DialogInterface.OnClickListener?,
        emphasizeMessage: Boolean = false,
    ): Boolean {
        val activity = fragment.activity ?: return true
        if (!isMiuixHost(activity)) return false
        if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            activity.isFinishing || activity.isDestroyed || fragment.parentFragmentManager.isStateSaved) return true
        if (active[owner]?.isShowing == true) return true
        val dialog = MiuixConfirmationWindow(activity, owner, title, message, positiveText, negativeText, positive, negative,
            dismissOnOwnerStop = true, emphasizeMessage = emphasizeMessage)
        active[owner] = dialog
        dialog.setOnDismissListener { if (active[owner] === dialog) active.remove(owner) }
        dialog.show()
        return true
    }
}

/**
 * Transparent native shell, not a second visible AlertDialog. It lets DialogFragment own the
 * original onCancel/onDismiss contract while rc01 WindowDialog owns the only painted surface.
 */
private class MiuixConfirmationWindow(
    private val activity: FragmentActivity,
    private val owner: LifecycleOwner,
    private val title: CharSequence?,
    private val message: CharSequence,
    private val positiveText: CharSequence,
    private val negativeText: CharSequence,
    positive: DialogInterface.OnClickListener?,
    negative: DialogInterface.OnClickListener?,
    private val dismissOnOwnerStop: Boolean,
    private val emphasizeMessage: Boolean = false,
) : Dialog(activity) {
    private val state = MiuixConfirmationState(
        Runnable { positive?.onClick(this, DialogInterface.BUTTON_POSITIVE) },
        Runnable { negative?.onClick(this, DialogInterface.BUTTON_NEGATIVE) },
    )
    private var host: ComposeView? = null
    private lateinit var container: FrameLayout
    private var observing = false
    private var cancelable = true
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            unmount()
            if (dismissOnOwnerStop) dismiss() else if (!state.show) finishClose()
        }
        override fun onDestroy(owner: LifecycleOwner) { if (dismissOnOwnerStop) dismiss() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        super.onCreate(savedInstanceState)
        container = FrameLayout(context)
        setContentView(container)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
            attributes = attributes.apply { windowAnimations = 0 }
            WindowCompat.setDecorFitsSystemWindows(this, false)
            @Suppress("DEPRECATION")
            statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            navigationBarColor = Color.TRANSPARENT
            isNavigationBarContrastEnforced = false
            @Suppress("DEPRECATION")
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    override fun show() {
        if (!state.show) {
            finishClose()
            return
        }
        super.show()
        // Dialog.show() skips onStart when DialogFragment resumes an already showing/hidden shell.
        mount()
    }

    override fun onStart() {
        super.onStart()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        mount()
        observeOwner()
    }

    override fun onStop() {
        unmount()
        super.onStop()
    }

    override fun setCancelable(flag: Boolean) {
        cancelable = flag
        super.setCancelable(flag)
    }

    override fun setCanceledOnTouchOutside(cancel: Boolean) {
        if (cancel) cancelable = true
        super.setCanceledOnTouchOutside(cancel)
    }

    private fun mount() {
        if (host != null || !state.show || !::container.isInitialized) return
        host = ComposeView(context).apply {
            isSaveEnabled = false
            setViewTreeLifecycleOwner(owner)
            // A native Dialog window does not inherit the Activity decor's other tree owners.
            setViewTreeViewModelStoreOwner(owner as? ViewModelStoreOwner ?: activity)
            setViewTreeSavedStateRegistryOwner(owner as? SavedStateRegistryOwner ?: activity)
            setViewTreeNavigationEventDispatcherOwner(activity)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                NgaMiuixTheme {
                    MiuixConfirmationDialog(
                        show = state.show,
                        title = title?.toString(), message = message.toString(),
                        confirmText = positiveText.toString(), cancelText = negativeText.toString(),
                        onConfirm = state::confirm, onNegative = state::negative,
                        onCancel = { if (cancelable) state.cancel() },
                        onDismissFinished = ::finishClose,
                        emphasizeMessage = emphasizeMessage,
                    )
                }
            }
        }
        container.addView(host, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun unmount() {
        host?.let { view -> view.disposeComposition(); container.removeView(view) }
        host = null
    }

    private fun observeOwner() {
        if (!observing) {
            observing = true
            owner.lifecycle.addObserver(lifecycleObserver)
        }
    }

    private fun finishClose() {
        if (!state.decision.finish()) return
        unmount()
        owner.lifecycle.removeObserver(lifecycleObserver)
        observing = false
        if (state.decision.action == ConfirmationDecision.Action.CANCEL) super.cancel() else super.dismiss()
    }

    override fun cancel() {
        if (!cancelable) return
        state.cancel()
        finishClose()
    }

    /** Programmatic dismissal and lifecycle teardown never invoke a positive/negative/cancel action. */
    override fun dismiss() {
        state.dispose()
        unmount()
        owner.lifecycle.removeObserver(lifecycleObserver)
        observing = false
        super.dismiss()
    }
}
