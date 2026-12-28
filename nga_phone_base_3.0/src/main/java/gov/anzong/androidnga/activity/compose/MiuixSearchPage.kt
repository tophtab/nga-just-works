package gov.anzong.androidnga.activity.compose

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.glassButtonsEnabled
import com.justwen.androidnga.ui.compose.miuix.miuixActionPill
import com.justwen.androidnga.ui.compose.miuix.MiuixControlButton
import top.yukonga.miuix.kmp.basic.IconButton
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.BoardTabBlurSurface
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeTopBar
import com.justwen.androidnga.ui.compose.miuix.MiuixNavigationIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import com.justwen.androidnga.ui.compose.widget.SharedMiuixTabRow
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix search page: capsule search field in the top bar, the shared home tabs for the search scope,
 * option rows and history chips. Query execution and history stay in [SearchViewModel].
 */
@Composable
internal fun MiuixSearchPage(viewModel: SearchViewModel, onBack: () -> Unit, onSearch: (String) -> Unit) {
    NgaMiuixTheme {
        val chrome = rememberMiuixChromeSurface()
        val scopeData = remember(viewModel.searchData) {
            viewModel.searchData.map { (label, mode) -> label.removePrefix("搜") to mode }
        }
        val options by viewModel.state.collectAsState()
        val pager = rememberSearchPager(viewModel, options.mode)
        val clearHistory = remember { SearchHistoryClearState() }
        MiuixConfirmationDialog(
            show = clearHistory.pendingMode != null,
            title = stringResource(R.string.search_clear_history_title),
            message = stringResource(R.string.search_clear_history_message),
            confirmText = stringResource(R.string.search_clear_history_confirm),
            cancelText = stringResource(R.string.search_clear_history_cancel),
            onConfirm = { clearHistory.confirm(viewModel::clearHistory) },
            onNegative = clearHistory::dismiss,
            onCancel = clearHistory::dismiss,
        )
        Scaffold(
            topBar = {
                MiuixChromeTopBar(chrome) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(chrome.topBarColor)
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.union(WindowInsets.displayCutout)
                                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                                )
                                .height(TopAppBarDefaults.CollapsedHeight)
                                .padding(horizontal = MiuixCardHorizontalMargin),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MiuixNavigationIcon(MiuixNavIcon.Back, onBack)
                            Spacer(Modifier.width(8.dp))
                            InputField(
                                query = options.text,
                                onQueryChange = viewModel::edit,
                                onSearch = { if (it.isNotBlank()) onSearch(it) },
                                expanded = true,
                                onExpandedChange = {},
                                label = "搜索",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        BoardTabBlurSurface(chrome) {
                            SharedMiuixTabRow(
                                titles = scopeData.map { it.first },
                                keys = scopeData.map { "search:${it.second}" },
                                selectedIndex = pager.currentPage,
                                onSelect = { pager.requestScrollToPage(it) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            val contentPadding = miuixListPadding(padding, extraBottom = 24.dp)
            val contentInsets = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() - 24.dp,
            )
            SearchScopePages(
                model = viewModel,
                pager = pager,
                bottomGap = 24.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .then(chrome.contentModifier)
                    .windowInsetsPadding(
                        WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
                    )
                    .padding(contentInsets)
                    .consumeWindowInsets(contentInsets)
                    .imePadding(),
            ) { mode, history ->
                SearchOptions(viewModel, options.copy(mode = mode))
                SearchHistoryContent(
                    history = history,
                    onSearch = { viewModel.selectMode(mode); onSearch(it) },
                    onDelete = { viewModel.deleteHistory(mode, it) },
                    onClear = { clearHistory.request(mode) },
                )
            }
        }
    }
}

internal class SearchHistoryClearState {
    var pendingMode by mutableStateOf<Int?>(null)
        private set

    fun request(mode: Int) {
        pendingMode = mode
    }

    fun dismiss() {
        pendingMode = null
    }

    fun confirm(onConfirm: (Int) -> Unit) {
        val mode = pendingMode ?: return
        pendingMode = null
        onConfirm(mode)
    }
}

@Composable
private fun SearchOptions(viewModel: SearchViewModel, options: SearchViewModel.SearchState) {
    when (options.mode) {
        SearchViewModel.SEARCH_MODE_TOPIC -> {
            SmallTitle(text = "搜索选项")
            MiuixGroupCard {
                viewModel.searchTopicData.forEach { (title, value) ->
                    RadioButtonPreference(
                        modifier = Modifier.miuixRowClip(),
                        title = title,
                        selected = options.topicMode == value,
                        onClick = { viewModel.selectTopicMode(value) },
                    )
                }
                CheckboxPreference(
                    modifier = Modifier.miuixRowClip(),
                    title = "包括正文",
                    checked = options.withContent,
                    onCheckedChange = viewModel::includeContent,
                )
            }
        }

        SearchViewModel.SEARCH_MODE_USER -> {
            SmallTitle(text = "搜索选项")
            MiuixGroupCard {
                viewModel.searchUserData.forEach { (title, value) ->
                    RadioButtonPreference(
                        modifier = Modifier.miuixRowClip(),
                        title = title,
                        selected = options.userMode == value,
                        onClick = { viewModel.selectUserMode(value) },
                    )
                }
            }
        }

        SearchViewModel.SEARCH_MODE_BOARD -> {
            val status by viewModel.boardStatus.collectAsState()
            if (status != SearchViewModel.BoardStatus.IDLE) {
                Column(Modifier.fillMaxWidth().padding(horizontal = MiuixCardHorizontalMargin, vertical = 12.dp)) {
                    Text(status.label)
                    if (status == SearchViewModel.BoardStatus.FAILURE) {
                        MiuixControlButton(onClick = viewModel::retryBoard) { Text("重试") }
                    }
                }
            }
        }
    }
}

internal data class SearchHistoryHeaderPlacement(
    val titleY: Int,
    val clearX: Int,
    val clearY: Int,
    val height: Int,
)

internal fun searchHistoryHeaderPlacement(
    width: Int,
    title: IntSize,
    clear: IntSize,
    gap: Int,
): SearchHistoryHeaderPlacement {
    if (title.width + gap + clear.width > width) {
        return SearchHistoryHeaderPlacement(
            titleY = 0,
            clearX = width - clear.width,
            clearY = title.height + gap,
            height = title.height + gap + clear.height,
        )
    }
    val height = maxOf(title.height, clear.height)
    return SearchHistoryHeaderPlacement(
        titleY = (height - title.height) / 2,
        clearX = width - clear.width,
        clearY = (height - clear.height) / 2,
        height = height,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchHistoryContent(
    history: List<String>,
    onSearch: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
) {
    if (history.isEmpty()) return
    SearchHistoryHeader(onClear)
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MiuixCardHorizontalMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        history.forEach { key ->
            HistoryChip(key, onClick = { onSearch(key) }, onDelete = { onDelete(key) })
        }
    }
}

@Composable
private fun SearchHistoryHeader(onClear: () -> Unit) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 16.dp, bottom = 8.dp),
        content = {
            SmallTitle(text = "搜索历史", insideMargin = PaddingValues(vertical = 8.dp))
            val press = remember { MutableInteractionSource() }
            // The touch target stays at least 48dp. Paint and press only the inner capsule.
            Box(
                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(interactionSource = press, indication = null, role = Role.Button, onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                // Recreate the painted layer on material changes, not the outer gesture owner.
                androidx.compose.runtime.key(glassButtonsEnabled) {
                    Box(
                        Modifier.testTag("search-history-clear-visual")
                            .miuixActionPill(press, 50.dp)
                            .clip(CircleShape)
                            .then(if (glassButtonsEnabled) Modifier else Modifier.background(MiuixTheme.colorScheme.secondaryVariant))
                            .indication(press, LocalIndication.current)
                            .heightIn(min = 28.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "全部清除",
                            color = MiuixTheme.colorScheme.onSecondaryVariant,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val title = measurables[0].measure(childConstraints)
        val clear = measurables[1].measure(childConstraints)
        val placement = searchHistoryHeaderPlacement(
            constraints.maxWidth,
            IntSize(title.width, title.height),
            IntSize(clear.width, clear.height),
            8.dp.roundToPx(),
        )
        layout(constraints.maxWidth, placement.height) {
            title.placeRelative(0, placement.titleY)
            clear.placeRelative(placement.clearX, placement.clearY)
        }
    }
}

@Composable
private fun HistoryChip(text: String, onClick: () -> Unit, onDelete: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val press = remember(text) { MutableInteractionSource() }
    // Search is an action, not a persistent selection. Only the inset pill paints its indication.
    Box(Modifier.clickable(interactionSource = press, indication = null, role = Role.Button, onClick = onClick)) {
        // Recreate just the painted layer when switching materials, not the touch owner.
        val pill = Modifier.matchParentSize().padding(vertical = 6.dp).testTag("search-history-chip-visual")
        val shape = RoundedCornerShape(18.dp)
        if (glassButtonsEnabled) {
            Box(pill.miuixActionPill(press, 18.dp).clip(shape).indication(press, LocalIndication.current))
        } else {
            Box(pill.clip(shape).background(colors.surfaceContainerHigh).indication(press, LocalIndication.current))
        }
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
            )
            // The chip owns the material; do not draw a second glass circle over it.
            IconButton(onClick = onDelete, minWidth = 48.dp, minHeight = 48.dp) {
                Icon(
                    imageVector = NgaSymbolIcons.Close,
                    contentDescription = "删除",
                    tint = colors.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
