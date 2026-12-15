package gov.anzong.androidnga.ui.miuix

import android.app.Activity
import androidx.activity.ComponentActivity
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.compose.ui.graphics.Color
import gov.anzong.androidnga.R
import com.justwen.androidnga.ui.compose.miuix.MiuixAddButton
import com.justwen.androidnga.ui.compose.miuix.MiuixSlidingFabVisibility
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMessage
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixPullToRefresh
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.rememberHostOptionsMenu
import sp.phone.ui.fragment.BoardSubTabs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One row of a Miuix topic list. [title] keeps the NGA title styling (colour, bold, italic,
 * underline and the trailing type markers) produced by the classic TopicTitleHelper.
 */
@Immutable
class MiuixTopicRow(
    /** The source item; handed back to the fragment on clicks and deletes. */
    val source: Any,
    /**
     * LazyColumn key. Android requires keys to be Bundle-storable, so this is a String, unique
     * per row of one list.
     */
    val key: String,
    val title: CharSequence,
    val author: String?,
    val lastReply: String?,
    val replies: String?,
    /** Shown instead of author/last reply for reply search results. */
    val summary: String? = null,
    /** Decoded top-level subject length, excluding classic suffix markers; null for replies. */
    val subjectLength: Int? = null,
) {
    internal val titleTagRanges = MiuixTitleTagRanges.subjectRanges(title.toString(), subjectLength)
    /** Author and last replier as shown in the meta row, built once per row. */
    val people: String = listOfNotNull(author, lastReply?.let { "· $it" }).joinToString(" ")

    /** Cached styled title per colour pair; rows are recreated when the adapter data changes. */
    private var styledTitle: AnnotatedString? = null
    private var styledFor: Long = 0

    internal fun styledTitle(subtle: Color, accent: Color): AnnotatedString {
        val keyValue = subtle.value.toLong() * 31 + accent.value.toLong()
        val cached = styledTitle
        if (cached != null && styledFor == keyValue) return cached
        return title.toAnnotatedString(MiuixTitleColors(subtle, accent)).also {
            styledTitle = it
            styledFor = keyValue
        }
    }
}

/**
 * State that a legacy topic-list fragment pushes into its Miuix page. The fragment keeps
 * loading, paging and click handling; the page only renders and reports gestures back.
 */
class MiuixTopicListState {
    private val visibleRows = mutableStateListOf<MiuixTopicRow>()
    var rows: List<MiuixTopicRow>
        get() = visibleRows
        set(value) {
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                visibleRows.clear()
                visibleRows.addAll(value)
            }
        }

    internal fun appendRows(rows: List<MiuixTopicRow>) {
        visibleRows.addAll(rows)
    }

    /** Optional board navigation; searches, caches and other lists leave it empty. */
    var boardTabs by mutableStateOf<List<BoardSubTabs.Tab>>(emptyList())
    var boardSelectedKey by mutableStateOf("")
    var boardOwnerToken by mutableStateOf("")

    /** Title size in sp from the existing topic-title-size preference. */
    var titleSizeSp by mutableFloatStateOf(17f)
    var refreshing by mutableStateOf(false)
    var fabVisible by mutableStateOf(true)

    /** True until the first page arrived (or failed). */
    var initialLoading by mutableStateOf(true)
    var hasNextPage by mutableStateOf(true)
    internal var nextPage by mutableIntStateOf(1)
    var emptyText by mutableStateOf("暂无内容")
    /** Zero means no load failure; the presenter owns the actual page to retry. */
    var failedPage by mutableIntStateOf(0)
    var appending by mutableStateOf(false)

    /** Capability is independent of whether the bridge supplies a gesture callback. */
    var refreshEnabled by mutableStateOf(true)
    var localEmptyText by mutableStateOf<String?>(null)
    val canRefresh: Boolean
        get() = refreshEnabled && localEmptyText == null
    val canRetry: Boolean
        get() = canRefresh && failedPage > 0 && !initialLoading && !refreshing && !appending

    val canLoadNextPage: Boolean
        get() = canRefresh && hasNextPage && rows.isNotEmpty() && failedPage == 0 &&
            !initialLoading && !refreshing && !appending

    /** Configured by the real deletion host, not inferred from the source row's position. */
    var removalTitle by mutableStateOf("")
    var removalActionText by mutableStateOf("")

    /** Bumped by the fragment to scroll the list back to the top. */
    var scrollToTopRequest by mutableIntStateOf(0)
        private set

    fun requestScrollToTop() {
        scrollToTopRequest++
    }
}

