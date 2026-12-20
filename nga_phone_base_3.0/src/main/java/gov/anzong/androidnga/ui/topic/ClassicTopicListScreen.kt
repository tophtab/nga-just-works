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
import androidx.compose.ui.graphics.asImageBitmap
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
import gov.anzong.androidnga.ui.miuix.rememberTopicFabScrollConnection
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
        AppM3Theme { ClassicTopicListScreen(activity, state, config, fabVisible, callbacks) }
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
            callbacks.onFabClick?.let { onFabClick ->
                AnimatedVisibility(visible = fabVisible, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    FloatingActionButton(
                        onClick = onFabClick,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) { Icon(Icons.Rounded.Edit, contentDescription = null) }
                }
            }
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            if (state.subBoardTabs.size > 1) {
                val selectedIndex = BoardSubTabs.selectedIndex(state.subBoardTabs, state.selectedTabKey)
                    .coerceIn(0, state.subBoardTabs.lastIndex)
                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedIndex,
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    state.subBoardTabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = index == selectedIndex,
                            onClick = { callbacks.onBoardTabSelected(state.boardOwnerToken, tab.key) },
                            text = { Text(tab.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            val contentModifier = Modifier.weight(1f).fillMaxWidth().then(swipeModifier).nestedScroll(nestedScrollConnection)
            val listContent: @Composable () -> Unit = {
                when {
                    rows.isEmpty() && state.isInitialLoading -> CenteredScrollableState {
                        val tipRes = remember { LoadingTipCatalog.eligibleTips(false).randomOrNull() }
                        CircularProgressIndicator()
                        Text(
                            text = tipRes?.let { stringResource(it) } ?: "正在加载…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    rows.isEmpty() && state.failedPage > 0 && !state.isPageLoading -> CenteredScrollableState {
                        Text(
                            text = stringResource(if (state.isLocalSource) R.string.topic_cache_failed else R.string.miuix_topic_first_load_failed),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (!state.isLocalSource) Button(onClick = callbacks.onRetry) { Text("重试") }
                    }
                    rows.isEmpty() -> CenteredScrollableState {
                        Text(
                            text = state.localEmptyText ?: config.emptyText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = if (callbacks.onFabClick != null) 88.dp else 16.dp),
                    ) {
                        items(items = rows, key = { it.key }) { row ->
                            val info = MiuixTopicRows.info(row)
                            val onLongClick = { callbacks.deleteConfirmText(info)?.let { pendingDelete = info to it }; Unit }
                            if (config.isReplyList) {
                                ClassicReplyRow(row, info, { callbacks.onItemClick(info) }, onLongClick)
                            } else {
                                ClassicTopicRow(row, titleSizeSp, { callbacks.onItemClick(info) }, onLongClick)
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        }
                        if (state.isAppending || (state.failedPage > 1 && !state.isPageLoading)) {
                            item(key = APPEND_FOOTER_KEY) { ClassicAppendFooter(state.isAppending, state.isLocalSource, callbacks.onRetry) }
                        }
                    }
                }
            }

            if (config.refreshEnabled) {
                PullToRefreshBox(isRefreshing = state.isRefreshing, onRefresh = callbacks.onRefresh, modifier = contentModifier) { listContent() }
            } else {
                Box(modifier = contentModifier) { listContent() }
            }
        }
    }

    pendingDelete?.let { (info, message) ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = config.removalTitle.takeIf { it.isNotEmpty() }?.let { t -> { Text(t) } },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { pendingDelete = null; callbacks.onDelete(info) }) {
                    Text(config.removalActionText.ifEmpty { "确定" })
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClassicTopicTopAppBar(activity: Activity, title: String, onNavigateUp: () -> Unit, onTitleClick: () -> Unit) {
    val menuEntries = rememberHostOptionsMenu(activity)
    val promoted = remember(menuEntries) { menuEntries.filter { it.asAction && it.icon != null }.take(2) }
    val overflow = remember(menuEntries, promoted) { menuEntries.filterNot { it in promoted } }
    var overflowExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(onClick = onTitleClick)) },
        navigationIcon = { IconButton(onClick = onNavigateUp) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) } },
        actions = {
            promoted.forEach { entry -> ClassicHostActionIconButton(entry) { activity.performHostMenuItem(entry.item) } }
            if (overflow.isNotEmpty()) {
                Box {
                    IconButton(onClick = { overflowExpanded = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = null) }
                    DropdownMenu(expanded = overflowExpanded, onDismissRequest = { overflowExpanded = false }) {
                        overflow.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(entry.title) },
                                enabled = entry.enabled,
                                onClick = { overflowExpanded = false; activity.performHostMenuItem(entry.item) },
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
private fun ClassicHostActionIconButton(entry: MiuixMenuEntry, onClick: () -> Unit) {
    val iconSizePx = with(LocalDensity.current) { 24.dp.toPx().roundToInt().coerceAtLeast(1) }
    val bitmap = remember(entry.icon, iconSizePx) {
        entry.icon?.let { (it.constantState?.newDrawable()?.mutate() ?: it).toBitmap(iconSizePx, iconSizePx).asImageBitmap() }
    }
    IconButton(onClick = onClick, enabled = entry.enabled) {
        if (bitmap != null) Icon(bitmap, contentDescription = entry.title, modifier = Modifier.size(24.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicTopicRow(row: MiuixTopicRow, titleSizeSp: Float, onClick: () -> Unit, onLongClick: () -> Unit) {
    val subtleColor = MaterialTheme.colorScheme.onSurfaceVariant
    val styledTitle = row.styledTitle(subtle = subtleColor, accent = MaterialTheme.colorScheme.primary)
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(text = styledTitle, color = MaterialTheme.colorScheme.onSurface, fontSize = titleSizeSp.sp, lineHeight = (titleSizeSp * 1.35f).sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(row.people, style = MaterialTheme.typography.bodySmall, color = subtleColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            row.replies?.takeIf { it.isNotEmpty() }?.let { replyCount ->
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(replyCount, style = MaterialTheme.typography.labelSmall, color = subtleColor, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClassicReplyRow(row: MiuixTopicRow, info: ThreadPageInfo, onClick: () -> Unit, onLongClick: () -> Unit) {
    val replyInfo = info.replyInfo
    val subject = replyInfo?.subject?.takeIf { it.isNotEmpty() } ?: info.subject.orEmpty()
    val replyBody = row.title.toString().ifEmpty { replyInfo?.content.orEmpty() }
    val postDate = replyInfo?.postDate?.let { StringUtils.timeStamp2Date2(it) }
    val meta = remember(info.author, postDate, row.summary) {
        listOfNotNull(info.author?.takeIf { it.isNotEmpty() }, postDate?.takeIf { it.isNotEmpty() })
            .joinToString(" · ").ifEmpty { row.summary.orEmpty() }
    }
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (subject.isNotEmpty()) {
            Text(subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
        }
        Text(replyBody, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis)
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun ClassicAppendFooter(isAppending: Boolean, isLocalSource: Boolean, onRetry: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        if (isAppending) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.miuix_topic_append_load_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!isLocalSource) TextButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}
