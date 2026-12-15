package sp.phone.ui.fragment.dialog

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import java.util.function.IntConsumer
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** Opt-in only: null means the caller keeps its existing classic route. No Activity or router. */
object LegacyMiuixDialog {
    @JvmStatic
    fun isMiuix(context: Context?): Boolean = context?.fragmentActivity()?.let(::isMiuixHost) == true

    @JvmStatic
    fun show(context: Context, title: String?, message: String?, positiveText: String?,
             negativeText: String?, onConfirm: Runnable?, onCancel: Runnable?): MiuixLegacyDialogSurface? =
        inMiuixHost(context) { activity ->
            MiuixLegacyDialogSurface(activity, title, message, positiveText, negativeText, onConfirm, onCancel)
        }

    @JvmStatic
    fun showChoice(context: Context, title: String, items: Array<out CharSequence>, selectedIndex: Int,
                   onSelect: IntConsumer): MiuixLegacyDialogSurface? = inMiuixHost(context) { activity ->
        MiuixLegacyDialogSurface(activity, title, null, null, null,
            null, null, choices = items.map(CharSequence::toString), selectedIndex = selectedIndex,
            onSelect = onSelect)
    }

    @JvmStatic
    fun showWebContent(context: Context, title: String, content: View,
                       onFinished: Runnable): MiuixLegacyDialogSurface? = inMiuixHost(context) { activity ->
        MiuixLegacyDialogSurface(activity, title, null, context.getString(R.string.miuix_remaining_close),
            null, null, null, content = content, onFinished = onFinished)
    }

    /** JS alert cannot be cancelled by back/outside; confirm resolves exactly once on every exit. */
    @JvmStatic
    fun showJsResult(context: Context, message: String?, confirmation: Boolean,
                     onConfirm: Runnable, onCancel: Runnable): MiuixLegacyDialogSurface? = inMiuixHost(context) { activity ->
        MiuixLegacyDialogSurface(activity, null, message, context.getString(android.R.string.ok),
            if (confirmation) context.getString(android.R.string.cancel) else null,
            onConfirm, onCancel, cancelable = confirmation)
    }

    private fun inMiuixHost(context: Context, create: (FragmentActivity) -> MiuixLegacyDialogSurface): MiuixLegacyDialogSurface? {
        val activity = context.fragmentActivity() ?: return null
        if (!isMiuixHost(activity)) return null
        return create(activity).also { it.show() }
    }
}

/** Java-facing fragment host. The fragment sets showsDialog=false before view creation. */
object MiuixLegacyDialogUi {
    @JvmStatic
    fun createFragment(activity: FragmentActivity, title: String?, message: String?, content: View?,
                       positiveText: String, onClose: Runnable,
                       onFinished: Runnable): MiuixLegacyDialogSurface = MiuixLegacyDialogSurface(
        activity, title, message, positiveText, null, onClose, onClose,
        content = content, onFinished = onFinished, observeActivity = false,
    )

    @JvmStatic
    fun createProgressFragment(activity: FragmentActivity, title: String?, message: String?, horizontal: Boolean,
                               onClose: Runnable, onFinished: Runnable): MiuixLegacyDialogSurface = MiuixLegacyDialogSurface(
        activity, title, message, null, null, null, onClose,
        onFinished = onFinished, observeActivity = false, progressEnabled = true, horizontal = horizontal,
    )
}

/** Presentation state changes before callbacks, so a retained click/back cannot repeat an action. */
private class MiuixLegacyDialogState(val cancelable: Boolean) {
    private val completion = LegacyDialogCompletion(cancelable)
    var show by mutableStateOf(true)
        private set
    var progressValue by mutableIntStateOf(0)
        private set

    fun confirm(action: Runnable?) = completion.confirm(Runnable { show = false; action?.run() })
    fun cancel(action: Runnable?) = completion.cancel(Runnable { show = false; action?.run() })
    fun cancelForHost(action: Runnable?) = completion.cancelForHost(Runnable { show = false; action?.run() })
    fun dismissSilently() = completion.dismissSilently().also { show = false }
    fun finishDismiss(release: Runnable) = completion.finishDismiss(release)
    fun setProgress(value: Int) { progressValue = LegacyDialogCompletion.clampProgress(value) }
}