/** The adapter can advance a page even when every incoming row was a duplicate. */
internal class TopicPageGate {
    private var requested: MiuixTopicRow? = null
    private var requestedPage = 0
    private var skippedDuplicate = false

    fun tryRequest(tail: MiuixTopicRow?, enabled: Boolean, nextPage: Int): Boolean {
        if (tail == null) requested = null
        if (tail == null || !enabled) return false
        // Allow one duplicate-only page per visible tail, then wait for a new scroll.
        val sameTail = requested === tail
        if (sameTail && (requestedPage == nextPage || skippedDuplicate)) return false
        skippedDuplicate = sameTail
        requested = tail
        requestedPage = nextPage
        return true
    }
}

/** Callbacks from a Miuix topic-list page to its fragment. */
class MiuixTopicListCallbacks(
    val onRefresh: (() -> Unit)?,
    val onLoadNextPage: () -> Unit,
    val onClick: (MiuixTopicRow) -> Unit,
    /** Returns the confirmation message for a long-press delete, or null if not deletable. */
    val deleteConfirmText: ((MiuixTopicRow) -> String?)? = null,
    val onDelete: ((MiuixTopicRow) -> Unit)? = null,
    val onTitleClick: (() -> Unit)? = null,
    val fab: (() -> Unit)? = null,
    val fabLongPressRepeat: (() -> Unit)? = null,
    val onScroll: ((consumedY: Float, userInput: Boolean, atTop: Boolean) -> Unit)? = null,
    val onBoardTabSelected: ((String, String) -> Unit)? = null,
    /** Retry the presenter's recorded failed page; never substitute refresh. */
    val onRetry: (() -> Unit)? = null,
)

private data class PendingTopicRemoval(
    val row: MiuixTopicRow,
    val title: String,
    val message: String,
    val actionText: String,
)

/**
 * Builds the Miuix page that replaces a legacy topic-list fragment view. The classic view is
 * kept (hidden) so ButterKnife bindings, presenters and observers keep working unchanged.
 */
