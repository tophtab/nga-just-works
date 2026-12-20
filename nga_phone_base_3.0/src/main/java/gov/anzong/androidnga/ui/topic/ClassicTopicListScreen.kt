package gov.anzong.androidnga.ui.topic

import android.app.Activity
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDivider
import com.justwen.androidnga.ui.compose.classic.ClassicFab
import com.justwen.androidnga.ui.compose.classic.ClassicPullRefreshBox
import com.justwen.androidnga.ui.compose.classic.ClassicSystemBarsEffect
import com.justwen.androidnga.ui.compose.classic.ClassicTabBar
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBar
import com.justwen.androidnga.ui.compose.classic.ClassicTopAppBarTitle
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.classic.toOpaqueIconBitmap
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import com.justwen.androidnga.ui.compose.miuix.performHostMenuItem
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixTopicRow
import gov.anzong.androidnga.ui.miuix.MiuixTopicRows
import gov.anzong.androidnga.ui.miuix.TopicPageGate
import gov.anzong.androidnga.ui.miuix.rememberTopicFabScrollConnection
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import sp.phone.common.PhoneConfiguration
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.fragment.BoardSubTabs
import sp.phone.util.StringUtils
import sp.phone.view.ClassicBoardSwipePolicy
import sp.phone.view.LoadingTipCatalog
import kotlin.math.abs
import kotlin.math.roundToInt

private const val REFRESH_ERROR_HEADER_KEY = "__classic_topic_refresh_error__"
private const val APPEND_FOOTER_KEY = "__classic_topic_append_footer__"
private const val PREFETCH_THRESHOLD = 3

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

