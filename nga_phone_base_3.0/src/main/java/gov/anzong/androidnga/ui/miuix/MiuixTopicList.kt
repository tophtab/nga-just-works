package gov.anzong.androidnga.ui.miuix

import sp.phone.param.TopicListParam
import android.app.Activity
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.justwen.androidnga.ui.compose.miuix.MiuixAddButton
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixControlTextButton
import com.justwen.androidnga.ui.compose.miuix.MiuixHorizontalPager
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.MiuixPullToRefresh
import com.justwen.androidnga.ui.compose.miuix.MiuixSlidingFabVisibility
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.miuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.topic.TopicListPrefetch
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import sp.phone.ui.fragment.BoardSubTabs
import sp.phone.view.rememberLoadingTip
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
class MiuixTopicRow(
    val source: Any,
    val key: String,
    val title: CharSequence,
    val author: String?,
    val lastReply: String?,
    val replies: String?,
    val summary: String? = null,
    val subjectLength: Int? = null,
) {
    internal val titleTagRanges = MiuixTitleTagRanges.subjectRanges(title.toString(), subjectLength)
    val people: String = listOfNotNull(author, lastReply).filter { it.isNotBlank() }.joinToString(" · ")

    private var styledTitle: AnnotatedString? = null
    private var styledFor = 0L

    internal fun styledTitle(subtle: Color, accent: Color): AnnotatedString {
        val keyValue = subtle.value.toLong() * 31 + accent.value.toLong()
        styledTitle?.takeIf { styledFor == keyValue }?.let { return it }
        return title.toAnnotatedString(subtle, accent).also {
            styledTitle = it
            styledFor = keyValue
        }
    }
}

class MiuixTopicListState {
    private val visibleRows = mutableStateListOf<MiuixTopicRow>()
    var rows: List<MiuixTopicRow>
        get() = visibleRows
        set(value) {
            Snapshot.withMutableSnapshot {
                visibleRows.clear()
                visibleRows.addAll(value)
            }
        }

    internal fun appendRows(rows: List<MiuixTopicRow>) { visibleRows.addAll(rows) }

    var boardTabs by mutableStateOf<List<BoardSubTabs.Tab>>(emptyList())
    var boardSelectedKey by mutableStateOf("")
    var boardOwnerToken by mutableStateOf("")
    var titleSizeSp by mutableFloatStateOf(17f)
    var refreshing by mutableStateOf(false)
    var fabVisible by mutableStateOf(true)
    var initialLoading by mutableStateOf(true)
    var hasNextPage by mutableStateOf(true)
    internal var nextPage by mutableIntStateOf(1)
    var emptyText by mutableStateOf("暂无内容")
    var failedPage by mutableIntStateOf(0)
    var appending by mutableStateOf(false)
    var refreshEnabled by mutableStateOf(true)
    var localEmptyText by mutableStateOf<String?>(null)
    val canRefresh: Boolean get() = refreshEnabled && localEmptyText == null
    val canRetry: Boolean get() = canRefresh && failedPage > 0 && !initialLoading && !refreshing && !appending
    val canLoadNextPage: Boolean
        get() = canRefresh && hasNextPage && rows.isNotEmpty() && failedPage == 0 && !initialLoading && !refreshing && !appending

    var removalTitle by mutableStateOf("")
    var removalActionText by mutableStateOf("")
    var scrollToTopRequest by mutableIntStateOf(0)
        private set

    fun requestScrollToTop() { scrollToTopRequest++ }
}

/** Shared FAB scroll observer for both Classic and Miuix topic lists. */
@Composable
internal fun rememberTopicFabScrollConnection(
    listState: LazyListState,
    onScroll: ((consumedY: Float, userInput: Boolean, atTop: Boolean) -> Unit)?,
): NestedScrollConnection {
    val currentOnScroll by rememberUpdatedState(onScroll)
    return remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                currentOnScroll?.invoke(
                    -consumed.y,
                    source == NestedScrollSource.UserInput && consumed.y != 0f,
                    !listState.canScrollBackward,
                )
                return Offset.Zero
            }
        }
    }
}

class MiuixTopicListCallbacks(
    val onRefresh: (() -> Unit)?,
    val onLoadNextPage: () -> Unit,
    val onClick: (MiuixTopicRow) -> Unit,
    val deleteConfirmText: ((MiuixTopicRow) -> String?)? = null,
    val onDelete: ((MiuixTopicRow) -> Unit)? = null,
    val onTitleClick: (() -> Unit)? = null,
    val fab: (() -> Unit)? = null,
    val fabLongPressRepeat: (() -> Unit)? = null,
    val onScroll: ((consumedY: Float, userInput: Boolean, atTop: Boolean) -> Unit)? = null,
    val onBoardTabSelected: ((String, String) -> Unit)? = null,
    val bookmarkTarget: () -> TopicListParam? = { null },
    val onRetry: (() -> Unit)? = null,
)

