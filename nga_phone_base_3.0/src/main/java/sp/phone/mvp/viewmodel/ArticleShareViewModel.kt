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
import java.util.Collections

/**
 * @author yangyihang
 */
open class ArticleShareViewModel : ViewModel() {

    val replyNavigation: ArticleReplyNavigation = ArticleReplyNavigation()

    private var mReaderSession: ArticleReaderSession? = null
    private val mReaderState = MutableStateFlow<ArticleReaderState?>(null)

    private val mRefreshPage = MutableStateFlow<Int?>(null)
    private val mCachePage = MutableStateFlow<Int?>(null)
    private val mTopicOwner = MutableStateFlow<String?>(null)
    private val mPrefetchPages = MutableStateFlow<List<Int>>(emptyList())

    val readerSession: ArticleReaderSession
        get() = checkNotNull(mReaderSession) { "Reader session not initialized" }

    val readerState: StateFlow<ArticleReaderState?> = mReaderState.asStateFlow()

    val refreshPage: MutableStateFlow<Int?>
        get() = mRefreshPage

    val cachePage: MutableStateFlow<Int?>
        get() = mCachePage

    val topicOwner: StateFlow<String?> = mTopicOwner.asStateFlow()

    val prefetchPages: StateFlow<List<Int>> = mPrefetchPages.asStateFlow()

    fun initializeReader(param: ArticleListParam): ArticleReaderSession {
        val query = ArticleQuery.from(param)
        val existing = mReaderSession
        if (existing == null || existing.state().query != query) {
            resetReader(param)
        }
        return readerSession
    }

    /** New launch, including the same query. Remove old Fragments before publishing this state. */
    fun resetReader(param: ArticleListParam) {
        val generation = mReaderSession?.let { it.state().generation + 1 } ?: 1L
        mReaderSession = ArticleReaderSession(ArticleQuery.from(param), param.page, generation)
        mTopicOwner.value = null
        mRefreshPage.value = null
        mCachePage.value = null
        publishReaderState()
    }

    /** Disabled replies are consumed here, never mistaken for a single-page refresh fallback. */
    fun handleReplySuccess(tid: Int, page: Int, refreshEnabled: Boolean) {
        val session = mReaderSession
        if (!refreshEnabled || tid <= 0 || session == null || session.state().query.tid != tid) {
            return
        }
        if (!refreshAfterReply(tid)) {
            setRefreshPage(page)
        }
    }

    fun refreshAfterReply(tid: Int): Boolean {
        val session = mReaderSession ?: return false
        if (!session.invalidatePagesForReply(tid)) {
            return false
        }
        mRefreshPage.value = null
        mCachePage.value = null
        publishReaderState()
        return true
    }

    fun ensureEnvironment(
        fingerprint: String,
        enabled: Boolean,
        owner: String?,
        origin: String,
        page: Int,
    ): Boolean {
        val changed = readerSession.ensureEnvironment(fingerprint, enabled, owner, origin, page)
        if (changed) {
            publishReaderState()
        }
        return changed
    }

    fun adoptPage(key: ArticleRequestKey, data: ThreadData, foreground: Boolean): Int {
        val result = readerSession.adopt(key, data, foreground)
        if (result != 0) {
            publishReaderState()
        }
        return result
    }

    fun setPendingAnchor(anchor: ArticleAnchor) {
        readerSession.setAnchor(anchor)
        publishReaderState()
    }

    fun selectPage(page: Int) {
        readerSession.select(page)
    }

    private fun publishReaderState() {
        val previous = mReaderState.value
        val state = readerSession.state()
        if (previous == null || previous.generation != state.generation || !state.canPrefetch()) {
            setPrefetchPages(Collections.emptyList())
        }
        mReaderState.value = state
    }

    fun setRefreshPage(refreshPage: Int) {
        mRefreshPage.value = refreshPage
    }

    fun setCachePage(cachePage: Int) {
        mCachePage.value = cachePage
    }

    fun setTopicOwner(owner: String?) {
        mTopicOwner.value = owner
    }

    fun setPrefetchPages(prefetchPages: List<Int>?) {
        val snapshot = if (prefetchPages == null) {
            ArrayList()
        } else {
            ArrayList(prefetchPages)
        }
        mPrefetchPages.value = Collections.unmodifiableList(snapshot)
    }
}
