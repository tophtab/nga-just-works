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
internal fun rememberMiuixChromeSurfaceApi33(captureContent: Boolean = true): MiuixChromeSurface =
    rememberMiuixChromeSurfaceApi33(rememberMiuixChromeBackdropApi33(captureContent))

@RequiresApi(33)
@Composable
fun rememberMiuixChromeBackdropApi33(captureContent: Boolean = true): LayerBackdrop {
    val surface = MiuixTheme.colorScheme.surface
    return rememberLayerBackdrop(onDraw = {
        // Also covers empty lists and padding; sampling is never transparent or white.
        drawRect(surface)
        // Native WebView hardware functors cannot safely be replayed a second
        // time into another GraphicsLayer. A native host still supplies the
        // opaque page surface, without recording its embedded renderer again.
        if (captureContent) drawContent()
    })
}

/** OS4 can reuse this same opaque body recording for its glass navigation bar. */
@RequiresApi(33)
@Composable
fun rememberMiuixChromeSurfaceApi33(backdrop: LayerBackdrop): MiuixChromeSurface {
    val surface = MiuixTheme.colorScheme.surface
    return remember(backdrop, surface) {
        MiuixChromeSurface(
            contentModifier = Modifier.layerBackdrop(backdrop),
            topBarModifier = Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = { blur(25f * density) },
                onDrawBehind = { drawRect(surface) },
                onDrawSurface = { drawRect(surface.copy(alpha = 0.8f)) },
            ),
            topBarColor = Color.Transparent,
        )
    }
}
