package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix counterpart of the classic `ScaffoldApp`: the same [TopAppBarData] / FAB inputs drive a
 * [MiuixPage], so Compose screens built on the shared base classes switch shell without
 * duplicating their title, navigation and menu wiring.
 */
@Composable
fun MiuixScaffoldApp(
    topAppBarData: TopAppBarData,
    fabClick: (() -> Unit)? = null,
    largeTitle: Boolean = true,
    content: @Composable (MiuixPageContent) -> Unit,
) {
    MiuixPage(
        title = topAppBarData.title,
        topBarVisible = topAppBarData.visible,
        largeTitle = largeTitle,
        navIcon = if (topAppBarData.showNavigationIcon) {
            when (topAppBarData.navigationIcon) {
                TopAppBarNavigationIcon.Back -> MiuixNavIcon.Back
                TopAppBarNavigationIcon.Menu -> MiuixNavIcon.Menu
            }
        } else MiuixNavIcon.None,
        onNavigationClick = topAppBarData.navigationIconAction,
        actions = {
            topAppBarData.leadingProgressLabel?.let { label ->
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator(
                        color = MiuixTheme.colorScheme.primary, size = 20.dp,
                        modifier = Modifier.semantics { contentDescription = label },
                    )
                }
            }
            MiuixActions(topAppBarData.optionMenuData.orEmpty().map { it.toMiuixAction() })
        },
        floatingActionButton = {
            if (fabClick != null) {
                MiuixAddButton(onClick = fabClick)
            }
        },
        content = content,
    )
}

/** The HyperOS round primary "add" button used for compose/post entry points. */
@Composable
fun MiuixAddButton(onClick: () -> Unit, contentDescription: String = "Add") {
    MiuixControlFab(onClick = onClick) {
        Icon(
            imageVector = NgaSymbolIcons.Add,
            contentDescription = contentDescription,
            tint = miuixFabIconColor,
        )
    }
}

/**
 * Slides a Miuix FAB out of and back into the page instead of removing it: the same
 * `translationY(height + fab_margin)` move and 300ms Material easing the classic
 * `ScrollAwareFabBehavior` performs. Callers decide whether the action exists at all; this only
 * animates the presentation of an action that is already there.
 */
@Composable
fun MiuixSlidingFabVisibility(
    visible: Boolean,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val bottomMarginPx = with(LocalDensity.current) { FAB_MARGIN.roundToPx() }
    val spec = tween<IntOffset>(durationMillis = FAB_SLIDE_MILLIS, easing = FastOutSlowInEasing)
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(animationSpec = spec) { fullHeight -> fullHeight + bottomMarginPx },
        exit = slideOutVertically(animationSpec = spec) { fullHeight -> fullHeight + bottomMarginPx },
        content = content,
    )
}

/** `@dimen/fab_margin` of the classic FAB layouts. */
private val FAB_MARGIN = 16.dp

private const val FAB_SLIDE_MILLIS = 300

fun OptionMenuData.toMiuixAction(): MiuixAction = MiuixAction(
    title = title.orEmpty(),
    iconRes = icon,
    alwaysShow = type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
    onClick = action,
)
