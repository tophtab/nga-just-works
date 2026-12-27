package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Miuix draws a rectangular indication. Round each interactive row, not just the group.
// Reuse the grid/list hardware round-rect clip rather than an offscreen surface per row.
private val RowFeedbackShape = RoundedCornerShape(CardDefaults.CornerRadius)

fun Modifier.miuixRowClip(): Modifier = clip(RowFeedbackShape)

/** Paint the continuous group behind the row; only its own feedback/content is clipped. */
@Composable
internal fun Modifier.miuixCardSegment(top: Dp, bottom: Dp): Modifier {
    val shape = remember(top, bottom) {
        RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
    }
    return background(MiuixTheme.colorScheme.surfaceContainer, shape).miuixRowClip()
}

/** Provides the card content color for rows drawn on a card segment. */
@Composable
internal fun CardContentColor(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MiuixTheme.colorScheme.onSurfaceContainer) {
        content()
    }
}
