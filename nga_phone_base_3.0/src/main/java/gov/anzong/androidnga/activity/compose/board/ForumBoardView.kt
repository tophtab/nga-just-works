package gov.anzong.androidnga.activity.compose.board

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import com.justwen.androidnga.ui.compose.widget.SharedMiuixTabRow
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import android.content.SharedPreferences
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.window.layout.WindowMetricsCalculator
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveShapes
import com.justwen.androidnga.ui.compose.expressive.isExpressiveComposition
import com.justwen.androidnga.ui.compose.miuix.BoardTabBlurSurface
import com.justwen.androidnga.ui.compose.miuix.isMiuixComposition
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import com.justwen.androidnga.ui.compose.widget.BoardTabsOverlay
import com.justwen.androidnga.ui.compose.widget.PagerInteractionState
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.drawer.LocalMiuixHomeContentTopPadding
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationPolicy
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.core.board.data.BoardEntity
import gov.anzong.androidnga.ui.TabletSplit
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

private val COMPACT_HOME_MAX_WIDTH = 480.dp
private const val HOME_LAYOUT_FILL = "fill"
private const val HOME_LAYOUT_COMPACT = "compact"
private const val MULTI_ACCOUNT_HINT = "建议登录多个账号，可有效改善跳转系统浏览器问题"

@Suppress("ModifierParameter")
@Composable
fun ForumBoardView(
    forumBoardViewModel: ForumBoardViewModel,
    pagerUserScrollEnabled: Boolean = true,
    pagerModifier: Modifier = Modifier,
    onPagerInteractionChanged: ((PagerInteractionState?) -> Unit)? = null,
    onFavoriteReorderActiveChanged: (Boolean) -> Unit = {},
) {
    val boards by forumBoardViewModel.boardLiveData.collectAsState()
    val compact = rememberHomeLayoutCompact() &&
        TabletSplit.isTabletSmallestWidth(LocalConfiguration.current.smallestScreenWidthDp) &&
        homeFillsScreen()
    var favoriteReorderActive by remember { mutableStateOf(false) }
    var tabReorderActive by remember { mutableStateOf(false) }
    var homeOrderSnapshot by remember { mutableStateOf<List<String>?>(null) }
    val currentOnFavoriteReorderActiveChanged by rememberUpdatedState(onFavoriteReorderActiveChanged)

    DisposableEffect(Unit) {
        currentOnFavoriteReorderActiveChanged(false)
        onDispose {
            homeOrderSnapshot?.let(forumBoardViewModel::cancelHomeBoardReorder)
            homeOrderSnapshot = null
            favoriteReorderActive = false
            tabReorderActive = false
            currentOnFavoriteReorderActiveChanged(false)
        }
    }
    if (boards.isEmpty()) return
    val boardContentRevision = forumBoardViewModel.boardContentRevision
    val boardTabTitles = remember(boards, boardContentRevision) { boards.map { it.name } }
    val boardTabKeys = remember(boards, boardContentRevision) { boards.map { it.id } }

    val miuix = isMiuixComposition
    val boardSurface = if (miuix) rememberMiuixChromeSurface(captureContent = true) else null
    val boardContent: @Composable (Int) -> Unit = { pageIndex ->
        HomePage(compact) {
            ForumBoardContent(
                index = pageIndex,
                forumBoardViewModel = forumBoardViewModel,
                includeSystemBottomInset = miuix,
            ) { active ->
                favoriteReorderActive = active
                currentOnFavoriteReorderActiveChanged(active)
            }
        }
    }
    val overlayContent: (@Composable (Int, Dp) -> Unit)? = if (miuix) {
        { pageIndex, headerHeight ->
            CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides headerHeight) { boardContent(pageIndex) }
        }
    } else null

    val renderTabs: @Composable () -> Unit = {
        val bookmarkSize by forumBoardViewModel.bookmarkSizeLiveData.collectAsState()
        TabLayoutWithPager(
            tabs = boardTabTitles,
            initialPage = if (bookmarkSize > 0) 0 else 1,
            userScrollEnabled = pagerUserScrollEnabled && !favoriteReorderActive && !tabReorderActive,
            pagerModifier = pagerModifier.then(boardSurface?.contentModifier ?: Modifier),
            onPagerInteractionChanged = onPagerInteractionChanged,
            tabKeys = boardTabKeys,
            reorderableTabRange = if (boards.size > 1) 1..boards.lastIndex else null,
            onTabReorderStart = { if (it != "bookmark") homeOrderSnapshot = forumBoardViewModel.beginHomeBoardReorder() },
            onTabReorderMove = { from, to -> from > 0 && to > 0 && forumBoardViewModel.moveHomeBoard(from - 1, to - 1) },
            onTabReorderCommit = { homeOrderSnapshot?.let(forumBoardViewModel::commitHomeBoardReorder); homeOrderSnapshot = null },
            onTabReorderCancel = { homeOrderSnapshot?.let(forumBoardViewModel::cancelHomeBoardReorder); homeOrderSnapshot = null },
            onTabReorderActiveChanged = { tabReorderActive = it },
            overlayTabs = miuix,
            tabsTopPadding = if (miuix) LocalMiuixHomeContentTopPadding.current else 0.dp,
            overlayPageContent = overlayContent,
            content = boardContent,
        )
    }
    if (boardSurface != null) BoardTabBlurSurface(boardSurface, renderTabs) else renderTabs()
}

