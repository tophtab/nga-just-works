package com.justwen.androidnga.ui.compose.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.FabPosition
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Navigation affordance shown at the start of a Miuix top app bar. */
enum class MiuixNavIcon { None, Back, Menu }

/**
 * What [MiuixPage] hands to its content: the Scaffold padding and the page scroll wiring.
 *
 * Miuix 0.8.8 ships Java 21 bytecode while the project's kapt/javac run on JDK 17, so Kotlin
 * declarations in kapt modules must not mention Miuix types in their signatures. Pages pass
 * this lib-owned type around instead of Miuix's ScrollBehavior.
 */
@Stable
class MiuixPageContent internal constructor(
    val padding: PaddingValues,
    internal val scrollBehavior: ScrollBehavior,
) {
    /** For the page's main vertical scroller: overscroll, end haptic and the collapsing title. */
    val scrollModifier: Modifier
        get() = Modifier.miuixPageScroll(scrollBehavior)
}

/**
 * Standard Miuix page: Scaffold with a collapsing large-title [TopAppBar] (or a
 * [SmallTopAppBar] when [largeTitle] is false), wired to the content's nested scroll through
 * [MiuixPageContent.scrollModifier].
 */
@Composable
fun MiuixPage(
    title: String,
    modifier: Modifier = Modifier,
    largeTitle: Boolean = true,
    /** Increase only this page's expanded/collapsed app-bar title roles by 2sp. */
    enlargeTitle: Boolean = false,
    navIcon: MiuixNavIcon = MiuixNavIcon.Back,
    onNavigationClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    bottomBar: @Composable () -> Unit = {},
    topBarExtra: (@Composable () -> Unit)? = null,
    /** Tap on the top app bar title, like the classic toolbar title click. */
    onTitleClick: (() -> Unit)? = null,
    /** False for native WebView bodies; keep their renderer out of backdrop replay. */
    captureContentForBlur: Boolean = true,
    topBarBlur: MiuixTopBarBlur = MiuixTopBarBlur.Standard,
    topBarVisible: Boolean = true,
    content: @Composable (page: MiuixPageContent) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val chrome = rememberMiuixChromeSurface(captureContent = captureContentForBlur && topBarVisible, topBarBlur = topBarBlur)
    val baseTitleStyles = MiuixTheme.textStyles
    val titleStyles = remember(enlargeTitle, baseTitleStyles) {
        if (enlargeTitle) mainSettingsTitleTextStyles(baseTitleStyles) else baseTitleStyles
    }
    Scaffold(
        modifier = modifier,
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = bar@{
            if (!topBarVisible) return@bar
            val navigation: @Composable () -> Unit = {
                if (navIcon != MiuixNavIcon.None && onNavigationClick != null) {
                    MiuixNavigationIcon(navIcon, onNavigationClick)
                }
            }
            MiuixChromeTopBar(chrome) {
              Column {
                // The bar consumes taps on its empty area, so title taps are observed on the
                // initial pass without consuming them; navigation and action buttons keep theirs.
                val titleTap = if (onTitleClick == null) Modifier else Modifier.titleTap(onTitleClick)
                if (largeTitle) {
                    MiuixTheme(textStyles = titleStyles) {
                        TopAppBar(
                            title = title,
                            color = chrome.topBarColor,
                            modifier = titleTap,
                            scrollBehavior = scrollBehavior,
                            navigationIcon = navigation,
                            actions = actions,
                            navigationIconPadding = MiuixCardHorizontalMargin,
                            actionIconPadding = MiuixCardHorizontalMargin,
                        )
                    }
                } else {
                    MiuixTheme(textStyles = titleStyles) {
                        SmallTopAppBar(
                            title = title,
                            color = chrome.topBarColor,
                            modifier = titleTap,
                            scrollBehavior = scrollBehavior,
                            navigationIcon = navigation,
                            actions = actions,
                            navigationIconPadding = MiuixCardHorizontalMargin,
                            actionIconPadding = MiuixCardHorizontalMargin,
                        )
                    }
                }
                if (topBarExtra != null) BoardTabBlurSurface(chrome, topBarExtra)
              }
            }
        },
        floatingActionButton = { ChromeActions(chrome, floatingActionButton) },
        floatingActionButtonPosition = floatingActionButtonPosition,
        bottomBar = bottomBar,
    ) { padding ->
        // Miuix top app bars pad the display cutout and side navigation bars horizontally; the
        // page body takes the same insets so cards line up with the title in landscape.
        Box(
            Modifier.fillMaxSize().then(chrome.contentModifier).windowInsetsPadding(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
            ),
        ) {
            // padding is Scaffold's single state-backed PaddingValues; keeping one page object
            // per (padding, behavior) avoids handing a new instance to the body on every frame
            // of the collapsing top bar, so unrelated body content can skip recomposition.
            val page = remember(padding, scrollBehavior) { MiuixPageContent(padding, scrollBehavior) }
            CompositionLocalProvider(LocalMenuChrome provides chrome) { content(page) }
        }
    }
}

