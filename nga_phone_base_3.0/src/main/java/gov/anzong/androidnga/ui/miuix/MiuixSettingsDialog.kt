package gov.anzong.androidnga.ui.miuix

import android.os.Build
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.appcompat.widget.AppCompatEditText
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.SoftwareKeyboardControllerCompat
import com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogTitle
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Same WindowDialog contract as the existing summary/update sheets, not a native AlertDialog. */
@Composable
internal fun MiuixSettingsDialog(
    request: MiuixSettingsDialogSpec,
    aiEditor: Boolean = false,
    onDismissFinished: () -> Unit,
) {
    // Explicit constructor, not rememberTextFieldState/rememberSaveable: no draft enters a Bundle.
    val input = remember(request.id) { TextFieldState(request.session.text) }
    val secretInput = remember(request.id) { arrayOfNulls<AppCompatEditText>(1) }
    val focus = remember(request.id) { FocusRequester() }
    val readText = { if (request.secret) secretInput[0]?.text?.toString().orEmpty() else input.text.toString() }

    DisposableEffect(request.id) {
        onDispose {
            secretInput[0]?.setText("")
            secretInput[0] = null
            input.edit { replace(0, length, "") }
        }
    }
    LaunchedEffect(request.show) {
        if (!request.show) {
            secretInput[0]?.setText("")
            if (!request.inlineInput) input.edit { replace(0, length, "") }
        }
    }
    // A separate Android dialog root reinstalls platform density. Keep the page's Miuix scale.
    val editorDensity = LocalDensity.current
    MiuixBottomDialog(
        show = request.show,
        hasTextInput = true,
        modifier = Modifier.testTag("settings_floating_dialog")
            .then(if (request.inlineInput || aiEditor) Modifier.windowInsetsPadding(
                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)) else Modifier),
        cornerRadius = 32.dp,
        backgroundColor = MiuixTheme.colorScheme.surface,
        enableNestedScroll = !aiEditor,
        onDismissRequest = request::dismiss,
        onDismissFinished = onDismissFinished,
    ) {
        // Focus/IME belong to the dialog window, not the Activity's Compose root.
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val confirm = { if (request.accept(readText())) { focusManager.clearFocus(); keyboard?.hide() } }
        LaunchedEffect(request.show) {
            if (!request.show) { focusManager.clearFocus(); keyboard?.hide() }
        }
        if (request.secret) SecureSettingsWindow()
        if (aiEditor) {
            key(request.id) {
                CompositionLocalProvider(LocalDensity provides editorDensity) {
                    MiuixAiSettingsEditor(request, input, confirm) {
                        SecretSettingsInput(request, secretInput, Modifier.fillMaxWidth(), confirm)
                    }
                }
            }
            return@MiuixBottomDialog
        }
        BoxWithConstraints {
            val availableWidth = maxWidth
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
                MiuixDialogTitle(
                    text = request.title,
                    modifier = Modifier.padding(bottom = 16.dp),
                    fontWeight = if (request.inlineInput) FontWeight.Bold else null,
                )
                Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                    .testTag("settings_dialog_scroll").verticalScroll(rememberScrollState())) {
                    if (request.status.isNotEmpty()) Text(request.status,
                        modifier = Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MiuixTheme.colorScheme.onSurfaceSecondary)
                    if (request.options.isNotEmpty()) Column(Modifier.selectableGroup()) {
                        request.options.forEachIndexed { index, title ->
                            val selected = request.selectedOption == index
                            val choose = {
                                request.select(index, requestFocus = index == request.inputOption)
                                if (index != request.inputOption) { focusManager.clearFocus(); keyboard?.hide() }
                            }
                            val selection = Modifier.testTag("settings_option_$index")
                                .miuixRowClip()
                                .selectable(selected, enabled = request.show, role = Role.RadioButton, onClick = choose)
                                .padding(horizontal = 8.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .heightIn(min = if (request.inlineInput) 52.dp else 48.dp).then(selection),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (request.inlineInput) {
                                    Text(title, modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                                        style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                                    Spacer(Modifier.width(16.dp))
                                    DomainIndicator(selected, request.show)
                                } else {
                                    Text(title, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                                    Spacer(Modifier.width(12.dp))
                                    RadioButton(selected, null)
                                }
                            }
                        }
                    }
                    // The custom URI belongs to the selected option. Keep its editing state
                    // outside this branch so switching presets does not discard the draft.
                    if (request.inlineInput) {
                        if (request.selectedOption == request.inputOption) {
                            SettingsTextField(request, input, focus, Modifier.fillMaxWidth(), confirm)
                        }
                    } else if (request.options.isEmpty() || request.selectedOption == request.inputOption) {
                        if (request.secret) SecretSettingsInput(request, secretInput, Modifier.fillMaxWidth(), confirm)
                        else SettingsTextField(request, input, focus, Modifier.fillMaxWidth(), confirm)
                    }
                    if (request.error.isNotEmpty()) Text(request.error,
                        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MiuixTheme.colorScheme.onSurface)
                }
                // Large text uses stacked actions; neither action is put into the scrolling body.
                val cancel = stringResource(android.R.string.cancel)
                val ok = stringResource(android.R.string.ok)
                val primary = ButtonDefaults.textButtonColorsPrimary()
                if (LocalDensity.current.fontScale > 1.3f || availableWidth < 280.dp) {
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiuixControlTextButton(text = cancel, onClick = request::dismiss, modifier = Modifier.fillMaxWidth(), enabled = request.show, minHeight = 48.dp)
                        MiuixControlTextButton(text = ok, onClick = confirm, modifier = Modifier.fillMaxWidth().testTag("settings_dialog_confirm"),
                            enabled = request.show, minHeight = 48.dp, colors = primary)
                    }
                } else Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = if (request.inlineInput) Arrangement.spacedBy(20.dp) else Arrangement.spacedBy(12.dp),
                ) {
                    MiuixControlTextButton(text = cancel, onClick = request::dismiss, modifier = Modifier.weight(1f), enabled = request.show, minHeight = 48.dp)
                    MiuixControlTextButton(text = ok, onClick = confirm, modifier = Modifier.weight(1f).testTag("settings_dialog_confirm"),
                        enabled = request.show, minHeight = 48.dp, colors = primary)
                }
            }
        }
    }
}