@Composable
fun MiuixForumBoardCategories(
    forumBoardViewModel: ForumBoardViewModel,
    includeSystemBottomInset: Boolean,
    contentBottomPadding: Dp,
) {
    val boards by forumBoardViewModel.boardLiveData.collectAsState()
    val boardContentRevision = forumBoardViewModel.boardContentRevision
    val categories = remember(boards, boardContentRevision) {
        MiuixHomeNavigationPolicy.allBoardIndices(boards.map { it.id }).map { boards[it] }
    }
    val categoryTitles = remember(categories, boardContentRevision) { categories.map { it.name } }
    val categoryKeys = remember(categories, boardContentRevision) { categories.map { it.id } }
    val boardIndexById = remember(boards, boardContentRevision) { boards.withIndex().associate { it.value.id to it.index } }
    val currentCategories = rememberUpdatedState(categories)
    if (categories.isEmpty()) {
        Box(Modifier.fillMaxSize())
        return
    }
    val boardSurface = rememberMiuixChromeSurface(captureContent = true)
    val topPadding = LocalMiuixHomeContentTopPadding.current
    BoardTabBlurSurface(boardSurface) {
        TabLayoutWithPager(
            tabs = categoryTitles,
            tabKeys = categoryKeys,
            initialPage = 0,
            userScrollEnabled = false,
            pagerModifier = Modifier.fillMaxSize().then(boardSurface.contentModifier),
            overlayTabs = true,
            tabsTopPadding = topPadding,
            overlayPageContent = { page, headerHeight ->
                CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides headerHeight) {
                    val id = currentCategories.value.getOrNull(page)?.id
                    val index = boardIndexById[id]
                    if (index != null) MiuixAdaptiveHomePage {
                        ForumBoardContent(index, forumBoardViewModel, includeSystemBottomInset, contentBottomPadding)
                    }
                }
            },
        )
    }
}

@Composable
fun MiuixAdaptiveHomePage(content: @Composable () -> Unit) {
    val compactSetting = rememberHomeLayoutCompact()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val tablet = remember(context, configuration) { TabletSplit.isTabletDevice(context) }
    val fillsScreen = homeFillsScreen()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        HomePage(compactMiuixHomeLayout(compactSetting, tablet, fillsScreen, maxWidth.value), content)
    }
}

