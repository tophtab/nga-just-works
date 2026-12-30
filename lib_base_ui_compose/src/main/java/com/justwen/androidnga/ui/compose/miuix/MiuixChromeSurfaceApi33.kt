package com.justwen.androidnga.ui.compose.miuix

import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RequiresApi(33)
@Composable
fun rememberMiuixChromeBackdropApi33(): LayerBackdrop =
    rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)

/** OS4 can reuse this same opaque body recording for its glass navigation bar. */
@RequiresApi(33)
@Composable
fun rememberMiuixChromeSurfaceApi33(
    backdrop: LayerBackdrop,
    topBarBlur: MiuixTopBarBlur = MiuixTopBarBlur.Standard,
): MiuixChromeSurface {
    val surface = MiuixTheme.colorScheme.surface
    return remember(backdrop, surface, topBarBlur) { RecordedChromeSurface(backdrop, surface, topBarBlur) }
}

/** A board header samples the same body as the app bar, never a recording of the bar itself. */
@RequiresApi(33)
internal class RecordedChromeSurface(
    val backdrop: LayerBackdrop,
    surface: Color,
    topBarBlur: MiuixTopBarBlur,
) : MiuixChromeSurface(
    contentModifier = Modifier.layerBackdrop(backdrop),
    topBarModifier = Modifier.drawBackdrop(
        backdrop = backdrop,
        shape = { RectangleShape },
        effects = { blur(topBarBlur.radiusDp * density) },
        onDrawBehind = { drawRect(surface) },
        onDrawSurface = { drawRect(surface.copy(alpha = topBarBlur.tintAlpha)) },
    ),
    topBarColor = Color.Transparent,
)
