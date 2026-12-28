package sp.phone.mvp.model.thread

import sp.phone.http.bean.ThreadData

/** Activity-local source owner. It never retains an account Cookie or performs I/O/UI effects. */
data class ArticleReaderState(
    val query: ArticleQuery,
    val generation: Long = 1,
    val source: ArticleSource = ArticleSource.APP_API,
    val pageSize: Int? = 20,
    val owner: String? = null,
    val currentPage: Int = 1,
    val paging: ArticlePagingInfo? = null,
    val pendingAnchor: ArticleAnchor? = null,
) {
    fun canPrefetch() = query.kind == ArticleQueryKind.FULL && paging?.totalPages != null
}

class ArticleReaderSession(
    query: ArticleQuery,
    initialPage: Int,
    initialGeneration: Long = 1,
    private val initialSource: ArticleSource = ArticleSource.APP_API,
) {
    private var state = ArticleReaderState(query, generation = initialGeneration, currentPage = initialPage.coerceAtLeast(1),
        source = initialSource)
    private var accountFingerprint: String? = null
    private var origin: String? = null
    private var handoff: ThreadData? = null

    fun isUnbound() = accountFingerprint == null
    fun state() = state
    fun origin() = origin

    /** First binding happens before any request. Subsequent account changes retire every retained page. */
    fun ensureEnvironment(fingerprint: String, owner: String?, modelOrigin: String, page: Int): Boolean {
        val initial = accountFingerprint == null
        if (!initial && fingerprint == accountFingerprint) return false
        accountFingerprint = fingerprint
        if (origin == null) origin = modelOrigin
        handoff = null
        state = ArticleReaderState(state.query, if (initial) state.generation else state.generation + 1,
            source = initialSource, owner = owner, currentPage = page.coerceAtLeast(1),
            pendingAnchor = if (initial) state.pendingAnchor else null)
        return !initial
    }

    fun environmentMatches(fingerprint: String) = accountFingerprint == fingerprint

    fun key(page: Int) = ArticleRequestKey(state.query, state.generation, state.source, state.pageSize, state.owner, page)
    fun accepts(key: ArticleRequestKey) = key.query == state.query && key.generation == state.generation &&
        key.source == state.source && key.pageSize == state.pageSize && key.owner == state.owner

    /** A reply result can omit the thread ID. Bind it once, before adopting any full page. */
    fun bindResolvedThread(key: ArticleRequestKey, tid: Int): Boolean {
        if (tid <= 0 || !accepts(key) || state.currentPage != key.page || state.paging != null ||
            key.query.kind != ArticleQueryKind.FULL || key.query.tid != 0) return false
        state = state.copy(query = key.query.copy(tid = tid))
        return true
    }

    fun select(page: Int) { state = state.copy(currentPage = page) }

    /** Invalidate all cached pages after a confirmed reply in this exact full topic. */
    fun invalidatePagesForReply(tid: Int): Boolean {
        if (state.query.kind != ArticleQueryKind.FULL || state.query.tid != tid) return false
        handoff = null
        state = state.copy(generation = state.generation + 1, paging = null, pendingAnchor = null)
        return true
    }

    fun setAnchor(anchor: ArticleAnchor) {
        if (anchor.generation == state.generation) state = state.copy(pendingAnchor = anchor)
    }
    fun consumeAnchor(generation: Long, page: Int): ArticleAnchor? {
        val anchor = state.pendingAnchor ?: return null
        if (anchor.generation != generation || anchor.page != page) return null
        state = state.copy(pendingAnchor = null)
        return anchor
    }

    /** Posted UI work must not consume a replacement jump, even to the same row. */
    fun consumeAnchor(expected: ArticleAnchor): Boolean {
        if (state.pendingAnchor !== expected || expected.generation != state.generation ||
            expected.page != state.currentPage) return false
        state = state.copy(pendingAnchor = null)
        return true
    }

    /** 0 rejected; 1 delivered to this page; 2 handed to a recreated page of the new generation. */
    fun adopt(key: ArticleRequestKey, data: ThreadData, foreground: Boolean): Int {
        if (!accepts(key)) return 0
        val paging = data.pagingInfo ?: return 0
        if (paging.query != key.query) return 0
        val coordinateChange = paging.effectivePage != key.page
        val layoutChange = paging.source != state.source || paging.pageSize != state.pageSize ||
            (paging.totalPages == null) != (state.paging?.totalPages == null)
        if (!foreground && (coordinateChange || layoutChange)) return 0
        val transition = coordinateChange || layoutChange
        val generation = state.generation + if (transition) 1 else 0
        val accepted = paging.withRequest(key.owner, generation)
        data.pagingInfo = accepted
        val anchor = state.pendingAnchor?.let {
            if (transition) it.copy(generation = generation, page = paging.effectivePage) else it
        }
        // Only follow the result while its page is still selected. A late foreground result
        // for a page the user has left must not pull the reader back to it.
        val followsSelection = foreground && key.page == state.currentPage
        state = state.copy(generation = generation, source = paging.source, pageSize = paging.pageSize,
            currentPage = if (followsSelection) paging.effectivePage else state.currentPage,
            paging = if (foreground || state.paging == null) accepted else state.paging?.copy(
                totalPages = accepted.totalPages, totalRows = accepted.totalRows), pendingAnchor = anchor)
        if (transition) handoff = data
        return if (transition) 2 else 1
    }

    fun takeHandoff(generation: Long, page: Int): ThreadData? {
        val data = handoff ?: return null
        if (data.pagingInfo?.generation != generation || data.pagingInfo?.effectivePage != page) return null
        handoff = null
        return data
    }
}

/** The fallback and alignment budgets belong to one foreground request, never to a background job. */
class ArticleAttemptPolicy {
    private var appAttempted = false
    private var readAttempted = false
    private var alignmentAttempted = false
    private var alternates: Iterator<ArticleAccount>? = null
    private var tried = 0
    var allAlternatesUnreadable = false
        private set

    fun tryApp(failure: ArticleFailure, foreground: Boolean, current: Boolean): Boolean {
        if (appAttempted || !failure.allowsAppFallback() || !foreground || !current) return false
        appAttempted = true
        return true
    }
    fun tryRead(failure: ArticleFailure, foreground: Boolean, current: Boolean): Boolean {
        if (readAttempted || !failure.allowsReadFallback() || !foreground || !current) return false
        readAttempted = true
        return true
    }
    fun nextAccount(
        failure: ArticleFailure,
        activeOwner: String,
        foreground: Boolean,
        current: Boolean,
        candidates: () -> List<ArticleAccount>,
    ): ArticleAccount? {
        if (appAttempted || !foreground || !current || activeOwner == "guest") return null
        // Only a confirmed thread or an unambiguous login error can start the alternate chain.
        // Unknown data may continue an existing chain but never start one on its own.
        val unreadable = tried > 0 && failure.allowsAppFallback()
        allAlternatesUnreadable = unreadable && (tried == 1 || allAlternatesUnreadable)
        if (!unreadable && !failure.allowsAccountRetry()) return null
        // Bound the whole request to the original switcher snapshot, even if accounts are added.
        val remaining = alternates ?: candidates().filter { it.owner != "guest" && it.owner != activeOwner }
            .distinctBy { it.owner }.iterator().also { alternates = it }
        if (!remaining.hasNext()) return null
        tried++
        return remaining.next()
    }
    fun tryAlignment(candidate: Int?, foreground: Boolean, current: Boolean): Boolean {
        if (alignmentAttempted || candidate == null || !foreground || !current) return false
        alignmentAttempted = true
        return true
    }
}
