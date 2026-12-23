package sp.phone.mvp.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.thread.ArticleAnchor
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleReaderSession
import sp.phone.mvp.model.thread.ArticleReaderState
import sp.phone.mvp.model.thread.ArticleRequestKey
import sp.phone.param.ArticleListParam
import sp.phone.ui.reply.ArticleReplyNavigation

/**
 * @author yangyihang
 */
open class ArticleShareViewModel : ViewModel() {

    val replyNavigation: ArticleReplyNavigation = ArticleReplyNavigation()

    private var _readerSession: ArticleReaderSession? = null
    private val _readerState = MutableStateFlow<ArticleReaderState?>(null)
    private val _refreshPage = MutableStateFlow<Int?>(null)
    private val _cachePage = MutableStateFlow<Int?>(null)
    private val _topicOwner = MutableStateFlow<String?>(null)
    private val _prefetchPages = MutableStateFlow<List<Int>>(emptyList())

    val readerSession: ArticleReaderSession
        get() = checkNotNull(_readerSession) { "Reader session not initialized" }

    val readerState: StateFlow<ArticleReaderState?> = _readerState.asStateFlow()
    val refreshPage: MutableStateFlow<Int?> get() = _refreshPage
    val cachePage: MutableStateFlow<Int?> get() = _cachePage
    val topicOwner: StateFlow<String?> = _topicOwner.asStateFlow()
    val prefetchPages: StateFlow<List<Int>> = _prefetchPages.asStateFlow()

    fun initializeReader(param: ArticleListParam): ArticleReaderSession {
        val query = ArticleQuery.from(param)
        val existing = _readerSession
        if (existing == null || existing.state().query != query) resetReader(param)
        return readerSession
    }

    /** New launch, including the same query. Remove old Fragments before publishing this state. */
    fun resetReader(param: ArticleListParam) {
        val generation = _readerSession?.let { it.state().generation + 1 } ?: 1L
        _readerSession = ArticleReaderSession(ArticleQuery.from(param), param.page, generation)
        _topicOwner.value = null
        _refreshPage.value = null
        _cachePage.value = null
        publishReaderState()
    }

    /** Disabled replies are consumed here, never mistaken for a single-page refresh fallback. */
    fun handleReplySuccess(tid: Int, page: Int, refreshEnabled: Boolean) {
        val session = _readerSession
        if (!refreshEnabled || tid <= 0 || session == null || session.state().query.tid != tid) return
        if (!refreshAfterReply(tid)) setRefreshPage(page)
    }

    fun refreshAfterReply(tid: Int): Boolean {
        val session = _readerSession ?: return false
        if (!session.invalidatePagesForReply(tid)) return false
        _refreshPage.value = null
        _cachePage.value = null
        publishReaderState()
        return true
    }

    fun ensureEnvironment(
        fingerprint: String,
        enabled: Boolean,
        owner: String?,
        origin: String,
        page: Int,
    ): Boolean = readerSession.ensureEnvironment(fingerprint, enabled, owner, origin, page)
        .also { if (it) publishReaderState() }

    fun adoptPage(key: ArticleRequestKey, data: ThreadData, foreground: Boolean): Int =
        readerSession.adopt(key, data, foreground).also { if (it != 0) publishReaderState() }

    fun setPendingAnchor(anchor: ArticleAnchor) {
        readerSession.setAnchor(anchor)
        publishReaderState()
    }

    fun selectPage(page: Int) = readerSession.select(page)

    private fun publishReaderState() {
        val previous = _readerState.value
        val state = readerSession.state()
        if (previous == null || previous.generation != state.generation || !state.canPrefetch()) {
            setPrefetchPages(emptyList())
        }
        _readerState.value = state
    }

    fun setRefreshPage(refreshPage: Int) { _refreshPage.value = refreshPage }
    fun setCachePage(cachePage: Int) { _cachePage.value = cachePage }
    fun setTopicOwner(owner: String?) { _topicOwner.value = owner }
    fun setPrefetchPages(prefetchPages: List<Int>?) { _prefetchPages.value = prefetchPages?.toList().orEmpty() }
}