private data class PendingTopicRemoval(val row: MiuixTopicRow, val title: String, val message: String, val actionText: String)

fun miuixTopicListView(
    classicView: View?,
    activity: Activity,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
): View {
    val compose = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { NgaMiuixTheme { MiuixTopicListPage(activity, state, callbacks) } }
    }
    if (classicView == null) return compose
    classicView.visibility = View.GONE
    return android.widget.FrameLayout(activity).apply {
        addView(classicView, ViewGroup.LayoutParams(0, 0))
        addView(compose, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

@Composable
internal fun MiuixTopicListPage(
    activity: Activity,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
) {
    val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
    val menu = rememberHostOptionsMenu(activity)
    @OptIn(ExperimentalFoundationApi::class)
    val cacheWindow = remember { LazyLayoutCacheWindow(ahead = 480.dp, behind = 240.dp) }
    @OptIn(ExperimentalFoundationApi::class)
    val listState = rememberLazyListState(cacheWindow = cacheWindow)
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<PendingTopicRemoval?>(null) }
    fun requestDelete(row: MiuixTopicRow, message: String) {
        pendingDelete = PendingTopicRemoval(row, state.removalTitle, message, state.removalActionText)
    }

    val boardKeys = remember(state.boardOwnerToken, state.boardTabs) { state.boardTabs.map { it.key } }
    val boardOwner = state.boardOwnerToken
    val boardSelected = state.boardSelectedKey
    val boardPolicy = remember { BoardSubTabsPagerState() }
    val pager = rememberPagerState(initialPage = boardKeys.indexOf(boardSelected).coerceAtLeast(0)) { boardKeys.size.coerceAtLeast(1) }
    var moveJob by remember { mutableStateOf<Job?>(null) }
    var boardTicket by remember { mutableStateOf<BoardSubTabsPagerState.Ticket?>(null) }
    var boardIndicator by remember { mutableStateOf<BoardSubTabsPagerState.Indicator?>(null) }
    var renderedScope by remember { mutableStateOf<BoardSubTabsPagerState.Scope?>(null) }
    val tabScope = renderedScope?.takeIf { it.ownerToken == boardOwner && it.keys == boardKeys }
    val currentTicket by rememberUpdatedState(boardTicket)
    val currentBoardSelection by rememberUpdatedState(callbacks.onBoardTabSelected)

    fun previewBoard(ticket: BoardSubTabsPagerState.Ticket, selectedIndex: Int) {
        boardPolicy.preview(ticket, selectedIndex)?.let { boardIndicator = it }
    }
    fun commitSelected(selected: BoardSubTabsPagerState.Selection?) {
        selected ?: return
        boardIndicator = null
        pendingDelete = null
        currentBoardSelection?.invoke(selected.ownerToken, selected.key)
    }
    val indicatorReady by rememberUpdatedState<(Int, Any?) -> Unit> { index, token ->
        val indicator = token as? BoardSubTabsPagerState.Indicator ?: return@rememberUpdatedState
        if (indicator.selectedIndex == index) commitSelected(boardPolicy.indicatorSettled(indicator))
    }
    fun moveBoard(move: BoardSubTabsPagerState.Move, animate: Boolean) {
        moveJob?.cancel()
        boardTicket = move.ticket
        boardIndicator = boardPolicy.preview(move.ticket, move.index)
        moveJob = scope.launch {
            if (animate) pager.animateScrollToPage(move.index) else pager.scrollToPage(move.index)
            commitSelected(boardPolicy.settled(move.ticket, pager.settledPage))
        }
    }

    LaunchedEffect(boardOwner, boardKeys, boardSelected) {
        val alignment = boardPolicy.sync(boardOwner, boardKeys, boardSelected)
        renderedScope = boardPolicy.scope
        if (alignment != null) moveBoard(alignment, animate = false)
    }
    fun beginBoardSwipe() {
        moveJob?.cancel()
        boardTicket = tabScope?.let { boardPolicy.drag(it, pager.currentPage) }
        boardIndicator = boardTicket?.let { boardPolicy.preview(it, pager.currentPage) }
    }
    LaunchedEffect(pager, tabScope) {
        pager.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> beginBoardSwipe()
                is DragInteraction.Cancel -> currentTicket?.let { ticket ->
                    boardPolicy.cancel(ticket)?.let { moveBoard(it, animate = false) }
                        ?: run { boardTicket = null; boardIndicator = null }
                }
            }
        }
    }
    val crossAxis = miuixPagerGesture == MiuixPagerGesture.CrossAxis
    LaunchedEffect(pager, boardOwner, boardKeys, tabScope, crossAxis) {
        snapshotFlow { Triple(pager.isScrollInProgress, pager.settledPage, pager.currentPage) }
            .distinctUntilChanged().collect { (moving, settledIndex, previewIndex) ->
                if (moving) {
                    val ticket = currentTicket ?: return@collect
                    boardPolicy.moving(ticket)
                    previewBoard(ticket, BoardSubTabsPagerState.previewIndex(previewIndex, boardKeys.size))
                } else {
                    // Native accessibility/wheel settling has no DragInteraction.Start either.
                    // Adopt every settled page; the policy still protects active touch/click tickets.
                    val adopted = if (moveJob?.isActive != true) {
                        tabScope?.let { boardPolicy.adoptSettledPage(it, settledIndex) }
                    } else null
                    val ticket = adopted?.also { boardTicket = it } ?: currentTicket ?: return@collect
                    previewBoard(ticket, settledIndex)
                    commitSelected(boardPolicy.settled(ticket, settledIndex))
                }
            }
    }
    LaunchedEffect(boardOwner, boardKeys, tabScope) {
        snapshotFlow { pager.currentPage }.distinctUntilChanged().collect { currentIndex ->
            val ticket = currentTicket ?: return@collect
            previewBoard(ticket, BoardSubTabsPagerState.previewIndex(currentIndex, boardKeys.size))
        }
    }
    LaunchedEffect(state.scrollToTopRequest) {
        if (state.scrollToTopRequest > 0) listState.scrollToItem(0)
    }

    MiuixPage(
        title = chrome?.title.orEmpty(),
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = { (activity as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed() ?: activity.finish() },
        actions = { BoardBookmarkMenu(activity, menu, callbacks.bookmarkTarget) },
        topBarExtra = {
            if (state.boardTabs.size > 1) {
                key(boardOwner, boardKeys) {
                    BoardSubTabsBar(
                        tabs = state.boardTabs,
                        selectedKey = boardKeys.getOrNull(boardTicket?.target ?: pager.currentPage) ?: state.boardSelectedKey,
                        onSelect = { key -> tabScope?.let { boardPolicy.click(it, key) }?.let { moveBoard(it, animate = true) } },
                        animationToken = boardIndicator,
                        onSelectionReady = indicatorReady,
                    )
                }
            }
        },
        floatingActionButton = {
            callbacks.fab?.let { fab ->
                MiuixSlidingFabVisibility(state.fabVisible) { MiuixAddButton(onClick = fab, contentDescription = "发帖") }
            }
        },
        onTitleClick = callbacks.onTitleClick?.let { titleClick ->
            { scope.launch { listState.scrollToItem(0) }; titleClick() }
        },
        captureContentForBlur = true,
    ) { page ->
        if (boardKeys.size > 1 && boardOwner.isNotBlank()) {
            MiuixHorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                key = { index -> boardKeys.getOrNull(index) ?: "board-pending" },
                onCrossAxisSwipeStarted = ::beginBoardSwipe,
            ) { index ->
                if (boardKeys.getOrNull(index) == boardSelected) {
                    TopicListBody(page, state, callbacks, listState, ::requestDelete)
                } else {
                    MiuixLoading(
                        modifier = Modifier.fillMaxSize().padding(top = page.padding.calculateTopPadding()),
                        tipText = rememberLoadingTip(index),
                    )
                }
            }
        } else {
            TopicListBody(page, state, callbacks, listState, ::requestDelete)
        }
    }

    val delete = pendingDelete
    val canDelete = delete != null && state.rows.any { it.key == delete.row.key && it.source === delete.row.source }
    LaunchedEffect(delete, canDelete) { if (delete != null && !canDelete) pendingDelete = null }
    MiuixConfirmationDialog(
        show = delete != null,
        title = delete?.title,
        message = delete?.message.orEmpty(),
        confirmText = delete?.actionText.orEmpty(),
        cancelText = stringResource(android.R.string.cancel),
        confirmEnabled = canDelete,
        onNegative = { pendingDelete = null },
        onCancel = { pendingDelete = null },
        onConfirm = {
            val confirmed = pendingDelete
            pendingDelete = null
            if (confirmed != null && state.rows.any { it.key == confirmed.row.key && it.source === confirmed.row.source }) {
                callbacks.onDelete?.invoke(confirmed.row)
            }
        },
    )
}

