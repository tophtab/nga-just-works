package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults

/** Destructive confirmations use the compact gap; keep editor actions separated. */
@Composable
fun MiuixDialogButtons(
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    dismissText: String = "取消",
    confirmEnabled: Boolean = true,
    dismissEnabled: Boolean = true,
    destructive: Boolean = false,
) {
    Row {
        MiuixControlTextButton(text = dismissText, onClick = onDismiss, enabled = dismissEnabled, modifier = Modifier.weight(1f), minHeight = 48.dp)
        Spacer(Modifier.width(if (destructive) 12.dp else 20.dp))
        MiuixControlTextButton(
            text = confirmText,
            onClick = onConfirm,
            enabled = confirmEnabled,
            modifier = Modifier.weight(1f),
            minHeight = 48.dp,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            destructive = destructive,
        )
    }
}
