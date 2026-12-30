package gov.anzong.androidnga.ui.topic

import sp.phone.param.TopicListParam
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.ui.fragment.BoardSubTabs

data class TopicListUiState(
    val items: List<ThreadPageInfo> = emptyList(),
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isAppending: Boolean = false,
    val failedPage: Int = 0,
    val errorMessage: String? = null,
    val hasNextPage: Boolean = false,
    val nextPage: Int = 1,
    val boardName: String? = null,
    val subBoards: List<SubBoard> = emptyList(),
    val subBoardTabs: List<BoardSubTabs.Tab> = emptyList(),
    val selectedTabKey: String = "",
    val boardOwnerToken: String = "",
    val scrollToTopSignal: Int = 0,
    val page1SyncVersion: Long = 0L,
    val isLocalSource: Boolean = false,
    val localEmptyText: String? = null,
) {
    val isPageLoading: Boolean
        get() = isInitialLoading || isRefreshing || isAppending

    val canAppend: Boolean
        get() = !isPageLoading && failedPage == 0 && items.isNotEmpty() && hasNextPage
}

sealed interface TopicListEvent {
    data class Toast(val message: String) : TopicListEvent
    data class RemovalResult(
        val info: ThreadPageInfo,
        val success: Boolean,
        val message: String,
    ) : TopicListEvent
}

data class TopicListScreenCallbacks(
    val onRefresh: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onLoadNextPage: () -> Unit = {},
    val onItemClick: (ThreadPageInfo) -> Unit = {},
    val deleteConfirmText: (ThreadPageInfo) -> String? = { null },
    val onDelete: (ThreadPageInfo) -> Unit = {},
    val onTitleClick: () -> Unit = {},
    val onFabClick: (() -> Unit)? = null,
    val onScroll: (consumedY: Float, userInput: Boolean, atTop: Boolean) -> Unit = { _, _, _ -> },
    val onBoardTabSelected: (ownerToken: String, key: String) -> Unit = { _, _ -> },
    val bookmarkTarget: () -> TopicListParam? = { null },
    val onNavigateUp: (() -> Unit)? = null,
)

data class TopicListChromeConfig(
    val isReplyList: Boolean = false,
    val refreshEnabled: Boolean = true,
    val showTopBar: Boolean = true,
    val collapsibleTopBar: Boolean = false,
    val alwaysShowDivider: Boolean = false,
    val title: String = "",
    val removalTitle: String = "",
    val removalActionText: String = "",
    val emptyText: String = "暂无内容",
    val swipeToDelete: Boolean = false,
)
