package sp.phone.ui.fragment.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.classic.ClassicInlineRadioOption
import com.justwen.androidnga.ui.compose.classic.ClassicOutlinedTextField
import com.justwen.androidnga.ui.compose.classic.ClassicSecondaryButton
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One-based pages and zero-based floors never share an editable draft. */
internal class ReaderJump(
    current: Int,
    lastPage: Int,
    lastFloor: Int,
    val canPage: Boolean,
    val canFloor: Boolean,
    pageMode: Boolean = canPage,
    pageDraft: String? = null,
    floorDraft: String? = null,
) {
    val pages = 1..lastPage.coerceAtLeast(1)
    val floors = 0..lastFloor.coerceAtLeast(0)
    val currentPage = current.coerceIn(pages)
    val pageInput = draft(pageDraft ?: currentPage.toString())
    val floorInput = draft(floorDraft ?: floors.last.toString())
    var page by mutableStateOf(canPage && (pageMode || !canFloor))
        private set
    val input get() = if (page) pageInput else floorInput
    val range get() = if (page) pages else floors
    val value get() = InputDialogPolicy.parseJump(input.text, range.first, range.last)
    private var rejected by mutableStateOf<String?>(null)
    val invalid get() = rejected == input.text.toString()

    fun selectPage(toPage: Boolean) {
        if (page == toPage || !(if (toPage) canPage else canFloor)) return
        page = toPage
        rejected = null
    }

    fun step(delta: Int): Int? = value?.let { current ->
        val next = current.toLong() + delta
        if (next in range.first.toLong()..range.last.toLong()) next.toInt() else null
    }

    fun fill(number: Int) {
        rejected = null
        input.edit {
            replace(0, length, number.toString())
            selection = TextRange(0, length)
        }
    }

    fun submit(dispatch: (Boolean, Int) -> Boolean): Boolean {
        val number = value
        if (number == null) rejected = input.text.toString()
        return number != null && (if (page) canPage else canFloor) && dispatch(page, number)
    }

    private fun draft(text: String) = TextFieldState(text, TextRange(0, text.length))
}

@Composable
internal fun ReaderJumpContent(jump: ReaderJump, miuix: Boolean, submit: () -> Unit) {
    val labels = listOf(stringResource(R.string.input_dialog_page), stringResource(R.string.input_dialog_floor))
    val hint = labels[if (jump.page) 0 else 1]
    val range = stringResource(R.string.input_dialog_jump_range, jump.range.first, jump.range.last)
    val field = jump.input
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (jump.canPage) {
            val current = stringResource(R.string.input_dialog_current_page, jump.currentPage, jump.pages.last)
            if (miuix) MiuixText(current, style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            else Text(current, color = LocalClassicColors.current.textSecondary)
        }
        if (jump.canPage && jump.canFloor) {
            val modes = Modifier.fillMaxWidth().testTag("input_jump_modes")
            if (miuix) {
                TabRow(tabs = labels, selectedTabIndex = if (jump.page) 0 else 1,
                    onTabSelected = { jump.selectPage(it == 0) }, modifier = modes, maxWidth = 320.dp)
            } else {
                Row(modes.selectableGroup()) {
                    labels.forEachIndexed { index, label ->
                        ClassicInlineRadioOption(label, jump.page == (index == 0),
                            { jump.selectPage(index == 0) }, Modifier.weight(1f))
                    }
                }
            }
        }
        val modifier = Modifier.fillMaxWidth().testTag("miuix_input_field")
        val help = if (jump.invalid) stringResource(R.string.jump_invalid_range, jump.range.first, jump.range.last) else range
        if (miuix) {
            TextField(state = field, modifier = modifier, label = hint, cornerRadius = 16.dp,
                keyboardOptions = keyboard, onKeyboardAction = { submit() }, lineLimits = TextFieldLineLimits.SingleLine)
            MiuixText(help, style = MiuixTheme.textStyles.body2, color = if (jump.invalid) MiuixTheme.colorScheme.error
                else MiuixTheme.colorScheme.onSurfaceVariantSummary)
        } else {
            ClassicOutlinedTextField(
                value = TextFieldValue(field.text.toString(), field.selection),
                onValueChange = { next -> field.edit { replace(0, length, next.text); selection = next.selection } },
                modifier = modifier, label = hint, singleLine = true, isError = jump.invalid,
                supportingText = { Text(help) }, keyboardOptions = keyboard, keyboardActions = KeyboardActions(onDone = { submit() }),
            )
        }
        if (jump.range.first < jump.range.last) JumpShortcuts(jump, miuix)
    }
}

@Composable
private fun JumpShortcuts(jump: ReaderJump, miuix: Boolean) {
    val labels = if (jump.page) listOf(R.string.jump_first, R.string.jump_previous, R.string.jump_next, R.string.jump_last)
        else listOf(R.string.jump_first_floor, R.string.jump_previous_floor, R.string.jump_next_floor, R.string.jump_last_floor)
    val targets = listOf(jump.range.first, jump.step(-1), jump.step(1), jump.range.last)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { index, id ->
            val number = targets[index]
            val modifier = Modifier.weight(1f).heightIn(min = 44.dp)
            val enabled = number != null && number != jump.value
            val onClick = { if (number != null) jump.fill(number) }
            val padding = PaddingValues(horizontal = 2.dp, vertical = 8.dp)
            if (miuix) {
                MiuixControlTextButton(stringResource(id), onClick, modifier, enabled, insideMargin = padding)
            } else {
                ClassicSecondaryButton(onClick, modifier, enabled, contentPadding = padding) { Text(stringResource(id)) }
            }
        }
    }
}
