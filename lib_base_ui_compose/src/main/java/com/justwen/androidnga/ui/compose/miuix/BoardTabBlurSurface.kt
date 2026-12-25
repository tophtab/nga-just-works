package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

internal val LocalBoardTabSurface = staticCompositionLocalOf<MiuixChromeSurface?> { null }

/** The page and its tab strip sample the same body. Never capture the labels or indicator. */
@Composable
fun BoardTabBlurSurface(
    surface: MiuixChromeSurface,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBoardTabSurface provides surface, content = content)
}
