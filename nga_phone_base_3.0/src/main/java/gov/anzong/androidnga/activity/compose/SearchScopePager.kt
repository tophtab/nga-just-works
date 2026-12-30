package gov.anzong.androidnga.activity.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.miuix.MiuixHorizontalPager

/** Only the mode is saved. The display order (topic, board, user) differs from the mode IDs. */
@Composable
internal fun rememberSearchPager(model: SearchViewModel, initialMode: Int): PagerState {
    val tabs = model.searchData
    val pager = remember(model) {
        PagerState(tabs.indexOfFirst { it.second == initialMode }) { tabs.size }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { model.selectMode(tabs[it].second) }
    }
    return pager
}

/** Keep the input and tabs fixed. Each page owns its scroll position and its own history. */
@Composable
internal fun SearchScopePages(
    model: SearchViewModel,
    pager: PagerState,
    modifier: Modifier,
    bottomGap: Dp = 0.dp,
    topGap: Dp = 0.dp,
    content: @Composable (mode: Int, history: List<String>) -> Unit,
) {
    MiuixHorizontalPager(
        state = pager,
        modifier = modifier,
        key = { model.searchData[it].second },
        overscrollEffect = null,
    ) { index ->
        val mode = model.searchData[index].second
        val history by model.historyFor(mode).collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = topGap, bottom = bottomGap)) {
            content(mode, history)
        }
    }
}