@Composable
private fun HomePage(compact: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.then(if (compact) Modifier.widthIn(max = COMPACT_HOME_MAX_WIDTH) else Modifier).fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun rememberHomeLayoutCompact(): Boolean {
    var compact by remember { mutableStateOf(readHomeLayoutCompact()) }
    DisposableEffect(Unit) {
        val preferences = PreferenceUtils.getDefaultPreferences()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PreferenceKey.KEY_HOME_LAYOUT) compact = readHomeLayoutCompact()
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return compact
}

private fun readHomeLayoutCompact(): Boolean =
    PreferenceUtils.getData(PreferenceKey.KEY_HOME_LAYOUT, HOME_LAYOUT_FILL) == HOME_LAYOUT_COMPACT

@Composable
private fun homeFillsScreen(): Boolean {
    val activity = LocalActivity.current ?: return true
    val configuration = LocalConfiguration.current
    return remember(activity, configuration) {
        val metrics = WindowMetricsCalculator.getOrCreate()
        metrics.computeCurrentWindowMetrics(activity).bounds.width() >=
            metrics.computeMaximumWindowMetrics(activity).bounds.width()
    }
}

@Composable
fun ForumBoardGroupView(board: BoardEntity) {
    if (isMiuixComposition) {
        SmallTitle(text = board.name)
        return
    }
    if (isExpressiveComposition) {
        val scheme = MaterialTheme.colorScheme
        Row(
            modifier = Modifier
                .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                .clip(ExpressiveShapes.pill)
                .background(scheme.tertiaryContainer)
                .padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.default_board_icon),
                contentDescription = "",
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = board.name,
                color = scheme.onTertiaryContainer,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        return
    }
    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
        Image(painterResource(R.drawable.default_board_icon), contentDescription = "", modifier = Modifier.size(24.dp))
        Text(
            text = board.name,
            color = LocalClassicColors.current.textPrimary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun ForumBoardGridItemView(
    child: BoardEntity,
    forumBoardViewModel: ForumBoardViewModel,
    modifier: Modifier = Modifier,
    clickEnabled: Boolean = true,
) {
    val miuix = isMiuixComposition
    val expressive = !miuix && isExpressiveComposition
    val context = LocalContext.current
    val density = LocalDensity.current
    val sourceActivity = LocalActivity.current
    val tileInset = if (miuix || expressive) 10.dp else 4.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .padding(if (expressive) 5.dp else 4.dp)
            .fillMaxWidth()
            .then(
                when {
                    miuix -> Modifier.miuixBoardTile()
                    expressive -> Modifier
                        .clip(ExpressiveShapes.card)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    else -> Modifier
                },
            )
            .clickable { if (clickEnabled && sourceActivity != null) forumBoardViewModel.showTopicList(child, sourceActivity) },
    ) {
        Spacer(Modifier.height(tileInset))
        val resId = remember(child.fid, child.stid) { getResId(child) }
        val fallback = painterResource(R.drawable.default_board_icon)
        val painter = if (resId > 0) {
            painterResource(resId)
        } else {
            val imageRequest = remember(child.iconUrl, context, density, expressive) {
                ImageRequest.Builder(context)
                    .data(child.iconUrl)
                    .size(boardIconRequestSizePx(density, expressive))
                    .build()
            }
            rememberAsyncImagePainter(model = imageRequest, placeholder = fallback, error = fallback)
        }
        if (expressive) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(ExpressiveShapes.pill)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Image(painter = painter, contentDescription = "", modifier = Modifier.size(40.dp))
            }
        } else {
            Image(painter = painter, contentDescription = "", modifier = Modifier.size(48.dp))
        }
        Text(
            text = child.name,
            color = if (miuix) miuixBoardTextColor() else LocalClassicColors.current.textPrimary,
            style = if (expressive) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
            textAlign = if (expressive) TextAlign.Center else TextAlign.Start,
            maxLines = if (miuix || expressive) 1 else Int.MAX_VALUE,
            overflow = if (miuix || expressive) TextOverflow.Ellipsis else TextOverflow.Clip,
            modifier = Modifier
                .padding(vertical = 4.dp)
                .then(if (miuix || expressive) Modifier.padding(horizontal = 8.dp) else Modifier),
        )
        Spacer(Modifier.height(tileInset))
    }
}

internal fun boardIconRequestSizePx(density: Density, expressive: Boolean): Int =
    with(density) { (if (expressive) 40.dp else 48.dp).roundToPx().coerceAtLeast(1) }

private val boardIconIds = HashMap<Int, Int>()

private fun getResId(board: BoardEntity): Int {
    if (board.stid != 0) return 0
    return boardIconIds.getOrPut(board.fid) {
        val resName = if (board.fid > 0) "p${board.fid}" else "p_${abs(board.fid)}"
        ContextUtils.getResources().getIdentifier(resName, "drawable", ContextUtils.getContext().packageName)
    }
}

internal fun bookmarkDropHit(
    index: Int,
    count: Int,
    offset: IntOffset,
    size: IntSize,
    x: Float,
    y: Float,
): Boolean = index in 0 until count &&
    x >= offset.x && x <= offset.x + size.width &&
    y >= offset.y && y <= offset.y + size.height

private fun bookmarkDropTarget(
    visible: List<LazyGridItemInfo>,
    gridItemOffset: Int,
    bookmarkCount: Int,
    x: Float,
    y: Float,
): LazyGridItemInfo? = visible.firstOrNull {
    bookmarkDropHit(it.index - gridItemOffset, bookmarkCount, it.offset, it.size, x, y)
}

