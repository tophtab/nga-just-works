package gov.anzong.androidnga.activity.compose

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixGroupCard
import com.justwen.androidnga.ui.compose.miuix.MiuixCardHorizontalMargin
import com.justwen.androidnga.ui.compose.miuix.MiuixNavigationIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.shape.CircleShape

/**
 * Miuix search page: capsule search field in the top bar, contour tabs for the search scope,
 * option rows and history chips. Query execution and history stay in [SearchViewModel].
 */
@Composable
internal fun MiuixSearchPage(viewModel: SearchViewModel, onBack: () -> Unit, onSearch: (String) -> Unit) {
    NgaMiuixTheme {
        var query by remember { mutableStateOf("") }
        var tabIndex by remember { mutableIntStateOf(0) }
        Scaffold(
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiuixTheme.colorScheme.surface)
                        .statusBarsPadding()
                        .padding(start = MiuixCardHorizontalMargin, end = MiuixCardHorizontalMargin, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiuixNavigationIcon(MiuixNavIcon.Back, onBack)
                    Spacer(Modifier.width(8.dp))
                    InputField(
                        query = query,
                        onQueryChange = { query = it },
                        onSearch = { if (it.isNotBlank()) onSearch(it) },
                        expanded = true,
                        onExpandedChange = {},
                        label = "搜索",
                        modifier = Modifier.weight(1f),
                    )
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
                    .verticalScroll(rememberScrollState()),
            ) {
                TabRowWithContour(
                    tabs = viewModel.searchData.map { it.first },
                    selectedTabIndex = tabIndex,
                    onTabSelected = { index ->
                        tabIndex = index
                        viewModel.searchMode.value = viewModel.searchData[index].second
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                )
                SearchOptions(viewModel, viewModel.searchData[tabIndex].second)
                SearchHistory(viewModel, onSearch)
            }
        }
    }
}

@Composable
private fun SearchOptions(viewModel: SearchViewModel, mode: Int) {
    when (mode) {
        SearchViewModel.SEARCH_MODE_TOPIC -> {
            var selected by remember { mutableStateOf(viewModel.searchTopicMode) }
            var withContent by remember { mutableStateOf(viewModel.searchTopicWithContent) }
            SmallTitle(text = "搜索选项")
            MiuixGroupCard {
                viewModel.searchTopicData.forEach { (title, value) ->
                    RadioButtonPreference(
                        title = title,
                        selected = selected == value,
                        onClick = {
                            selected = value
                            viewModel.searchTopicMode = value
                        },
                    )
                }
                CheckboxPreference(
                    title = "包括正文",
                    checked = withContent,
                    onCheckedChange = {
                        withContent = it
                        viewModel.searchTopicWithContent = it
                    },
                )
            }
        }

        SearchViewModel.SEARCH_MODE_USER -> {
            var selected by remember { mutableStateOf(viewModel.searchUserMode) }
            SmallTitle(text = "搜索选项")
            MiuixGroupCard {
                viewModel.searchUserData.forEach { (title, value) ->
                    RadioButtonPreference(
                        title = title,
                        selected = selected == value,
                        onClick = {
                            selected = value
                            viewModel.searchUserMode = value
                        },
                    )
                }
            }
        }

        else -> Unit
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

@Composable
private fun SearchHistory(viewModel: SearchViewModel, onSearch: (String) -> Unit) {
    val history by viewModel.keyList.observeAsState(emptyList())
    SearchHistoryContent(history, onSearch, viewModel::deleteHistory, viewModel::clearHistory)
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
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
            // Keep one 48dp click owner; only the inner surface and text are visually compact.
            Button(
                onClick = onClear,
                minWidth = 48.dp,
                minHeight = 48.dp,
                cornerRadius = 10.dp,
                insideMargin = PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(color = Color.Transparent),
            ) {
                Box(
                    modifier = Modifier
                        .testTag("search-history-clear-visual")
                        .squircleBackground(MiuixTheme.colorScheme.secondaryVariant, 10.dp)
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
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, style = MiuixTheme.textStyles.body2, color = colors.onSurfaceContainer)
        Icon(
            imageVector = MiuixIcons.Close,
            contentDescription = "删除",
            tint = colors.onSurfaceVariantSummary,
            modifier = Modifier
                .padding(start = 6.dp)
                .size(16.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete),
        )
    }
}
