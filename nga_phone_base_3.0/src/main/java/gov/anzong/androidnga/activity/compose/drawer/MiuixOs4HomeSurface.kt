package gov.anzong.androidnga.activity.compose.drawer

import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurfaceApi33
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeBackdropApi33
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem

/** API33 OS4 navigation; shares the library chrome's recording instead of recording twice. */
@RequiresApi(33)
@Composable
internal fun miuixOs4HomeSurface(): MiuixHomeNavigationSurface {
    val backdrop = rememberMiuixChromeBackdropApi33()
    val chrome = rememberMiuixChromeSurfaceApi33(backdrop)
    return remember(backdrop, chrome) {
        MiuixHomeNavigationSurface(
            // One opaque surface recording feeds both the top and bottom background effects.
            chrome = chrome,
            drawsBehindBar = true,
            bottomBar = { selectedId, onSelect ->
                Box(Modifier.fillMaxWidth()) {
                    GlassNavigationBar(
                        items = MIUIX_HOME_NAV_IDS.map { id -> GlassNavigationItem(
                            icon = miuixHomeDestinationIcon(id, id == selectedId),
                            label = miuixHomeCategoryTitle(id),
                            contentDescription = miuixHomeCategoryTitle(id),
                        ) },
                        selectedIndex = MIUIX_HOME_NAV_IDS.indexOf(selectedId).coerceAtLeast(0),
                        onSelect = { index -> MIUIX_HOME_NAV_IDS.getOrNull(index)?.let(onSelect) },
                        backdrop = backdrop,
                    )
                }
            },
        )
    }
}