@Composable
private fun TopicListBody(
    page: MiuixPageContent,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
    listState: LazyListState,
    onRequestDelete: (MiuixTopicRow, String) -> Unit,
) {
    if (state.initialLoading) {
        MiuixLoading(
            modifier = Modifier.fillMaxSize().padding(page.padding).testTag("topic-source-loading"),
            tipText = rememberLoadingTip(state.boardSelectedKey),
        )
        return
    }
    val rows = state.rows
    val retry = callbacks.onRetry.takeIf { state.canRetry }
    val failureText = stringResource(R.string.miuix_topic_first_load_failed)
    val retryText = stringResource(R.string.btn_reload)
    val list: @Composable () -> Unit = {
        when {
            rows.isEmpty() && state.failedPage > 0 && state.localEmptyText == null ->
                MiuixMessage(
                    text = failureText,
                    modifier = Modifier.padding(page.padding).testTag("topic-first-error"),
                    actionText = retryText.takeIf { retry != null },
                    onAction = retry?.let { action -> { if (state.canRetry) action() } },
                )
            rows.isEmpty() ->
                MiuixMessage(text = state.localEmptyText ?: state.emptyText, modifier = Modifier.padding(top = page.padding.calculateTopPadding()))
            else -> TopicLazyList(page, state, callbacks, listState, onRequestDelete)
        }
    }
    val refresh = callbacks.onRefresh.takeIf { state.canRefresh }
    if (refresh == null) list()
    else MiuixPullToRefresh(
        page = page,
        modifier = Modifier.testTag("topic-pull-refresh"),
        isRefreshing = state.refreshing && !state.initialLoading && !state.appending,
        onRefresh = refresh,
    ) { list() }
}

