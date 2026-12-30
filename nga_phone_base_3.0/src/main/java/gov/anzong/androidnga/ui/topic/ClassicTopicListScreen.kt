package gov.anzong.androidnga.ui.topic

import android.app.Activity
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicFab
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowDropdownMenu
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowIconButton
import com.justwen.androidnga.ui.compose.classic.ClassicOverflowMenuItem
import com.justwen.androidnga.ui.compose.classic.ClassicPullRefreshBox
import com.justwen.androidnga.ui.compose.classic.ClassicRadioOptionRow
import com.justwen.androidnga.ui.compose.classic.ClassicShapes
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTabBar
import com.justwen.androidnga.ui.compose.classic.ClassicTextStyles
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.rememberClassicCollapsibleTopBarState
import com.justwen.androidnga.ui.compose.classic.toOpaqueIconBitmap
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import com.justwen.androidnga.ui.compose.miuix.performHostMenuItem
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.BoardBookmarkPicker
import gov.anzong.androidnga.activity.compose.board.boardBookmarkPicker
import gov.anzong.androidnga.ui.miuix.MiuixTopicRow
import gov.anzong.androidnga.ui.miuix.MiuixTopicRows
import gov.anzong.androidnga.ui.miuix.rememberTopicFabScrollConnection
import sp.phone.param.TopicListParam
import kotlinx.coroutines.flow.StateFlow
import sp.phone.common.PhoneConfiguration
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.fragment.BoardSubTabs
import sp.phone.util.StringUtils
import sp.phone.view.ClassicBoardSwipePolicy
import sp.phone.view.rememberLoadingTip
import kotlin.math.abs
import kotlin.math.roundToInt

private const val REFRESH_ERROR_HEADER_KEY = "__classic_topic_refresh_error__"
private const val APPEND_FOOTER_KEY = "__classic_topic_append_footer__"