internal fun mainSettingsTitleTextStyles(base: TextStyles): TextStyles = base.copy(
    title1 = base.title1.copy(fontSize = (base.title1.fontSize.value + 2f).sp),
    title3 = base.title3.copy(fontSize = (base.title3.fontSize.value + 2f).sp),
)

/**
 * Reports a tap on the top bar that no child button consumed (title or empty bar area), the
 * Miuix equivalent of the classic toolbar title click.
 */
private fun Modifier.titleTap(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        // Final pass: children (navigation/action buttons) have already seen the event and
        // consumed it if it was theirs.
        val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Final)
        val up = waitForUpOrCancellation(pass = PointerEventPass.Final)
        if (up != null && !down.isConsumed) onTap()
    }
}

/** The host owns the start gutter; custom rows must supply it just like official top bars. */
@Composable
fun MiuixNavigationIcon(navIcon: MiuixNavIcon, onClick: () -> Unit) {
    val layoutDirection = LocalLayoutDirection.current
    MiuixControlIconButton(
        minWidth = 44.dp,
        minHeight = 44.dp,
        onClick = onClick,
    ) {
        Icon(
            modifier = Modifier.graphicsLayer {
                if (navIcon == MiuixNavIcon.Back && layoutDirection == LayoutDirection.Rtl) scaleX = -1f
            },
            imageVector = if (navIcon == MiuixNavIcon.Menu) NgaMiuixIcons.Menu else NgaSymbolIcons.Back,
            contentDescription = if (navIcon == MiuixNavIcon.Menu) "打开侧边栏" else "返回",
            tint = MiuixTheme.colorScheme.onBackground,
        )
    }
}

/**
 * Scroll modifiers every Miuix page list uses: end-of-list haptic and the collapsing top app bar
 * connection, as in the Miuix example pages. The HyperOS overscroll itself comes from
 * MiuixTheme's LocalOverscrollFactory, so adding overScrollVertical() here would stack it twice.
 */
internal fun Modifier.miuixPageScroll(scrollBehavior: ScrollBehavior?): Modifier = this
    .scrollEndHaptic()
    .then(if (scrollBehavior != null) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier)
    .fillMaxHeight()

/**
 * Content padding for a scrolling list placed in [MiuixPage]: the Scaffold top padding plus the
 * navigation bar so the last item clears gesture/button navigation.
 */
@Composable
fun miuixListPadding(padding: PaddingValues, extraBottom: Dp = 12.dp): PaddingValues {
    val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return PaddingValues(
        top = padding.calculateTopPadding(),
        bottom = maxOf(padding.calculateBottomPadding(), navigation) + extraBottom,
    )
}

/** Fills the page below the top app bar; for non-list content such as WebView or pagers. */
@Composable
fun MiuixPageBox(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(top = padding.calculateTopPadding()),
    ) {
        content()
    }
}
