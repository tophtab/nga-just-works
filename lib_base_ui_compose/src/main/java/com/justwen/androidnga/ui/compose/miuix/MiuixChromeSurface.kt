package com.justwen.androidnga.ui.compose.miuix

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Baseline bridge: no API33 renderer types leak into ordinary page signatures. */
open class MiuixChromeSurface(
    val contentModifier: Modifier,
    val topBarModifier: Modifier,
    val topBarColor: Color,
)

@Composable
fun rememberMiuixChromeSurface(captureContent: Boolean = true): MiuixChromeSurface {
    return if (Build.VERSION.SDK_INT >= 33 && captureContent) {
        rememberMiuixChromeSurfaceApi33(rememberMiuixChromeBackdropApi33())
    } else {
        // Native renderers (including WebView) must stay out of the recorded layer.
        val surface = MiuixTheme.colorScheme.surface
        remember(surface) {
            MiuixChromeSurface(Modifier.background(surface), Modifier.background(surface), surface)
        }
    }
}

/** The sampled background is a sibling of text/icons; never blur or capture foreground. */
@Composable
fun MiuixChromeTopBar(surface: MiuixChromeSurface, content: @Composable () -> Unit) {
    Box {
        Box(Modifier.matchParentSize().then(surface.topBarModifier))
        content()
    }
}
