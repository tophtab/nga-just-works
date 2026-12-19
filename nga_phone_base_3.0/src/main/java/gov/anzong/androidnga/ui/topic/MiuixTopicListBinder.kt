package gov.anzong.androidnga.ui.topic

import android.app.Activity
import android.view.View
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import gov.anzong.androidnga.ui.miuix.MiuixTopicListCallbacks
import gov.anzong.androidnga.ui.miuix.MiuixTopicListState
import gov.anzong.androidnga.ui.miuix.MiuixTopicRows
import gov.anzong.androidnga.ui.miuix.miuixTopicListView
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import sp.phone.mvp.model.entity.ThreadPageInfo

/**
 * Pure Compose binder connecting [TopicListUiState] / [TopicListChromeConfig] flows directly to
 * [MiuixTopicListState] and [miuixTopicListView] without any classic view or RecyclerView bridge.
 */
fun miuixTopicListFromState(
    activity: Activity,
    lifecycleOwner: LifecycleOwner,
    uiStateFlow: StateFlow<TopicListUiState>,
    configFlow: StateFlow<TopicListChromeConfig>,
    fabVisibleFlow: StateFlow<Boolean>,
    callbacks: TopicListScreenCallbacks,
): View {
    val initialConfig = configFlow.value
    val miuixState = MiuixTopicListState().apply {
        titleSizeSp = MiuixTopicRows.titleSize()
        emptyText = initialConfig.emptyText
        removalTitle = initialConfig.removalTitle
        removalActionText = initialConfig.removalActionText
        refreshEnabled = initialConfig.refreshEnabled
        fabVisible = fabVisibleFlow.value
    }

    var isReplyList = initialConfig.isReplyList
    var rowCache = MiuixTopicRows.RowCache(isReplyList)
    var lastItems: List<ThreadPageInfo>? = null
    var lastScrollToTopSignal = uiStateFlow.value.scrollToTopSignal

    fun applyUiState(uiState: TopicListUiState, forceRebuildRows: Boolean = false) {
        val items = uiState.items
        val previous = lastItems
        val shouldScrollToTop = uiState.scrollToTopSignal > lastScrollToTopSignal
        lastScrollToTopSignal = uiState.scrollToTopSignal

        val sameItems = !forceRebuildRows && previous != null && isSameReferenceList(previous, items)
        val appendOnly = !forceRebuildRows && previous != null && isTailAppend(previous, items)

        val updatedRows = when {
            sameItems -> null
            appendOnly -> rowCache.append(items.subList(previous!!.size, items.size))
            else -> rowCache.rebuild(items, reuseRows = !forceRebuildRows && previous != null)
        }
        lastItems = items

        Snapshot.withMutableSnapshot {
            if (updatedRows != null) {
                if (appendOnly) {
                    if (updatedRows.isNotEmpty()) {
                        miuixState.appendRows(updatedRows)
                    }
                } else {
                    miuixState.rows = updatedRows
                }
            }
            miuixState.initialLoading = uiState.isInitialLoading
            miuixState.refreshing = uiState.isRefreshing
            miuixState.appending = uiState.isAppending
            miuixState.failedPage = uiState.failedPage
            miuixState.hasNextPage = uiState.hasNextPage
            miuixState.nextPage = uiState.nextPage
            miuixState.localEmptyText = uiState.localEmptyText
            miuixState.boardTabs = uiState.subBoardTabs
            miuixState.boardSelectedKey = uiState.selectedTabKey
            miuixState.boardOwnerToken = uiState.boardOwnerToken
            if (shouldScrollToTop) {
                miuixState.requestScrollToTop()
            }
        }
    }

    val scope = lifecycleOwner.lifecycleScope

    scope.launch {
        uiStateFlow.collect { uiState ->
            applyUiState(uiState)
        }
    }

    scope.launch {
        configFlow.collect { config ->
            val replyListChanged = config.isReplyList != isReplyList
            if (replyListChanged) {
                isReplyList = config.isReplyList
                rowCache = MiuixTopicRows.RowCache(isReplyList)
            }
            Snapshot.withMutableSnapshot {
                miuixState.refreshEnabled = config.refreshEnabled
                miuixState.removalTitle = config.removalTitle
                miuixState.removalActionText = config.removalActionText
                miuixState.emptyText = config.emptyText
            }
            if (replyListChanged) {
                applyUiState(uiStateFlow.value, forceRebuildRows = true)
            }
        }
    }

    scope.launch {
        fabVisibleFlow.collect { visible ->
            miuixState.fabVisible = visible
        }
    }

    val miuixCallbacks = MiuixTopicListCallbacks(
        onRefresh = {
            if (miuixState.canRefresh && configFlow.value.refreshEnabled) {
                callbacks.onRefresh()
            }
        },
        onLoadNextPage = {
            if (miuixState.canLoadNextPage && configFlow.value.refreshEnabled) {
                callbacks.onLoadNextPage()
            }
        },
        onClick = { callbacks.onItemClick(MiuixTopicRows.info(it)) },
        deleteConfirmText = { callbacks.deleteConfirmText(MiuixTopicRows.info(it)) },
        onDelete = { callbacks.onDelete(MiuixTopicRows.info(it)) },
        onTitleClick = callbacks.onTitleClick,
        fab = callbacks.onFabClick,
        onScroll = callbacks.onScroll,
        onBoardTabSelected = callbacks.onBoardTabSelected,
        onRetry = {
            if (miuixState.canRetry && configFlow.value.refreshEnabled) {
                callbacks.onRetry()
            }
        },
    )

    return miuixTopicListView(
        classicView = null,
        activity = activity,
        state = miuixState,
        callbacks = miuixCallbacks,
    )
}

private fun isSameReferenceList(a: List<ThreadPageInfo>, b: List<ThreadPageInfo>): Boolean {
    if (a === b) return true
    if (a.size != b.size) return false
    for (i in a.indices) {
        if (a[i] !== b[i]) return false
    }
    return true
}

private fun isTailAppend(previous: List<ThreadPageInfo>, current: List<ThreadPageInfo>): Boolean {
    if (previous.isEmpty() || current.size <= previous.size) return false
    for (i in previous.indices) {
        if (current[i] !== previous[i]) return false
    }
    return true
}
