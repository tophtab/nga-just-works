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
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeBackdropApi33
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurfaceApi33
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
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

private data class MiuixHomeDestination(
    val id: String,
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

/** API33 glass hosts share one opaque recording and one trailing search action. */
@RequiresApi(33)
@Composable
private fun miuixGlassHomeSurface(liquid: Boolean): MiuixHomeNavigationSurface {
    val backdrop = rememberMiuixChromeBackdropApi33()
    val chrome = rememberMiuixChromeSurfaceApi33(backdrop)
    val destinations = MIUIX_HOME_NAV_IDS.map { id ->
        MiuixHomeDestination(id, miuixHomeCategoryTitle(id), miuixHomeDestinationIcon(id, false))
    }
    return remember(backdrop, chrome, liquid, destinations) {
        MiuixHomeNavigationSurface(
            chrome = chrome,
            drawsBehindBar = true,
            supportsBottomSearch = true,
            bottomBar = { selectedId, onSearch, onSelect ->
                val selectedIndex = destinations.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
                val barHeight = maxOf(
                    GlassNavigationBarDefaults.Height,
                    44.dp + GlassNavigationBarDefaults.ContentPaddingVertical * 2,
                )
                val trailing: (@Composable () -> Unit)? = onSearch?.let { search ->
                    {
                        GlassIconButton(
                            onClick = search,
                            modifier = Modifier.testTag(if (liquid) "miuix_liquid_search" else "miuix_os4_search"),
                            backdrop = backdrop,
                            size = if (liquid) 64.dp else barHeight,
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
                }
                if (liquid) {
                    MiuixLiquidNavigationBar(
                        items = destinations.map {
                            NavigationItem(
                                label = it.title,
                                icon = miuixHomeDestinationIcon(it.id, it.id == selectedId),
                            )
                        },
                        selectedIndex = selectedIndex,
                        onSelect = { index -> destinations.getOrNull(index)?.id?.let(onSelect) },
                        backdrop = backdrop,
                        trailingAction = trailing,
                        modifier = Modifier.testTag("miuix_liquid_navigation"),
                    )
                } else {
                    Box(Modifier.fillMaxWidth()) {
                        GlassNavigationBar(
                            height = barHeight,
                            modifier = Modifier
                                .padding(horizontal = MIUIX_OS4_HORIZONTAL_GUTTER_DP.dp)
                                .testTag("miuix_os4_navigation"),
                            items = destinations.map { item ->
                                GlassNavigationItem(
                                    icon = miuixHomeDestinationIcon(item.id, item.id == selectedId),
                                    label = item.title,
                                    contentDescription = item.title,
                                )
                            },
                            selectedIndex = selectedIndex,
                            onSelect = { index -> destinations.getOrNull(index)?.id?.let(onSelect) },
                            backdrop = backdrop,
                            trailingAction = trailing,
                        )
                    }
                }
            },
        )
    }
}

@RequiresApi(33)
@Composable
internal fun miuixOs4HomeSurface(): MiuixHomeNavigationSurface = miuixGlassHomeSurface(liquid = false)

@RequiresApi(33)
@Composable
internal fun miuixLiquidHomeSurface(): MiuixHomeNavigationSurface = miuixGlassHomeSurface(liquid = true)
