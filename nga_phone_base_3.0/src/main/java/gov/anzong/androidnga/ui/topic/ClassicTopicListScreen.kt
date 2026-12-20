package gov.anzong.androidnga.ui.topic

import android.app.Activity
import android.graphics.drawable.Drawable
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
import com.justwen.androidnga.ui.compose.miuix.performHostMenuItem
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixTopicRow
import gov.anzong.androidnga.ui.miuix.MiuixTopicRows
import gov.anzong.androidnga.ui.miuix.TopicPageGate
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.fragment.BoardSubTabs
import sp.phone.util.StringUtils
import sp.phone.view.ClassicBoardSwipePolicy
import sp.phone.view.LoadingTipCatalog
import kotlin.math.abs
import kotlin.math.roundToInt

private const val APPEND_FOOTER_KEY = "__classic_topic_append_footer__"
private const val PREFETCH_THRESHOLD = 3

/**
 * Creates a pure Material 3 ComposeView for the Classic topic/reply list appearance.
 */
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
        AppM3Theme {
            ClassicTopicListScreen(
                activity = activity,
                state = state,
                config = config,
                fabVisible = fabVisible,
                callbacks = callbacks,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassicTopicListScreen(
    activity: Activity,
    state: TopicListUiState,
    config: TopicListChromeConfig,
    fabVisible: Boolean,
    callbacks: TopicListScreenCallbacks,
) {
    val listState = rememberLazyListState()
    val rowCache = remember(config.isReplyList) { MiuixTopicRows.RowCache(config.isReplyList) }
    val rows = remember(rowCache, state.items) { rowCache.rebuild(state.items, reuseRows = true) }
    val titleSizeSp = remember(state.items) { MiuixTopicRows.titleSize() }
    var pendingDelete by remember { mutableStateOf<Pair<ThreadPageInfo, String>?>(null) }

    LaunchedEffect(state.scrollToTopSignal) {
        if (state.scrollToTopSignal > 0) {
            listState.scrollToItem(0)
        }
    }

    val currentOnScroll by rememberUpdatedState(callbacks.onScroll)
    val nestedScrollConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    val atTop = listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset == 0
                    // Positive Y = scrolling down to hide FAB; Compose consumed.y is negative when dragging up.
                    currentOnScroll(-consumed.y, source == NestedScrollSource.UserInput, atTop)
                }
                return Offset.Zero
            }
        }
    }

    val pageGate = remember { TopicPageGate() }
    val currentOnLoadNextPage by rememberUpdatedState(callbacks.onLoadNextPage)
    val currentCanAppend by rememberUpdatedState(state.canAppend)
    val currentNextPage by rememberUpdatedState(state.nextPage)
    LaunchedEffect(listState, rows, state.canAppend, state.nextPage) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - PREFETCH_THRESHOLD
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd && pageGate.tryRequest(rows.lastOrNull(), currentCanAppend, currentNextPage)) {
                currentOnLoadNextPage()
            }
        }
    }

    val currentTabs by rememberUpdatedState(state.subBoardTabs)
    val currentSelectedTabKey by rememberUpdatedState(state.selectedTabKey)
    val currentBoardOwnerToken by rememberUpdatedState(state.boardOwnerToken)
    val currentOnBoardTabSelected by rememberUpdatedState(callbacks.onBoardTabSelected)

    val swipeModifier = if (state.subBoardTabs.size > 1) {
        Modifier.pointerInput(Unit) {
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val pointerId = down.id
                var lockedDirection: ClassicBoardSwipePolicy.Direction? = null
                var totalDx = 0f
                var totalDy = 0f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (change.changedToUpIgnoreConsumed()) {
                        val dir = lockedDirection
                        if (dir != null && ClassicBoardSwipePolicy.direction(totalDx, totalDy, touchSlop) == dir) {
                            val tabList = currentTabs
                            val currentIdx = BoardSubTabs.selectedIndex(tabList, currentSelectedTabKey)
                            val targetIdx = ClassicBoardSwipePolicy.target(currentIdx, tabList.size, dir)
                            if (targetIdx != null) {
                                currentOnBoardTabSelected(currentBoardOwnerToken, tabList[targetIdx].key)
                            }
                        }
                        break
                    }
                    if (!change.pressed) break
                    val delta = change.position - change.previousPosition
                    totalDx += delta.x
                    totalDy += delta.y
                    if (lockedDirection == null) {
                        if (abs(totalDy) > touchSlop && abs(totalDy) >= abs(totalDx)) {
                            // Vertical scroll owns this gesture.
                            break
                        }
                        val candidate = ClassicBoardSwipePolicy.direction(totalDx, totalDy, touchSlop)
                        if (candidate != ClassicBoardSwipePolicy.Direction.NONE) {
                            val tabList = currentTabs
                            val currentIdx = BoardSubTabs.selectedIndex(tabList, currentSelectedTabKey)
                            if (ClassicBoardSwipePolicy.target(currentIdx, tabList.size, candidate) != null) {
                                lockedDirection = candidate
                                change.consume()
                            } else {
                                break
                            }
                        }
                    } else {
                        change.consume()
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (config.showTopBar) {
                ClassicTopicTopAppBar(
                    activity = activity,
                    title = config.title.ifEmpty { state.boardName.orEmpty() },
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
            val onFabClick = callbacks.onFabClick
            if (onFabClick != null) {
                AnimatedVisibility(
                    visible = fabVisible,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                ) {
                    FloatingActionButton(
                        onClick = onFabClick,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (state.subBoardTabs.size > 1) {
                val selectedIndex = BoardSubTabs.selectedIndex(
                    state.subBoardTabs,
                    state.selectedTabKey,
                ).coerceIn(0, state.subBoardTabs.lastIndex)
                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedIndex,
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    state.subBoardTabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = index == selectedIndex,
                            onClick = {
                                callbacks.onBoardTabSelected(state.boardOwnerToken, tab.key)
                            },
                            text = {
                                Text(
                                    text = tab.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            val contentModifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(swipeModifier)
                .nestedScroll(nestedScrollConnection)

            val listContent: @Composable () -> Unit = {
                when {
                    rows.isEmpty() && state.isInitialLoading -> {
                        ClassicInitialLoadingState()
                    }

                    rows.isEmpty() && state.failedPage > 0 && !state.isPageLoading -> {
                        ClassicFirstLoadErrorState(
                            isLocalSource = state.isLocalSource,
                            onRetry = callbacks.onRetry,
                        )
                    }

                    rows.isEmpty() -> {
                        ClassicEmptyState(
                            text = state.localEmptyText ?: config.emptyText,
                        )
                    }

                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                bottom = if (callbacks.onFabClick != null) 88.dp else 16.dp,
                            ),
                        ) {
                            items(
                                items = rows,
                                key = { it.key },
                            ) { row ->
                                val info = MiuixTopicRows.info(row)
                                if (config.isReplyList) {
                                    ClassicReplyRow(
                                        row = row,
                                        info = info,
                                        onClick = { callbacks.onItemClick(info) },
                                        onLongClick = {
                                            callbacks.deleteConfirmText(info)?.let { msg ->
                                                pendingDelete = info to msg
                                            }
                                        },
                                    )
                                } else {
                                    ClassicTopicRow(
                                        row = row,
                                        titleSizeSp = titleSizeSp,
                                        onClick = { callbacks.onItemClick(info) },
                                        onLongClick = {
                                            callbacks.deleteConfirmText(info)?.let { msg ->
                                                pendingDelete = info to msg
                                            }
                                        },
                                    )
                                }
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                )
                            }

                            if (state.isAppending || (state.failedPage > 1 && !state.isPageLoading)) {
                                item(key = APPEND_FOOTER_KEY) {
                                    ClassicAppendFooter(
                                        isAppending = state.isAppending,
                                        isLocalSource = state.isLocalSource,
                                        onRetry = callbacks.onRetry,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (config.refreshEnabled) {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = callbacks.onRefresh,
                    modifier = contentModifier,
                ) {
                    listContent()
                }
            } else {
                Box(modifier = contentModifier) {
                    listContent()
                }
            }
        }
    }

    pendingDelete?.let { (info, message) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = config.removalTitle.takeIf { it.isNotEmpty() }?.let { title ->
                { Text(text = title) }
            },
            text = { Text(text = message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        callbacks.onDelete(info)
                    },
                ) {
                    Text(text = config.removalActionText.ifEmpty { "确定" })
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClassicTopicTopAppBar(
    activity: Activity,
    title: String,
    onNavigateUp: () -> Unit,
    onTitleClick: () -> Unit,
) {
    val menuEntries = rememberHostOptionsMenu(activity)
    val promoted = remember(menuEntries) {
        menuEntries.filter { it.asAction && it.icon != null }.take(2)
    }
    val overflow = remember(menuEntries, promoted) {
        menuEntries.filterNot { it in promoted }
    }
    var overflowExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(onClick = onTitleClick),
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateUp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                )
            }
        },
        actions = {
            promoted.forEach { entry ->
                ClassicHostActionIconButton(
                    entry = entry,
                    onClick = { activity.performHostMenuItem(entry.item) },
                )
            }
            if (overflow.isNotEmpty()) {
                Box {
                    IconButton(onClick = { overflowExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                        )
                    }
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                    ) {
                        overflow.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(text = entry.title) },
                                enabled = entry.enabled,
                                onClick = {
                                    overflowExpanded = false
                                    activity.performHostMenuItem(entry.item)
                                },
                            )
                        }
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primary,
            navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
            titleContentColor = MaterialTheme.colorScheme.onPrimary,
            actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
private fun ClassicHostActionIconButton(
    entry: MiuixMenuEntry,
    onClick: () -> Unit,
) {
    val iconSizePx = with(LocalDensity.current) { 24.dp.toPx().roundToInt().coerceAtLeast(1) }
    val drawable: Drawable? = entry.icon
    val bitmap = remember(drawable, iconSizePx) {
        drawable?.let { source ->
            val copy = source.constantState?.newDrawable()?.mutate() ?: source
            copy.toBitmap(width = iconSizePx, height = iconSizePx).asImageBitmap()
        }
    }
    IconButton(
        onClick = onClick,
        enabled = entry.enabled,
    ) {
        if (bitmap != null) {
            Icon(
                bitmap = bitmap,
                contentDescription = entry.title,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicTopicRow(
    row: MiuixTopicRow,
    titleSizeSp: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val subtleColor = MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = MaterialTheme.colorScheme.primary
    val styledTitle = row.styledTitle(subtle = subtleColor, accent = accentColor)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = styledTitle,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = titleSizeSp.sp,
            lineHeight = (titleSizeSp * 1.35f).sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = row.people,
                style = MaterialTheme.typography.bodySmall,
                color = subtleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val replyCount = row.replies
            if (!replyCount.isNullOrEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = replyCount,
                        style = MaterialTheme.typography.labelSmall,
                        color = subtleColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicReplyRow(
    row: MiuixTopicRow,
    info: ThreadPageInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val replyInfo = info.replyInfo
    val subject = replyInfo?.subject?.takeIf { it.isNotEmpty() } ?: info.subject.orEmpty()
    val replyBody = row.title.toString().ifEmpty { replyInfo?.content.orEmpty() }
    val postDate = replyInfo?.postDate?.let { StringUtils.timeStamp2Date2(it) }
    val meta = remember(info.author, postDate, row.summary) {
        listOfNotNull(
            info.author?.takeIf { it.isNotEmpty() },
            postDate?.takeIf { it.isNotEmpty() },
        ).joinToString(" · ").ifEmpty { row.summary.orEmpty() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (subject.isNotEmpty()) {
            Text(
                text = subject,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
        }
        Text(
            text = replyBody,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        if (meta.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ClassicInitialLoadingState() {
    val tipRes = remember { LoadingTipCatalog.eligibleTips(false).randomOrNull() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator()
            Text(
                text = tipRes?.let { stringResource(it) } ?: "正在加载…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ClassicFirstLoadErrorState(
    isLocalSource: Boolean,
    onRetry: () -> Unit,
) {
    val errorText = stringResource(
        if (isLocalSource) R.string.topic_cache_failed else R.string.miuix_topic_first_load_failed,
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!isLocalSource) {
                Button(onClick = onRetry) {
                    Text(text = "重试")
                }
            }
        }
    }
}

@Composable
private fun ClassicEmptyState(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ClassicAppendFooter(
    isAppending: Boolean,
    isLocalSource: Boolean,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp, horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isAppending) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.5.dp,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.miuix_topic_append_load_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!isLocalSource) {
                    TextButton(onClick = onRetry) {
                        Text(text = "重试")
                    }
                }
            }
        }
    }
}
