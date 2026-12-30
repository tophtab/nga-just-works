package com.justwen.androidnga.ui.compose.miuix

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import com.justwen.androidnga.ui.compose.R
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Baseline bridge: no API33 renderer types leak into ordinary page signatures. */
open class MiuixChromeSurface(
    val contentModifier: Modifier,
    val topBarModifier: Modifier,
    val topBarColor: Color,
)

// A dense settings list is mostly white on light gray. Keep more of the underlying
// contrast than the normal bar, while softening the moving text behind the title.
enum class MiuixTopBarBlur(internal val radiusDp: Float, internal val tintAlpha: Float) {
    Standard(25f, 0.8f),
    Settings(18f, 0.52f),
}

@Composable
fun rememberMiuixChromeSurface(
    captureContent: Boolean = true,
    topBarBlur: MiuixTopBarBlur = MiuixTopBarBlur.Standard,
): MiuixChromeSurface {
    return if (Build.VERSION.SDK_INT >= 33 && captureContent) {
        rememberMiuixChromeSurfaceApi33(rememberMiuixChromeBackdropApi33(), topBarBlur)
    } else {
        // Native renderers (including WebView) must stay out of the recorded layer.
        val surface = MiuixTheme.colorScheme.surface
        remember(surface) {
            MiuixChromeSurface(Modifier.background(surface), Modifier.background(surface), surface)
        }
    }
}

// A fragment's decor ComposeView has its own composition, owners and popup host. Only share
// the live page surface with it, never the page's CompositionContext or its Android owners.
internal class WindowChrome {
    val pages = mutableStateListOf<MiuixChromeSurface>()
}

@Composable
internal fun rememberWindowChrome(): WindowChrome {
    val root = LocalView.current.rootView
    return remember(root) {
        val id = R.id.miuix_window_chrome
        root.getTag(id) as? WindowChrome ?: WindowChrome().also { root.setTag(id, it) }
    }
}

/** The sampled background is a sibling of text/icons; never blur or capture foreground. */
@Composable
fun MiuixChromeTopBar(surface: MiuixChromeSurface, content: @Composable () -> Unit) {
    val window = rememberWindowChrome()
    DisposableEffect(window, surface) {
        window.pages.add(surface)
        onDispose { window.pages.remove(surface) }
    }
    Box {
        Box(Modifier.matchParentSize().then(surface.topBarModifier))
        ChromeActions(surface, content)
    }
}