/** Only the group switcher needs a pinned surface and an extra grid inset. */
@Composable
private fun BookmarkPage(
    groups: BookmarkGroups,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onEdit: (BookmarkGroup) -> Unit,
    content: @Composable () -> Unit,
) {
    if (!isMiuixComposition) {
        Column(Modifier.fillMaxSize()) { content() }
        return
    }
    if (groups.items.size < 2) {
        MiuixAdaptiveHomePage(content)
        return
    }
    val surface = rememberMiuixChromeSurface()
    BoardTabBlurSurface(surface) {
        BoardTabsOverlay(LocalMiuixHomeContentTopPadding.current, tabsHeader = {
            Box(Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }) {
                SharedMiuixTabRow(
                    titles = groups.items.map { it.name },
                    keys = groups.items.map { it.id },
                    selectedIndex = groups.items.indexOfFirst { it.id == selectedId },
                    onSelect = { onSelect(groups.items[it].id) },
                    onLongClick = { onEdit(groups.items[it]) },
                )
            }
        }) { headerHeight ->
            Box(Modifier.fillMaxSize().then(surface.contentModifier)) {
                CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides headerHeight) {
                    MiuixAdaptiveHomePage(content)
                }
            }
        }
    }
}

@Composable
internal fun ForumBoardBookmarkContent(
    singleAccount: Boolean,
    forumBoardViewModel: ForumBoardViewModel,
    includeSystemBottomInset: Boolean = true,
    contentBottomPadding: Dp = 0.dp,
    onReorderActiveChanged: (Boolean) -> Unit = {},
) {
    val allBookmarks by forumBoardViewModel.bookmarkBoardsLiveData.collectAsState()
    val groups by forumBoardViewModel.bookmarkGroups.collectAsState()
    val miuix = isMiuixComposition
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var originalName by rememberSaveable { mutableStateOf("") }
    val groupId = if (miuix) groups.items.firstOrNull { it.id == selection }?.id ?: groups.firstId else null
    val bookmarks = remember(allBookmarks, groups, groupId) { groups.visible(allBookmarks, groupId) }
    val gridState = key(groupId) { rememberLazyGridState() }
    val coroutineScope = rememberCoroutineScope()
    val edgeSize = with(LocalDensity.current) { 72.dp.toPx() }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var draggedIndex by remember { mutableStateOf(-1) }
    var draggedOffset by remember { mutableStateOf(Offset.Zero) }
    var reorderSnapshot by remember { mutableStateOf<List<BoardEntity>?>(null) }
    var dragCandidate by remember { mutableStateOf<List<BoardEntity>?>(null, referentialEqualityPolicy()) }
    var suppressClickKey by remember { mutableStateOf<String?>(null) }

    fun finishReorder(commit: Boolean) {
        val snapshot = reorderSnapshot ?: return
        val candidate = dragCandidate
        reorderSnapshot = null
        dragCandidate = null
        if (candidate == null || candidate !== forumBoardViewModel.bookmarkBoardsLiveData.value) return
        if (BookmarkOrder.hasSameOrder(snapshot, candidate)) return
        if (commit) forumBoardViewModel.commitBookmarkReorder(snapshot)
        else forumBoardViewModel.cancelBookmarkReorder(snapshot, candidate)
    }

    fun finishDrag(commit: Boolean) {
        finishReorder(commit)
        val completedKey = draggedKey
        draggedKey = null
        draggedIndex = -1
        draggedOffset = Offset.Zero
        onReorderActiveChanged(false)
        coroutineScope.launch {
            withFrameNanos { }
            if (suppressClickKey == completedKey) suppressClickKey = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            finishReorder(commit = false)
            onReorderActiveChanged(false)
        }
    }

    val expressive = !miuix && isExpressiveComposition
    val inlineAccountHint = miuix && singleAccount
    val gridItemOffset = if (inlineAccountHint) 1 else 0

    if (miuix) editor?.let { id ->
        val original = if (id.isEmpty()) null else BookmarkGroup(id, originalName)
        // The model must compare against the exact snapshot used to build the edit,
        // not a newer value of the delegated state when the callback runs.
        val expected = groups
        BookmarkGroupSheet(expected, original, onSave = { updated, target ->
            forumBoardViewModel.editGroups(expected, updated).also { saved ->
                if (saved && (original == null || original.id == groupId)) selection = target
            }
        }, onClosed = { editor = null })
    }
    BookmarkPage(groups, groupId, onSelect = { if (draggedKey == null) selection = it },
        onEdit = { group ->
            if (draggedKey == null && editor == null) {
                editor = group.id
                originalName = group.name
            }
        }) {
        if (!miuix && singleAccount) {
            if (expressive) {
                Surface(
                    shape = ExpressiveShapes.itemCard,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = MULTI_ACCOUNT_HINT,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            } else {
                Text(
                    text = MULTI_ACCOUNT_HINT,
                    color = LocalClassicColors.current.textPrimary,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
        LazyVerticalGrid(
            columns = boardGridColumns(),
            state = gridState,
            contentPadding = PaddingValues(
                top = if (expressive) 0.dp else LocalMiuixHomeContentTopPadding.current,
                bottom = contentBottomPadding + if (expressive) 12.dp else 0.dp,
            ),
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
        ) {
            if (inlineAccountHint) {
                item(key = "__account_hint", span = { GridItemSpan(maxLineSpan) }) {
                    Text(MULTI_ACCOUNT_HINT, color = miuixBoardHintColor(), modifier = Modifier.padding(16.dp))
                }
            }
            itemsIndexed(bookmarks, key = { _, board -> bookmarkStableKey(board) }) { index, child ->
                val stableKey = bookmarkStableKey(child)
                val latestIndex by rememberUpdatedState(index)
                val isDragging = draggedKey == stableKey
                val accessibilityActions = listOf(
                    "上移" to (latestIndex - 1),
                    "下移" to (latestIndex + 1),
                    "置顶" to 0,
                    "置底" to bookmarks.lastIndex,
                ).map { (label, target) ->
                    CustomAccessibilityAction(label) { moveBookmarkWithPersistence(forumBoardViewModel, groupId, latestIndex, target) }
                }

                ForumBoardGridItemView(
                    child = child,
                    forumBoardViewModel = forumBoardViewModel,
                    clickEnabled = draggedKey == null && suppressClickKey != stableKey,
                    modifier = Modifier
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = draggedOffset.x
                                translationY = draggedOffset.y
                                shadowElevation = 12.dp.toPx()
                                alpha = 0.92f
                            }
                        }
                        .semantics { customActions = accessibilityActions }
                        .pointerInput(stableKey, gridItemOffset, edgeSize, groupId, groups) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    reorderSnapshot = forumBoardViewModel.beginBookmarkReorder()
                                    dragCandidate = forumBoardViewModel.bookmarkBoardsLiveData.value
                                    draggedKey = stableKey
                                    draggedIndex = latestIndex
                                    draggedOffset = Offset.Zero
                                    suppressClickKey = stableKey
                                    onReorderActiveChanged(true)
                                },
                                onDragCancel = { finishDrag(commit = false) },
                                onDragEnd = { finishDrag(commit = true) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val boards = forumBoardViewModel.bookmarkBoardsLiveData.value
                                    if (dragCandidate !== boards) return@detectDragGesturesAfterLongPress
                                    val visible = groups.visible(boards, groupId)
                                    val source = visible.getOrNull(draggedIndex)
                                    if (source == null || source.fid != child.fid || source.stid != child.stid) return@detectDragGesturesAfterLongPress
                                    draggedOffset += dragAmount

                                    val layoutInfo = gridState.layoutInfo
                                    // Several moves can arrive before the grid lays out the new order.
                                    // The drag offset is relative to the new slot, not the old key position.
                                    val draggedItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggedIndex + gridItemOffset }
                                        ?: return@detectDragGesturesAfterLongPress
                                    val origin = draggedItem.offset
                                    val offsetBeforeScroll = draggedOffset
                                    val centerX = origin.x + draggedItem.size.width / 2f + draggedOffset.x
                                    val centerY = origin.y + draggedItem.size.height / 2f + draggedOffset.y

                                    val scrollDelta = when {
                                        centerY < layoutInfo.viewportStartOffset + edgeSize ->
                                            -((layoutInfo.viewportStartOffset + edgeSize - centerY).coerceAtMost(edgeSize))
                                        centerY > layoutInfo.viewportEndOffset - edgeSize ->
                                            (centerY - (layoutInfo.viewportEndOffset - edgeSize)).coerceAtMost(edgeSize)
                                        else -> 0f
                                    }
                                    if (scrollDelta != 0f) draggedOffset += Offset(0f, gridState.dispatchRawDelta(scrollDelta))

                                    val target = bookmarkDropTarget(gridState.layoutInfo.visibleItemsInfo, gridItemOffset, visible.size, centerX, centerY)
                                    val targetIndex = target?.index?.minus(gridItemOffset) ?: return@detectDragGesturesAfterLongPress
                                    if (targetIndex != draggedIndex && forumBoardViewModel.moveBookmark(draggedIndex, targetIndex, groupId)) {
                                        // Anchor the viewport to its row instead of following a moved first key.
                                        val first = gridState.firstVisibleItemIndex
                                        if (draggedItem.index == first || target.index == first) {
                                            gridState.requestScrollToItem(first, gridState.firstVisibleItemScrollOffset)
                                        }
                                        dragCandidate = forumBoardViewModel.bookmarkBoardsLiveData.value
                                        draggedOffset = offsetBeforeScroll + Offset(
                                            (origin.x - target.offset.x).toFloat(),
                                            (origin.y - target.offset.y).toFloat(),
                                        )
                                        draggedIndex = targetIndex
                                    }
                                },
                            )
                        },
                )
            }
            if (miuix) {
                // Positional key: an empty grid must not keep this footer pinned after the first add.
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.bookmark_group_add),
                            modifier = Modifier.miuixRowClip().clickable(role = Role.Button) {
                                if (draggedKey == null && editor == null) editor = ""
                            }.heightIn(min = 48.dp).padding(horizontal = 16.dp).wrapContentHeight(),
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            if (includeSystemBottomInset) navigationBarSpacerItem()
        }
    }
}

