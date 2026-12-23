package com.justwen.androidnga.ui.compose.classic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val LocalClassicDialogOutsideDismiss = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Classic AppCompat / Material 2 AlertDialog surface (2dp corner radius, #FFFFFF / #424242 surface,
 * 20sp Medium title, accent flat action buttons).
 */
@Composable
fun ClassicDialogSurface(
    title: String? = null,
    confirmText: String? = null,
    dismissText: String? = null,
    neutralText: String? = null,
    confirmEnabled: Boolean = true,
    scrollableBody: Boolean = true,
    onConfirm: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    onNeutral: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val outsideDismiss = LocalClassicDialogOutsideDismiss.current
    val buttonColors = ButtonDefaults.textButtonColors(
        contentColor = colors.accent,
        disabledContentColor = colors.textDisabled,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (outsideDismiss != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = outsideDismiss,
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                horizontal = ClassicDimens.dialogOuterPaddingH,
                vertical = ClassicDimens.dialogOuterPaddingV,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = ClassicDimens.dialogMinWidth, max = ClassicDimens.dialogMaxWidth)
                .fillMaxWidth()
                .then(
                    if (outsideDismiss != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                    } else {
                        Modifier
                    },
                ),
            shape = if (expressive) ExpressiveShapes.dialog else ClassicShapes.dialog,
            color = colors.dialogSurface,
            contentColor = colors.textPrimary,
            shadowElevation = if (expressive) 6.dp else ClassicDimens.dialogElevation,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (expressive) 24.dp else ClassicDimens.dialogTitleTopPadding,
                        bottom = if (expressive) 20.dp else ClassicDimens.dialogBottomPadding,
                    ),
            ) {
                if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        color = colors.textPrimary,
                        style = if (expressive) MaterialTheme.typography.headlineSmall else ClassicTextStyles.dialogTitle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ClassicDimens.dialogContentPaddingH)
                            .semantics { heading() },
                    )
                    Spacer(modifier = Modifier.height(if (expressive) 16.dp else ClassicDimens.dialogTitleBottomSpacing))
                }
                val bodyModifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ClassicDimens.dialogContentPaddingH)
                    .let { base ->
                        if (scrollableBody) {
                            base.heightIn(max = ClassicDimens.dialogMaxBodyHeight)
                                .verticalScroll(rememberScrollState())
                        } else {
                            base
                        }
                    }
                Column(
                    modifier = bodyModifier,
                    content = content,
                )
                if (confirmText != null || dismissText != null || neutralText != null) {
                    Spacer(modifier = Modifier.height(if (expressive) 20.dp else ClassicDimens.dialogActionsTopSpacing))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (expressive) 20.dp else ClassicDimens.dialogActionsPaddingH),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (neutralText != null && onNeutral != null) {
                            TextButton(
                                onClick = onNeutral,
                                colors = buttonColors,
                                shape = if (expressive) ExpressiveShapes.pill else ButtonDefaults.textShape,
                            ) {
                                Text(text = neutralText, style = ClassicTextStyles.button)
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        if (dismissText != null && onDismiss != null) {
                            TextButton(
                                onClick = onDismiss,
                                colors = buttonColors,
                                shape = if (expressive) ExpressiveShapes.pill else ButtonDefaults.textShape,
                            ) {
                                Text(text = dismissText, style = ClassicTextStyles.button)
                            }
                        }
                        if (dismissText != null && confirmText != null) {
                            Spacer(modifier = Modifier.width(if (expressive) 8.dp else ClassicDimens.spaceXS))
                        }
                        if (confirmText != null && onConfirm != null) {
                            if (expressive) {
                                Button(
                                    onClick = onConfirm,
                                    enabled = confirmEnabled,
                                    shape = ExpressiveShapes.pill,
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                ) {
                                    Text(text = confirmText, style = MaterialTheme.typography.labelLarge)
                                }
                            } else {
                                TextButton(
                                    onClick = onConfirm,
                                    enabled = confirmEnabled,
                                    colors = buttonColors,
                                ) {
                                    Text(text = confirmText, style = ClassicTextStyles.button)
                                }
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(ClassicDimens.dialogActionsTopSpacing))
                }
            }
        }
    }
}

@Composable
fun ClassicAlertDialog(
    onDismissRequest: () -> Unit,
    title: String? = null,
    confirmText: String? = null,
    dismissText: String? = null,
    neutralText: String? = null,
    confirmEnabled: Boolean = true,
    scrollableBody: Boolean = true,
    onConfirm: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = onDismissRequest,
    onNeutral: (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        CompositionLocalProvider(
            LocalClassicDialogOutsideDismiss provides if (properties.dismissOnClickOutside) onDismissRequest else null,
        ) {
            ClassicDialogSurface(
                title = title,
                confirmText = confirmText,
                dismissText = dismissText,
                neutralText = neutralText,
                confirmEnabled = confirmEnabled,
                scrollableBody = scrollableBody,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                onNeutral = onNeutral,
                content = content,
            )
        }
    }
}

