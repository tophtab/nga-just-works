package com.justwen.androidnga.ui.compose.classic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val ClassicDialogShape = RoundedCornerShape(2.dp)

val LocalClassicDialogOutsideDismiss = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Classic AppCompat / Material 2 AlertDialog surface (3dp corner radius, #FFFFFF / #424242 surface,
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
            .padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 280.dp, max = 560.dp)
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
            shape = ClassicDialogShape,
            color = colors.dialogSurface,
            contentColor = colors.textPrimary,
            shadowElevation = 24.dp,
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp, bottom = 8.dp),
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .semantics { heading() },
                )
                Spacer(modifier = Modifier.height(14.dp))
            }
            val bodyModifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .let { base ->
                    if (scrollableBody) {
                        base.heightIn(max = 460.dp).verticalScroll(rememberScrollState())
                    } else {
                        base
                    }
                }
            Column(
                modifier = bodyModifier,
                content = content,
            )
            if (confirmText != null || dismissText != null || neutralText != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (neutralText != null && onNeutral != null) {
                        TextButton(onClick = onNeutral, colors = buttonColors) {
                            Text(text = neutralText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (dismissText != null && onDismiss != null) {
                        TextButton(onClick = onDismiss, colors = buttonColors) {
                            Text(text = dismissText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (dismissText != null && confirmText != null) {
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (confirmText != null && onConfirm != null) {
                        TextButton(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            colors = buttonColors,
                        ) {
                            Text(text = confirmText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(12.dp))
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
