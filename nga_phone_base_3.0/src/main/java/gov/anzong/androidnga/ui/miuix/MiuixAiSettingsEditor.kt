package gov.anzong.androidnga.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogTitle
import com.justwen.androidnga.ui.compose.miuix.dismissOnMiuixHeaderDrag
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import gov.anzong.androidnga.R
import kotlinx.coroutines.flow.drop
import sp.phone.ai.AiProfilePrompt
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The settings host owns dismissal, secure input, and the non-saveable draft across choices. */
@Composable
internal fun MiuixAiSettingsEditor(
    request: MiuixSettingsDialogSpec,
    input: TextFieldState,
    confirm: () -> Unit,
    password: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val stack = maxWidth < 260.dp || scale > 1.4f
        val short = maxHeight < (if (stack) 280.dp else 205.dp) * scale
        val listHeight = (maxHeight * 0.4f).coerceIn(104.dp, 320.dp)
        val scroll = rememberScrollState()
        val editing = request.selectedOption == request.inputOption
        // Retain one form and focus owner when the IME changes height. Only tiny windows need
        // the header and buttons to scroll with the editor.
        val entireForm = if (short) Modifier.verticalScroll(scroll) else Modifier
        Column(Modifier.fillMaxWidth().then(entireForm)) {
            MiuixDialogTitle(request.title, Modifier.dismissOnMiuixHeaderDrag(request.show, request::dismiss)
                .padding(bottom = 16.dp))
            val body = if (short) Modifier else Modifier.weight(1f, fill = false).verticalScroll(scroll)
            Column(Modifier.fillMaxWidth().testTag("settings_dialog_scroll").then(body)) {
                if (request.status.isNotEmpty()) {
                    Text(
                        request.status,
                        modifier = Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (request.options.isNotEmpty()) AiChoices(request, listHeight)
                if (editing) {
                    if (request.options.isNotEmpty()) Spacer(Modifier.height(12.dp))
                    if (request.secret) password() else AiInput(request, input, confirm)
                }
                if (request.error.isNotEmpty()) {
                    Text(
                        request.error,
                        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val cancel = stringResource(android.R.string.cancel)
            val ok = stringResource(android.R.string.ok)
            if (stack) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiuixControlTextButton(cancel, request::dismiss, Modifier.fillMaxWidth(),
                        enabled = request.show, minHeight = 48.dp)
                    MiuixControlTextButton(ok, confirm, Modifier.fillMaxWidth(), enabled = request.show,
                        minHeight = 48.dp, colors = ButtonDefaults.textButtonColorsPrimary())
                }
            } else {
                MiuixDialogButtons(ok, request::dismiss, confirm, dismissText = cancel,
                    dismissEnabled = request.show, confirmEnabled = request.show)
            }
        }
        // A growing draft, validation message, or resized IME must not bury the active field.
        LaunchedEffect(editing, scroll.maxValue, request.focusRequest, request.error) {
            if (editing || request.error.isNotEmpty()) scroll.scrollTo(scroll.maxValue)
        }
    }
}

@Composable
private fun AiChoices(request: MiuixSettingsDialogSpec, listHeight: Dp) {
    val options = request.options
    val input = request.inputOption
    val choices: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            if (request.multiline) {
                options.forEachIndexed { index, label -> AiOption(request, index, label, index == input) }
            } else {
                // Up to 1024 discovered IDs. The session always appends the manual choice last;
                // pin it outside the bounded list so a late refresh cannot bury the editor.
                if (input > 0) {
                    val state = rememberLazyListState()
                    LaunchedEffect(options) {
                        val current = request.selectedOption
                        if (current in 0 until input) state.scrollToItem(current)
                    }
                    LazyColumn(Modifier.heightIn(max = listHeight), state = state) {
                        // Capture IDs and count from the same response, including during a refresh.
                        items(input, key = { options[it] }) { AiOption(request, it, options[it], custom = false) }
                    }
                }
                AiOption(request, input, options[input], custom = true)
            }
        }
    }
    if (glassControlsEnabled) GlassCard { choices() } else Card { choices() }
}

@Composable
private fun AiOption(request: MiuixSettingsDialogSpec, index: Int, title: String, custom: Boolean) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val checked = request.selectedOption == index
    RadioButtonPreference(
        title = title,
        selected = checked,
        enabled = request.show,
        radioButtonLocation = RadioButtonLocation.End,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = Modifier.testTag("settings_option_$index").miuixRowClip().semantics { selected = checked },
        onClick = {
            // Ignore a click on a stale row if discovery replaced the list before recomposition.
            if (request.show && request.options.getOrNull(index) == title && custom == (index == request.inputOption)) {
                request.select(index, requestFocus = custom)
                if (!custom) {
                    focus.clearFocus()
                    keyboard?.hide()
                }
            }
        },
    )
}

@Composable
private fun AiInput(request: MiuixSettingsDialogSpec, input: TextFieldState, confirm: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(request.focusRequest) {
        if (request.uriInput || request.focusRequest > 0) {
            withFrameNanos { }
            if (request.show) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
    }
    LaunchedEffect(input) {
        snapshotFlow { input.text }.drop(1).collect { value ->
            if (request.error.isNotEmpty() && !value.contentEquals(request.session.text)) request.error = ""
        }
    }
    // rc08 GlassTextField delegates to TextField with these colors and the same inside margin.
    TextField(
        state = input,
        modifier = Modifier.fillMaxWidth().testTag("settings_dialog_input").focusRequester(focus)
            .semantics { contentDescription = request.title },
        enabled = request.show,
        label = request.hint,
        useLabelAsPlaceholder = true,
        colors = aiFieldColors(),
        textStyle = MiuixTheme.textStyles.body1.copy(color = MiuixTheme.colorScheme.onSurface),
        cornerRadius = 16.dp,
        lineLimits = if (request.multiline) TextFieldLineLimits.MultiLine(3, 6) else TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = if (request.uriInput) KeyboardType.Uri else KeyboardType.Text,
            imeAction = if (request.multiline) ImeAction.Default else ImeAction.Done,
            platformImeOptions = PlatformImeOptions("nm"),
        ),
        onKeyboardAction = if (request.multiline) null else { _ -> confirm() },
    )
    if (request.multiline) {
        val length = input.text.length
        val limit = AiProfilePrompt.MAX_CUSTOM_PROMPT_CHARS
        Text(
            text = stringResource(R.string.ai_settings_prompt_length, length, limit),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
            style = MiuixTheme.textStyles.footnote1,
            textAlign = TextAlign.End,
            color = if (length > limit) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun aiFieldColors() = if (glassControlsEnabled) GlassTextFieldDefaults.textFieldColors()
    else TextFieldDefaults.textFieldColors()