@Composable
private fun TopicLazyList(
    page: MiuixPageContent,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
    listState: LazyListState,
    onRequestDelete: (MiuixTopicRow, String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val body = MiuixTheme.textStyles.body1
    val titleSize = state.titleSizeSp.sp
    val titleColor = colors.onSurfaceContainer
    val titleStyle = remember(body, titleSize, titleColor) {
        body.copy(color = titleColor, fontSize = titleSize, lineHeight = titleSize * 1.32f)
    }
    val footnote = MiuixTheme.textStyles.footnote1
    val summaryColor = colors.onSurfaceVariantSummary
    val metaStyle = remember(footnote, summaryColor) { footnote.copy(color = summaryColor) }
    val person = rememberVectorPainter(NgaMiuixIcons.Person)
    val reply = rememberVectorPainter(NgaMiuixIcons.Reply)
    val personIcon = remember(person, summaryColor) { Modifier.metaIcon(person, summaryColor) }
    val replyCount = remember(reply, summaryColor) {
        Modifier.widthIn(min = 56.dp).wrapContentWidth(Alignment.End).metaIcon(reply, summaryColor).padding(start = 4.dp)
    }
    // Keep the Miuix outline and press clipping, but don't allocate a masked offscreen
    // surface and two nested card layouts for every row entering the viewport.
    val shape = rememberSquircleShape(RoundedCornerShape(CardDefaults.CornerRadius))
    val surface = MiuixTheme.colorScheme.surfaceContainer
    val card = remember(shape, surface) {
        Modifier.padding(horizontal = MiuixCardHorizontalMargin).padding(bottom = 10.dp)
            .fillMaxWidth().clip(shape).background(surface).semantics { isTraversalGroup = true }
    }
    val fabScroll = rememberTopicFabScrollConnection(listState, callbacks.onScroll)
    TopicListPrefetch(
        listState, state.rows, firstRow = if (state.failedPage == 1 && state.localEmptyText == null) 2 else 1,
        enabled = state.canLoadNextPage, nextPage = state.nextPage, onLoadNextPage = callbacks.onLoadNextPage,
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().then(page.scrollModifier).nestedScroll(fabScroll),
        contentPadding = miuixListPadding(page.padding, extraBottom = if (callbacks.fab != null) 96.dp else 12.dp),
    ) {
        item(key = "top-gap") { Box(Modifier.padding(top = 12.dp)) }
        if (state.failedPage == 1 && state.localEmptyText == null) {
            item(key = "first-load-error") { TopicLoadError(state, callbacks, Modifier.testTag("topic-first-error")) }
        }
        itemsIndexed(state.rows, key = { _, row -> row.key }, contentType = { _, _ -> "topic" }) { _, row ->
            val onClick = remember(row, callbacks) { { callbacks.onClick(row) } }
            val onLongClick: (() -> Unit)? = if (state.removalActionText.isNotEmpty()) {
                callbacks.deleteConfirmText?.let { confirm -> { confirm(row)?.let { onRequestDelete(row, it) }; Unit } }
            } else null
            TopicRowContent(row, titleStyle, metaStyle, card, personIcon, replyCount, onClick, onLongClick)
        }
        item(key = "footer") {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                when {
                    state.appending -> InfiniteProgressIndicator(
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.testTag("topic-append-loading"),
                    )
                    state.failedPage > 1 && state.localEmptyText == null ->
                        TopicLoadError(state, callbacks, Modifier.testTag("topic-append-error"))
                }
            }
        }
    }
}

