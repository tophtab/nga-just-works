package gov.anzong.androidnga.activity.compose.board

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BookmarkGroupSheet(
    groups: BookmarkGroups,
    editing: BookmarkGroup?,
    onSave: (BookmarkGroups, String) -> Boolean,
    onClosed: () -> Unit,
) {
    var shown by remember { mutableStateOf(true) }
    val input = key(editing?.id) { rememberTextFieldState(initialText = editing?.name.orEmpty()) }
    val name = input.text.toString()
    var failed by remember(name) { mutableStateOf(false) }
    val conflict = shown && editing != null && editing !in groups.items
    val cancel = editing == null || conflict
    val valid = groups.accepts(name, editing?.id)
    val fallback = groups.items.firstOrNull { it.id != editing?.id }
    MiuixBottomDialog(
        show = shown,
        title = stringResource(if (editing == null) R.string.bookmark_group_new else R.string.bookmark_group_edit),
        hasTextInput = true,
        onDismissRequest = { shown = false },
        onDismissFinished = onClosed,
    ) {
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val requester = remember { FocusRequester() }
        LaunchedEffect(shown) {
            if (shown) {
                withFrameNanos { }
                if (requester.requestFocus()) keyboard?.show()
            } else {
                focus.clearFocus()
                keyboard?.hide()
            }
        }
        fun submit(delete: Boolean = false) {
            if (!shown || conflict) return
            val draft = input.text.toString()
            val next = when {
                delete && editing != null -> groups.delete(editing.id)
                editing != null -> groups.rename(editing.id, draft)
                else -> groups.create(draft)
            } ?: return
            val selected = when {
                delete -> next.firstId
                editing == null -> next.items.last().id
                else -> editing.id
            }
            failed = !onSave(next, selected)
            if (!failed) shown = false
        }
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                val hint = when {
                    conflict -> stringResource(R.string.bookmark_group_conflict)
                    failed -> stringResource(R.string.bookmark_group_save_failed)
                    !valid && name.isNotBlank() -> stringResource(R.string.bookmark_group_duplicate)
                    editing == null -> null
                    fallback == null -> stringResource(R.string.bookmark_group_keep_one)
                    else -> stringResource(R.string.bookmark_group_move_on_delete, fallback.name)
                }
                if (hint != null) Text(
                    text = hint,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Start,
                )
                TextField(
                    state = input,
                    modifier = Modifier.fillMaxWidth().focusRequester(requester).testTag("bookmark_group_name"),
                    label = stringResource(R.string.bookmark_group_name),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = { submit() },
                )
            }
            Spacer(Modifier.height(16.dp))
            MiuixDialogButtons(
                confirmText = stringResource(R.string.ok),
                dismissText = stringResource(if (cancel) R.string.cancel else R.string.delete),
                onDismiss = { if (cancel) shown = false else submit(delete = true) },
                onConfirm = { submit() },
                confirmEnabled = shown && !conflict && valid,
                dismissEnabled = shown && (cancel || fallback != null),
            )
        }
    }
}
