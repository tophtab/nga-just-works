package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeTopBar
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager

import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow


import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import coil.compose.rememberAsyncImagePainter
import com.justwen.androidnga.ui.compose.miuix.MiuixAction
import com.justwen.androidnga.ui.compose.miuix.MiuixActions
import com.justwen.androidnga.ui.compose.miuix.MiuixPopupMenu
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.toMiuixAction
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TabLayoutWithPager
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.ForumBoardContent
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.activity.compose.board.MiuixAdaptiveHomePage
import gov.anzong.androidnga.ui.TabletSplit

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import sp.phone.common.User
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text

import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowListPopup

internal class MiuixDrawerEntry(val title: String, val icon: ImageVector, val onClick: () -> Unit)

/** Scrollable bodies reserve this inside contentPadding, never by shrinking the viewport. */
internal val LocalMiuixHomeContentTopPadding = staticCompositionLocalOf { 0.dp }

/** Fixed three destinations share one host across phone/rail/style changes. */
@Composable
internal fun MiuixHomeScreen(
    title: String,
    menu: List<OptionMenuData>,
    forumBoardViewModel: ForumBoardViewModel,
    entries: List<MiuixDrawerEntry>,
    onNotifications: () -> Unit,
    onLogin: () -> Unit,
    onAccountClick: (User?, Int) -> Unit,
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
        var accountMenuOpen by remember { mutableStateOf(false) }
        var profileActions by remember { mutableStateOf(emptyList<MiuixDrawerEntry>()) }
        val profileActive by remember {
            derivedStateOf {
                selectedId == "profile" && !navigationPending && !pager.isScrollInProgress
                    && pager.settledPage == 2 && pager.currentPageOffsetFraction == 0f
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
        LaunchedEffect(pager) {
            pager.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    ++navigationTicket
                    navigationJob?.cancel()
                    navigationJob = null
                    navigationPending = false
                    selectedId = ids[pager.currentPage]
                }
            }
        }

        val context = LocalContext.current
        val tablet = LocalConfiguration.current.let { TabletSplit.isTabletDevice(context) }
        val navigationSurface = miuixHomeNavigationSurface(config.style)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val persistentRail = MiuixHomeNavigationPolicy.rail(tablet, maxWidth.value, MIUIX_HOME_RAIL_WIDTH_DP)
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MiuixTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    // The bar spans both the rail and page, so the title is window-centred.
                    MiuixChromeTopBar(navigationSurface.chrome) {
                    SmallTopAppBar(
                        title = title,
                        color = navigationSurface.chrome.topBarColor,
                        actionIconPadding = MiuixCardHorizontalMargin,
                        navigationIcon = {
                            if (!persistentRail) MiuixHomeAccount(onAccountClick, onLogin, false,
                                accountMenuOpen, { accountMenuOpen = true }, { accountMenuOpen = false })
                        },
                        actions = {
                            val profileHasActions = profileActive && profileActions.isNotEmpty()
                            // These two legacy home routes are already present in the profile's
                            // qualified actions. Other global tools remain available unchanged.
                            val homeMenu = menu.filter {
                                !profileHasActions || !(it.title == "我的主题" || it.title == "我的回复")
                            }
                            MiuixActions(buildList {
                                homeMenu.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW }.forEach { add(it.toMiuixAction()) }
                                add(MiuixAction("最近被喷", icon = MiuixNotificationBell, alwaysShow = true,
                                    badgeCount = notificationCount, onClick = onNotifications))
                                if (profileActive) profileActions.forEach { entry -> add(MiuixAction(entry.title, onClick = entry.onClick)) }
                                homeMenu.filter { it.type != OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW }.forEach { add(it.toMiuixAction()) }
                                entries.forEach { entry -> add(MiuixAction(entry.title, onClick = entry.onClick)) }
                            }, fitAllItems = true)
                        },
                    )
                    }
                },
                bottomBar = {
                    if (!persistentRail) navigationSurface.bottomBar(selectedId, select)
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
                        if (persistentRail) MiuixHomeCategoryRail(selectedId, header = {
                            MiuixHomeAccount(onAccountClick, onLogin, true,
                                accountMenuOpen, { accountMenuOpen = true }, { accountMenuOpen = false })
                        }, onSelect = select)
                    }
                    CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides padding.calculateTopPadding()) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        key = { page -> ids[page] },
                        // Only the outer pager owns horizontal swipes. Long-press grid reorder
                        // temporarily locks navigation; category labels remain click-selectable.
                        userScrollEnabled = !favoriteReordering,
                        // Three lightweight fixed hosts stay mounted. Profile network work
                        // remains gated by settled visibility, not composition/preloading.
                        beyondViewportPageCount = ids.lastIndex,
                    ) { page ->
                        when (ids[page]) {
                            "bookmark" -> MiuixAdaptiveHomePage {
                                val boards by forumBoardViewModel.boardLiveData.observeAsState(emptyList())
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
                                onAccountMenu = { accountMenuOpen = true },
                                onActionsChanged = { profileActions = it },
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiuixAllBoardsPage(viewModel: ForumBoardViewModel, includeSystemBottomInset: Boolean, contentBottomPadding: Dp) {
    val boards by viewModel.boardLiveData.observeAsState(emptyList())
    val indices = MiuixHomeNavigationPolicy.allBoardIndices(boards.map { it.id })
    val categories = indices.map { boards[it] }
    val currentCategories = rememberUpdatedState(categories)
    if (categories.isEmpty()) {
        Box(Modifier.fillMaxSize())
        return
    }
    // Fixed tabs stay below the root bar; only grid contentPadding avoids the
    // headers, allowing its actual viewport to continue behind the blur surface.
    val topPadding = LocalMiuixHomeContentTopPadding.current
    TabLayoutWithPager(
        tabs = categories.map { it.name },
        tabKeys = categories.map { it.id },
        initialPage = 0,
        userScrollEnabled = false,
        pagerModifier = Modifier.fillMaxSize(),
        overlayTabs = true,
        tabsTopPadding = topPadding,
        overlayPageContent = { page, headerHeight ->
            CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides headerHeight) {
                val id = currentCategories.value.getOrNull(page)?.id
                val index = boards.indexOfFirst { it.id == id }
                if (index >= 0) MiuixAdaptiveHomePage {
                    ForumBoardContent(index, viewModel, includeSystemBottomInset = includeSystemBottomInset,
                        contentBottomPadding = contentBottomPadding)
                }
            }
        },
    )
}

/** Avatar and name are the only hosts of the login/account menu, on every form factor. */
@Composable
private fun MiuixHomeAccount(
    onAccountClick: (User?, Int) -> Unit,
    onLogin: () -> Unit,
    expanded: Boolean,
    open: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val users by UserManager.getUserListLiveData().observeAsState(emptyList())
    val activeIndex by UserManager.getActiveIndexLiveData().observeAsState(0)
    val index = (activeIndex ?: 0).coerceAtLeast(0) % users.size.coerceAtLeast(1)
    val user = users.getOrNull(index)
    LaunchedEffect(expanded) { onDismiss() }
    val fallback = if (user == null) painterResource(R.drawable.drawerdefaulticon)
        else painterResource(com.justwen.androidnga.module.message.R.drawable.default_avatar)
    Box(Modifier.padding(horizontal = if (expanded) 12.dp else 4.dp)) {
        Row {
            IconButton(onClick = onOpen) {
                Image(
                    painter = if (user?.avatarUrl.isNullOrEmpty()) fallback
                        else rememberAsyncImagePainter(user.avatarUrl, placeholder = fallback, error = fallback),
                    contentDescription = if (user == null) "账号菜单" else "账号：${accountLabel(user)}，查看资料或切换账号",
                    contentScale = ContentScale.Crop,
                    colorFilter = if (user == null) ColorFilter.tint(MiuixTheme.colorScheme.onSurfaceVariantSummary) else null,
                    modifier = Modifier.size(36.dp).clip(CircleShape),
                )
            }
            if (expanded) Text(user?.let(::accountLabel) ?: "未登录", maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, top = 12.dp).clickable(onClick = onOpen))
        }
        WindowListPopup(
            show = open,
            popupPositionProvider = MiuixPopupMenu.BelowEndPositionProvider,
            alignment = PopupPositionProvider.Align.TopStart,
            onDismissRequest = onDismiss,
        ) {
            val options = if (user == null) listOf("登录账号")
                else listOf("查看个人资料") + users.map { "切换到 ${accountLabel(it)}" } + "登录账号"
            ListPopupColumn {
                options.forEachIndexed { option, label ->
                    DropdownImpl(
                        text = label, optionSize = options.size, index = option,
                        isSelected = user != null && option > 0 && option <= users.size && option - 1 == index,
                        onSelectedIndexChange = {
                            onDismiss()
                            when {
                                user == null || option == options.lastIndex -> onLogin()
                                option == 0 -> onAccountClick(user, 2)
                                else -> UserManager.setActiveIndex(option - 1)
                            }
                        },
                    )
                }
            }
        }
    }
}

internal fun accountLabel(account: User): String {
    val name = account.nickName?.takeIf { it.isNotEmpty() } ?: "UID ${account.userId}"
    return ellipsizeColumns(name, MAX_LABEL_WIDTH)
}

internal fun ellipsizeColumns(text: String, maxColumns: Int): String {
    fun columns(c: Char) = if (c.code >= 0x2E80) 2 else 1
    if (text.sumOf(::columns) <= maxColumns) return text
    val out = StringBuilder()
    var used = 0
    for (c in text) {
        if (used + columns(c) > maxColumns - 1) break
        out.append(c)
        used += columns(c)
    }
    return out.append('…').toString()
}

private const val MAX_LABEL_WIDTH = 20
