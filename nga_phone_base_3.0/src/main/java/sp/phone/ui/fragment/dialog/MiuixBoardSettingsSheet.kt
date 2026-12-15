package sp.phone.ui.fragment.dialog

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal class MiuixBoardSettingsState(show: Boolean, name: String, fid: String, stid: String, url: String) {
    var show by mutableStateOf(show)
    var name by mutableStateOf(name)
    var fid by mutableStateOf(fid)
    var stid by mutableStateOf(stid)
    var url by mutableStateOf(url)
    var error by mutableIntStateOf(0)

    fun canConfirm(action: String): Boolean = when (action) {
        BoardSettingsActions.ADD_BY_ID -> BoardSettingsInput.parse(name, fid, stid) != null
        BoardSettingsActions.READ_URL -> BoardUrlInput.parse(url) != null
        BoardSettingsActions.CLEAR_FAVORITES -> true
        else -> false
    }
}

/** Only the form body scrolls. Cancel and confirm remain above the official IME/nav inset gap. */
@Suppress("DEPRECATION")
@Composable
internal fun MiuixBoardSettingsSheet(
    actionKey: String,
    state: MiuixBoardSettingsState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val title = when (actionKey) {
        BoardSettingsActions.ADD_BY_ID -> R.string.board_tools_add_title
        BoardSettingsActions.READ_URL -> R.string.board_tools_url_title
        else -> R.string.board_tools_clear_title
    }
    val focus = LocalFocusManager.current
    top.yukonga.miuix.kmp.window.WindowDialog(
        show = state.show,
        modifier = Modifier.testTag("board_settings_floating_surface"),
        outsideMargin = DialogDefaults.outsideMargin,
        insideMargin = DpSize(24.dp, 24.dp),
        maxWidth = 640.dp,
        largeScreen = false,
        defaultWindowInsetsPadding = true,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        BoxWithConstraints {
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                Text(stringResource(title), modifier = Modifier.fillMaxWidth()
                    .padding(bottom = 16.dp).semantics { heading() },
                    style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface)
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .testTag("board_settings_form_scroll").verticalScroll(rememberScrollState())) {
                    when (actionKey) {
                        BoardSettingsActions.ADD_BY_ID -> {
                            Text(stringResource(R.string.board_tools_add_help),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Spacer(Modifier.height(16.dp))
                            BoardSettingsField(state.name, { state.name = it; state.error = 0 },
                                stringResource(R.string.board_tools_name_label), "board_settings_name",
                                imeAction = ImeAction.Next,
                                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }))
                            Spacer(Modifier.height(12.dp))
                            BoardSettingsField(state.fid, { state.fid = it; state.error = 0 },
                                stringResource(R.string.board_tools_fid_label), "board_settings_fid",
                                keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next,
                                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }))
                            Spacer(Modifier.height(12.dp))
                            BoardSettingsField(state.stid, { state.stid = it; state.error = 0 },
                                stringResource(R.string.board_tools_stid_label), "board_settings_stid",
                                keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done,
                                keyboardActions = KeyboardActions(onDone = { onConfirm() }))
                        }
                        BoardSettingsActions.READ_URL -> {
                            Text(stringResource(R.string.board_tools_url_help),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Spacer(Modifier.height(16.dp))
                            BoardSettingsField(state.url, { state.url = it; state.error = 0 },
                                stringResource(R.string.board_tools_url_label), "board_settings_url",
                                keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                                keyboardActions = KeyboardActions(onGo = { onConfirm() }))
                        }
                        BoardSettingsActions.CLEAR_FAVORITES -> Text(
                            stringResource(R.string.board_tools_clear_confirmation),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                    if (state.error != 0) {
                        Text(stringResource(state.error), modifier = Modifier.fillMaxWidth()
                            .padding(top = 12.dp).testTag("board_settings_error"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
                Spacer(Modifier.height(16.dp))
                MiuixDialogButtons(
                    confirmText = stringResource(if (actionKey == BoardSettingsActions.ADD_BY_ID)
                        R.string.board_tools_add else R.string.ok),
                    dismissText = stringResource(R.string.cancel),
                    onDismiss = onDismiss,
                    onConfirm = onConfirm,
                    confirmEnabled = state.show && state.canConfirm(actionKey),
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun BoardSettingsField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    tag: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
) {
    // Native EditText/Material underline styling never enters the Miuix surface.
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().testTag(tag),
        label = label,
        useLabelAsPlaceholder = true,
        cornerRadius = 16.dp,
        colors = TextFieldDefaults.textFieldColors(
            backgroundColor = MiuixTheme.colorScheme.secondaryContainer,
            borderColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        ),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = keyboardActions,
    )
}
