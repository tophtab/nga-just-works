package com.justwen.androidnga.ui.compose.classic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun classicOutlinedTextFieldColors(): TextFieldColors {
    val colors = LocalClassicColors.current
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.divider,
        disabledBorderColor = colors.divider,
        errorBorderColor = colors.error,
        cursorColor = colors.accent,
        errorCursorColor = colors.error,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        disabledTextColor = colors.textDisabled,
        focusedPlaceholderColor = colors.textSecondary,
        unfocusedPlaceholderColor = colors.textSecondary,
        focusedLabelColor = colors.accent,
        unfocusedLabelColor = colors.textSecondary,
        errorLabelColor = colors.error,
        focusedSupportingTextColor = colors.textSecondary,
        unfocusedSupportingTextColor = colors.textSecondary,
        errorSupportingTextColor = colors.error,
    )
}

@Composable
fun ClassicOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = ClassicTextStyles.itemTitle,
    label: String? = null,
    placeholder: String? = null,
    supportingText: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = if (isExpressiveComposition) ExpressiveShapes.field else ClassicShapes.outlinedField,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label?.let { { Text(text = it, style = ClassicTextStyles.subtitle) } },
        placeholder = placeholder?.let { { Text(text = it, style = textStyle) } },
        supportingText = supportingText,
        trailingIcon = trailingIcon,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        shape = shape,
        colors = classicOutlinedTextFieldColors(),
    )
}

@Composable
fun ClassicOutlinedTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = ClassicTextStyles.itemTitle,
    label: String? = null,
    placeholder: String? = null,
    supportingText: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = if (isExpressiveComposition) ExpressiveShapes.field else ClassicShapes.outlinedField,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label?.let { { Text(text = it, style = ClassicTextStyles.subtitle) } },
        placeholder = placeholder?.let { { Text(text = it, style = textStyle) } },
        supportingText = supportingText,
        trailingIcon = trailingIcon,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        shape = shape,
        colors = classicOutlinedTextFieldColors(),
    )
}

@Composable
fun classicFilledTextFieldColors(
    containerColor: Color = LocalClassicColors.current.editorBackground,
): TextFieldColors {
    val colors = LocalClassicColors.current
    return TextFieldDefaults.colors(
        focusedContainerColor = containerColor,
        unfocusedContainerColor = containerColor,
        disabledContainerColor = containerColor,
        focusedTextColor = colors.editorText,
        unfocusedTextColor = colors.editorText,
        disabledTextColor = colors.textDisabled,
        focusedPlaceholderColor = colors.editorHint,
        unfocusedPlaceholderColor = colors.editorHint,
        focusedIndicatorColor = colors.accent,
        unfocusedIndicatorColor = colors.divider,
        cursorColor = colors.accent,
    )
}

@Composable
fun ClassicFilledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = ClassicTextStyles.body,
    placeholder: String? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = if (isExpressiveComposition) ExpressiveShapes.field else ClassicShapes.surface,
    containerColor: Color = LocalClassicColors.current.editorBackground,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    readOnly: Boolean = false,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        placeholder = placeholder?.let { { Text(text = it, style = textStyle) } },
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        shape = shape,
        colors = classicFilledTextFieldColors(containerColor),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
    )
}

/**
 * Legacy AppCompat underline EditText equivalent (flat transparent field with accent/error bottom
 * rule, used in comment reply dialogs and post title editors).
 */
@Composable
fun ClassicUnderlineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    placeholder: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = ClassicTextStyles.body,
    textColor: Color = LocalClassicColors.current.editorText,
    placeholderColor: Color = LocalClassicColors.current.editorHint,
    underlineColor: Color = LocalClassicColors.current.accent,
    verticalPadding: Dp = ClassicDimens.spaceSM,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = LocalClassicColors.current
    val isError = !errorText.isNullOrEmpty()
    Column(modifier = modifier) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            maxLines = maxLines,
            textStyle = textStyle.copy(color = textColor),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = fieldModifier
                .fillMaxWidth()
                .padding(vertical = verticalPadding),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth()) {
                    if (value.isEmpty() && !placeholder.isNullOrEmpty()) {
                        Text(
                            text = placeholder,
                            color = placeholderColor,
                            style = textStyle,
                        )
                    }
                    inner()
                }
            },
        )
        ClassicDivider(color = if (isError) colors.error else underlineColor)
        if (isError) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = errorText.orEmpty(),
                color = colors.error,
                style = ClassicTextStyles.caption,
            )
        }
    }
}

/**
 * Classic AppCompat CardView equivalent (2dp corner radius, 2dp shadow elevation).
 */
@Composable
fun ClassicCard(
    modifier: Modifier = Modifier,
    containerColor: Color = if (isExpressiveComposition) {
        LocalClassicColors.current.rowPrimary
    } else {
        LocalClassicColors.current.dialogSurface
    },
    contentColor: Color = LocalClassicColors.current.textPrimary,
    elevation: Dp = if (isExpressiveComposition) 0.dp else ClassicDimens.cardElevation,
    shape: Shape = if (isExpressiveComposition) ExpressiveShapes.card else ClassicShapes.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = elevation,
    ) {
        Column(content = content)
    }
}

/**
 * Classic accent section title (14sp Medium in `colors.accent`).
 */
@Composable
fun ClassicSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalClassicColors.current.accent,
) {
    Text(
        text = text,
        color = color,
        style = if (isExpressiveComposition) MaterialTheme.typography.labelLarge else ClassicTextStyles.sectionHeader,
        modifier = modifier,
    )
}

fun classicContrastingContentColor(background: Color): Color {
    val l = background.luminance()
    val contrastWhite = 1.05f / (l + 0.05f)
    val contrastBlack = (l + 0.05f) / 0.05f
    return if (contrastWhite >= contrastBlack) Color.White else Color.Black
}

@Composable
fun ClassicPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = if (isExpressiveComposition) ExpressiveShapes.pill else ClassicShapes.chip,
    containerColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.primary
    } else {
        LocalClassicColors.current.accent
    },
    contentColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        classicContrastingContentColor(containerColor)
    },
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        content = content,
    )
}

@Composable
fun ClassicSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = if (isExpressiveComposition) ExpressiveShapes.pill else ClassicShapes.chip,
    containerColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        LocalClassicColors.current.rowAlternate
    },
    contentColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        LocalClassicColors.current.textPrimary
    },
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        content = content,
    )
}
