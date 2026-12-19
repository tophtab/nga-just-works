package gov.anzong.androidnga.ui.topic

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
