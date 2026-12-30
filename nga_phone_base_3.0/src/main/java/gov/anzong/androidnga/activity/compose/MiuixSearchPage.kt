package gov.anzong.androidnga.activity.compose

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixControlButton
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.NgaSymbolIcons
import com.justwen.androidnga.ui.compose.miuix.miuixListPadding
import com.justwen.androidnga.ui.compose.miuix.miuixRowClip
import com.justwen.androidnga.ui.compose.widget.SharedMiuixTabRow
import gov.anzong.androidnga.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Miuix search page: capsule search field in the top bar, the shared home tabs for the search scope,
 * option rows and history chips. Query execution and history stay in [SearchViewModel].
 */
@Composable
internal fun MiuixSearchPage(viewModel: SearchViewModel, onBack: () -> Unit, onSearch: (String) -> Unit) {
    NgaMiuixTheme {
        val scopeData = remember(viewModel.searchData) {
            viewModel.searchData.map { (label, mode) -> label.removePrefix("搜") to mode }
        }
        val options by viewModel.state.collectAsState()
        val pager = rememberSearchPager(viewModel, options.mode)
        val clearHistory = remember { SearchHistoryClearState() }
        val currentMode = scopeData[pager.currentPage].second
        val hint = when (currentMode) {
            SearchViewModel.SEARCH_MODE_TOPIC -> R.string.miuix_search_topic_hint
            SearchViewModel.SEARCH_MODE_USER -> R.string.miuix_search_user_hint
            else -> R.string.miuix_search_board_hint
        }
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
        MiuixPage(
            title = stringResource(R.string.search),
            onNavigationClick = onBack,
            topBarExtra = {
                val focus = remember { FocusRequester() }
                // rc06 hides its hint while expanded. This is a permanent field, not a
                // search overlay: request focus separately and leave the hint visible.
                LaunchedEffect(focus) {
                    withFrameNanos { }
                    focus.requestFocus()
                }
                InputField(
                    query = options.text,
                    onQueryChange = viewModel::edit,
                    onSearch = { query ->
                        if (query.isNotBlank()) {
                            viewModel.selectMode(currentMode)
                            onSearch(query)
                        }
                    },
                    expanded = false,
                    onExpandedChange = {},
                    label = stringResource(hint),
                    color = MiuixTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = MiuixCardHorizontalMargin, vertical = 6.dp)
                        .focusRequester(focus),
                )
                SharedMiuixTabRow(
                    titles = scopeData.map { it.first },
                    keys = scopeData.map { "search:${it.second}" },
                    selectedIndex = pager.currentPage,
                    onSelect = { pager.requestScrollToPage(it) },
                )
            },
        ) { page ->
            val padding = miuixListPadding(page.padding, extraBottom = 0.dp)
            val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
            SearchScopePages(
                model = viewModel,
                pager = pager,
                topGap = padding.calculateTopPadding(),
                bottomGap = 24.dp,
                modifier = Modifier.fillMaxSize().then(page.scrollModifier)
                    .padding(bottom).consumeWindowInsets(bottom).imePadding(),
            ) { mode, history ->
                SearchOptions(viewModel, options.copy(mode = mode))
                SearchHistoryContent(
                    history = history,
                    active = currentMode == mode,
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
            MiuixGroupCard(Modifier.padding(top = 8.dp)) {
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
            MiuixGroupCard(Modifier.padding(top = 8.dp)) {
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
    active: Boolean = true,
) {
    if (history.isEmpty()) return
    var editing by remember(history, active) { mutableIntStateOf(-1) }
    BackHandler(enabled = active && editing >= 0) { editing = -1 }
    SearchHistoryHeader {
        editing = -1
        onClear()
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MiuixCardHorizontalMargin),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        history.forEachIndexed { index, word ->
            HistoryChip(
                text = word,
                editing = editing == index,
                onClick = { editing = -1; onSearch(word) },
                onLongClick = { editing = if (editing == index) -1 else index },
                onDelete = { editing = -1; onDelete(word) },
            )
        }
    }
}

@Composable
private fun SearchHistoryHeader(onClear: () -> Unit) {
    Layout(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp),
        content = {
            Text(
                text = stringResource(R.string.miuix_search_history),
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Box(
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onClear)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.miuix_search_clear_history),
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("search-history-clear-visual"),
                )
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
private fun HistoryChip(
    text: String,
    editing: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val press = remember(text) { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).combinedClickable(
            interactionSource = press,
            indication = null,
            role = Role.Button,
            onClick = onClick,
            onLongClickLabel = stringResource(R.string.miuix_search_show_delete),
            onLongClick = onLongClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.matchParentSize().padding(vertical = 5.dp).testTag("search-history-chip-visual")
                .clip(shape).background(colors.surfaceContainer).indication(press, LocalIndication.current),
        )
        Row(
            Modifier.padding(start = 14.dp, end = if (editing) 0.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.headline2,
                color = colors.onSurfaceContainer,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
            )
            if (editing) {
                IconButton(onClick = onDelete, minWidth = 40.dp, minHeight = 48.dp) {
                    Icon(
                        imageVector = NgaSymbolIcons.Close,
                        contentDescription = stringResource(R.string.delete),
                        tint = colors.onSurfaceVariantSummary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
