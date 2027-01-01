package gov.anzong.androidnga.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicEmptyView
import com.justwen.androidnga.ui.compose.classic.ClassicFab
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.longPressRepeatable
import com.justwen.androidnga.ui.compose.classic.rememberClassicCollapsibleTopBarState
import com.justwen.androidnga.ui.compose.miuix.MiuixControlFab as MiuixFab
import com.justwen.androidnga.ui.compose.miuix.MiuixGlassRepeatFab
import com.justwen.androidnga.ui.compose.miuix.MiuixHorizontalPager
import com.justwen.androidnga.ui.compose.miuix.glassButtonsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixFabIconColor
import gov.anzong.androidnga.base.util.ToastUtils
import com.justwen.androidnga.ui.compose.classic.ClassicLoadingView
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowDropdownMenu
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowIconButton
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowMenuItem
import com.justwen.androidnga.ui.compose.classic.ClassicPullRefreshBox
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTabBar
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.toOpaqueIconBitmap
import com.justwen.androidnga.ui.compose.expressive.READER_PAGINATION_VISIBLE_SLOTS
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixPullToRefresh
import com.justwen.androidnga.ui.compose.miuix.MiuixSlidingFabVisibility
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.performHostMenuItem
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixReaderPageTabs
import gov.anzong.androidnga.ui.miuix.ReaderPaginationSelection
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import gov.anzong.androidnga.ui.reader.body.LocalReaderPreviews
import gov.anzong.androidnga.ui.reader.body.ReaderPreviews
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import sp.phone.common.PhoneConfiguration
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.view.rememberLoadingTip
import top.yukonga.miuix.kmp.basic.FloatingActionButtonDefaults as MiuixFabDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private const val FAB_LONG_PRESS_REPEAT_MS = 5_000L

private val LocalArticleHostActivity = staticCompositionLocalOf<Activity?> { null }

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

internal val EmptyAuthorLocationsFlow: StateFlow<Map<Int, Map<Int, String>>> = MutableStateFlow(emptyMap())

// The pager collects once. Each visible header observes just its own page and author,
// without starting and cancelling a new coroutine as each floor enters or leaves the list.
@Composable
private fun rememberAuthorLocation(
    locations: State<Map<Int, Map<Int, String>>>,
    pageNumber: Int,
    floor: ArticleFloorItem,
): String? {
    val authorId = floor.row.authorid
    if (floor.isAnonymous || authorId <= 0) return null
    val location by remember(locations, pageNumber, authorId) {
        derivedStateOf(structuralEqualityPolicy()) { locations.value[pageNumber]?.get(authorId) }
    }
    return location
}

