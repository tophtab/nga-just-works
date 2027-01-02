package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogTitle
import com.justwen.androidnga.ui.compose.miuix.dismissOnMiuixHeaderDrag
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.SignatureSubmission
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.EditTicket
import gov.anzong.androidnga.base.util.ToastUtils
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField

internal class SignatureEditor(draft: TextFieldValue? = null) {
    var value by mutableStateOf(draft ?: TextFieldValue())
    var show by mutableStateOf(draft != null)
    var ticket by mutableStateOf<EditTicket?>(null)
        private set

    fun open(edit: EditTicket, initial: String) {
        ticket = edit
        value = TextFieldValue(initial, TextRange(0, initial.length))
        show = true
    }

    fun clear() {
        ticket = null
        value = TextFieldValue()
        show = false
    }

    fun restoreTicket(fence: MiuixMyProfileActionFence) {
        if (show && ticket == null) ticket = fence.capture()?.let { fence.beginEdit(it, Action.SIGNATURE) }
    }
}

@Composable
internal fun rememberSignatureEditor(state: MiuixMyProfileState): SignatureEditor {
    val owner = state.owner?.takeIf { state.target == null && it.authenticated }
    // Consume the draft at one stable position even on an account mismatch. Otherwise switching
    // back to the original account later can revive a saved editor. Never restore an edit ticket.
    val saver = listSaver<SignatureEditor, Any>(
        save = { editor ->
            if (!editor.show || owner == null) emptyList() else with(editor.value) {
                listOf(owner.uid, owner.loginIdentity, text, selection.start, selection.end)
            }
        },
        restore = { saved ->
            if (owner == null || owner.uid != saved[0] || owner.loginIdentity != saved[1]) null
            else SignatureEditor(TextFieldValue(saved[2] as String, TextRange(saved[3] as Int, saved[4] as Int)))
        },
    )
    return rememberSaveable(state.ownerKey, saver = saver) { SignatureEditor() }
}

@Composable
internal fun MiuixSignatureEditSheet(
    editor: SignatureEditor,
    uid: String,
    canSubmit: () -> Boolean,
    onSaved: () -> Unit,
    onDismissFinished: () -> Unit,
    submission: SignatureSubmission = remember { SignatureSubmission() },
) {
    val scope = rememberCoroutineScope()
    val enabled = editor.show && !submission.posting
    val dismiss = { if (!submission.posting) editor.show = false }
    MiuixBottomDialog(
        show = editor.show,
        hasTextInput = true,
        enableNestedScroll = false,
        modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        onDismissRequest = if (enabled) dismiss else null,
        onDismissFinished = onDismissFinished,
    ) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        LaunchedEffect(editor.show) {
            if (editor.show) {
                withFrameNanos { }
                focus.requestFocus()
                keyboard?.show()
            } else {
                focusManager.clearFocus()
                keyboard?.hide()
            }
        }
        Column(Modifier.fillMaxWidth()) {
            MiuixDialogTitle("更改签名", Modifier.dismissOnMiuixHeaderDrag(enabled, dismiss).padding(bottom = 12.dp))
            @Suppress("DEPRECATION")
            MiuixTextField(
                value = editor.value, onValueChange = { editor.value = it },
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).padding(bottom = 16.dp).focusRequester(focus),
                label = stringResource(R.string.changesignhint), useLabelAsPlaceholder = true,
                cornerRadius = 16.dp, enabled = enabled, singleLine = false, minLines = 3, maxLines = 6,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Default),
            )
            MiuixDialogButtons(
                confirmText = stringResource(R.string.commit),
                confirmEnabled = enabled, dismissEnabled = enabled,
                onDismiss = dismiss,
                onConfirm = {
                    if (editor.show && canSubmit()) {
                        submission.send(scope, uid, editor.value.text) { _, result ->
                            if (result.isSuccess) {
                                editor.show = false
                                onSaved()
                            } else ToastUtils.info(result.exceptionOrNull()?.message ?: "修改失败")
                        }
                    }
                },
            )
        }
    }
}