@Composable
fun ClassicTopicListScreen(
    activity: Activity,
    state: TopicListUiState,
    config: TopicListChromeConfig,
    fabVisible: Boolean,
    callbacks: TopicListScreenCallbacks,
) {
    val colors = LocalClassicColors.current
    ClassicSystemBarsEffect(
        statusBarColor = colors.primaryDark,
        navigationBarColor = colors.rowPrimary,
        darkTheme = colors.isDark,
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val listState = rememberLazyListState()
    val rowCache = remember(config.isReplyList) { MiuixTopicRows.RowCache(config.isReplyList) }
    val rows = remember(rowCache, state.items) { rowCache.rebuild(state.items, reuseRows = true) }
    val titleSizeDp = remember(resumeTick) { MiuixTopicRows.titleSize() }
    val useSolidBg = remember(resumeTick) { PhoneConfiguration.getInstance().useSolidColorBackground() }
    var pendingDelete by remember { mutableStateOf<Pair<ThreadPageInfo, String>?>(null) }

    LaunchedEffect(state.scrollToTopSignal) { if (state.scrollToTopSignal > 0) listState.scrollToItem(0) }

    val nestedScrollConnection = rememberTopicFabScrollConnection(listState, callbacks.onScroll)
    val pageGate = remember { TopicPageGate() }
    val currentOnLoadNextPage by rememberUpdatedState(callbacks.onLoadNextPage)
    val currentCanAppend by rememberUpdatedState(state.canAppend)
    val currentNextPage by rememberUpdatedState(state.nextPage)
    LaunchedEffect(listState, rows, state.canAppend, state.nextPage) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - PREFETCH_THRESHOLD
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd && pageGate.tryRequest(rows.lastOrNull(), currentCanAppend, currentNextPage)) {
                currentOnLoadNextPage()
            }
        }
    }

    val swipeModifier = rememberClassicBoardSwipeModifier(state, callbacks.onBoardTabSelected)

    Scaffold(
        containerColor = colors.rowPrimary,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (config.showTopBar) {
                ClassicTopicTopAppBar(
                    activity = activity,
                    title = config.title.ifEmpty { state.boardName.orEmpty() },
                    elevation = if (state.subBoardTabs.size > 1) 0.dp else 4.dp,
                    onNavigateUp = {
                        callbacks.onNavigateUp?.invoke()
                            ?: (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
                            ?: activity.finish()
                    },
                    onTitleClick = callbacks.onTitleClick,
                )
            }
        },
        floatingActionButton = {
            callbacks.onFabClick?.let { onFabClick ->
                AnimatedVisibility(visible = fabVisible, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    ClassicFab(
                        onClick = onFabClick,
                        onLongPressRepeat = if (config.refreshEnabled) callbacks.onRefresh else null,
                        modifier = if (config.showTopBar) Modifier.navigationBarsPadding() else Modifier,
                        containerColor = colors.accent,
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.btn_ic_create),
                                contentDescription = null,
                                tint = Color.White,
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
            if (state.subBoardTabs.size > 1) {
                val selectedIndex = BoardSubTabs.selectedIndex(state.subBoardTabs, state.selectedTabKey)
                    .coerceIn(0, state.subBoardTabs.lastIndex)
                ClassicTabBar(
                    tabs = state.subBoardTabs.map { it.title },
                    selectedIndex = selectedIndex,
                    onSelectTab = { idx ->
                        callbacks.onBoardTabSelected(state.boardOwnerToken, state.subBoardTabs[idx].key)
                    },
                    height = 40.dp,
                    onSelectedTabLongPressRepeat = if (config.refreshEnabled) callbacks.onRefresh else null,
                )
            }

            val contentModifier = Modifier.weight(1f).fillMaxWidth().then(swipeModifier).nestedScroll(nestedScrollConnection)
            val listContent: @Composable () -> Unit = {
                when {
                    rows.isEmpty() && state.isInitialLoading -> CenteredScrollableState {
                        val tipRes = remember { LoadingTipCatalog.eligibleTips(false).randomOrNull() }
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 3.5.dp)
                        Text(
                            text = tipRes?.let { stringResource(it) } ?: "正在加载…",
                            fontSize = 14.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    rows.isEmpty() && state.failedPage > 0 && !state.isPageLoading -> CenteredScrollableState {
                        val isNonRetryable = state.isLocalSource || !config.refreshEnabled
                        Text(
                            text = stringResource(if (isNonRetryable) R.string.topic_cache_failed else R.string.miuix_topic_first_load_failed),
                            fontSize = 15.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        if (!isNonRetryable) {
                            TextButton(onClick = callbacks.onRetry) {
                                Text("重试", color = colors.accent, fontSize = 15.sp)
                            }
                        }
                    }
                    rows.isEmpty() -> CenteredScrollableState {
                        Text(
                            text = state.localEmptyText ?: config.emptyText,
                            fontSize = 15.sp,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = if (callbacks.onFabClick != null) 80.dp else 12.dp),
                    ) {
                        if (state.failedPage == 1 && !state.isPageLoading && state.localEmptyText == null) {
                            item(key = REFRESH_ERROR_HEADER_KEY) {
                                ClassicRefreshErrorBanner(
                                    canRetry = !state.isLocalSource && config.refreshEnabled,
                                    onRetry = callbacks.onRetry,
                                )
                            }
                        }
                        itemsIndexed(items = rows, key = { _, row -> row.key }) { index, row ->
                            val info = MiuixTopicRows.info(row)
                            val rowBg = if (useSolidBg || index % 2 == 0) colors.rowPrimary else colors.rowAlternate
                            val onLongClick = { callbacks.deleteConfirmText(info)?.let { pendingDelete = info to it }; Unit }
                            if (config.isReplyList) {
                                ClassicReplyRow(row, info, rowBg, { callbacks.onItemClick(info) }, onLongClick)
                            } else {
                                ClassicTopicRow(row, info, titleSizeDp, rowBg, { callbacks.onItemClick(info) }, onLongClick)
                            }
                            ClassicDivider(horizontalInset = 12.dp, thickness = 0.5.dp)
                        }
                        if (state.isAppending || (state.failedPage > 1 && !state.isPageLoading)) {
                            item(key = APPEND_FOOTER_KEY) {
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
                ClassicPullRefreshBox(isRefreshing = state.isRefreshing, onRefresh = callbacks.onRefresh, modifier = contentModifier) {
                    listContent()
                }
            } else {
                Box(modifier = contentModifier) { listContent() }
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
            Text(text = message, color = colors.textPrimary, fontSize = 15.sp)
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
            val pointerId = awaitFirstDown(requireUnconsumed = false).id
            var locked: ClassicBoardSwipePolicy.Direction? = null
            var dx = 0f; var dy = 0f
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == pointerId } ?: break
                if (change.changedToUpIgnoreConsumed()) {
                    val dir = locked
                    if (dir != null && ClassicBoardSwipePolicy.direction(dx, dy, touchSlop) == dir) {
                        val idx = BoardSubTabs.selectedIndex(currentTabs, currentSelectedKey)
                        ClassicBoardSwipePolicy.target(idx, currentTabs.size, dir)?.let { currentOnSelect(currentOwnerToken, currentTabs[it].key) }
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
                        val idx = BoardSubTabs.selectedIndex(currentTabs, currentSelectedKey)
                        if (ClassicBoardSwipePolicy.target(idx, currentTabs.size, candidate) != null) {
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
    onNavigateUp: () -> Unit,
    onTitleClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val menuEntries = rememberHostOptionsMenu(activity)
    val promoted = remember(menuEntries) { menuEntries.filter { it.asAction && it.icon != null }.take(2) }
    val overflow = remember(menuEntries, promoted) { menuEntries.filterNot { it in promoted } }
    var overflowExpanded by remember { mutableStateOf(false) }

    ClassicTopAppBar(
        elevation = elevation,
        title = {
            ClassicTopAppBarTitle(
                text = title,
                modifier = Modifier.clickable(onClick = onTitleClick),
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateUp) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
        },
        actions = {
            promoted.forEach { entry -> ClassicHostActionIconButton(entry) { activity.performHostMenuItem(entry.item) } }
            if (overflow.isNotEmpty()) {
                Box {
                    IconButton(onClick = { overflowExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "更多选项", tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                        shape = RoundedCornerShape(3.dp),
                        containerColor = colors.dialogSurface,
                        shadowElevation = 8.dp,
                    ) {
                        overflow.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(entry.title, color = colors.textPrimary, fontSize = 15.sp) },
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
private fun ClassicHostActionIconButton(entry: MiuixMenuEntry, onClick: () -> Unit) {
    val iconSizePx = with(LocalDensity.current) { 24.dp.toPx().roundToInt().coerceAtLeast(1) }
    val bitmap = remember(entry.icon, iconSizePx) {
        entry.icon?.toOpaqueIconBitmap(iconSizePx)
    }
    IconButton(onClick = onClick, enabled = entry.enabled) {
        if (bitmap != null) Icon(bitmap, contentDescription = entry.title, modifier = Modifier.size(24.dp), tint = Color.White)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicTopicRow(
    row: MiuixTopicRow,
    info: ThreadPageInfo,
    titleSizeDp: Float,
    rowBackground: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val titleFontSize = with(LocalDensity.current) { titleSizeDp.dp.toSp() }
    val styledTitle = row.styledTitle(subtle = colors.textDisabled, accent = colors.accent)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
    ) {
        Text(
            text = styledTitle,
            color = colors.textPrimary,
            fontSize = titleFontSize,
            lineHeight = titleFontSize * 1.28f,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = info.author.orEmpty(),
                color = colors.link,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val lastPoster = info.lastPoster.orEmpty()
            if (lastPoster.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = lastPoster,
                    color = colors.link,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
            Spacer(Modifier.width(8.dp))
            Image(
                painter = painterResource(R.drawable.replies_icon),
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = info.replies.toString(),
                color = colors.link,
                fontSize = 12.sp,
                maxLines = 1,
            )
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
    onLongClick: () -> Unit,
) {
    val colors = LocalClassicColors.current
    val replyInfo = info.replyInfo
    val subject = replyInfo?.subject?.takeIf { it.isNotEmpty() } ?: info.subject.orEmpty()
    val replyBody = row.title.toString().ifEmpty { replyInfo?.content.orEmpty() }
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
                Spacer(Modifier.height(8.dp))
                Text(
                    text = subject,
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (postDate.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = postDate,
                    color = colors.textDisabled,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CenteredScrollableState(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun ClassicRefreshErrorBanner(canRetry: Boolean, onRetry: () -> Unit) {
    val colors = LocalClassicColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.rowAlternate)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.miuix_topic_first_load_failed),
            fontSize = 14.sp,
            color = colors.textSecondary,
        )
        if (canRetry) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onRetry) { Text("重试", color = colors.accent) }
        }
    }
    ClassicDivider(horizontalInset = 0.dp, thickness = 0.5.dp)
}

@Composable
private fun ClassicAppendFooter(isAppending: Boolean, canRetry: Boolean, onRetry: () -> Unit) {
    val colors = LocalClassicColors.current
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        if (isAppending) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.accent, strokeWidth = 2.5.dp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.miuix_topic_append_load_failed), fontSize = 14.sp, color = colors.textSecondary)
                if (canRetry) TextButton(onClick = onRetry) { Text("重试", color = colors.accent) }
            }
        }
    }
}