fun articleReaderComposeView(
    context: Context,
    activity: Activity,
    stateFlow: StateFlow<ArticleReaderUiState>,
    authorLocationsFlow: StateFlow<Map<Int, Map<Int, String>>> = EmptyAuthorLocationsFlow,
    currentUserIdProvider: () -> String?,
    callbacks: ArticleReaderCallbacks,
): ComposeView = ComposeView(context).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        val uiState by stateFlow.collectAsState()
        // Observe bookmark changes at the overflow actions without recreating the body callbacks.
        val bookmark by rememberUpdatedState(uiState.bookmark)
        val readerCallbacks = remember(callbacks) { callbacks.copy(bookmarkState = { bookmark }) }
        CompositionLocalProvider(LocalArticleHostActivity provides activity) {
            ArticleReaderScreen(
                uiState = uiState,
                isDark = uiState.isDark,
                currentUserId = currentUserIdProvider(),
                callbacks = readerCallbacks,
                authorLocationsFlow = authorLocationsFlow,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleReaderScreen(
    uiState: ArticleReaderUiState,
    isDark: Boolean,
    currentUserId: String?,
    callbacks: ArticleReaderCallbacks,
    modifier: Modifier = Modifier,
    authorLocationsFlow: StateFlow<Map<Int, Map<Int, String>>> = EmptyAuthorLocationsFlow,
) {
    val activity = LocalArticleHostActivity.current ?: LocalContext.current.findActivityOrNull()
    val lifecycleOwner = LocalLifecycleOwner.current
    val pageNumbers = uiState.resolvedPageNumbers
    val pageCount = pageNumbers.size.coerceAtLeast(1)
    val selectedIndex = pageNumbers.indexOf(uiState.currentPage).coerceIn(0, pageCount - 1)
    val pagerState = rememberPagerState(selectedIndex) { pageCount }
    var scrollToTopTrigger by remember { mutableIntStateOf(0) }
    var fabVisible by remember { mutableStateOf(true) }
    var hideFabOnScroll by remember { mutableStateOf(PhoneConfiguration.getInstance().isHidePostReplyOnScroll()) }
    var showAttachments by remember { mutableStateOf(PhoneConfiguration.getInstance().showPostAttachments) }
    var useSolidBg by remember { mutableStateOf(PhoneConfiguration.getInstance().useSolidColorBackground()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val config = PhoneConfiguration.getInstance()
                val hide = config.isHidePostReplyOnScroll()
                hideFabOnScroll = hide
                if (!hide) fabVisible = true
                showAttachments = config.showPostAttachments
                useSolidBg = config.useSolidColorBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val fabScrollConnection = remember(hideFabOnScroll) {
        createFabVisibilityScrollConnection(hideFabOnScroll) { fabVisible = it }
    }
    LaunchedEffect(uiState.currentPage, uiState.quoteReturnAnchors) { fabVisible = true }

    if (uiState.isMiuixStyle) {
        NgaMiuixTheme {
            val menu = rememberHostOptionsMenu(activity)
            val tokens = rememberMiuixPostBodyTokens(
                fontSizeSp = uiState.fontSizeSp,
                isDark = isDark,
                emoticonSizeDp = uiState.emoticonSizePx,
                avatarSizePx = uiState.avatarSizePx,
            )
            val showPageTabs = !uiState.isSingleReplyMode && pageCount > 1
            // Disable capture before a jump starts, including the interval between a tab click
            // and Pager's first layout. Observe the predicate, not the per-frame drag offset.
            val pageLabels = remember(pageNumbers) { pageNumbers.map(Int::toString) }
            val pageTap = remember(uiState.tid, pageNumbers) { mutableStateOf<Int?>(null) }
            val videoHosts = remember(pagerState) { mutableIntStateOf(0) }
            val changingPage by remember(pagerState, pageTap, selectedIndex) {
                derivedStateOf {
                    pageTap.value != null || pagerState.isScrollInProgress ||
                        pagerState.currentPage != selectedIndex || pagerState.settledPage != selectedIndex ||
                        pagerState.currentPageOffsetFraction != 0f
                }
            }
            val safe = videoHosts.intValue == 0 && canSampleReaderPages(
                uiState.pages, pageNumbers, selectedIndex, changingPage,
            )
            // Stop immediately. Resume only after the previous surface has had a frame to detach.
            var captureReady by remember { mutableStateOf(safe) }
            LaunchedEffect(safe) {
                if (safe && !captureReady) {
                    withFrameNanos { }
                    withFrameNanos { }
                }
                captureReady = safe
            }
            val canCapturePageContent = safe && captureReady
            var pagination by remember(uiState.tid) {
                mutableStateOf(ReaderPaginationSelection(pages = pageLabels, selected = selectedIndex))
            }
            LaunchedEffect(uiState.tid, pageLabels, selectedIndex) {
                pagination = pagination.followReader(pageLabels, selectedIndex)
            }

            MiuixPage(
                title = uiState.title, modifier = modifier, largeTitle = false,
                navIcon = MiuixNavIcon.Back, onNavigationClick = callbacks.onBack,
                actions = { MiuixHostMenuActions(activity, menu, onOverflowOpen = callbacks.onOverflowOpen) },
                onTitleClick = callbacks.onTitleClick, captureContentForBlur = canCapturePageContent,
                topBarExtra = {
                    if (showPageTabs) {
                        MiuixReaderPageTabs(
                            selection = pagination,
                            pagerState = pagerState,
                            onTabSelected = { index ->
                                if (index in 0 until pageCount) {
                                    if (index == selectedIndex) scrollToTopTrigger++
                                    else {
                                        pagination = pagination.selectFromUser(index)
                                        pageTap.value = pageNumbers[index]
                                        callbacks.onPageSelected(pageNumbers[index])
                                    }
                                }
                            },
                        )
                    }
                },
                floatingActionButton = {
                    if (!uiState.isCacheMode && !uiState.isSingleReplyMode) {
                        MiuixSlidingFabVisibility(fabVisible) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.End) {
                                if (uiState.canReturnFromQuote) {
                                    MiuixFab(onClick = callbacks.onReturnFromQuote) {
                                        MiuixIcon(NgaSymbolIcons.Back, stringResource(R.string.reader_return_from_quote), tint = miuixFabIconColor)
                                    }
                                }
                                MiuixReaderReplyFab(callbacks.onReplyTopic) { callbacks.onRefreshPage(uiState.currentPage) }
                            }
                        }
                    }
                },
            ) { page ->
                ArticleReaderPagerContent(
                    uiState = uiState,
                    authorLocationsFlow = authorLocationsFlow,
                    tokens = tokens,
                    currentUserId = currentUserId,
                    scrollToTopTrigger = scrollToTopTrigger,
                    callbacks = callbacks,
                    miuixPage = page,
                    showAttachments = showAttachments,
                    useSolidBg = useSolidBg,
                    pageListStates = null,
                    pagerState = pagerState,
                    miuixPageTap = pageTap,
                    videoHosts = videoHosts,
                    modifier = Modifier.fillMaxSize().nestedScroll(fabScrollConnection),
                )
            }
        }
    } else {
        ClassicTheme(darkTheme = isDark) {
            val colors = LocalClassicColors.current
            val expressive = isExpressiveComposition
            val canvasColor = if (expressive) colors.windowBackground else colors.rowPrimary
            ClassicSystemBarsEffect(
                statusBarColor = colors.primaryDark,
                navigationBarColor = canvasColor,
                darkTheme = isDark,
            )
            val tokens = rememberClassicPostBodyTokens(
                fontSizeSp = uiState.fontSizeSp,
                isDark = isDark,
                emoticonSizeDp = uiState.emoticonSizePx,
                avatarSizePx = uiState.avatarSizePx,
            )
            val topBarHeightPx = with(LocalDensity.current) { ClassicDimens.toolbarHeight.toPx() }
            val allowCollapse = !uiState.isSingleReplyMode
            val pageListStates = remember { mutableMapOf<Int, LazyListState>() }
            val currentPageState by rememberUpdatedState(uiState.currentPage)
            val currentPageBody by rememberUpdatedState(uiState.pages[uiState.currentPage])
            val topBarState = rememberClassicCollapsibleTopBarState(
                maxCollapsePx = topBarHeightPx,
                enabled = allowCollapse,
                enterAlways = expressive,
                consumePreScroll = true,
                canCollapse = {
                    val hasFloors = (currentPageBody as? ArticlePageState.Content)?.floors?.isNotEmpty() == true
                    hasFloors && pageListStates[currentPageState].canCollapseTopBar(topBarHeightPx)
                },
                distanceToTopPx = { pageListStates[currentPageState].distanceToTopPx() },
                onScrollDelta = { consumedY, source ->
                    if (hideFabOnScroll && source == NestedScrollSource.UserInput) {
                        if (consumedY < -6f) fabVisible = false else if (consumedY > 6f) fabVisible = true
                    }
                },
            )
            LaunchedEffect(allowCollapse) { if (!allowCollapse) topBarState.reset() }
            val pageTabTitles = remember(pageNumbers) { pageNumbers.map(Int::toString) }

            Scaffold(
                modifier = modifier,
                containerColor = canvasColor,
                contentWindowInsets = WindowInsets(0),
                floatingActionButton = {
                    if (!uiState.isCacheMode && !uiState.isSingleReplyMode) {
                        AnimatedVisibility(
                            visible = fabVisible,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut(),
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.End) {
                                if (uiState.canReturnFromQuote) {
                                    ClassicFab(onClick = callbacks.onReturnFromQuote) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            stringResource(R.string.reader_return_from_quote),
                                            tint = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                ClassicFab(
                                    onClick = callbacks.onReplyTopic,
                                    onLongPressRepeat = { callbacks.onRefreshPage(uiState.currentPage) },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.btn_ic_create),
                                        contentDescription = "回复",
                                        tint = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.primaryDark)
                            .statusBarsPadding(),
                    )
                    Layout(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds(),
                        content = {
                            ArticleReaderPagerContent(
                                uiState = uiState,
                                authorLocationsFlow = authorLocationsFlow,
                                tokens = tokens,
                                currentUserId = currentUserId,
                                scrollToTopTrigger = scrollToTopTrigger,
                                callbacks = callbacks,
                                miuixPage = null,
                                showAttachments = showAttachments,
                                useSolidBg = useSolidBg,
                                pageListStates = pageListStates,
                                pagerState = pagerState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(topBarState.nestedScrollConnection),
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.toolbarBackground,
                                shadowElevation = if (expressive) 0.dp else ClassicDimens.toolbarElevation,
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    ClassicArticleTopAppBar(activity, uiState.title, callbacks.onBack, callbacks.onTitleClick, callbacks.onOverflowOpen)
                                    if (!uiState.isSingleReplyMode) {
                                        ClassicTabBar(
                                            tabs = pageTabTitles,
                                            selectedIndex = selectedIndex,
                                            onSelectTab = { index ->
                                                val pageNum = pageNumbers.getOrElse(index) { index + 1 }
                                                if (index == selectedIndex) {
                                                    topBarState.animateExpand()
                                                    scrollToTopTrigger++
                                                } else {
                                                    callbacks.onPageSelected(pageNum)
                                                }
                                            },
                                            onSelectedTabLongPressRepeat = {
                                                callbacks.onRefreshPage(uiState.currentPage)
                                            },
                                            shadowElevation = 0.dp,
                                            pagerPositionProvider = {
                                                pagerState.currentPage + pagerState.currentPageOffsetFraction
                                            },
                                            compactPagination = true,
                                        )
                                    }
                                }
                            }
                        },
                    ) { measurables, constraints ->
                        val headerPlaceable = measurables[1].measure(constraints.copy(minHeight = 0))
                        val collapsiblePx = if (allowCollapse) topBarHeightPx.roundToInt() else 0
                        val pinnedHeaderHeightPx = (headerPlaceable.height - collapsiblePx).coerceAtLeast(0)
                        val contentHeight = (constraints.maxHeight - pinnedHeaderHeightPx).coerceAtLeast(0)
                        val contentPlaceable = measurables[0].measure(
                            constraints.copy(minHeight = contentHeight, maxHeight = contentHeight),
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val offsetY = topBarState.offsetPx.roundToInt()
                            contentPlaceable.placeRelative(0, headerPlaceable.height + offsetY)
                            headerPlaceable.placeRelative(0, offsetY)
                        }
                    }
                }
            }
        }
    }
}

// When the pager is idle, cached models outside the visible page and its two neighbours
// cannot draw into the backdrop. Neighbours are slots: offline page numbers can be sparse.
internal fun canSampleReaderPages(
    pages: Map<Int, ArticlePageState>,
    slots: List<Int>,
    selected: Int,
    changingPage: Boolean,
): Boolean {
    if (changingPage || selected !in slots.indices) {
        return pages.values.none { it is ArticlePageState.Content && it.hasNativeVideo }
    }
    for (index in (selected - 1)..(selected + 1)) {
        val page = slots.getOrNull(index) ?: continue
        if ((pages[page] as? ArticlePageState.Content)?.hasNativeVideo == true) return false
    }
    return true
}

@Composable
private fun ReaderRecovery(
    cached: Boolean,
    message: String,
    retry: () -> Unit,
    exit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!cached) {
        MiuixMessage(message, modifier, stringResource(R.string.btn_reload), retry)
        return
    }
    Column(
        modifier = modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MiuixText(stringResource(R.string.reader_cache_unavailable), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        MiuixControlTextButton(
            text = stringResource(R.string.reader_retry_cached), onClick = retry,
            modifier = Modifier.padding(top = 16.dp),
        )
        MiuixControlTextButton(text = stringResource(R.string.reader_return_to_cache), onClick = exit)
    }
}

@Composable
private fun ArticleReaderPagerContent(
    uiState: ArticleReaderUiState,
    authorLocationsFlow: StateFlow<Map<Int, Map<Int, String>>>,
    tokens: PostBodyTokens,
    currentUserId: String?,
    scrollToTopTrigger: Int,
    callbacks: ArticleReaderCallbacks,
    miuixPage: MiuixPageContent?,
    showAttachments: Boolean,
    useSolidBg: Boolean,
    pageListStates: MutableMap<Int, LazyListState>?,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    miuixPageTap: MutableState<Int?>? = null,
    videoHosts: MutableIntState? = null,
) {
    val pageNumbers = uiState.resolvedPageNumbers
    val pageCount = pageNumbers.size.coerceAtLeast(1)

    LaunchedEffect(uiState.currentPage, pageNumbers, miuixPageTap) {
        val targetIndex = pageNumbers.indexOf(uiState.currentPage).coerceIn(0, pageCount - 1)
        val fromTab = miuixPageTap?.value == uiState.currentPage
        if (!fromTab) miuixPageTap?.value = null
        try {
            val distance = abs(pagerState.currentPage - targetIndex)
            if (distance == 0 && (pagerState.isScrollInProgress || pagerState.currentPageOffsetFraction == 0f)) {
                return@LaunchedEffect
            }
            when {
                // animateScrollToPage can teleport most of the way before its first frame.
                // Traverse visible slots continuously; never lay out a whole distant thread.
                fromTab && distance in 3 until READER_PAGINATION_VISIBLE_SLOTS && pagerState.layoutInfo.pageSize > 0 -> {
                    val stride = pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing
                    val delta = pagerState.getOffsetDistanceInPages(targetIndex) * stride
                    pagerState.animateScrollBy(delta, tween(300, easing = EaseInOut))
                }
                fromTab || distance <= 2 -> pagerState.animateScrollToPage(targetIndex)
                else -> pagerState.scrollToPage(targetIndex)
            }
        } finally {
            // Cancelling an earlier movement must not unlock a newer tap.
            if (miuixPageTap?.value == uiState.currentPage) miuixPageTap.value = null
        }
    }

    val currentUiPage by rememberUpdatedState(uiState.currentPage)
    val currentPageNumbers by rememberUpdatedState(pageNumbers)
    val currentOnPageSelected by rememberUpdatedState(callbacks.onPageSelected)
    LaunchedEffect(pagerState, miuixPageTap) {
        var previousSettled = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { settled ->
            if (settled != previousSettled) {
                previousSettled = settled
                val pageNumber = currentPageNumbers.getOrNull(settled) ?: return@collect
                // A cancelled tap can briefly settle on an intermediate page before its replacement starts.
                if (pageNumber != currentUiPage && miuixPageTap?.value == null) currentOnPageSelected(pageNumber)
            }
        }
    }

    val authorLocations = authorLocationsFlow.collectAsState()
    val isSinglePidMode = uiState.requestParam.pid != 0
    val lastPageNumber = pageNumbers.lastOrNull() ?: 1
    val previews = remember(uiState.tid, currentUserId, uiState.requestParam.readerGeneration) { ReaderPreviews() }
    val floorIcons = if (miuixPage != null) rememberFloorIcons() else emptyMap()
    val labels = if (miuixPage != null) rememberFloorLabels(tokens) else null
    CompositionLocalProvider(
        LocalReaderPreviews provides previews,
        LocalFloorIcons provides floorIcons,
        LocalFloorLabels provides labels,
    ) {
        MiuixHorizontalPager(pagerState, modifier = modifier, overscrollEffect = null, key = { pageNumbers.getOrElse(it) { it + 1 } }) { pageIndex ->
            val pageNum = pageNumbers.getOrElse(pageIndex) { pageIndex + 1 }
            val model = uiState.pages[pageNum] ?: ArticlePageState.Idle
            // A retained or pinned slot may still own a native view after it leaves the viewport.
            if (videoHosts != null && model is ArticlePageState.Content && model.hasNativeVideo) {
                DisposableEffect(videoHosts) {
                    videoHosts.intValue++
                    onDispose { videoHosts.intValue-- }
                }
            }
            ArticleReaderPageBody(
                pageNumber = pageNum,
                isActivePage = pageNum == uiState.currentPage,
                isLastPage = pageNum == lastPageNumber,
                totalPages = uiState.totalPages,
                pageState = model,
                authorLocations = authorLocations,
                pendingAnchor = uiState.pendingAnchor?.takeIf { it.page == pageNum },
                hasQuoteReturn = uiState.canReturnFromQuote,
                showImages = uiState.showImages,
                showAvatars = uiState.showAvatars,
                showSignatures = uiState.showSignatures,
                isCacheMode = uiState.isCacheMode,
                isSingleReplyMode = uiState.isSingleReplyMode,
                isSinglePidMode = isSinglePidMode,
                highlightPid = uiState.highlightPid,
                tokens = tokens,
                currentUserId = currentUserId,
                scrollToTopTrigger = scrollToTopTrigger,
                callbacks = callbacks,
                miuixPage = miuixPage,
                showAttachments = showAttachments,
                useSolidBg = useSolidBg,
                pageListStates = pageListStates,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ArticleReaderPageBody(
    pageNumber: Int,
    isActivePage: Boolean,
    isLastPage: Boolean,
    totalPages: Int,
    pageState: ArticlePageState,
    authorLocations: State<Map<Int, Map<Int, String>>>,
    pendingAnchor: ArticleScrollAnchor?,
    hasQuoteReturn: Boolean,
    showImages: Boolean,
    showAvatars: Boolean,
    showSignatures: Boolean,
    isCacheMode: Boolean,
    isSingleReplyMode: Boolean,
    isSinglePidMode: Boolean,
    highlightPid: Int,
    tokens: PostBodyTokens,
    currentUserId: String?,
    scrollToTopTrigger: Int,
    callbacks: ArticleReaderCallbacks,
    miuixPage: MiuixPageContent?,
    showAttachments: Boolean,
    useSolidBg: Boolean,
    pageListStates: MutableMap<Int, LazyListState>?,
) {
    val cacheWindow = remember { LazyLayoutCacheWindow(ahead = 480.dp, behind = 240.dp) }
    val listState = rememberLazyListState(cacheWindow = cacheWindow)
    DisposableEffect(pageListStates, pageNumber, listState) {
        pageListStates?.put(pageNumber, listState)
        onDispose { pageListStates?.remove(pageNumber, listState) }
    }
    val isActiveState by rememberUpdatedState(isActivePage)
    LaunchedEffect(scrollToTopTrigger) { if (scrollToTopTrigger > 0 && isActiveState) listState.animateScrollToItem(0) }

    LaunchedEffect(pendingAnchor, pageState, isActivePage) {
        val anchor = pendingAnchor ?: return@LaunchedEffect
        if (!isActivePage || anchor.page != pageNumber || pageState !is ArticlePageState.Content) return@LaunchedEffect
        val targetIndex = when {
            anchor.pid > 0 -> pageState.floors.indexOfFirst { it.pid == anchor.pid }
            anchor.floor != null -> pageState.floors.indexOfFirst {
                ArticleRowPresentation.hasFloor(it.row) && it.lou == anchor.floor
            }
            else -> -1
        }
        if (targetIndex >= 0) {
            try {
                coroutineScope { listState.animateScrollToItem(targetIndex) }
            } catch (cancelled: CancellationException) {
                // A user drag cancels the scroll, not this effect. On disposal or a data
                // change let the replacement effect handle the anchor instead.
                ensureActive()
                callbacks.onAnchorResolved?.invoke(anchor.token, false)
                throw cancelled
            }
        } else {
            ToastUtils.info("未找到目标回复或楼层，阅读位置未能保留")
        }
        callbacks.onAnchorResolved?.invoke(anchor.token, targetIndex >= 0) ?: callbacks.onAnchorConsumed(anchor.token)
    }

    when (pageState) {
        ArticlePageState.Idle, ArticlePageState.Loading -> {
            val tip = rememberLoadingTip(pageNumber)
            if (miuixPage != null) {
                MiuixLoading(
                    modifier = Modifier.fillMaxSize().padding(top = miuixPage.padding.calculateTopPadding()),
                    tipText = tip,
                )
            } else {
                ClassicLoadingView(tipText = tip)
            }
        }

        is ArticlePageState.Error -> {
            val failedText = stringResource(R.string.error_load_failed)
            // Loading removes this action. Also coalesce rapid taps if the same error is emitted immediately.
            val lastRetry = remember(pageNumber, isCacheMode) { androidx.compose.runtime.mutableLongStateOf(-500L) }
            val retry: () -> Unit = {
                val now = android.os.SystemClock.uptimeMillis()
                if (isActiveState && now - lastRetry.longValue >= 500L) {
                    lastRetry.longValue = now
                    callbacks.onRefreshPage(pageNumber)
                }
            }
            val errorList: @Composable (Modifier, PaddingValues) -> Unit = { listModifier, padding ->
                LazyColumn(modifier = listModifier, contentPadding = padding) {
                    item(key = "error_$pageNumber", contentType = "error") {
                        if (miuixPage != null) {
                            ReaderRecovery(
                                isCacheMode, failedText, retry, callbacks.onBack,
                                Modifier.fillParentMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillParentMaxSize()
                                    .padding(ClassicDimens.spaceXXL),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = failedText,
                                    color = LocalClassicColors.current.textPrimary,
                                    style = ClassicTextStyles.subtitle,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
            if (miuixPage != null) {
                val listPadding = miuixListPadding(miuixPage.padding)
                val listModifier = Modifier.fillMaxSize().then(miuixPage.scrollModifier)
                if (isCacheMode) {
                    errorList(listModifier, listPadding)
                } else {
                    MiuixPullToRefresh(miuixPage, isRefreshing = false, retry) {
                        errorList(listModifier, listPadding)
                    }
                }
            } else {
                val listPadding = PaddingValues(0.dp)
                if (isCacheMode) {
                    errorList(Modifier.fillMaxSize(), listPadding)
                } else {
                    ClassicPullRefreshBox(
                        isRefreshing = false,
                        onRefresh = { callbacks.onRefreshPage(pageNumber) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        errorList(Modifier.fillMaxSize(), listPadding)
                    }
                }
            }
        }

        is ArticlePageState.Content -> {
            val bottomClearance = if (isCacheMode || isSingleReplyMode) 16.dp else if (hasQuoteReturn) 160.dp else 80.dp
            val bottomRefreshTracker = remember(pageNumber) { BottomRefreshTracker() }
            LaunchedEffect(pageState.isRefreshing, totalPages, pageState.floors.size) {
                bottomRefreshTracker.onRefreshState(pageState.isRefreshing, totalPages, pageState.floors.size)?.let { nextTotal ->
                    ToastUtils.info("已有新页，共 ${nextTotal} 页")
                }
            }
            LaunchedEffect(bottomRefreshTracker.active, pageState.isRefreshing) {
                if (bottomRefreshTracker.active && !pageState.isRefreshing) {
                    delay(120)
                    bottomRefreshTracker.cancelIfNeverStarted()
                }
            }
            val topRefreshing = pageState.isRefreshing && !bottomRefreshTracker.active
            val bottomRefreshEnabled = canBottomPullRefresh(
                isCacheMode = isCacheMode,
                isSingleReplyMode = isSingleReplyMode,
                isSinglePidMode = isSinglePidMode,
                isLastPage = isLastPage,
                hasFloors = pageState.floors.isNotEmpty(),
            )
            val bottomPullState = rememberBottomPullRefreshState(
                enabled = bottomRefreshEnabled,
                isBottomRefreshing = bottomRefreshTracker.active,
                isExternalRefreshing = topRefreshing,
                canScrollForward = { listState.canScrollForward },
                onRefresh = {
                    bottomRefreshTracker.markTriggered(totalPages, pageState.floors.size)
                    callbacks.onRefreshPage(pageNumber)
                },
            )
            val listContent: @Composable (Modifier, PaddingValues) -> Unit = { listModifier, padding ->
                LazyColumn(state = listState, modifier = listModifier, contentPadding = padding) {
                    if (pageState.floors.isEmpty()) {
                        item(key = "empty_$pageNumber", contentType = "empty") {
                            if (miuixPage != null) MiuixMessage(text = "暂无内容", modifier = Modifier.fillParentMaxSize())
                            else ClassicEmptyView(text = "暂无内容", modifier = Modifier.fillParentMaxSize())
                        }
                    } else if (miuixPage != null) {
                        items(
                            items = pageState.floors,
                            key = { "${it.pid}_${it.lou}" },
                            contentType = { "miuix_floor" },
                        ) { floor ->
                            ArticleFloorCard(
                                floor = floor,
                                tokens = tokens,
                                showImages = showImages,
                                showAttachments = showAttachments,
                                showAvatars = showAvatars,
                                showSignature = showSignatures,
                                isHighlighted = !isSingleReplyMode && highlightPid > 0 && floor.pid == highlightPid,
                                isCacheMode = isCacheMode,
                                isSingleReplyMode = isSinglePidMode,
                                isCurrentUser = !currentUserId.isNullOrBlank() && !floor.isAnonymous && floor.authorId.isNotBlank() && floor.authorId == currentUserId,
                                callbacks = callbacks,
                                authorLocation = rememberAuthorLocation(authorLocations, pageNumber, floor),
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = pageState.floors,
                            key = { _, floor -> "${floor.pid}_${floor.lou}" },
                            contentType = { _, _ -> "classic_floor" },
                        ) { index, floor ->
                            ClassicArticleFloorItem(
                                index = index,
                                floor = floor,
                                tokens = tokens,
                                showImages = showImages,
                                showAttachments = showAttachments,
                                showAvatars = showAvatars,
                                showSignatures = showSignatures,
                                useSolidBackground = useSolidBg,
                                isHighlighted = !isSingleReplyMode && highlightPid > 0 && floor.pid == highlightPid,
                                isCacheMode = isCacheMode,
                                isSingleReplyMode = isSinglePidMode,
                                isCurrentUser = !currentUserId.isNullOrBlank() && !floor.isAnonymous && floor.authorId.isNotBlank() && floor.authorId == currentUserId,
                                callbacks = callbacks,
                                authorLocation = rememberAuthorLocation(authorLocations, pageNumber, floor),
                            )
                        }
                    }
                }
            }
            if (miuixPage != null) {
                val basePadding = miuixListPadding(miuixPage.padding, extraBottom = bottomClearance)
                val listPadding = PaddingValues(top = basePadding.calculateTopPadding() + 6.dp, bottom = basePadding.calculateBottomPadding())
                val indicatorBottomPadding = (basePadding.calculateBottomPadding() - bottomClearance).coerceAtLeast(0.dp) + 16.dp
                val listModifier = Modifier.fillMaxSize().then(miuixPage.scrollModifier)
                if (isCacheMode) {
                    listContent(listModifier, listPadding)
                } else {
                    MiuixPullToRefresh(miuixPage, topRefreshing, { callbacks.onRefreshPage(pageNumber) }) {
                        ArticleBottomPullRefreshBox(
                            state = bottomPullState,
                            isMiuix = true,
                            indicatorBottomPadding = indicatorBottomPadding,
                        ) {
                            listContent(listModifier, listPadding)
                        }
                    }
                }
            } else {
                val listPadding = PaddingValues(bottom = bottomClearance)
                if (isCacheMode) {
                    listContent(Modifier.fillMaxSize(), listPadding)
                } else {
                    ClassicPullRefreshBox(
                        isRefreshing = topRefreshing,
                        onRefresh = { callbacks.onRefreshPage(pageNumber) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        ArticleBottomPullRefreshBox(
                            state = bottomPullState,
                            isMiuix = false,
                            indicatorBottomPadding = 16.dp,
                        ) {
                            listContent(Modifier.fillMaxSize(), listPadding)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicArticleTopAppBar(
    activity: Activity?, title: String, onBack: () -> Unit, onTitleClick: () -> Unit, onOverflowOpen: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val menuEntries = rememberHostOptionsMenu(activity)
    val promoted = remember(menuEntries) { menuEntries.filter { it.asAction && it.icon != null }.take(2) }
    val overflow = remember(menuEntries, promoted) { menuEntries.filterNot { it in promoted } }
    var overflowExpanded by remember { mutableStateOf(false) }

    ClassicTopAppBar(
        title = {
            ClassicTopAppBarTitle(
                text = title,
                modifier = Modifier.clickable(onClick = onTitleClick),
            )
        },
        elevation = 0.dp,
        applyStatusBarsPadding = false,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = colors.toolbarText)
            }
        },
        actions = {
            promoted.forEach { entry -> ClassicReaderHostActionIconButton(entry) { activity?.performHostMenuItem(entry.item) } }
            if (overflow.isNotEmpty()) {
                Box {
                    ClassicOverflowIconButton(onClick = { onOverflowOpen(); overflowExpanded = true })
                    ClassicOverflowDropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                    ) {
                        overflow.forEach { entry ->
                            ClassicOverflowMenuItem(
                                text = entry.title,
                                enabled = entry.enabled,
                                onClick = { overflowExpanded = false; activity?.performHostMenuItem(entry.item) },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun ClassicReaderHostActionIconButton(entry: MiuixMenuEntry, onClick: () -> Unit) {
    val colors = LocalClassicColors.current
    val iconSizePx = with(LocalDensity.current) { 24.dp.toPx().roundToInt().coerceAtLeast(1) }
    val bitmap = remember(entry.icon, iconSizePx) {
        entry.icon?.toOpaqueIconBitmap(iconSizePx)
    }
    IconButton(onClick = onClick, enabled = entry.enabled) {
        if (bitmap != null) Icon(bitmap, entry.title, Modifier.size(24.dp), tint = colors.toolbarText)
    }
}

@Composable
internal fun MiuixReaderReplyFab(onClick: () -> Unit, onLongPressRefresh: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val gesture = Modifier
        .semantics { contentDescription = "回复" }
        .longPressRepeatable(
            onClick = onClick,
            onLongPressRepeat = onLongPressRefresh,
            role = Role.Button,
            repeatIntervalMs = FAB_LONG_PRESS_REPEAT_MS,
            interactionSource = source,
            indication = null,
        )
    val icon: @Composable () -> Unit = {
        MiuixIcon(NgaSymbolIcons.Edit, contentDescription = null, tint = miuixFabIconColor)
    }
    if (glassButtonsEnabled) {
        MiuixGlassRepeatFab(gesture, source, icon)
    } else {
        MiuixSurface(
            modifier = gesture,
            shape = CircleShape,
            color = MiuixTheme.colorScheme.primary,
            shadowElevation = MiuixFabDefaults.ShadowElevation,
        ) {
            Box(Modifier.defaultMinSize(MiuixFabDefaults.MinWidth, MiuixFabDefaults.MinHeight),
                contentAlignment = Alignment.Center) { icon() }
        }
    }
}

private fun LazyListState?.canCollapseTopBar(topBarHeightPx: Float): Boolean {
    if (this == null) return false
    if (canScrollForward || canScrollBackward) return true
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return false
    return last.offset + last.size + info.afterContentPadding > info.viewportSize.height - topBarHeightPx
}

private fun LazyListState?.distanceToTopPx(): Float = when {
    this == null -> 0f
    firstVisibleItemIndex > 0 -> Float.POSITIVE_INFINITY
    else -> firstVisibleItemScrollOffset.toFloat()
}

private fun createFabVisibilityScrollConnection(
    hideOnScroll: Boolean,
    onVisibilityChange: (Boolean) -> Unit,
) = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (hideOnScroll && source == NestedScrollSource.UserInput) {
            if (consumed.y < -6f) onVisibilityChange(false) else if (consumed.y > 6f) onVisibilityChange(true)
        }
        return Offset.Zero
    }
}