@Composable
fun ForumBoardContent(
    index: Int,
    forumBoardViewModel: ForumBoardViewModel,
    includeSystemBottomInset: Boolean = true,
    contentBottomPadding: Dp = 0.dp,
    onReorderActiveChanged: (Boolean) -> Unit = {},
) {
    val boardData = forumBoardViewModel.getBoardData(index)
    if (boardData.type == BoardEntity.BoardType.BOOKMARK) {
        val accountState by UserManager.accountState.collectAsState()
        ForumBoardBookmarkContent(
            singleAccount = accountState.users.size == 1,
            forumBoardViewModel = forumBoardViewModel,
            includeSystemBottomInset = includeSystemBottomInset,
            contentBottomPadding = contentBottomPadding,
            onReorderActiveChanged = onReorderActiveChanged,
        )
        return
    }
    val revision = forumBoardViewModel.boardContentRevision
    val boardList = remember(boardData.id, revision) { boardRenderSnapshot(boardData) }
    val expressive = !isMiuixComposition && isExpressiveComposition
    LazyVerticalGrid(
        columns = boardGridColumns(),
        contentPadding = PaddingValues(
            top = if (expressive) 0.dp else LocalMiuixHomeContentTopPadding.current,
            bottom = contentBottomPadding + if (expressive) 12.dp else 0.dp,
        ),
        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
    ) {
        boardList.forEach { group ->
            if (group.board.type == BoardEntity.BoardType.GROUP) {
                item(span = { GridItemSpan(maxLineSpan) }) { ForumBoardGroupView(group.board) }
                items(group.children.size) { i -> ForumBoardGridItemView(group.children[i], forumBoardViewModel) }
            } else {
                item { ForumBoardGridItemView(group.board, forumBoardViewModel) }
            }
        }
        if (includeSystemBottomInset) navigationBarSpacerItem()
    }
}

private fun LazyGridScope.navigationBarSpacerItem() {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
    }
}

private fun moveBookmarkWithPersistence(
    forumBoardViewModel: ForumBoardViewModel, groupId: String?, from: Int, to: Int,
): Boolean {
    val snapshot = forumBoardViewModel.beginBookmarkReorder()
    if (!forumBoardViewModel.moveBookmark(from, to, groupId)) return false
    forumBoardViewModel.commitBookmarkReorder(snapshot)
    return true
}

private val BoardGridColumns: GridCells = object : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = (availableSize / 160.dp.roundToPx()).coerceIn(3, 8)
        val base = availableSize / count
        val remainder = availableSize % count
        return List(count) { base + if (it < remainder) 1 else 0 }
    }
}

private fun boardGridColumns(): GridCells = BoardGridColumns
