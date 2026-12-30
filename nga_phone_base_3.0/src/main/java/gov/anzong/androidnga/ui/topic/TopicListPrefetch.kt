package gov.anzong.androidnga.ui.topic

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import gov.anzong.androidnga.ui.miuix.MiuixTopicRow

/** Start one page in advance, not a second concurrent fetch. Both list hosts own their footer. */
@Composable
internal fun TopicListPrefetch(
    listState: LazyListState,
    rows: List<MiuixTopicRow>,
    firstRow: Int,
    enabled: Boolean,
    nextPage: Int,
    onLoadNextPage: () -> Unit,
) {
    val currentRows by rememberUpdatedState(rows)
    val currentFirst by rememberUpdatedState(firstRow)
    val canLoad by rememberUpdatedState(enabled)
    val page by rememberUpdatedState(nextPage)
    val load by rememberUpdatedState(onLoadNextPage)
    LaunchedEffect(listState) {
        val gate = TopicPageGate()
        snapshotFlow {
            listState.layoutInfo.nearbyTail(currentRows, currentFirst)?.let { Triple(it, canLoad, page) }
        }.collect { request ->
            if (gate.tryRequest(request?.first, request?.second == true, request?.third ?: 0)) load()
        }
    }
}

/** Leave about a viewport of runway while browsing. A short page may still fill an idle screen. */
private fun LazyListLayoutInfo.nearbyTail(rows: List<MiuixTopicRow>, firstRow: Int): MiuixTopicRow? {
    if (rows.isEmpty()) return null
    val visible = visibleItemsInfo
    val lastIndex = firstRow + rows.lastIndex
    val last = visible.lastOrNull { it.index <= lastIndex } ?: return null
    val remaining = lastIndex - last.index
    if (remaining > visible.size.coerceIn(4, 8)) return null
    if (remaining > 0 && visible.first().index <= firstRow) return null
    // A refresh or append can publish new data before the next lazy layout pass.
    if (last.key != rows.getOrNull(last.index - firstRow)?.key) return null
    return rows.last()
}

/** The adapter can advance a page even when every incoming row was a duplicate. */
internal class TopicPageGate {
    private var requested: MiuixTopicRow? = null
    private var requestedPage = 0
    private var skippedDuplicate = false

    fun tryRequest(tail: MiuixTopicRow?, enabled: Boolean, nextPage: Int): Boolean {
        if (tail == null) requested = null
        if (tail == null || !enabled) return false
        val sameTail = requested === tail
        if (sameTail && (requestedPage == nextPage || skippedDuplicate)) return false
        skippedDuplicate = sameTail
        requested = tail
        requestedPage = nextPage
        return true
    }
}
