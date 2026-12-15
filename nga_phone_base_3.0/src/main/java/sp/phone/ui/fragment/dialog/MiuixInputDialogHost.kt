package sp.phone.ui.fragment.dialog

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.verticalScroll
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost as activityIsMiuixHost
import gov.anzong.androidnga.R
import java.util.function.BooleanSupplier
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** Shared view/owner/IME adapter. The original Fragments retain navigation and HTTP semantics. */
object MiuixInputDialogHost {
    fun interface GotoAction { fun confirm(page: Boolean, value: Int): Boolean }
    fun interface TextAction { fun confirm(value: String): Boolean }
    fun interface ReplyAction { fun send(value: String, anonymous: Boolean): Boolean }

    @JvmStatic
    fun isMiuixHost(fragment: Fragment): Boolean = activityIsMiuixHost(fragment.activity)

    @JvmStatic
    fun createGotoView(
        fragment: DialogFragment,
        state: MiuixInputDialogState,
        maxPage: Int,
        maxFloor: Int,
        canPage: Boolean,
        canFloor: Boolean,
        onConfirm: GotoAction,
    ): ComposeView {
        state.initializeGoto(maxPage, maxFloor, canPage)
        return createView(fragment) {
            val minimum = if (state.page) 1 else 0
            val maximum = if (state.page) maxOf(1, maxPage) else maxOf(0, maxFloor)
            val submit = {
                state.performAction(true, BooleanSupplier {
                    val number = InputDialogPolicy.parseJump(state.input.text, minimum, maximum)
                    state.invalid = number == null
                    number != null && onConfirm.confirm(state.page, number)
                })
            }
            InputSheet(
                fragment = fragment,
                state = state,
                title = stringResource(R.string.goto_floor_description),
                confirmText = stringResource(android.R.string.ok),
                confirmEnabled = true,
                onConfirm = submit,
            ) {
                Column(Modifier.selectableGroup().testTag("input_jump_modes")) {
                    ModeRow(stringResource(R.string.input_dialog_page), state.page, canPage && !state.busy) {
                        state.selectPage(true, maxPage, maxFloor)
                    }
                    ModeRow(stringResource(R.string.input_dialog_floor), !state.page, canFloor && !state.busy) {
                        state.selectPage(false, maxPage, maxFloor)
                    }
                }
                InputField(state, stringResource(R.string.input_dialog_jump_hint), true, submit)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.input_dialog_jump_range, minimum, maximum),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (state.invalid) ErrorText(stringResource(R.string.input_dialog_jump_invalid))
            }
        }
    }

    @JvmStatic
    fun createTextView(
        fragment: DialogFragment,
        state: MiuixInputDialogState,
        onConfirm: TextAction,
    ): ComposeView = createView(fragment) {
        val submit = { state.performAction(true, BooleanSupplier { onConfirm.confirm(state.input.text.toString()) }) }
        InputSheet(
            fragment, state, stringResource(R.string.reportdialog_description),
            stringResource(android.R.string.ok), true, submit,
        ) {
            InputField(state, stringResource(R.string.input_dialog_report_reason), false, submit)
        }
    }

    @JvmStatic
    fun createReplyView(
        fragment: DialogFragment,
        state: MiuixInputDialogState,
        onConfirm: ReplyAction,
    ): ComposeView = createView(fragment) {
        val submit = {
            state.performAction(false, BooleanSupplier {
                state.invalid = !InputDialogPolicy.isCommentLengthValid(state.input.text)
                // The Fragment shows the existing validation toast and owns the original task.
                onConfirm.send(state.input.text.toString(), state.anonymous)
            })
        }
        InputSheet(
            fragment, state, stringResource(R.string.post_comment),
            stringResource(if (state.busy) R.string.input_dialog_sending else R.string.input_dialog_send), true, submit,
        ) {
            InputField(state, stringResource(R.string.input_dialog_comment_hint), false, submit)
            if (state.invalid) ErrorText(stringResource(R.string.input_dialog_comment_length))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(state.anonymous, enabled = state.show && !state.busy, role = Role.Checkbox) {
                        state.anonymous = it
                    }.semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.anony), Modifier.weight(1f), color = MiuixTheme.colorScheme.onSurface)
                Checkbox(
                    state = if (state.anonymous) ToggleableState.On else ToggleableState.Off,
                    onClick = null,
                    enabled = !state.busy,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }

    private fun createView(fragment: DialogFragment, content: @Composable () -> Unit): ComposeView =
        ComposeView(fragment.requireContext()).apply {
            id = View.generateViewId()
            // Keep drafts transient and owned by the Fragment state, not an extra saved view tree.
            isSaveEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeNavigationEventDispatcherOwner(fragment.requireActivity())
            setContent { NgaMiuixTheme(content) }
        }

    /** Call after Fragment.onStart: view lifecycle owners now exist, unlike inside onCreateView. */
    @JvmStatic
    fun attach(fragment: DialogFragment, state: MiuixInputDialogState) {
        if (!state.show) {
            state.finishDismiss(Runnable { fragment.dismissAllowingStateLoss() })
            return
        }
        val view = fragment.view ?: return
        if (view.parent != null) return
        val activity = fragment.requireActivity()
        activity.initializeViewTreeOwners()
        val decor = activity.window.decorView as ViewGroup
        decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    @JvmStatic
    fun detach(view: View?) {
        (view?.parent as? ViewGroup)?.removeView(view)
        (view as? ComposeView)?.disposeComposition()
    }
}

/** Official rc01 WindowDialog is the ONLY window; it supplies transparent shell, dim and IME/nav insets. */
@Composable
private fun InputSheet(
    fragment: DialogFragment,
    state: MiuixInputDialogState,
    title: String,
    confirmText: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    body: @Composable () -> Unit,
) {
    WindowDialog(
        show = state.show,
        modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        defaultWindowInsetsPadding = true,
        maxWidth = 640.dp,
        largeScreen = false,
        cornerRadius = 32.dp,
        onDismissRequest = state::requestDismiss,
        onDismissFinished = { state.finishDismiss(Runnable { fragment.dismissAllowingStateLoss() }) },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().testTag("miuix_input_surface")) {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).testTag("miuix_input_body")) { body() }
                Spacer(Modifier.height(16.dp))
                MiuixDialogButtons(
                    dismissText = stringResource(android.R.string.cancel),
                    confirmText = confirmText,
                    confirmEnabled = state.show && !state.busy && confirmEnabled,
                    onDismiss = state::requestDismiss,
                    onConfirm = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun InputField(state: MiuixInputDialogState, hint: String, number: Boolean, onConfirm: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    TextField(
        state = state.input,
        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("miuix_input_field")
            .semantics { contentDescription = hint },
        label = hint,
        cornerRadius = 16.dp,
        enabled = state.show && !state.busy,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            imeAction = if (number) ImeAction.Done else ImeAction.Default,
        ),
        onKeyboardAction = if (number) { _ -> onConfirm() } else null,
        lineLimits = if (number) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
    )
    LaunchedEffect(state) {
        snapshotFlow { state.input.text.toString() }.drop(1).collect {
            if (state.invalid) state.invalid = false
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (state.show) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
}

@Composable
private fun ModeRow(label: String, selected: Boolean, enabled: Boolean, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = action)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = MiuixTheme.colorScheme.onSurface)
        Spacer(Modifier.width(12.dp))
        RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun ErrorText(value: String) {
    Text(value, Modifier.padding(top = 8.dp), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
}
