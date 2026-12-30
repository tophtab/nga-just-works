package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.core.ast.PostDocument
import java.util.concurrent.atomic.AtomicReference
import sp.phone.common.Constants
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.param.ArticleListParam

/**
 * Shared 6.5.1 body font-size mapping: Classic `style.css` sets `body { font-size: 24px }`
 * scaled by WebView `textZoom` (`24 * textZoom / 100`), which equals 19.2dp/sp at default 80.
 */
fun bodyFontSizeFromZoom(webViewTextZoom: Int): Float =
    (24f * (webViewTextZoom.coerceAtLeast(1) / 100f)).coerceAtMost(32f)

data class ArticleScrollAnchor(
    val page: Int,
    val pid: Int = 0,
    val floor: Int? = null,
    val token: Long = 0L,
)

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
    val voteState: Int = 0,
    val deviceSummary: String,
    val avatarUrl: String?,
    val isInBlackList: Boolean = false,
    val document: PostDocument,
    val allImageUrls: List<String>,
    val isSignatureVisible: Boolean,
    val isPinned: Boolean,
    val hasAlterInfo: Boolean,
    val hasNativeVideo: Boolean = false,
)

sealed interface ArticlePageState {
    data object Idle : ArticlePageState

    data object Loading : ArticlePageState

    data class Content(
        val page: Int,
        val pageData: ThreadData,
        val floors: List<ArticleFloorItem>,
        val isRefreshing: Boolean = false,
        val replyContextEnriched: Boolean = false,
        val hasNativeVideo: Boolean = false,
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
    val bookmark: ReaderBookmark = ReaderBookmark(),
    val isCached: Boolean = false,
    val isCacheMode: Boolean = false,
    val isAuthorOnly: Boolean = false,
    val targetPid: Int = 0,
    val highlightPid: Int = 0,
    val pendingAnchor: ArticleScrollAnchor? = null,
    val quoteReturnAnchors: List<ArticleScrollAnchor> = emptyList(),
    val isSingleReplyMode: Boolean = false,
    val isDark: Boolean = false,
    val fontSizeSp: Float = bodyFontSizeFromZoom(Constants.WEBVIEW_DEFAULT_TEXT_ZOOM),
    val webViewTextZoom: Int = Constants.WEBVIEW_DEFAULT_TEXT_ZOOM,
    val avatarSizePx: Int = Constants.AVATAR_SIZE_DEFAULT,
    val emoticonSizePx: Int = Constants.EMOTICON_SIZE_DEFAULT,
    val showImages: Boolean = true,
    val showAvatars: Boolean = true,
    val showSignatures: Boolean = false,
    val isMiuixStyle: Boolean = false,
    val boardName: String = "",
    val fid: Int = 0,
    val tid: Int = 0,
) {
    val isFavorited: Boolean get() = (bookmark.page ?: 0) > 0

    val canReturnFromQuote: Boolean
        get() = !isCacheMode && !isSingleReplyMode && pendingAnchor == null &&
            quoteReturnAnchors.isNotEmpty() && pages[currentPage] is ArticlePageState.Content

    val resolvedPageNumbers: List<Int> =
        if (pageNumbers.isNotEmpty()) pageNumbers else cachedPageRange(totalPages.coerceAtLeast(1))

    companion object {
        private val lastPageRange = AtomicReference(listOf(1))

        private fun cachedPageRange(count: Int): List<Int> {
            val current = lastPageRange.get()
            if (current.size == count) return current
            return List(count) { it + 1 }.also { lastPageRange.set(it) }
        }
    }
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

    data class FallbackToWebView(val url: String) : ArticleReaderEvent
}
