package gov.anzong.androidnga.activity.compose.drawer

import android.os.Build
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeSurface
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface

/** Keeps API33 blur types out of the baseline home and classic navigation paths. */
internal class MiuixHomeNavigationSurface(
    val chrome: MiuixChromeSurface,
    val drawsBehindBar: Boolean = false,
    val supportsBottomSearch: Boolean = false,
    val bottomBar: @Composable (String, (() -> Unit)?, (String) -> Unit) -> Unit,
) {
    val contentModifier: Modifier get() = chrome.contentModifier
}

@Composable
internal fun miuixHomeNavigationSurface(
    style: String,
    swipePager: PagerState? = null,
): MiuixHomeNavigationSurface {
    if (style == "os4" && Build.VERSION.SDK_INT >= 33) return miuixOs4HomeSurface()
    if (style == "liquid" && Build.VERSION.SDK_INT >= 33) return miuixLiquidHomeSurface(swipePager)
    val supportedStyle = MiuixHomeNavigationPolicy.platformStyle(style, Build.VERSION.SDK_INT)
    val chrome = rememberMiuixChromeSurface()
    return remember(supportedStyle, chrome) {
        MiuixHomeNavigationSurface(chrome, drawsBehindBar = supportedStyle == "floating", bottomBar = { selected, _, onSelect ->
            MiuixHomeBottomNavigation(selected, supportedStyle, onSelect)
        })
    }
}