fun miuixTopicListView(
    classicView: View?,
    activity: Activity,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
): View {
    val compose = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            NgaMiuixTheme {
                MiuixTopicListPage(activity, state, callbacks)
            }
        }
    }
    if (classicView == null) return compose
    classicView.visibility = View.GONE
    return android.widget.FrameLayout(activity).apply {
        addView(classicView, ViewGroup.LayoutParams(0, 0))
        addView(compose, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
}

@Composable
private fun MiuixTopicListPage(
    activity: Activity,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
) {
    val chrome = (activity as? MiuixChromeOwner)?.miuixChrome
    val menu = rememberHostOptionsMenu(activity)
    @OptIn(ExperimentalFoundationApi::class)
    val listState = rememberLazyListState(cacheWindow = LazyLayoutCacheWindow(ahead = 480.dp, behind = 240.dp))
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<PendingTopicRemoval?>(null) }
    fun requestDelete(row: MiuixTopicRow, message: String) {
        pendingDelete = PendingTopicRemoval(row, state.removalTitle, message, state.removalActionText)
    }
    val boardKeys = state.boardTabs.map { it.key }
    val boardOwner = state.boardOwnerToken
    val boardSelected = state.boardSelectedKey
    val boardPolicy = remember { BoardSubTabsPagerState() }
    val pager = rememberPagerState(initialPage = boardKeys.indexOf(boardSelected).coerceAtLeast(0)) {
        boardKeys.size.coerceAtLeast(1)
    }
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
    fun commitBoard(ticket: BoardSubTabsPagerState.Ticket, index: Int) {
        boardPolicy.settled(ticket, index)?.let { selected ->
            boardIndicator = null
            pendingDelete = null
            currentBoardSelection?.invoke(selected.ownerToken, selected.key)
        }
    }
    fun finishBoardIndicator(indicator: BoardSubTabsPagerState.Indicator) {
        boardPolicy.indicatorSettled(indicator)?.let { selected ->
            boardIndicator = null
            pendingDelete = null
            currentBoardSelection?.invoke(selected.ownerToken, selected.key)
        }
    }
    val indicatorFinished by rememberUpdatedState<(Int, Any?) -> Unit> { index, token ->
        val indicator = token as? BoardSubTabsPagerState.Indicator ?: return@rememberUpdatedState
        if (indicator.selectedIndex == index) finishBoardIndicator(indicator)
    }
    fun moveBoard(move: BoardSubTabsPagerState.Move, animate: Boolean) {
        moveJob?.cancel()
        boardTicket = move.ticket
        boardIndicator = boardPolicy.preview(move.ticket, move.index)
        moveJob = scope.launch {
            if (animate) pager.animateScrollToPage(move.index) else pager.scrollToPage(move.index)
            commitBoard(move.ticket, pager.settledPage)
        }
    }
    LaunchedEffect(boardOwner, boardKeys, boardSelected) {
        val alignment = boardPolicy.sync(boardOwner, boardKeys, boardSelected)
        renderedScope = boardPolicy.scope
        if (alignment != null) moveBoard(alignment, animate = false)
    }
    LaunchedEffect(pager, tabScope) {
        pager.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                moveJob?.cancel()
                boardTicket = tabScope?.let { boardPolicy.drag(it, pager.currentPage) }
                boardIndicator = boardTicket?.let { boardPolicy.preview(it, pager.currentPage) }
            } else if (interaction is DragInteraction.Cancel) {
                currentTicket?.let { ticket ->
                    boardPolicy.cancel(ticket)?.let { moveBoard(it, animate = false) }
                        ?: run { boardTicket = null; boardIndicator = null }
                }
            }
        }
    }
    LaunchedEffect(pager, boardOwner, boardKeys) {
        snapshotFlow {
            Triple(pager.isScrollInProgress, pager.settledPage, pager.currentPage)
        }.distinctUntilChanged().collect { (moving, settledIndex, previewIndex) ->
            currentTicket?.let { ticket ->
                if (moving) {
                    boardPolicy.moving(ticket)
                    previewBoard(ticket, BoardSubTabsPagerState.previewIndex(previewIndex, boardKeys.size))
                } else {
                    previewBoard(ticket, settledIndex)
                    commitBoard(ticket, settledIndex)
                }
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
        actions = { MiuixHostMenuActions(activity, menu) },
        topBarExtra = {
            if (state.boardTabs.size > 1) {
                key(boardOwner, boardKeys) {
                BoardSubTabsBar(
                    tabs = state.boardTabs,
                    selectedKey = boardKeys.getOrNull(boardTicket?.target ?: pager.currentPage)
                        ?: state.boardSelectedKey,
                    onSelect = { key ->
                        tabScope?.let { owner -> boardPolicy.click(owner, key) }
                            ?.let { moveBoard(it, animate = true) }
                    },
                    animationToken = boardIndicator,
                    onAnimationFinished = indicatorFinished,
                    backgroundBlurred = true,
                )
                }
            }
        },
        floatingActionButton = {
            val fab = callbacks.fab
            if (fab != null) {
                MiuixSlidingFabVisibility(state.fabVisible) {
                    MiuixAddButton(onClick = fab, contentDescription = "发帖")
                }
            }
        },
        onTitleClick = callbacks.onTitleClick?.let { titleClick ->
            {
                scope.launch { listState.scrollToItem(0) }
                titleClick()
            }
        },
        // Compose topic rows only: the page's single sampler already feeds topBarExtra.
        // Keep MiuixReaderShell's native WebView on its separate capture=false path.
        captureContentForBlur = true,
    ) { page ->
        if (boardKeys.size > 1 && boardOwner.isNotBlank()) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                key = { index -> boardKeys.getOrNull(index) ?: "board-pending" },
            ) { index ->
                // Only the committed route can display the single adapter snapshot. A page
                // waiting for header/pager completion must show progress, not a blank surface.
                if (boardKeys.getOrNull(index) == boardSelected) {
                    TopicListBody(page, state, callbacks, listState, ::requestDelete)
                } else {
                    MiuixLoading(Modifier.fillMaxSize().padding(top = page.padding.calculateTopPadding()))
                }
            }
        } else {
            TopicListBody(page, state, callbacks, listState, ::requestDelete)
        }
    }
    val delete = pendingDelete
    val canDelete = delete != null && state.rows.any { it.key == delete.row.key && it.source === delete.row.source }
    LaunchedEffect(delete, canDelete) {
        if (delete != null && !canDelete) pendingDelete = null
    }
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
    // A source change is not a pull gesture. Do not compose refresh or empty/retry content
    // until the actual first receipt arrives; refreshing=false alone is not a data receipt.
    if (state.initialLoading) {
        MiuixLoading(Modifier.fillMaxSize().padding(page.padding).testTag("topic-source-loading"))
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
                MiuixMessage(
                    text = state.localEmptyText ?: state.emptyText,
                    modifier = Modifier.padding(top = page.padding.calculateTopPadding()),
                )

            else -> TopicLazyList(page, state, callbacks, listState, onRequestDelete)
        }
    }
    val refresh = callbacks.onRefresh.takeIf { state.canRefresh }
    if (refresh == null) {
        list()
    } else {
        MiuixPullToRefresh(
            page = page,
            modifier = Modifier.testTag("topic-pull-refresh"),
            isRefreshing = state.refreshing && !state.initialLoading && !state.appending,
            onRefresh = refresh,
        ) {
            list()
        }
    }
}

