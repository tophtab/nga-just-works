package gov.anzong.androidnga.activity.compose.board

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import gov.anzong.androidnga.R

@Composable
internal fun ClassicBookmarkGroupDialog(editing: BookmarkGroup? = null, onClosed: () -> Unit) {
    val model = ForumBoardViewModel
    val groups = model.bookmarkGroups.collectAsState().value
    var name by rememberSaveable(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var failed by remember(name) { mutableStateOf(false) }
    val conflict = editing != null && editing !in groups.items
    val fallback = groups.items.firstOrNull { it.id != editing?.id }
    val valid = !conflict && groups.accepts(name, editing?.id)
    val canDelete = editing != null && !conflict && fallback != null
    fun submit(delete: Boolean = false) {
        val next = when {
            conflict -> null
            delete && editing != null -> groups.delete(editing.id)
            editing != null -> groups.rename(editing.id, name)
            else -> groups.create(name)
        } ?: return
        failed = !model.editGroups(groups, next)
        if (!failed) onClosed()
    }
    ClassicAlertDialog(
        onDismissRequest = onClosed,
        title = stringResource(if (editing == null) R.string.bookmark_group_new else R.string.bookmark_group_edit),
        confirmText = stringResource(R.string.ok),
        dismissText = stringResource(R.string.cancel),
        neutralText = if (canDelete) stringResource(R.string.delete) else null,
        confirmEnabled = valid,
        onConfirm = { submit() },
        onNeutral = { submit(delete = true) },
    ) {
        val requester = remember { FocusRequester() }
        ClassicOutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.bookmark_group_name),
            modifier = Modifier.fillMaxWidth().focusRequester(requester),
            singleLine = true,
            isError = failed || conflict || (!valid && name.isNotBlank()),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        val hint = when {
            conflict -> stringResource(R.string.bookmark_group_conflict)
            failed -> stringResource(R.string.bookmark_group_save_failed)
            !valid && name.isNotBlank() -> stringResource(R.string.bookmark_group_duplicate)
            editing == null -> stringResource(R.string.bookmark_group_new_hint)
            fallback == null -> stringResource(R.string.bookmark_group_keep_one)
            else -> stringResource(R.string.bookmark_group_move_on_delete, fallback.name)
        }
        ClassicDialogBodyText(hint)
        LaunchedEffect(requester) { requester.requestFocus() }
    }
}