@Composable
private fun TopicLoadError(state: MiuixTopicListState, callbacks: MiuixTopicListCallbacks, modifier: Modifier = Modifier) {
    val retry = callbacks.onRetry.takeIf { state.canRetry }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = MiuixCardHorizontalMargin, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(if (state.failedPage > 1) R.string.miuix_topic_append_load_failed else R.string.miuix_topic_first_load_failed),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
        )
        if (retry != null) {
            MiuixControlTextButton(text = stringResource(R.string.btn_reload), onClick = { if (state.canRetry) retry() }, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun TopicRowContent(
    row: MiuixTopicRow,
    titleStyle: TextStyle,
    metaStyle: TextStyle,
    modifier: Modifier,
    personIcon: Modifier,
    replyCount: Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = MiuixTheme.colorScheme
    val summaryColor = colors.onSurfaceVariantSummary
    Column(
        modifier = modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        if (row.title is String && row.titleTagRanges.isEmpty()) {
            // The String overload without onTextLayout uses Compose's plain-text layout path.
            BasicText(
                text = row.title,
                style = titleStyle,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            val tagged = row.titleTagRanges.isNotEmpty()
            val layout = if (tagged) remember(row, titleStyle) { mutableStateOf<TextLayoutResult?>(null) } else null
            // TopicTitleHelper yields visual spans only, never LinkAnnotations to restyle.
            BasicText(
                text = row.styledTitle(summaryColor, colors.primary),
                style = titleStyle,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.miuixTitleTagBackgrounds(
                    layout = { layout?.value }, ranges = row.titleTagRanges, color = colors.surfaceContainerHighest,
                ),
                onTextLayout = { layout?.value = it },
            )
        }
        row.summary?.let { summary ->
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2,
                color = summaryColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (row.people.isNotEmpty() || !row.replies.isNullOrBlank()) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (row.people.isNotEmpty()) {
                    val author = Modifier.weight(1f).then(if (!row.author.isNullOrBlank()) personIcon else Modifier)
                    BasicText(
                        row.people, modifier = author.padding(start = 4.dp, end = 12.dp), style = metaStyle,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                row.replies?.takeIf { it.isNotBlank() }?.let { replies ->
                    BasicText(replies, modifier = replyCount, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// These decorative vectors share their label's layout. Reserve their width before measuring
// text, including in RTL; do not change the click target or add a second semantics node.
private fun Modifier.metaIcon(icon: Painter, tint: Color): Modifier {
    val filter = ColorFilter.tint(tint)
    return drawBehind {
        val side = 15.dp.roundToPx().toFloat()
        val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - side
        translate(x, ((size.height - side) / 2f).roundToInt().toFloat()) {
            with(icon) { draw(Size(side, side), colorFilter = filter) }
        }
    }.padding(start = 15.dp).heightIn(min = 15.dp).wrapContentHeight()
}

private val ClassicSubtleColors = setOf(0xFFC4BEAE.toInt(), 0xFF6F6F6F.toInt())
private val ClassicAccentColors = setOf(0xFFA06700.toInt())

private fun CharSequence.toAnnotatedString(subtle: Color, accent: Color): AnnotatedString {
    val spanned = this as? Spanned ?: return AnnotatedString(toString())
    return buildAnnotatedString {
        append(spanned.toString())
        spanned.getSpans(0, spanned.length, Any::class.java).forEach { span ->
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < 0 || end <= start) return@forEach
            val style = when (span) {
                is BackgroundColorSpan -> SpanStyle(background = Color(span.backgroundColor))
                is ForegroundColorSpan -> SpanStyle(
                    color = when (span.foregroundColor) {
                        in ClassicSubtleColors -> subtle
                        in ClassicAccentColors -> accent
                        else -> Color(span.foregroundColor)
                    },
                )
                is StyleSpan -> when (span.style) {
                    Typeface.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    Typeface.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    Typeface.BOLD_ITALIC -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
                    else -> null
                }
                is UnderlineSpan -> SpanStyle(textDecoration = TextDecoration.Underline)
                else -> null
            }
            if (style != null) addStyle(style, start, end)
        }
    }
}