fun classicTopicListView(
    activity: Activity,
    uiStateFlow: StateFlow<TopicListUiState>,
    configFlow: StateFlow<TopicListChromeConfig>,
    fabVisibleFlow: StateFlow<Boolean>,
    callbacks: TopicListScreenCallbacks,
): View = ComposeView(activity).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        val state by uiStateFlow.collectAsState()
        val config by configFlow.collectAsState()
        val fabVisible by fabVisibleFlow.collectAsState()
        ClassicTheme { ClassicTopicListScreen(activity, state, config, fabVisible, callbacks) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClassicTopicListScreen(
    activity: Activity,
    state: TopicListUiState,
    config: TopicListChromeConfig,
    fabVisible: Boolean,
    callbacks: TopicListScreenCallbacks,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val canvasColor = if (expressive) colors.windowBackground else colors.rowPrimary
    if (config.showTopBar) {
        ClassicSystemBarsEffect(
            statusBarColor = colors.primaryDark,
            navigationBarColor = canvasColor,
            darkTheme = colors.isDark,
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cacheWindow = remember { LazyLayoutCacheWindow(ahead = 480.dp, behind = 240.dp) }
    val listState = rememberLazyListState(cacheWindow = cacheWindow)
    val rowCache = remember(config.isReplyList) { MiuixTopicRows.RowCache(config.isReplyList) }
    val rows = remember(rowCache, state.items) { rowCache.rebuild(state.items, reuseRows = true) }
    val titleSizeDp = remember(resumeTick) { MiuixTopicRows.titleSize() }
    val useSolidBg = remember(resumeTick) { PhoneConfiguration.getInstance().useSolidColorBackground() }
    var pendingDelete by remember { mutableStateOf<Pair<ThreadPageInfo, String>?>(null) }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val toolbarHeightPx = remember(density) { with(density) { ClassicDimens.toolbarHeight.toPx() } }
    val allowCollapse = config.showTopBar && config.collapsibleTopBar
    val hasSubTabs = state.subBoardTabs.size > 1
    val topInset = (if (config.showTopBar) ClassicDimens.toolbarHeight else 0.dp) +
        (if (hasSubTabs) ClassicDimens.tabBarHeight else 0.dp)
    val topBarState = rememberClassicCollapsibleTopBarState(
        maxCollapsePx = toolbarHeightPx,
        enabled = allowCollapse,
        canSnapCollapsed = {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= toolbarHeightPx
        },
    )

    LaunchedEffect(state.scrollToTopSignal, state.selectedTabKey, rows.isEmpty()) {
        if (state.scrollToTopSignal > 0) listState.scrollToItem(0)
        if (rows.isEmpty() || state.scrollToTopSignal > 0) topBarState.reset()
    }
    LaunchedEffect(state.selectedTabKey, config.collapsibleTopBar) { topBarState.reset() }

    val scrollToTopAndRefresh = {
        scope.launch {
            listState.scrollToItem(0)
            topBarState.reset()
        }
        callbacks.onRefresh()
    }

    val fabScrollConnection = rememberTopicFabScrollConnection(listState, callbacks.onScroll)
    TopicListPrefetch(
        listState, rows, firstRow = if (state.failedPage == 1 && !state.isPageLoading && state.localEmptyText == null) 1 else 0,
        enabled = state.canAppend && config.refreshEnabled, nextPage = state.nextPage,
        onLoadNextPage = callbacks.onLoadNextPage,
    )

    val swipeModifier = rememberClassicBoardSwipeModifier(state, callbacks.onBoardTabSelected)
    val resolvedTitle = config.title
        .ifEmpty { state.boardName.orEmpty() }
        .ifEmpty { activity.title?.toString().orEmpty() }
    val titleFontSize = remember(density, titleSizeDp) { with(density) { titleSizeDp.dp.toSp() } }
    val metaFontSize = remember(density) { with(density) { 12.dp.toSp() } }
    val titleOrange = colorResource(R.color.title_orange)

    Scaffold(
        containerColor = canvasColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            callbacks.onFabClick?.let { onFabClick ->
                AnimatedVisibility(visible = fabVisible, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    ClassicFab(
                        onClick = onFabClick,
                        onLongPressRepeat = if (config.refreshEnabled) scrollToTopAndRefresh else null,
                        modifier = if (config.showTopBar) Modifier.navigationBarsPadding() else Modifier,
                        containerColor = if (expressive) MaterialTheme.colorScheme.primary else colors.accent,
                        contentColor = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White,
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.btn_ic_create),
                                contentDescription = null,
                                tint = if (expressive) MaterialTheme.colorScheme.onPrimary else Color.White,
                            )
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (config.showTopBar) Modifier.navigationBarsPadding() else Modifier),
        ) {
            if (config.showTopBar) {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.primaryDark)
                        .statusBarsPadding(),
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
                val contentModifier = Modifier
                    .fillMaxSize()
                    .then(swipeModifier)
                    .nestedScroll(topBarState.nestedScrollConnection)
                    .nestedScroll(fabScrollConnection)
                val listContent: @Composable () -> Unit = {
                    when {
                        rows.isEmpty() && state.isInitialLoading -> CenteredScrollableState(topInset) {
                            val tipText = rememberLoadingTip(state.selectedTabKey)
                            CircularProgressIndicator(color = colors.accent, strokeWidth = 3.5.dp)
                            Text(
                                text = tipText ?: "正在加载…",
                                style = ClassicTextStyles.subtitle,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                        rows.isEmpty() && state.failedPage > 0 && !state.isPageLoading -> CenteredScrollableState(topInset) {
                            val isNonRetryable = state.isLocalSource || !config.refreshEnabled
                            val message = if (isNonRetryable) {
                                state.localEmptyText ?: stringResource(R.string.topic_cache_failed)
                            } else {
                                state.errorMessage?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.miuix_topic_first_load_failed)
                            }
                            Text(
                                text = message,
                                style = ClassicTextStyles.body,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                            if (!isNonRetryable) {
                                ClassicRetryButton(onClick = callbacks.onRetry)
                            }
                        }
                        rows.isEmpty() -> CenteredScrollableState(topInset) {
                            Text(
                                text = state.localEmptyText ?: config.emptyText,
                                style = ClassicTextStyles.subtitle,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center,
                            )
                        }
                        else -> LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                top = topInset,
                                bottom = if (callbacks.onFabClick != null) 80.dp else 12.dp,
                            ),
                        ) {
                            if (state.failedPage == 1 && !state.isPageLoading && state.localEmptyText == null) {
                                item(key = REFRESH_ERROR_HEADER_KEY, contentType = "refresh_error") {
                                    ClassicRefreshErrorBanner(
                                        message = state.errorMessage,
                                        canRetry = !state.isLocalSource && config.refreshEnabled,
                                        onRetry = callbacks.onRetry,
                                    )
                                }
                            }
                            itemsIndexed(
                                items = rows,
                                key = { _, row -> row.key },
                                contentType = { _, _ -> if (config.isReplyList) "reply_row" else "topic_row" },
                            ) { index, row ->
                                val info = MiuixTopicRows.info(row)
                                val rowBg = when {
                                    expressive && (config.isReplyList || useSolidBg || index % 2 == 0) -> MaterialTheme.colorScheme.surface
                                    expressive -> MaterialTheme.colorScheme.surfaceContainerLow
                                    config.isReplyList || useSolidBg || index % 2 == 0 -> colors.rowPrimary
                                    else -> colors.rowAlternate
                                }
                                val onLongClick: (() -> Unit)? = if (config.swipeToDelete || config.removalActionText.isEmpty()) {
                                    null
                                } else {
                                    { callbacks.deleteConfirmText(info)?.let { pendingDelete = info to it }; Unit }
                                }
                                val rowBody: @Composable () -> Unit = {
                                    Column(modifier = Modifier.fillMaxWidth().background(rowBg)) {
                                        if (config.isReplyList) {
                                            ClassicReplyRow(row, info, rowBg, { callbacks.onItemClick(info) }, onLongClick)
                                            ClassicDivider(
                                                horizontalInset = if (expressive) 16.dp else 0.dp,
                                                color = if (expressive) {
                                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                                } else {
                                                    colors.divider
                                                },
                                            )
                                        } else {
                                            ClassicTopicRow(
                                                row = row,
                                                info = info,
                                                titleFontSize = titleFontSize,
                                                metaFontSize = metaFontSize,
                                                titleOrange = titleOrange,
                                                rowBackground = rowBg,
                                                onClick = { callbacks.onItemClick(info) },
                                                onLongClick = onLongClick,
                                            )
                                            if (useSolidBg || config.alwaysShowDivider) {
                                                ClassicDivider(
                                                    horizontalInset = if (expressive) 16.dp else 12.dp,
                                                    color = if (expressive) {
                                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                                    } else {
                                                        colors.divider
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                if (config.swipeToDelete) {
                                    ClassicSwipeToDeleteRow(onDelete = { callbacks.onDelete(info) }, content = rowBody)
                                } else {
                                    rowBody()
                                }
                            }
                            if (state.isAppending || (state.failedPage > 1 && !state.isPageLoading)) {
                                item(key = APPEND_FOOTER_KEY, contentType = "append_footer") {
                                    ClassicAppendFooter(
                                        isAppending = state.isAppending,
                                        canRetry = !state.isLocalSource && config.refreshEnabled,
                                        onRetry = callbacks.onRetry,
                                    )
                                }
                            }
                        }
                    }
                }

                if (config.refreshEnabled) {
                    ClassicPullRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = callbacks.onRefresh,
                        indicatorTopPadding = topInset,
                        modifier = contentModifier,
                    ) {
                        listContent()
                    }
                } else {
                    Box(modifier = contentModifier) { listContent() }
                }

                if (config.showTopBar || hasSubTabs) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, topBarState.offsetPx.roundToInt()) },
                        color = colors.toolbarBackground,
                        contentColor = colors.toolbarText,
                        shadowElevation = if (expressive) 0.dp else ClassicDimens.toolbarElevation,
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            if (config.showTopBar) {
                                ClassicTopicTopAppBar(
                                    activity = activity,
                                    title = resolvedTitle,
                                    elevation = 0.dp,
                                    applyStatusBarsPadding = false,
                                    onNavigateUp = {
                                        callbacks.onNavigateUp?.invoke()
                                            ?: (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
                                            ?: activity.finish()
                                    },
                                    onTitleClick = callbacks.onTitleClick,
                                    bookmarkTarget = callbacks.bookmarkTarget,
                                )
                            }
                            if (hasSubTabs) {
                                val selectedIndex = BoardSubTabs.selectedIndex(state.subBoardTabs, state.selectedTabKey)
                                    .coerceIn(0, state.subBoardTabs.lastIndex)
                                val tabTint = when {
                                    expressive -> colors.toolbarText
                                    colors.isDark -> Color.White
                                    else -> colors.windowBackground
                                }
                                ClassicTabBar(
                                    tabs = state.subBoardTabs.map { it.title },
                                    selectedIndex = selectedIndex,
                                    onSelectTab = { idx ->
                                        callbacks.onBoardTabSelected(state.boardOwnerToken, state.subBoardTabs[idx].key)
                                    },
                                    fixedMaxCount = 0,
                                    containerColor = colors.toolbarBackground,
                                    contentColor = tabTint,
                                    fontSize = if (expressive) 14.sp else 16.sp,
                                    selectedFontWeight = if (expressive) FontWeight.SemiBold else FontWeight.Normal,
                                    minTabWidth = if (expressive) 72.dp else 90.dp,
                                    indicatorColor = when {
                                        expressive -> colors.primary
                                        colors.isDark -> colors.accent
                                        else -> colors.windowBackground
                                    },
                                    bottomDividerColor = if (expressive) colors.divider else colors.windowBackground.copy(alpha = 0.12f),
                                    shadowElevation = 0.dp,
                                    onSelectedTabLongPressRepeat = if (config.refreshEnabled) scrollToTopAndRefresh else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { (info, message) ->
        ClassicAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = config.removalTitle.takeIf { it.isNotEmpty() },
            confirmText = config.removalActionText.ifEmpty { "确定" },
            dismissText = stringResource(android.R.string.cancel),
            onConfirm = { pendingDelete = null; callbacks.onDelete(info) },
            onDismiss = { pendingDelete = null },
        ) {
            ClassicDialogBodyText(text = message, style = ClassicTextStyles.body)
        }
    }
}

@Composable
private fun rememberClassicBoardSwipeModifier(
    state: TopicListUiState,
    onBoardTabSelected: (String, String) -> Unit,
): Modifier {
    if (state.subBoardTabs.size <= 1) return Modifier
    val currentTabs by rememberUpdatedState(state.subBoardTabs)
    val currentSelectedKey by rememberUpdatedState(state.selectedTabKey)
    val currentOwnerToken by rememberUpdatedState(state.boardOwnerToken)
    val currentOnSelect by rememberUpdatedState(onBoardTabSelected)
    return Modifier.pointerInput(Unit) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pointerId = down.id
            val downOwnerToken = currentOwnerToken
            val downSelectedKey = currentSelectedKey
            val downRootKey = currentTabs.firstOrNull()?.key
            var locked: ClassicBoardSwipePolicy.Direction? = null
            var dx = 0f; var dy = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) break
                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                if (change.changedToUpIgnoreConsumed()) {
                    val dir = locked
                    if (dir != null) {
                        change.consume()
                        val scopeIntact = currentOwnerToken == downOwnerToken &&
                            currentSelectedKey == downSelectedKey &&
                            currentTabs.firstOrNull()?.key == downRootKey
                        if (scopeIntact && ClassicBoardSwipePolicy.direction(dx, dy, touchSlop) == dir) {
                            val idx = BoardSubTabs.selectedIndex(currentTabs, currentSelectedKey)
                            ClassicBoardSwipePolicy.target(idx, currentTabs.size, dir)?.let {
                                currentOnSelect(currentOwnerToken, currentTabs[it].key)
                            }
                        }
                    }
                    break
                }
                if (!change.pressed) break
                val delta = change.position - change.previousPosition
                dx += delta.x; dy += delta.y
                if (locked == null) {
                    if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) break
                    val candidate = ClassicBoardSwipePolicy.direction(dx, dy, touchSlop)
                    if (candidate != ClassicBoardSwipePolicy.Direction.NONE) {
                        val scopeIntact = currentOwnerToken == downOwnerToken &&
                            currentSelectedKey == downSelectedKey &&
                            currentTabs.firstOrNull()?.key == downRootKey
                        val idx = if (scopeIntact) BoardSubTabs.selectedIndex(currentTabs, currentSelectedKey) else -1
                        if (scopeIntact && ClassicBoardSwipePolicy.target(idx, currentTabs.size, candidate) != null) {
                            locked = candidate; change.consume()
                        } else break
                    }
                } else change.consume()
            }
        }
    }
}

@Composable
private fun ClassicTopicTopAppBar(
    activity: Activity,
    title: String,
    elevation: androidx.compose.ui.unit.Dp,
    applyStatusBarsPadding: Boolean = true,
    modifier: Modifier = Modifier,
    onNavigateUp: () -> Unit,
    onTitleClick: () -> Unit,
    bookmarkTarget: () -> TopicListParam?,
) {
    val colors = LocalClassicColors.current
    val menuEntries = rememberHostOptionsMenu(activity)
    val promoted = remember(menuEntries) { menuEntries.filter { it.asAction }.take(2) }
    val overflow = remember(menuEntries, promoted) { menuEntries.filterNot { it in promoted } }
    var overflowExpanded by remember { mutableStateOf(false) }

    ClassicTopAppBar(
        modifier = modifier,
        elevation = elevation,
        applyStatusBarsPadding = applyStatusBarsPadding,
        title = {
            ClassicTopAppBarTitle(
                text = title,
                modifier = Modifier.clickable(onClick = onTitleClick),
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateUp) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = colors.toolbarText)
            }
        },
        actions = {
            promoted.forEach { entry ->
                val picker = boardBookmarkPicker(activity, entry, bookmarkTarget)
                if (picker != null) {
                    ClassicBoardStar(entry, picker)
                } else if (entry.icon != null) {
                    ClassicHostActionIconButton(entry) { activity.performHostMenuItem(entry.item) }
                } else {
                    Box(
                        modifier = Modifier
                            .height(ClassicDimens.touchTargetSize)
                            .clickable(enabled = entry.enabled) { activity.performHostMenuItem(entry.item) }
                            .padding(horizontal = ClassicDimens.spaceMD),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = entry.title,
                            color = colors.toolbarText.copy(alpha = if (entry.enabled) 1f else 0.45f),
                            style = ClassicTextStyles.button,
                        )
                    }
                }
            }
            if (overflow.isNotEmpty()) {
                Box {
                    ClassicOverflowIconButton(onClick = { overflowExpanded = true })
                    ClassicOverflowDropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                    ) {
                        overflow.forEach { entry ->
                            ClassicOverflowMenuItem(
                                text = entry.title,
                                enabled = entry.enabled,
                                onClick = { overflowExpanded = false; activity.performHostMenuItem(entry.item) },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun ClassicSwipeToDeleteRow(
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val currentOnDelete by rememberUpdatedState(onDelete)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                currentOnDelete()
                true
            } else {
                false
            }
        },
    )
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Box(modifier = Modifier.fillMaxSize().background(if (expressive) colors.windowBackground else colors.rowPrimary))
        },
        content = { content() },
    )
}

@Composable
private fun ClassicBoardStar(entry: MiuixMenuEntry, picker: BoardBookmarkPicker) {
    key(picker.board, picker.groups, picker.selected) {
        var expanded by remember { mutableStateOf(false) }
        Box {
            ClassicHostActionIconButton(entry) { expanded = true }
            ClassicOverflowDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                overlapAnchor = false,
            ) {
                picker.groups.forEach { group ->
                    ClassicRadioOptionRow(
                        text = group.name,
                        selected = group.id == picker.selected,
                        modifier = Modifier.padding(horizontal = ClassicDimens.spaceMD),
                        onClick = { expanded = false; picker.onPick(group) },
                    )
                }
                if (picker.selected != null) {
                    ClassicOverflowMenuItem(
                        text = stringResource(R.string.menu_remove_bookmark_board),
                        onClick = { expanded = false; picker.onPick(null) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassicHostActionIconButton(entry: MiuixMenuEntry, onClick: () -> Unit) {
    val colors = LocalClassicColors.current
    val iconSizePx = with(LocalDensity.current) { 24.dp.toPx().roundToInt().coerceAtLeast(1) }
    val bitmap = remember(entry.icon, iconSizePx) {
        entry.icon?.toOpaqueIconBitmap(iconSizePx)
    }
    IconButton(onClick = onClick, enabled = entry.enabled) {
        if (bitmap != null) Icon(bitmap, contentDescription = entry.title, modifier = Modifier.size(24.dp), tint = colors.toolbarText)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicTopicRow(
    row: MiuixTopicRow,
    info: ThreadPageInfo,
    titleFontSize: TextUnit,
    metaFontSize: TextUnit,
    titleOrange: Color,
    rowBackground: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = LocalClassicColors.current
    val expressive = isExpressiveComposition
    val styledTitle = row.styledTitle(subtle = colors.textDisabled, accent = titleOrange)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = if (expressive) 16.dp else 12.dp, vertical = if (expressive) 14.dp else 12.dp),
    ) {
        Text(
            text = styledTitle,
            color = colors.textPrimary,
            fontSize = titleFontSize,
            lineHeight = if (expressive) (titleFontSize.value * 1.38f).sp else TextUnit.Unspecified,
        )
        Spacer(Modifier.height(if (expressive) 10.dp else 12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = null,
                colorFilter = if (expressive) ColorFilter.tint(colors.textSecondary) else null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(4.dp))
            Box(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.author.orEmpty(),
                    color = if (expressive) colors.textSecondary else colors.link,
                    fontSize = metaFontSize,
                    maxLines = if (expressive) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
            }
            val lastPoster = info.lastPoster.orEmpty()
            if (lastPoster.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = lastPoster,
                    color = if (expressive) colors.textSecondary else colors.link,
                    fontSize = metaFontSize,
                    maxLines = if (expressive) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            if (expressive) {
                Row(
                    modifier = Modifier
                        .clip(ExpressiveShapes.pill)
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(R.drawable.replies_icon),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onTertiaryContainer),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = info.replies.toString(),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            } else {
                Image(
                    painter = painterResource(R.drawable.replies_icon),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = info.replies.toString(),
                    color = colors.link,
                    fontSize = metaFontSize,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicReplyRow(
    row: MiuixTopicRow,
    info: ThreadPageInfo,
    rowBackground: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = LocalClassicColors.current
    val replyInfo = info.replyInfo
    val subject = replyInfo?.subject?.takeIf { it.isNotEmpty() } ?: info.subject.orEmpty()
    val replyBody = replyInfo?.content?.takeIf { it.isNotEmpty() } ?: row.title.toString()
    val postDate = replyInfo?.postDate?.let { StringUtils.timeStamp2Date2(it) }.orEmpty()
    val highlightColor = if (colors.isDark) colors.accent else colors.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(16.dp),
    ) {
        Text(
            text = "回复 : ",
            color = highlightColor,
            fontSize = 17.sp,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = replyBody,
                color = highlightColor,
                fontSize = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subject.isNotEmpty()) {
                Spacer(Modifier.height(ClassicDimens.spaceSM))
                Text(
                    text = subject,
                    color = colors.textPrimary,
                    style = ClassicTextStyles.subtitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (postDate.isNotEmpty()) {
                Spacer(Modifier.height(ClassicDimens.spaceSM))
                Text(
                    text = postDate,
                    color = colors.textDisabled,
                    style = ClassicTextStyles.meta,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CenteredScrollableState(
    topInset: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = topInset)
            .padding(ClassicDimens.spaceXXL),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(ClassicDimens.spaceMD)) { content() }
    }
}

@Composable
private fun ClassicRetryButton(onClick: () -> Unit) {
    if (isExpressiveComposition) {
        FilledTonalButton(
            onClick = onClick,
            shape = ExpressiveShapes.pill,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(stringResource(R.string.btn_reload), style = MaterialTheme.typography.labelLarge)
        }
        return
    }
    val colors = LocalClassicColors.current
    OutlinedButton(
        onClick = onClick,
        shape = ClassicShapes.small,
        border = BorderStroke(ClassicDimens.dividerThickness, colors.accent),
        contentPadding = PaddingValues(horizontal = ClassicDimens.spaceLG, vertical = 6.dp),
    ) {
        Text(stringResource(R.string.btn_reload), color = colors.accent, style = ClassicTextStyles.subtitle)
    }
}

@Composable
private fun ClassicRefreshErrorBanner(message: String?, canRetry: Boolean, onRetry: () -> Unit) {
    val colors = LocalClassicColors.current
    if (isExpressiveComposition) {
        Surface(
            shape = ExpressiveShapes.itemCard,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.miuix_topic_first_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                if (canRetry) {
                    Spacer(Modifier.width(ClassicDimens.spaceMD))
                    ClassicRetryButton(onClick = onRetry)
                }
            }
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.rowAlternate)
            .padding(horizontal = ClassicDimens.spaceLG, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.miuix_topic_first_load_failed),
            style = ClassicTextStyles.subtitle,
            color = colors.textSecondary,
        )
        if (canRetry) {
            Spacer(Modifier.width(ClassicDimens.spaceMD))
            ClassicRetryButton(onClick = onRetry)
        }
    }
    ClassicDivider(horizontalInset = 0.dp)
}

@Composable
private fun ClassicAppendFooter(isAppending: Boolean, canRetry: Boolean, onRetry: () -> Unit) {
    val colors = LocalClassicColors.current
    Box(Modifier.fillMaxWidth().padding(ClassicDimens.spaceLG), contentAlignment = Alignment.Center) {
        if (isAppending) {
            CircularProgressIndicator(modifier = Modifier.size(ClassicDimens.spaceXXL), color = colors.accent, strokeWidth = 2.5.dp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ClassicDimens.spaceMD)) {
                Text(stringResource(R.string.miuix_topic_append_load_failed), style = ClassicTextStyles.subtitle, color = colors.textSecondary)
                if (canRetry) ClassicRetryButton(onClick = onRetry)
            }
        }
    }
}