/**
 * Standard Classic AlertDialog body message text (16sp by default matching AppCompat AlertDialog,
 * pass [ClassicTextStyles.body] or [ClassicTextStyles.subtitle] where denser copy is expected).
 */
@Composable
fun ClassicDialogBodyText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalClassicColors.current.textPrimary,
    style: TextStyle = ClassicTextStyles.dialogBody,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    Text(
        text = text,
        color = color,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier,
    )
}

@Composable
fun classicRadioButtonColors(): RadioButtonColors {
    val colors = LocalClassicColors.current
    return RadioButtonDefaults.colors(
        selectedColor = colors.accent,
        unselectedColor = colors.textSecondary,
        disabledSelectedColor = colors.textDisabled,
        disabledUnselectedColor = colors.textDisabled,
    )
}

@Composable
fun classicCheckboxColors(): CheckboxColors {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    return CheckboxDefaults.colors(
        checkedColor = colors.accent,
        uncheckedColor = colors.textSecondary,
        checkmarkColor = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White,
        disabledCheckedColor = colors.textDisabled,
        disabledUncheckedColor = colors.textDisabled,
    )
}

/**
 * Full-width Classic single-choice radio row used in preference and dialog option lists.
 */
@Composable
fun ClassicRadioOptionRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    labelSpacing: Dp = ClassicDimens.spaceSM,
    textStyle: TextStyle = if (compact) ClassicTextStyles.subtitle else ClassicTextStyles.itemTitle,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val minHeight = if (compact) {
        ClassicDimens.choiceRowCompactMinHeight
    } else {
        ClassicDimens.choiceRowMinHeight
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (expressive) {
                    Modifier
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            } else {
                                Color.Transparent
                            },
                        )
                } else {
                    Modifier
                },
            )
            .heightIn(min = minHeight)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = if (expressive) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = classicRadioButtonColors(),
        )
        Spacer(modifier = Modifier.width(labelSpacing))
        Text(
            text = text,
            style = textStyle,
            color = if (enabled) colors.textPrimary else colors.textDisabled,
            modifier = if (trailingContent != null) Modifier.weight(1f) else Modifier,
        )
        trailingContent?.invoke(this)
    }
}

/**
 * Compact inline radio option for horizontal radio groups (e.g. search mode pickers).
 */
@Composable
fun ClassicInlineRadioOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = ClassicTextStyles.subtitle,
) {
    val colors = LocalClassicColors.current
    Row(
        modifier = modifier
            .heightIn(min = ClassicDimens.choiceRowCompactMinHeight)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = ClassicDimens.spaceXS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = classicRadioButtonColors(),
            modifier = Modifier.size(ClassicDimens.spaceXL),
        )
        Spacer(modifier = Modifier.width(ClassicDimens.spaceXS))
        Text(
            text = text,
            style = textStyle,
            maxLines = 1,
            softWrap = false,
            color = if (enabled) colors.textPrimary else colors.textDisabled,
        )
    }
}

/**
 * Classic toggleable checkbox row with merged semantics and unified accent colors.
 */
@Composable
fun ClassicCheckboxRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    spacing: Dp = if (compact) ClassicDimens.spaceXS else ClassicDimens.spaceSM,
    textStyle: TextStyle = ClassicTextStyles.subtitle,
    textColor: Color = if (enabled) LocalClassicColors.current.textPrimary else LocalClassicColors.current.textDisabled,
) {
    Row(
        modifier = modifier
            .heightIn(min = if (compact) 44.dp else ClassicDimens.listRowMinHeight)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = classicCheckboxColors(),
            modifier = if (compact) {
                Modifier
                    .size(ClassicDimens.spaceXL)
                    .clearAndSetSemantics {}
            } else {
                Modifier.clearAndSetSemantics {}
            },
        )
        Spacer(modifier = Modifier.width(spacing))
        Text(
            text = text,
            style = textStyle,
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Classic BottomSheet container surface (top 16dp rounded corners, capped at 86% screen height,
 * navigation bar padding and consistent inner margins).
 */
@Composable
fun ClassicBottomSheetSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = if (isExpressiveComposition) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        LocalClassicColors.current.rowPrimary
    },
    maxHeightFraction: Float = ClassicDimens.bottomSheetMaxHeightFraction,
    contentPadding: PaddingValues = PaddingValues(
        start = ClassicDimens.bottomSheetPaddingH,
        end = ClassicDimens.bottomSheetPaddingH,
        top = ClassicDimens.bottomSheetTopPadding,
        bottom = ClassicDimens.bottomSheetBottomPadding,
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * maxHeightFraction).dp

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight),
        shape = if (expressive) ExpressiveShapes.bottomSheet else ClassicShapes.bottomSheet,
        color = containerColor,
        contentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            if (expressive) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content,
            )
        }
    }
}