@Composable
private fun TopicLazyList(
    page: MiuixPageContent,
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
    listState: LazyListState,
    onRequestDelete: (MiuixTopicRow, String) -> Unit,
) {
    val rows = state.rows
    val fabScroll = remember(callbacks, listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Actual child consumption only; negative Compose Y means browsing downward.
                callbacks.onScroll?.invoke(
                    -consumed.y,
                    source == NestedScrollSource.UserInput && consumed.y != 0f,
                    !listState.canScrollBackward,
                )
                return Offset.Zero
            }
        }
    }
    val loadNextPage by rememberUpdatedState(callbacks.onLoadNextPage)
    LaunchedEffect(listState, state) {
        val pageGate = TopicPageGate()
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            val tail = state.rows.lastOrNull()?.takeIf { row -> visible.any { it.key == row.key } }
            Triple(tail, state.canLoadNextPage, state.nextPage)
        }.collect { (tail, enabled, nextPage) ->
            if (pageGate.tryRequest(tail, enabled, nextPage)) loadNextPage()
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(page.scrollModifier)
            .nestedScroll(fabScroll),
        contentPadding = miuixListPadding(page.padding, extraBottom = if (callbacks.fab != null) 96.dp else 12.dp),
    ) {
        item(key = "top-gap") { Box(Modifier.padding(top = 12.dp)) }
        if (state.failedPage == 1 && state.localEmptyText == null) {
            item(key = "first-load-error") {
                TopicLoadError(state, callbacks, Modifier.testTag("topic-first-error"))
            }
        }
        itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, _ -> "topic" }) { _, row ->
            // One card per topic, like HyperOS list cards; cards are separated by spacing.
            Card(
                modifier = Modifier
                    .padding(horizontal = MiuixCardHorizontalMargin)
                    .padding(bottom = 10.dp),
            ) {
                val onClick = remember(row, callbacks) { { callbacks.onClick(row) } }
                val onLongClick: (() -> Unit)? = if (state.removalActionText.isNotEmpty()) {
                    callbacks.deleteConfirmText?.let { confirm ->
                        { confirm(row)?.let { onRequestDelete(row, it) }; Unit }
                    }
                } else null
                TopicRowContent(
                    row = row,
                    titleSizeSp = state.titleSizeSp,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
            }
        }
        item(key = "footer") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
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

/** A bounded list notice: unlike MiuixMessage it must not consume a full page at the footer. */
@Composable
private fun TopicLoadError(
    state: MiuixTopicListState,
    callbacks: MiuixTopicListCallbacks,
    modifier: Modifier = Modifier,
) {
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
            TextButton(
                text = stringResource(R.string.btn_reload),
                onClick = { if (state.canRetry) retry() },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun TopicRowContent(
    row: MiuixTopicRow,
    titleSizeSp: Float,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = MiuixTheme.colorScheme
    val summaryColor = colors.onSurfaceVariantSummary
    val title = row.styledTitle(colors.onSurfaceVariantSummary, colors.primary)
    var titleLayout by remember(title, titleSizeSp) { mutableStateOf<TextLayoutResult?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1.copy(fontSize = titleSizeSp.sp),
            color = colors.onSurfaceContainer,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.miuixTitleTagBackgrounds(
                layout = { titleLayout },
                ranges = row.titleTagRanges,
                color = colors.surfaceContainerHighest,
            ),
            onTextLayout = { titleLayout = it },
        )
        if (row.summary != null) {
            Text(
                text = row.summary,
                style = MiuixTheme.textStyles.body2,
                color = summaryColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Author and last replier share the start; the reply count is pinned to the end so
            // counts line up across rows regardless of name lengths.
            if (row.author != null) {
                Icon(NgaMiuixIcons.Person, contentDescription = null, tint = summaryColor, modifier = Modifier.size(15.dp))
            }
            MetaText(
                text = row.people,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp, end = 12.dp),
            )
            if (row.replies != null) {
                // Fixed-width end column: icon and count line up at the right edge in every row.
                Row(
                    modifier = Modifier.widthIn(min = 56.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NgaMiuixIcons.Reply, contentDescription = null, tint = summaryColor, modifier = Modifier.size(15.dp))
                    MetaText(row.replies, Modifier.padding(start = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun MetaText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Miuix replacements for the classic marker colours of TopicTitleHelper: the board suffix
 * (text_color_disabled, a beige meant for the cream classic background) and the attachment
 * marker (title_orange) become Miuix summary and primary colours. Author-chosen title colours
 * (red, blue, green, silver) keep their meaning and stay as they are.
 */
private class MiuixTitleColors(val subtle: Color, val accent: Color)

private val ClassicSubtleColors = setOf(0xFFC4BEAE.toInt(), 0xFF6F6F6F.toInt())
private val ClassicAccentColors = setOf(0xFFA06700.toInt())

/** Converts the classic Spanned title into Compose styles, keeping the NGA title colours. */
private fun CharSequence.toAnnotatedString(miuix: MiuixTitleColors): AnnotatedString {
    val spanned = this as? Spanned ?: return AnnotatedString(toString())
    return buildAnnotatedString {
        append(spanned.toString())
        spanned.getSpans(0, spanned.length, Any::class.java).forEach { span ->
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < 0 || end <= start) return@forEach
            val style = when (span) {
                // Search highlights remain on the text layer, above the Miuix tag underlay.
                is BackgroundColorSpan -> SpanStyle(background = Color(span.backgroundColor))
                is ForegroundColorSpan -> SpanStyle(
                    color = when (span.foregroundColor) {
                        in ClassicSubtleColors -> miuix.subtle
                        in ClassicAccentColors -> miuix.accent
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