/** The parent owns single selection. The circular indicator has no second action. */
@Composable
private fun DomainIndicator(selected: Boolean, enabled: Boolean) {
    Checkbox(
        state = ToggleableState(selected),
        onClick = null,
        enabled = enabled,
        modifier = Modifier.clearAndSetSemantics { },
    )
}

@Composable
private fun SettingsTextField(request: MiuixSettingsDialogSpec, input: TextFieldState,
                              focus: FocusRequester, modifier: Modifier, confirm: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    // Runs only after this field's focus node has joined the dialog composition.
    LaunchedEffect(request.focusRequest) {
        if (request.focusRequest > 0 && request.show && request.selectedOption == request.inputOption) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    TextField(
        state = input,
        modifier = modifier.padding(vertical = 8.dp).testTag("settings_dialog_input")
            .focusRequester(focus),
        enabled = request.show,
        label = request.hint,
        useLabelAsPlaceholder = true,
        cornerRadius = 16.dp,
        lineLimits = if (request.multiline) TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8)
            else TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false,
            keyboardType = if (request.uriInput) KeyboardType.Uri else KeyboardType.Text,
            imeAction = if (request.multiline) ImeAction.Default else ImeAction.Done),
        onKeyboardAction = { if (!request.multiline) confirm() },
    )
}

/** Use Android's password IME/privacy controls with the same filled Miuix field colors/shape. */
@Composable
private fun SecretSettingsInput(request: MiuixSettingsDialogSpec, holder: Array<AppCompatEditText?>,
                                modifier: Modifier, confirm: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val field = aiFieldColors()
    val size = MiuixTheme.textStyles.body1.fontSize
    val textSize = with(LocalDensity.current) { size.toPx() }
    val padding = with(LocalDensity.current) { 16.dp.roundToPx() }
    var focused by remember(request.id) { mutableStateOf(false) }
    val surface = modifier.heightIn(min = 48.dp).testTag("settings_secret_input")
        .squircleBackground(field.backgroundColor, 16.dp)
        .squircleBorder(if (focused) 2.dp else 0.dp, field.borderColor, 16.dp)
    AndroidView(modifier = surface, factory = { context ->
        AppCompatEditText(context).apply {
            holder[0] = this
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            // setSingleLine installs its own transformation. Apply masking last.
            transformationMethod = PasswordTransformationMethod.getInstance()
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            hint = request.hint
            backgroundTintList = null
            background = null
            setOnFocusChangeListener { _, hasFocus -> focused = hasFocus }
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) { confirm(); true } else false
            }
        }
    }, update = { edit ->
        edit.isEnabled = request.show
        edit.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        edit.setPadding(padding, padding, padding, padding)
        edit.setTextColor(colors.onSurface.toArgb())
        edit.setHintTextColor(field.labelColor.toArgb())
        edit.highlightColor = colors.primary.copy(alpha = 0.2f).toArgb()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            edit.textCursorDrawable = edit.textCursorDrawable?.mutate()?.apply { setTint(colors.primary.toArgb()) }
        }
    })
    LaunchedEffect(request.id) {
        withFrameNanos { }
        holder[0]?.let { edit ->
            if (request.show && edit.requestFocus()) {
                SoftwareKeyboardControllerCompat(edit).show()
            }
        }
    }
}

@Composable
private fun SecureSettingsWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.isSaveEnabled = false
        view.isSaveFromParentEnabled = false
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            view.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        (view.parent as? DialogWindowProvider)?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { /* The complete dialog window is disposed; do not clear another owner's flag. */ }
    }
}
