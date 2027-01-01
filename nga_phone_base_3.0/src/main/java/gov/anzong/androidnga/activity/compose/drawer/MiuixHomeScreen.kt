package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeSurface
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeTopBar
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.windowInsetsPadding

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos


import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.justwen.androidnga.ui.compose.miuix.MiuixAction
import com.justwen.androidnga.ui.compose.miuix.MiuixActions
import com.justwen.androidnga.ui.compose.miuix.MiuixHorizontalPager
import com.justwen.androidnga.ui.compose.miuix.MiuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.glassButtonsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import gov.anzong.androidnga.activity.compose.board.ForumBoardContent
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.activity.compose.board.MiuixForumBoardCategories
import gov.anzong.androidnga.ui.TabletSplit

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar

import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Scrollable bodies reserve this inside contentPadding, never by shrinking the viewport. */
internal val LocalMiuixHomeContentTopPadding = staticCompositionLocalOf { 0.dp }

/** Minimum title clearance inside the window's horizontal safe area. */
private val MIUIX_HOME_TITLE_START_PADDING = 24.dp

/** Fixed three destinations share one host across phone/rail/style changes. */
@Composable
internal fun MiuixHomeScreen(
    forumBoardViewModel: ForumBoardViewModel,
    onNotifications: () -> Unit,
    onLogin: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onProfileLink: (MiuixProfileLink) -> Unit,
    notificationCount: Int = 0,
) {
    NgaMiuixTheme {
        val config by MiuixHomeNavigationRepository.config.collectAsState()
        val ids = MIUIX_HOME_NAV_IDS
        var selectedId by rememberSaveable { mutableStateOf("bookmark") }
        // Only the stable destination is saved. Restoring a second independent
        // Pager offset during an interrupted transition can display the wrong page.
        val pager = remember { PagerState(ids.indexOf(selectedId).coerceAtLeast(0), 0f) { 3 } }
        var navigationTicket by remember { mutableStateOf(0L) }
        var navigationPending by remember { mutableStateOf(false) }

        var navigationJob by remember { mutableStateOf<Job?>(null) }
        var favoriteReordering by remember { mutableStateOf(false) }
        val pagerDragged by pager.interactionSource.collectIsDraggedAsState()
        val crossAxis = miuixPagerGesture == MiuixPagerGesture.CrossAxis
        val profileActive by remember(crossAxis) {
            derivedStateOf {
                // The library takeover uses PagerState.scroll, not the native drag interaction source.
                val dragging = pagerDragged || (crossAxis && pager.isScrollInProgress)
                MiuixHomeNavigationPolicy.profileActive(
                    selectedId, navigationPending, dragging,
                    pager.currentPage, pager.settledPage, pager.currentPageOffsetFraction,
                )
            }
        }
        val scope = rememberCoroutineScope()
        val select: (String) -> Unit = { id ->
            val index = ids.indexOf(id)
            if (index >= 0 && !favoriteReordering) {
                val ticket = ++navigationTicket
                navigationPending = true
                selectedId = id
                navigationJob?.cancel()
                // Keep the baseline Pager animation; only the latest user intent owns it.
                navigationJob = scope.launch {
                    try { pager.animateScrollToPage(index) }
                    finally { if (ticket == navigationTicket) navigationPending = false }
                }
            }
        }

        // Click animation owns selection until it finishes or an actual finger drag takes over.
        // Also observe pending=false: a cancelled click can settle without a new page value.
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage to navigationPending }.collect { (page, pending) ->
                if (!pending) selectedId = ids[page]
            }
        }
        fun takeOverNavigation() {
            ++navigationTicket
            navigationJob?.cancel()
            navigationJob = null
            navigationPending = false
            selectedId = ids[pager.currentPage]
        }
        LaunchedEffect(pager) {
            pager.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) takeOverNavigation()
            }
        }

        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        val tablet = remember(context, configuration) { TabletSplit.isTabletDevice(context) }
        // First draw just the restored destination. Advance one radius per pair of idle
        // frames so the neighbour has a draw of its own before the far tab is composed.
        // Never block actual page selection, recreate a visited tab or delay its cache lookup.
        var beyondViewportPageCount by remember(pager) { mutableIntStateOf(0) }
        LaunchedEffect(pager) {
            var idleFrames = 0
            while (beyondViewportPageCount < ids.lastIndex) {
                withFrameNanos { }
                if (pager.isScrollInProgress || navigationPending || favoriteReordering) {
                    idleFrames = 0
                } else if (++idleFrames == 2) {
                    beyondViewportPageCount++
                    idleFrames = 0
                }
            }
        }
        // Direct taps keep the lens animation. A gesture owns the lens through the pager's fling.
        val navigationSurface = miuixHomeNavigationSurface(
            config.style,
            swipePager = pager.takeIf { config.style == "liquid" && !navigationPending && it.isScrollInProgress },
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val persistentRail = MiuixHomeNavigationPolicy.rail(tablet, maxWidth.value, MIUIX_HOME_RAIL_WIDTH_DP)
            val bottomSearch = !persistentRail && navigationSurface.supportsBottomSearch
            val homeActions = remember(bottomSearch, onSearch, onSettings) {
                miuixHomeActions(bottomSearch, onSearch, onSettings)
            }
            val notificationActions = remember(notificationCount, onNotifications) {
                listOf(MiuixAction("最近被喷", icon = MiuixNotificationBell,
                    alwaysShow = true, badgeCount = notificationCount, onClick = onNotifications))
            }
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MiuixTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    MiuixHomeTopBar(miuixHomeCategoryTitle(selectedId), navigationSurface.chrome, tablet, notificationActions, homeActions)
                },
                bottomBar = {
                    if (!persistentRail) navigationSurface.bottomBar(selectedId, if (bottomSearch) onSearch else null, select)
                },
            ) { padding ->
                val behindBar = !persistentRail && navigationSurface.drawsBehindBar
                val listBottomPadding = if (behindBar) padding.calculateBottomPadding() else 0.dp
                // Floating/OS4 capsules overlay the page. Keep content behind their
                // transparent margins and put last-item clearance inside each list.
                val direction = LocalLayoutDirection.current
                Row(Modifier.fillMaxSize().then(navigationSurface.contentModifier).padding(PaddingValues(
                    start = padding.calculateStartPadding(direction),
                    end = padding.calculateEndPadding(direction),
                    bottom = if (behindBar) 0.dp else padding.calculateBottomPadding(),
                ))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                    Box(Modifier.width(if (persistentRail) MIUIX_HOME_RAIL_WIDTH_DP.dp else 0.dp).fillMaxHeight()
                        .padding(top = padding.calculateTopPadding())) {
                        if (persistentRail) MiuixHomeCategoryRail(selectedId, header = {}, onSelect = select)
                    }
                    CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides padding.calculateTopPadding()) {
                    MiuixHorizontalPager(
                        state = pager,
                        modifier = Modifier.weight(1f).fillMaxHeight().semantics {
                            this[MiuixHomePagerObservationKey] = {
                                MiuixHomePagerObservation(
                                    selectedId = selectedId,
                                    currentId = ids[pager.currentPage],
                                    settledId = ids[pager.settledPage],
                                    offsetFraction = pager.currentPageOffsetFraction,
                                    isScrollInProgress = pager.isScrollInProgress,
                                    navigationPending = navigationPending,
                                )
                            }
                        },
                        key = { page -> ids[page] },
                        // Removing the cross-axis handler on long press cancels the child's pointer
                        // stream. Keep it attached: the grid consumes drag moves before the pager.
                        userScrollEnabled = crossAxis || !favoriteReordering,
                        onCrossAxisSwipeStarted = ::takeOverNavigation,
                        // Warm the profile after first draw; only the settled tab accepts actions.
                        beyondViewportPageCount = beyondViewportPageCount,
                    ) { page ->
                        when (ids[page]) {
                            "bookmark" -> {
                                val boards by forumBoardViewModel.boardLiveData.collectAsState()
                                val bookmark = boards.indexOfFirst { it.id == "bookmark" }
                                if (bookmark >= 0) ForumBoardContent(bookmark, forumBoardViewModel,
                                    includeSystemBottomInset = persistentRail,
                                    contentBottomPadding = listBottomPadding,
                                    onReorderActiveChanged = { favoriteReordering = it })
                            }
                            "all" -> MiuixAllBoardsPage(forumBoardViewModel, persistentRail, listBottomPadding)
                            "profile" -> MiuixMyProfileScreen(
                                modifier = Modifier.fillMaxSize(),
                                active = profileActive,
                                contentBottomPadding = listBottomPadding,
                                onLogin = onLogin,
                                onProfileLink = onProfileLink,
                                profileStyle = config.profileStyle,
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

internal fun miuixHomeActions(bottomSearch: Boolean, onSearch: () -> Unit, onSettings: () -> Unit) = buildList {
    if (!bottomSearch) add(MiuixAction("搜索", icon = NgaSymbolIcons.Search, alwaysShow = true, onClick = onSearch))
    add(MiuixAction("设置", icon = NgaSymbolIcons.Settings, alwaysShow = true, badgeCount = 0, onClick = onSettings))
}

/** The title slot only takes the space left by the two action groups. */
@Composable
internal fun MiuixHomeTopBar(
    title: String,
    chrome: MiuixChromeSurface,
    tablet: Boolean,
    notifications: List<MiuixAction>,
    actions: List<MiuixAction>,
) {
    MiuixChromeTopBar(chrome) {
        SmallTopAppBar(
            title = title,
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            defaultWindowInsetsPadding = false,
            titlePadding = MIUIX_HOME_TITLE_START_PADDING,
            navigationIconPadding = MiuixCardHorizontalMargin,
            navigationIcon = { Row { MiuixActions(notifications) } },
            color = chrome.topBarColor,
            actionIconPadding = MiuixCardHorizontalMargin,
            actions = {
                val gap = when {
                    !glassButtonsEnabled -> 0.dp
                    tablet -> 12.dp
                    else -> 8.dp
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    MiuixActions(actions)
                }
            },
        )
    }
}

@Composable
private fun MiuixAllBoardsPage(viewModel: ForumBoardViewModel, includeSystemBottomInset: Boolean, contentBottomPadding: Dp) {
    // Keep category ownership in the board page so its pager can sample exactly the
    // grid body beneath the header. The root/home title and destination pager are untouched.
    MiuixForumBoardCategories(viewModel, includeSystemBottomInset, contentBottomPadding)
}
