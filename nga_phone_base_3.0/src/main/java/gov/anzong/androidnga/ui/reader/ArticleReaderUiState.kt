package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.core.ast.PostDocument
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.param.ArticleListParam

data class ArticleFloorItem(
    val row: ThreadRowInfo,
    val lou: Int,
    val pid: Int,
    val tid: Int,
    val authorName: String,
    val authorId: String,
    val isAnonymous: Boolean,
    val isOp: Boolean,
    val postDate: String,
    val floorLabel: String,
    val score: Int,
    val deviceSummary: String,
    val avatarUrl: String?,
    val document: PostDocument,
    val allImageUrls: List<String>,
    val isSignatureVisible: Boolean,
    val isPinned: Boolean,
    val hasAlterInfo: Boolean,
    val classicHtml: String? = null,
)

sealed interface ArticlePageState {
    data object Idle : ArticlePageState

    data object Loading : ArticlePageState

    data class Content(
        val page: Int,
        val pageData: ThreadData,
        val floors: List<ArticleFloorItem>,
        val isRefreshing: Boolean = false,
    ) : ArticlePageState

    data class Error(
        val page: Int,
        val message: String,
    ) : ArticlePageState
}

data class ArticleReaderUiState(
    val requestParam: ArticleListParam = ArticleListParam(),
    val title: String = "",
    val pageNumbers: List<Int> = emptyList(),
    val totalPages: Int = 1,
    val currentPage: Int = 1,
    val pages: Map<Int, ArticlePageState> = emptyMap(),
    val isFavorited: Boolean = false,
    val isCached: Boolean = false,
    val isCacheMode: Boolean = false,
    val isAuthorOnly: Boolean = false,
    val targetPid: Int = 0,
    val highlightPid: Int = 0,
    val fontSizeSp: Float = 16f,
    val showImages: Boolean = true,
    val showAvatars: Boolean = true,
    val showSignatures: Boolean = false,
    val isMiuixStyle: Boolean = false,
    val boardName: String = "",
    val fid: Int = 0,
    val tid: Int = 0,
) {
    val resolvedPageNumbers: List<Int>
        get() = if (pageNumbers.isNotEmpty()) pageNumbers else (1..totalPages.coerceAtLeast(1)).toList()
}

sealed interface ArticleReaderEvent {
    data class ShowMessage(val message: String) : ArticleReaderEvent

    data class JumpToPage(val page: Int, val targetPid: Int = 0) : ArticleReaderEvent

    data class VoteUpdated(val pid: Int, val message: String) : ArticleReaderEvent

    data class OpenPostReply(
        val tid: Int,
        val fid: Int,
        val pid: Int,
        val action: String,
        val prefix: String? = null,
    ) : ArticleReaderEvent
}
