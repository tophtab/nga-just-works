package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Centered accessible heading for custom Miuix floating-dialog surfaces. */
@Composable
fun MiuixDialogTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MiuixTheme.textStyles.title4,
    fontWeight: FontWeight? = FontWeight.Medium,
) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().semantics { heading() },
        style = style,
        fontWeight = fontWeight,
        textAlign = TextAlign.Center,
        color = MiuixTheme.colorScheme.onSurface,
    )
}
