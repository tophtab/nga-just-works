package gov.anzong.androidnga.activity.compose.filter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.classicOutlinedTextFieldColors
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RuleDialog(
    session: FilterDialogSessionState,
    model: FilterWordViewModel,
    onSaved: () -> Unit,
    onClosed: () -> Unit,
) {
    val users = session.users
    val removal = session.removal
    val original = session.original
    val deleting = removal.isNotEmpty()
    val miuix = isMiuixComposition
    val uid = session.uid
    val text = session.text
    var problem by remember(uid.text, text.text) { mutableStateOf<Int?>(null) }
    if (users && !deleting) LaunchedEffect(session) {
        snapshotFlow { uid.text.toString() }.collect { input ->
            if ('/' in input) {
                uid.setTextAndPlaceCursorAtEnd(input.substringBefore('/').trim())
                text.setTextAndPlaceCursorAtEnd(input.substringAfter('/').trim())
            }
        }
    }
    val title = stringResource(when {
        removal.size > 1 -> R.string.filter_remove_many
        deleting -> if (users) R.string.filter_remove_user else R.string.filter_remove_word
        users -> R.string.filter_add_user
        original != null -> R.string.filter_edit_word
        else -> R.string.filter_add_word
    })
    val confirmText = stringResource(if (deleting) R.string.filter_remove else R.string.filter_save)
    val cancel = stringResource(R.string.filter_cancel)
    val canSave = deleting || (text.text.isNotBlank() && (!users || uid.text.isNotBlank()) && text.text.toString() != original)
    fun close(saved: Boolean) {
        if (!session.requestClose()) return
        if (saved) onSaved()
        if (!miuix) session.finishClose(onClosed)
    }
    val dismiss = { close(false) }
    val submit: () -> Unit = {
        if (canSave && session.open) {
            problem = when {
                deleting -> { model.remove(users, removal.mapTo(hashSetOf()) { it.id }); null }
                users -> model.saveUser(uid.text.toString(), text.text.toString())
                else -> model.saveWord(text.text.toString(), original)
            }
            if (problem == null) close(true)
        }
    }
    val body: @Composable () -> Unit = {
        if (deleting) {
            val message = if (removal.size == 1) {
                val entry = removal.single()
                val label = if (users) "${entry.text} (UID ${entry.uid})" else entry.text.ifBlank { stringResource(R.string.filter_empty_legacy) }
                stringResource(R.string.filter_confirm_one, label)
            } else stringResource(if (users) R.string.filter_confirm_users else R.string.filter_confirm_words, removal.size)
            DialogNote(message)
        } else {
            val first = remember { FocusRequester() }
            val last = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(session.open) {
                if (session.open) {
                    withFrameNanos { }
                    if (session.open && first.requestFocus()) keyboard?.show()
                } else keyboard?.hide()
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (users) RuleField(uid, R.string.filter_uid, first, numeric = true) { last.requestFocus() }
                RuleField(text, if (users) R.string.filter_nickname else R.string.filter_word,
                    if (users) last else first, onNext = submit)
                DialogNote(stringResource(problem ?: if (users) R.string.filter_user_help else R.string.filter_word_help),
                    error = problem != null)
            }
        }
    }
    if (miuix) {
        MiuixBottomDialog(
            show = session.open, title = title, hasTextInput = !deleting,
            modifier = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            onDismissRequest = dismiss, onDismissFinished = { session.finishClose(onClosed) },
        ) {
            BoxWithConstraints {
                Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { body() }
                    Spacer(Modifier.height(16.dp))
                    MiuixDialogButtons(confirmText, dismiss, submit, dismissText = cancel,
                        confirmEnabled = session.open && canSave, dismissEnabled = session.open, destructive = deleting)
                }
            }
        }
    } else {
        ClassicAlertDialog(onDismissRequest = dismiss, title = title, confirmText = confirmText,
            dismissText = cancel, confirmEnabled = canSave, onConfirm = submit) { body() }
    }
}

@Composable
private fun RuleField(
    state: TextFieldState, label: Int, focus: FocusRequester, numeric: Boolean = false,
    onNext: () -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().focusRequester(focus)
    val options = KeyboardOptions(
        keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
        imeAction = if (numeric) ImeAction.Next else ImeAction.Done,
    )
    if (isMiuixComposition) {
        TextField(state = state, modifier = modifier, lineLimits = TextFieldLineLimits.SingleLine,
            insideMargin = DpSize(16.dp, 12.dp), label = stringResource(label),
            keyboardOptions = options, onKeyboardAction = { onNext() })
    } else {
        OutlinedTextField(state = state, modifier = modifier, lineLimits = TextFieldLineLimits.SingleLine,
            label = { Text(stringResource(label)) }, colors = classicOutlinedTextFieldColors(),
            shape = if (isExpressiveComposition) ExpressiveShapes.field else ClassicShapes.outlinedField,
            keyboardOptions = options, onKeyboardAction = { onNext() })
    }
}

@Composable
private fun DialogNote(text: String, error: Boolean = false) {
    val modifier = Modifier.fillMaxWidth().semantics { if (error) liveRegion = LiveRegionMode.Polite }
    if (isMiuixComposition) {
        val colors = MiuixTheme.colorScheme
        MiuixText(text, modifier, style = MiuixTheme.textStyles.footnote1,
            color = if (error) colors.error else colors.onSurfaceVariantSummary, textAlign = TextAlign.Start)
    } else {
        val colors = LocalClassicColors.current
        Text(text, modifier, color = if (error) colors.error else colors.textSecondary, style = ClassicTextStyles.body)
    }
}