/** One transparent Compose attachment; WindowDialog alone owns the scrim and painted surface. */
class MiuixLegacyDialogSurface internal constructor(
    private val activity: FragmentActivity,
    private val title: String?, private val message: String?,
    private val positiveText: String?, private val negativeText: String?,
    private val onConfirm: Runnable?, private val onCancel: Runnable?,
    private val content: View? = null,
    private val choices: List<String>? = null, private val selectedIndex: Int = -1,
    private val onSelect: IntConsumer? = null,
    cancelable: Boolean = true,
    private val onFinished: Runnable? = null,
    private val observeActivity: Boolean = true,
    private val progressEnabled: Boolean = false,
    private val horizontal: Boolean = false,
) {
    private val state = MiuixLegacyDialogState(cancelable)
    private var parent: ViewGroup? = null
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        // Like the platform ProgressDialog/AlertDialog, keep the transient task surface across pause.
        override fun onDestroy(owner: LifecycleOwner) { dismissNow() }
    }
    val view: ComposeView = ComposeView(activity).apply {
        id = View.generateViewId()
        isSaveEnabled = false
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setViewTreeNavigationEventDispatcherOwner(activity)
        setContent {
            NgaMiuixTheme {
                MiuixLegacyDialogSheet(
                    title = title, message = message, content = content, choices = choices,
                    selectedIndex = selectedIndex, positiveText = positiveText, negativeText = negativeText,
                    state = state, progressEnabled = progressEnabled, horizontal = horizontal,
                    onConfirm = { state.confirm(onConfirm) },
                    onCancel = { state.cancel(onCancel) },
                    onSelect = { index -> state.confirm(Runnable { onSelect?.accept(index) }) },
                    onDismissFinished = { finishDismiss() },
                )
            }
        }
    }

    fun isShowing(): Boolean = state.show && view.isAttachedToWindow
    fun show() { attachFragmentView() }

    /** Must be called after Fragment.onViewCreated has installed its view-tree lifecycle owner. */
    fun attachFragmentView() {
        if (view.parent != null) return
        if (!state.show || activity.isFinishing || activity.isDestroyed) { dismissNow(); return }
        activity.initializeViewTreeOwners()
        val decor = activity.window.decorView as? ViewGroup ?: run { dismissNow(); return }
        parent = decor
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (observeActivity) activity.lifecycle.addObserver(lifecycleObserver)
    }

    fun setProgress(value: Int) { state.setProgress(value) }

    /** Used by the WebView parent and stopped Activities to settle a JS result without animation. */
    fun dismissNow() {
        state.cancelForHost(onCancel)
        finishDismiss()
    }

    /** Fragment recreation/removal is not a user response. Its owner may be restored normally. */
    fun disposeView() {
        state.dismissSilently()
        state.finishDismiss(Runnable { detach() })
    }

    private fun finishDismiss() {
        state.finishDismiss(Runnable { detach(); onFinished?.run() })
    }

    private fun detach() {
        activity.lifecycle.removeObserver(lifecycleObserver)
        view.disposeComposition()
        if (view.parent === parent) parent?.removeView(view)
        parent = null
    }
}

private fun Context.fragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.takeUnless { it === this }?.fragmentActivity()
    else -> null
}

@Composable
private fun MiuixLegacyDialogSheet(
    title: String?, message: String?, content: View?, choices: List<String>?, selectedIndex: Int,
    positiveText: String?, negativeText: String?, state: MiuixLegacyDialogState,
    progressEnabled: Boolean, horizontal: Boolean,
    onConfirm: () -> Unit, onCancel: () -> Unit, onSelect: (Int) -> Unit,
    onDismissFinished: () -> Unit,
) {
    WindowDialog(
        show = state.show,
        modifier = Modifier.testTag("remaining_dialog_floating_surface")
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        maxWidth = 640.dp,
        largeScreen = false,
        defaultWindowInsetsPadding = true,
        onDismissRequest = if (state.cancelable) onCancel else null,
        onDismissFinished = onDismissFinished,
    ) {
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                // Even a large-font title belongs to the bounded body, never above the fixed actions.
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .testTag("remaining_dialog_scroll").verticalScroll(rememberScrollState())) {
                    title?.takeIf(String::isNotBlank)?.let {
                        Text(it, Modifier.fillMaxWidth().padding(bottom = 16.dp).semantics { heading() },
                            style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface)
                    }
                    message?.takeIf(String::isNotBlank)?.let { Text(it, color = MiuixTheme.colorScheme.onSurface) }
                    content?.let { body ->
                        AndroidView(factory = { body }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 320.dp))
                    }
                    if (choices != null) {
                        Column(Modifier.fillMaxWidth().selectableGroup()) {
                            choices.forEachIndexed { index, label ->
                                val selected = index == selectedIndex
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .selectable(selected, enabled = state.show, role = Role.RadioButton,
                                        onClick = { onSelect(index) }).padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, Modifier.weight(1f),
                                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
                                    if (selected) Text("✓", Modifier.padding(start = 12.dp).clearAndSetSemantics {},
                                        color = MiuixTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    if (progressEnabled) {
                        Spacer(Modifier.height(16.dp))
                        if (horizontal) {
                            LinearProgressIndicator(progress = { state.progressValue / 100f }, modifier = Modifier.fillMaxWidth())
                            Text(stringResource(R.string.miuix_remaining_progress, state.progressValue),
                                Modifier.padding(top = 8.dp), color = MiuixTheme.colorScheme.onSurface)
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                InfiniteProgressIndicator(color = MiuixTheme.colorScheme.primary, size = 24.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(stringResource(R.string.miuix_remaining_loading), color = MiuixTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                if (positiveText != null || negativeText != null) {
                    Spacer(Modifier.height(20.dp))
                    MiuixLegacyDialogButtons(positiveText, negativeText, state.show, onConfirm, onCancel)
                }
            }
        }
    }
}

/** Same tokens/order as MiuixDialogButtons, with an explicit 48dp target for these legacy windows. */
@Composable
private fun MiuixLegacyDialogButtons(positiveText: String?, negativeText: String?, enabled: Boolean,
                                    onConfirm: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        if (negativeText != null) {
            TextButton(negativeText, onCancel, Modifier.weight(1f).testTag("remaining_dialog_cancel"),
                enabled = enabled, minHeight = 48.dp)
        }
        if (negativeText != null && positiveText != null) Spacer(Modifier.width(20.dp))
        if (positiveText != null) {
            TextButton(positiveText, onConfirm, Modifier.weight(1f).testTag("remaining_dialog_confirm"),
                enabled = enabled, minHeight = 48.dp, colors = ButtonDefaults.textButtonColorsPrimary())
        }
    }
}
