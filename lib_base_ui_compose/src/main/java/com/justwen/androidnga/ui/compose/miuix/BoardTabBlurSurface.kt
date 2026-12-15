package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

private class BoardTabBlurScope(val surface: MiuixChromeSurface?)

private val LocalBoardTabBlurSurface = staticCompositionLocalOf<BoardTabBlurScope?> { null }

/**
 * Opt only board bars into a sampled background. The body that owns [surface] must sit behind
 * this scope as a sibling and must not include these tab labels. Null means the page's top bar
 * already paints the captured scene behind its tab-strip extension.
 */
@Composable
fun BoardTabBlurSurface(
    surface: MiuixChromeSurface? = null,
    content: @Composable () -> Unit,
) {
    // A nested caller (e.g. topic BoardSubTabsBar) may request a transparent track
    // without passing the already-owned page sampler; inherit it rather than masking it.
    val inheritedSurface = LocalBoardTabBlurSurface.current?.surface
    val effectiveSurface = surface ?: inheritedSurface
    val scope = remember(effectiveSurface) { BoardTabBlurScope(effectiveSurface) }
    CompositionLocalProvider(LocalBoardTabBlurSurface provides scope) { content() }
}

/** Unscoped Miuix callers keep their original track fill. */
@Composable
fun boardTabTrackColor(default: Color): Color =
    if (LocalBoardTabBlurSurface.current == null) default else Color.Transparent

/** First match-parent child inside the clipped tab-track box, behind all foreground siblings. */
@Composable
fun BoardTabBlurBackground(modifier: Modifier = Modifier) {
    val surface = LocalBoardTabBlurSurface.current?.surface ?: return
    Box(modifier.then(surface.topBarModifier))
}
