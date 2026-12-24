package gov.anzong.androidnga.activity.compose.drawer

import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurfaceApi33
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeBackdropApi33
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Space outside the painted capsule; the official component still owns system insets. */
internal const val MIUIX_OS4_HORIZONTAL_GUTTER_DP = 24f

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
            supportsBottomSearch = true,
            bottomBar = { selectedId, onSearch, onSelect ->
                // rc01 places each tab's semantics inside the vertical content padding.
                val barHeight = maxOf(GlassNavigationBarDefaults.Height, 44.dp + GlassNavigationBarDefaults.ContentPaddingVertical * 2)
                Box(Modifier.fillMaxWidth()) {
                    GlassNavigationBar(
                        height = barHeight,
                        modifier = Modifier.padding(horizontal = MIUIX_OS4_HORIZONTAL_GUTTER_DP.dp)
                            .testTag("miuix_os4_navigation"),
                        items = MIUIX_HOME_NAV_IDS.map { id -> GlassNavigationItem(
                            icon = miuixHomeDestinationIcon(id, id == selectedId),
                            label = miuixHomeCategoryTitle(id),
                            contentDescription = miuixHomeCategoryTitle(id),
                        ) },
                        selectedIndex = MIUIX_HOME_NAV_IDS.indexOf(selectedId).coerceAtLeast(0),
                        onSelect = { index -> MIUIX_HOME_NAV_IDS.getOrNull(index)?.let(onSelect) },
                        backdrop = backdrop,
                        trailingAction = if (onSearch == null) null else {
                            {
                                GlassIconButton(
                                    onClick = onSearch,
                                    modifier = Modifier.testTag("miuix_os4_search"),
                                    backdrop = backdrop,
                                    size = barHeight,
                                    material = GlassNavigationBarDefaults.material(),
                                    stroke = GlassNavigationBarDefaults.stroke(),
                                    shadow = GlassShadows.Float,
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Search,
                                        contentDescription = stringResource(R.string.search),
                                        tint = MiuixTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(GlassNavigationBarDefaults.IconSize),
                                    )
                                }
                            }
                        },
                    )
                }
            },
        )
    }
}
