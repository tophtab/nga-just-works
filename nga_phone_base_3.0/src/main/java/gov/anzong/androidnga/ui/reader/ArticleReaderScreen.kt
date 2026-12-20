package gov.anzong.androidnga.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.justwen.androidnga.ui.compose.miuix.MiuixHostMenuActions
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuEntry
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
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.ui.miuix.MiuixReaderPageTabs
import gov.anzong.androidnga.ui.miuix.ReaderPaginationSelection
import gov.anzong.androidnga.ui.reader.body.PostBodyTokens
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.FloatingActionButtonDefaults as MiuixFabDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private val LocalArticleHostActivity = staticCompositionLocalOf<Activity?> { null }

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

fun articleReaderComposeView(
    context: Context,
    activity: Activity,
    stateFlow: StateFlow<ArticleReaderUiState>,
    isDark: Boolean,
    currentUserIdProvider: () -> String?,
    callbacks: ArticleReaderCallbacks,
): ComposeView = ComposeView(context).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        val uiState by stateFlow.collectAsState()
        CompositionLocalProvider(LocalArticleHostActivity provides activity) {
            ArticleReaderScreen(uiState, isDark, currentUserIdProvider(), callbacks)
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
) {
    val activity = LocalArticleHostActivity.current ?: LocalContext.current.findActivityOrNull()
    val pageNumbers = uiState.resolvedPageNumbers
    val pageCount = pageNumbers.size.coerceAtLeast(1)
    val selectedIndex = pageNumbers.indexOf(uiState.currentPage).coerceIn(0, pageCount - 1)
    var scrollToTopTrigger by remember { mutableIntStateOf(0) }
    var fabVisible by remember { mutableStateOf(true) }
    val fabScrollConnection = remember { createFabVisibilityScrollConnection { fabVisible = it } }
    LaunchedEffect(uiState.currentPage) { fabVisible = true }

    if (uiState.isMiuixStyle) {
        NgaMiuixTheme {
            val menu = rememberHostOptionsMenu(activity)
            val tokens = rememberMiuixPostBodyTokens(uiState.fontSizeSp, isDark)
            val pageLabels = remember(pageNumbers) { pageNumbers.map(Int::toString) }
            var pagination by remember { mutableStateOf(ReaderPaginationSelection()) }
            LaunchedEffect(pageLabels) { pagination = pagination.withPages(pageLabels) }
            LaunchedEffect(selectedIndex) { pagination = pagination.syncSelected(selectedIndex) }

            MiuixPage(
                title = uiState.title, modifier = modifier, largeTitle = false,
                navIcon = MiuixNavIcon.Back, onNavigationClick = callbacks.onBack,
                actions = { MiuixHostMenuActions(activity, menu) },
                onTitleClick = callbacks.onTitleClick, captureContentForBlur = true,
                topBarExtra = {
                    if (pageCount > 1) {
                        MiuixReaderPageTabs(
                            selection = pagination,
                            onTabSelected = { index ->
                                if (index in 0 until pageCount) {
                                    if (index == selectedIndex) scrollToTopTrigger++
                                    else { pagination = pagination.selectFromUser(index); callbacks.onPageSelected(pageNumbers[index]) }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp),
                        )
                    }
                },
                floatingActionButton = {
                    if (!uiState.isCacheMode) {
                        MiuixSlidingFabVisibility(fabVisible) {
                            MiuixReaderReplyFab(callbacks.onReplyTopic) { callbacks.onRefreshPage(uiState.currentPage) }
                        }
                    }
                },
            ) { page ->
                ArticleReaderPagerContent(uiState, tokens, currentUserId, scrollToTopTrigger, callbacks, page, Modifier.fillMaxSize().nestedScroll(fabScrollConnection))
            }
        }
    } else {
        AppM3Theme(darkTheme = isDark) {
            val tokens = rememberClassicPostBodyTokens(uiState.fontSizeSp, isDark)
            Scaffold(
                modifier = modifier,
                containerColor = MaterialTheme.colorScheme.background,
                topBar = { ClassicArticleTopAppBar(activity, uiState.title, callbacks.onBack, callbacks.onTitleClick) },
                floatingActionButton = {
                    if (!uiState.isCacheMode) {
                        AnimatedVisibility(fabVisible, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                            FloatingActionButton(
                                onClick = callbacks.onReplyTopic,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ) { Icon(Icons.Rounded.Edit, "回复") }
                        }
                    }
                },
            ) { innerPadding ->
                Column(Modifier.fillMaxSize().padding(innerPadding)) {
                    if (pageCount > 1) {
                        PrimaryScrollableTabRow(
                            selectedTabIndex = selectedIndex, edgePadding = 12.dp,
                            containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.primary,
                        ) {
                            for (index in 0 until pageCount) {
                                val pageNum = pageNumbers.getOrElse(index) { index + 1 }
                                Tab(
                                    selected = index == selectedIndex,
                                    onClick = { if (index == selectedIndex) scrollToTopTrigger++ else callbacks.onPageSelected(pageNum) },
                                    text = { Text("第 ${pageNum} 页", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                    }
                    ArticleReaderPagerContent(uiState, tokens, currentUserId, scrollToTopTrigger, callbacks, null, Modifier.weight(1f).fillMaxWidth().nestedScroll(fabScrollConnection))
                }
            }
        }
    }
}

@Composable
private fun ArticleReaderPagerContent(
    uiState: ArticleReaderUiState,
    tokens: PostBodyTokens,
    currentUserId: String?,
    scrollToTopTrigger: Int,
    callbacks: ArticleReaderCallbacks,
    miuixPage: MiuixPageContent?,
    modifier: Modifier = Modifier,
) {
    val pageNumbers = uiState.resolvedPageNumbers
    val pageCount = pageNumbers.size.coerceAtLeast(1)
    val pagerState = rememberPagerState(pageNumbers.indexOf(uiState.currentPage).coerceIn(0, pageCount - 1)) { pageCount }

    LaunchedEffect(uiState.currentPage, pageNumbers) {
        val targetIndex = pageNumbers.indexOf(uiState.currentPage).coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != targetIndex) {
            if (abs(pagerState.currentPage - targetIndex) <= 2) pagerState.animateScrollToPage(targetIndex)
            else pagerState.scrollToPage(targetIndex)
        }
    }

    val currentUiPage by rememberUpdatedState(uiState.currentPage)
    val currentPageNumbers by rememberUpdatedState(pageNumbers)
    val currentOnPageSelected by rememberUpdatedState(callbacks.onPageSelected)
    LaunchedEffect(pagerState) {
        var previousSettled = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { settled ->
            if (settled != previousSettled) {
                previousSettled = settled
                val pageNumber = currentPageNumbers.getOrNull(settled) ?: return@collect
                if (pageNumber != currentUiPage) currentOnPageSelected(pageNumber)
            }
        }
    }

    HorizontalPager(pagerState, modifier = modifier, key = { pageNumbers.getOrElse(it) { it + 1 } }) { pageIndex ->
        val pageNum = pageNumbers.getOrElse(pageIndex) { pageIndex + 1 }
        ArticleReaderPageBody(
            pageNum, pageNum == uiState.currentPage, uiState.pages[pageNum] ?: ArticlePageState.Idle,
            uiState, tokens, currentUserId, scrollToTopTrigger, callbacks, miuixPage,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArticleReaderPageBody(
    pageNumber: Int,
    isActivePage: Boolean,
    pageState: ArticlePageState,
    uiState: ArticleReaderUiState,
    tokens: PostBodyTokens,
    currentUserId: String?,
    scrollToTopTrigger: Int,
    callbacks: ArticleReaderCallbacks,
    miuixPage: MiuixPageContent?,
) {
    val listState = rememberLazyListState()
    val isActiveState by rememberUpdatedState(isActivePage)
    LaunchedEffect(scrollToTopTrigger) { if (scrollToTopTrigger > 0 && isActiveState) listState.animateScrollToItem(0) }

    var lastScrolledTargetPid by remember(pageNumber) { mutableIntStateOf(0) }
    LaunchedEffect(uiState.targetPid, pageState) {
        val targetPid = uiState.targetPid
        if (targetPid <= 0) lastScrolledTargetPid = 0
        else if (targetPid != lastScrolledTargetPid && pageState is ArticlePageState.Content) {
            val targetIndex = pageState.floors.indexOfFirst { it.pid == targetPid }
            if (targetIndex >= 0) { lastScrolledTargetPid = targetPid; listState.animateScrollToItem(targetIndex) }
        }
    }

    when (pageState) {
        ArticlePageState.Idle, ArticlePageState.Loading -> if (miuixPage != null) {
            MiuixLoading(Modifier.fillMaxSize().padding(top = miuixPage.padding.calculateTopPadding()))
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }

        is ArticlePageState.Error -> {
            val message = pageState.message.ifBlank { "加载失败" }
            if (miuixPage != null) {
                MiuixMessage(text = message, actionText = "重试", onAction = { callbacks.onRefreshPage(pageNumber) }, modifier = Modifier.fillMaxSize().padding(top = miuixPage.padding.calculateTopPadding()))
            } else {
                Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { callbacks.onRefreshPage(pageNumber) }) { Text("重试") }
                }
            }
        }

        is ArticlePageState.Content -> {
            val bottomClearance = if (uiState.isCacheMode) 16.dp else 88.dp
            val listContent: @Composable (Modifier, PaddingValues) -> Unit = { listModifier, padding ->
                LazyColumn(state = listState, modifier = listModifier, contentPadding = padding) {
                    if (pageState.floors.isEmpty()) {
                        item(key = "empty_$pageNumber") {
                            if (miuixPage != null) MiuixMessage(text = "暂无内容", modifier = Modifier.fillParentMaxSize())
                            else Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                                Text("暂无内容", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(pageState.floors, key = { "${it.pid}_${it.lou}" }) { floor ->
                            ArticleFloorCard(
                                floor = floor, tokens = tokens, showImages = uiState.showImages,
                                showAvatars = uiState.showAvatars, showSignature = uiState.showSignatures,
                                isHighlighted = uiState.highlightPid > 0 && floor.pid == uiState.highlightPid,
                                isCacheMode = uiState.isCacheMode,
                                isCurrentUser = !currentUserId.isNullOrBlank() && !floor.isAnonymous && floor.authorId.isNotBlank() && floor.authorId == currentUserId,
                                callbacks = callbacks,
                            )
                        }
                    }
                }
            }
            if (miuixPage != null) {
                val basePadding = miuixListPadding(miuixPage.padding, extraBottom = bottomClearance)
                MiuixPullToRefresh(miuixPage, pageState.isRefreshing, { callbacks.onRefreshPage(pageNumber) }) {
                    listContent(
                        Modifier.fillMaxSize().then(miuixPage.scrollModifier),
                        PaddingValues(top = basePadding.calculateTopPadding() + 6.dp, bottom = basePadding.calculateBottomPadding()),
                    )
                }
            } else {
                PullToRefreshBox(pageState.isRefreshing, { callbacks.onRefreshPage(pageNumber) }, Modifier.fillMaxSize()) {
                    listContent(Modifier.fillMaxSize(), PaddingValues(bottom = bottomClearance))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClassicArticleTopAppBar(activity: Activity?, title: String, onBack: () -> Unit, onTitleClick: () -> Unit) {
    val menuEntries = rememberHostOptionsMenu(activity)
    val promoted = remember(menuEntries) { menuEntries.filter { it.asAction && it.icon != null }.take(2) }
    val overflow = remember(menuEntries, promoted) { menuEntries.filterNot { it in promoted } }
    var overflowExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(onClick = onTitleClick)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
        actions = {
            promoted.forEach { entry -> ClassicReaderHostActionIconButton(entry) { activity?.performHostMenuItem(entry.item) } }
            if (overflow.isNotEmpty()) {
                Box {
                    IconButton(onClick = { overflowExpanded = true }) { Icon(Icons.Rounded.MoreVert, "更多选项") }
                    DropdownMenu(overflowExpanded, { overflowExpanded = false }) {
                        overflow.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(entry.title) },
                                enabled = entry.enabled,
                                onClick = { overflowExpanded = false; activity?.performHostMenuItem(entry.item) },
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
private fun ClassicReaderHostActionIconButton(entry: MiuixMenuEntry, onClick: () -> Unit) {
    val iconSizePx = with(LocalDensity.current) { 24.dp.toPx().roundToInt().coerceAtLeast(1) }
    val bitmap = remember(entry.icon, iconSizePx) {
        entry.icon?.let { (it.constantState?.newDrawable()?.mutate() ?: it).toBitmap(iconSizePx, iconSizePx).asImageBitmap() }
    }
    IconButton(onClick = onClick, enabled = entry.enabled) {
        if (bitmap != null) Icon(bitmap, entry.title, Modifier.size(24.dp))
    }
}

@Composable
private fun MiuixReaderReplyFab(onClick: () -> Unit, onLongPressRefresh: () -> Unit) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPressRefresh)
    MiuixSurface(
        modifier = Modifier
            .semantics { role = Role.Button; contentDescription = "回复" }
            .pointerInput(Unit) { detectTapGestures(onTap = { currentOnClick() }, onLongPress = { currentOnLongPress() }) },
        shape = CircleShape,
        color = MiuixTheme.colorScheme.primary,
        shadowElevation = MiuixFabDefaults.ShadowElevation,
    ) {
        Box(Modifier.defaultMinSize(MiuixFabDefaults.MinWidth, MiuixFabDefaults.MinHeight), contentAlignment = Alignment.Center) {
            MiuixIcon(MiuixIcons.Edit, contentDescription = null, tint = MiuixTheme.colorScheme.onPrimary)
        }
    }
}

private fun createFabVisibilityScrollConnection(onVisibilityChange: (Boolean) -> Unit) = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput) {
            if (consumed.y < -6f) onVisibilityChange(false) else if (consumed.y > 6f) onVisibilityChange(true)
        }
        return Offset.Zero
    }
}
