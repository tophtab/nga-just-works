package gov.anzong.androidnga.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.ui.reader.body.canHostNativeVideo
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.common.Constants
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.convert.ArticleConvertFactory
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleAnchor
import sp.phone.mvp.model.thread.ArticleAttemptPolicy
import sp.phone.mvp.model.thread.ArticleErrors
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleNavigation
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleQueryKind
import sp.phone.mvp.model.thread.ArticleReaderSession
import sp.phone.mvp.model.thread.ArticleRequestKey
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.mvp.presenter.ArticlePageCache
import sp.phone.mvp.viewmodel.ArticlePagePrefetchPlanner
import sp.phone.param.ArticleListParam
import sp.phone.profile.AuthorLocationClient
import sp.phone.profile.AuthorLocationOwner
import sp.phone.profile.AuthorLocationPageHandle
import sp.phone.profile.AuthorLocationRepository
import sp.phone.profile.AuthorLocationService
import sp.phone.replycontext.ReplyContextResolver
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils
import sp.phone.vote.PostVoteStore

class ArticleReaderViewModel(
    private val repository: ArticlePageRepository = DefaultArticlePageRepository(),
    private val environment: ArticleReaderEnvironment = DefaultArticleReaderEnvironment,
    private val voteStore: PostVoteStore = PostVoteStore.shared,
    private val locationClient: AuthorLocationClient = AuthorLocationService.defaultClient,
    private val externalScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val defaultSource: ArticleSource = ArticleSource.APP_API,
) : ViewModel() {
    constructor() : this(DefaultArticlePageRepository(), DefaultArticleReaderEnvironment)

    private val coroutineScope: CoroutineScope get() = externalScope ?: viewModelScope
    private val _uiState = MutableStateFlow(ArticleReaderUiState())
    val uiState: StateFlow<ArticleReaderUiState> = _uiState.asStateFlow()
    private val _authorLocations = MutableStateFlow<Map<Int, Map<Int, String>>>(emptyMap())
    val authorLocations: StateFlow<Map<Int, Map<Int, String>>> = _authorLocations.asStateFlow()
    private val _events = MutableSharedFlow<ArticleReaderEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ArticleReaderEvent> = _events.asSharedFlow()

    private var generation = 0L
    private var anchorToken = 0L
    private var pendingQuoteJump: PendingQuoteJump? = null
    private data class PendingQuoteJump(val token: Long, val origin: ArticleScrollAnchor?, val returning: Boolean)
    private var readerSession: ArticleReaderSession? = null
    private val paused = MutableStateFlow(false)
    private val readerPaused get() = paused.value
    private var bookmarkAccount: ArticleAccount? = null
    private var bookmarkOrigin: String? = null
    private var bookmarkJob: Job? = null
    private var bookmarkPagesDirty = false
    private var previousPage: Int? = null
    private val evictedQuotes = EvictedQuotePages()
    private val pageJobs = mutableMapOf<Int, Job>()
    private val enrichmentJobs = mutableMapOf<Int, Job>()
    private val locationOwner: AuthorLocationOwner = locationClient.openOwner()
    private val locationPages = mutableMapOf<Int, AuthorLocationPageHandle>()
    private val resolvedReplyContexts = mutableMapOf<Int, Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent>>()
    private val unverifiedReplyContextPages = mutableSetOf<Int>()
    private var topicOwnerName: String? = null
    private var isDarkMode = false

    fun initialize(
        param: ArticleListParam,
        initialTitle: String = "",
        fontSizeSp: Float = bodyFontSizeFromZoom(Constants.WEBVIEW_DEFAULT_TEXT_ZOOM),
        showImages: Boolean = true,
        showAvatars: Boolean = true,
        showSignatures: Boolean = false,
        isMiuixStyle: Boolean = false,
        isDark: Boolean = false,
        webViewTextZoom: Int = Constants.WEBVIEW_DEFAULT_TEXT_ZOOM,
        avatarSizePx: Int = Constants.AVATAR_SIZE_DEFAULT,
        emoticonSizePx: Int = Constants.EMOTICON_SIZE_DEFAULT,
        isSingleReplyMode: Boolean = false,
    ) {
        isDarkMode = isDark
        resetSession(
            cloneParam(param).apply { page = page.coerceAtLeast(1) },
            emptyList(), 1, initialTitle, fontSizeSp, showImages, showAvatars, showSignatures, isMiuixStyle,
            webViewTextZoom, avatarSizePx, emoticonSizePx, isSingleReplyMode,
        )
    }

    fun initializeCached(
        param: ArticleListParam,
        pages: List<Int>,
        initialTitle: String = "",
        fontSizeSp: Float = bodyFontSizeFromZoom(Constants.WEBVIEW_DEFAULT_TEXT_ZOOM),
        showImages: Boolean = true,
        showAvatars: Boolean = true,
        showSignatures: Boolean = false,
        isMiuixStyle: Boolean = false,
        isDark: Boolean = false,
        webViewTextZoom: Int = Constants.WEBVIEW_DEFAULT_TEXT_ZOOM,
        avatarSizePx: Int = Constants.AVATAR_SIZE_DEFAULT,
        emoticonSizePx: Int = Constants.EMOTICON_SIZE_DEFAULT,
    ) {
        isDarkMode = isDark
        val resolvedPages = pages.filter { it >= 1 }.distinct().ifEmpty { listOf(1) }
        val snapshot = cloneParam(param).apply {
            page = if (resolvedPages.contains(param.page)) param.page else resolvedPages.first()
            loadCache = true
        }
        resetSession(
            snapshot, resolvedPages, resolvedPages.size, initialTitle, fontSizeSp, showImages, showAvatars,
            showSignatures, isMiuixStyle, webViewTextZoom, avatarSizePx, emoticonSizePx, isSingleReplyMode = false,
        )
    }

    private fun resetSession(
        snapshot: ArticleListParam,
        pageNumbers: List<Int>,
        totalPages: Int,
        initialTitle: String,
        fontSizeSp: Float,
        showImages: Boolean,
        showAvatars: Boolean,
        showSignatures: Boolean,
        isMiuixStyle: Boolean,
        webViewTextZoom: Int,
        avatarSizePx: Int,
        emoticonSizePx: Int,
        isSingleReplyMode: Boolean,
    ) {
        snapshot.readerGeneration = ++generation
        pendingQuoteJump = null
        resetBookmark()
        voteStore.setAccountOwner(environment.currentOwner() ?: environment.accountFingerprint())
        readerSession = if (snapshot.loadCache) null else ArticleReaderSession(ArticleQuery.from(snapshot), snapshot.page, generation, defaultSource)
        cancelAllPageJobs()
        topicOwnerName = null
        val focusPid = snapshot.focusPid.takeIf { it > 0 } ?: snapshot.pid
        val initialAnchor = if (snapshot.pid > 0) ArticleScrollAnchor(snapshot.page, pid = snapshot.pid, token = ++anchorToken) else null
        _uiState.value = ArticleReaderUiState(
            requestParam = snapshot,
            title = initialTitle.ifBlank { snapshot.title.orEmpty() },
            pageNumbers = pageNumbers,
            totalPages = totalPages,
            currentPage = snapshot.page,
            isCached = snapshot.loadCache,
            isCacheMode = snapshot.loadCache,
            isAuthorOnly = snapshot.authorId != 0,
            targetPid = focusPid,
            highlightPid = focusPid,
            pendingAnchor = initialAnchor,
            isSingleReplyMode = isSingleReplyMode,
            isDark = isDarkMode,
            fontSizeSp = fontSizeSp,
            webViewTextZoom = webViewTextZoom,
            avatarSizePx = avatarSizePx,
            emoticonSizePx = emoticonSizePx,
            showImages = showImages,
            showAvatars = showAvatars,
            showSignatures = showSignatures,
            isMiuixStyle = isMiuixStyle,
            tid = snapshot.tid,
        )
        selectPage(snapshot.page, forceRefresh = false)
    }

    private data class ReplyLocation(val tid: Int, val anchor: ArticleAnchor)

    /** Do not publish a lookup response or adopt it into the full reader session. */
    private suspend fun resolveInitialFocus(operation: ArticleOperation, pid: Int, fingerprint: String): ReplyLocation? {
        val key = operation.key
        val query = key.query.copy(pid = pid)
        val probe = ArticleOperation(key.copy(query = query, page = 1), operation.origin, operation.account, operation.userAgent)
        var tid = query.tid
        var pageHint: Int? = null
        var request = probe
        while (true) {
            paused.first { !it }
            if (!isScopedCurrent(key, fingerprint) || _uiState.value.currentPage != key.page) return null
            val response = withContext(ioDispatcher) { repository.loadScopedPage(request) }
            paused.first { !it }
            if (!isScopedCurrent(key, fingerprint) || _uiState.value.currentPage != key.page) return null
            val data = response.getOrNull()
            val paging = data?.pagingInfo
            if (paging != null && paging.query == query && paging.generation == key.generation &&
                paging.owner == key.owner && paging.resolvedTid > 0 && (tid == 0 || paging.resolvedTid == tid)
            ) {
                val hit = data.rowList.orEmpty().firstOrNull { it.tid == paging.resolvedTid && it.pid == pid }
                if (hit != null) {
                    tid = hit.tid
                    // An exact PID can have no usable floor but a server-reported page.
                    // A subsequent single-reply window on page 1 must not overwrite that hint.
                    if (pageHint == null) pageHint = paging.reportedCurrentPage?.takeIf { it > 1 && !paging.invalidMetadata }
                    if (hit.lou > 0 && ArticleRowPresentation.hasFloor(hit)) {
                        val page = ArticleNavigation.pageForFloor(hit.lou, paging.pageSize ?: DEFAULT_PAGE_SIZE)
                        return ReplyLocation(tid, ArticleAnchor(key.generation, page ?: key.page, pid, hit.lou))
                    }
                }
            }
            // App lookup windows may lack a floor. Only try the same account's read.php once;
            // never retry permission, rate-limit, network or identity failures as another account.
            val failure = response.exceptionOrNull()?.let { ArticleErrors.failure(it) }
            if (request.source != ArticleSource.APP_API || failure?.allowsReadFallback() == false) break
            request = probe.forSource(ArticleSource.READ_PHP)
        }
        return ReplyLocation(tid, ArticleAnchor(key.generation, pageHint ?: key.page, pid, null))
    }

    fun onReaderResumed() {
        if (readerPaused && !_uiState.value.bookmark.pending && !bookmarkMatchesEnvironment()) resetBookmark()
        paused.value = false
        locationOwner.synchronizeSession()
        locationOwner.setForeground(true)
        locationPages.values.forEach { it.replay() }
        resetIfAccountChanged(_uiState.value.currentPage)
    }

    private fun resetIfAccountChanged(page: Int): Boolean {
        val session = readerSession ?: return false
        if (session.isUnbound()) return false
        val fingerprint = environment.accountFingerprint()
        if (session.environmentMatches(fingerprint)) return false
        if (!session.ensureEnvironment(fingerprint, environment.currentOwner(), repository.origin(), page)) return false
        resetForEnvironmentChange(session)
        return true
    }

    fun onReaderPaused() {
        paused.value = true
        locationOwner.setForeground(false)
    }

    fun selectPage(page: Int, forceRefresh: Boolean = false) {
        if (page < 1) return
        val expectedGeneration = generation
        val previous = _uiState.value
        // A cache hit can skip launchScopedPageLoad and its environment check entirely.
        if (!forceRefresh && page in previous.pages && resetIfAccountChanged(page)) return
        if (page != previous.currentPage) previousPage = previous.currentPage
        val abandonFocus = previous.requestParam.focusPid > 0 && previous.currentPage != page
        if (abandonFocus) pageJobs.remove(previous.currentPage)?.cancel()
        // A manual page change disposes the list effect before it can resolve its quote.
        // Retire just that operation; a cancelled return can still be retried.
        val interrupted = pendingQuoteJump?.takeIf { _uiState.value.pendingAnchor?.page != page }
        if (interrupted != null) pendingQuoteJump = null
        readerSession?.select(page)
        _uiState.update { state ->
            state.copy(
                requestParam = cloneParam(state.requestParam).apply {
                    this.page = page
                    readerGeneration = expectedGeneration
                    if (abandonFocus) focusPid = 0
                },
                currentPage = page,
                pendingAnchor = state.pendingAnchor?.takeUnless { it.token == interrupted?.token },
            )
        }
        val currentState = _uiState.value
        val existing = currentState.pages[page]
        if (!forceRefresh && existing is ArticlePageState.Content) {
            schedulePrefetch(page, currentState.totalPages, expectedGeneration)
            if (!existing.replyContextEnriched) {
                schedulePageEnrichment(page, existing.pageData, expectedGeneration)
            }
            return
        }
        if (!forceRefresh && existing is ArticlePageState.Loading && pageJobs[page]?.isActive == true) return
        pageJobs.remove(page)?.cancel()
        launchPageLoad(page, isPrefetch = false, forceRefresh = forceRefresh, expectedGeneration = expectedGeneration)
    }

    fun refreshCurrentPage() = selectPage(_uiState.value.currentPage, forceRefresh = true)

    fun handleReplySuccess(tid: Int, refreshCurrentPage: Boolean) {
        val state = _uiState.value
        val activeTid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid > 0 && activeTid > 0 && tid != activeTid) return
        val currentPage = state.currentPage
        readerSession?.let { session ->
            if (session.invalidatePagesForReply(activeTid)) {
                generation = session.state().generation
            }
        }
        cancelOtherPageJobs(currentPage, keepJob = null)
        evictedQuotes.clear()
        retireOtherPageData(currentPage)
        _uiState.update { current ->
            val retained = current.pages[currentPage]?.let { mapOf(currentPage to it) } ?: emptyMap()
            current.copy(pages = retained)
        }
        if (refreshCurrentPage) {
            selectPage(currentPage, forceRefresh = true)
        }
    }

    fun updateParam(newParam: ArticleListParam) {
        pendingQuoteJump = null
        resetBookmark()
        val snapshot = cloneParam(newParam).apply { page = page.coerceAtLeast(1); readerGeneration = ++generation }
        readerSession = if (snapshot.loadCache) null else ArticleReaderSession(ArticleQuery.from(snapshot), snapshot.page, generation, defaultSource)
        cancelAllPageJobs()
        topicOwnerName = null
        val focusPid = snapshot.focusPid.takeIf { it > 0 } ?: snapshot.pid
        _uiState.update { state ->
            state.copy(
                requestParam = snapshot,
                title = snapshot.title?.takeIf { it.isNotBlank() } ?: state.title,
                pageNumbers = emptyList(), totalPages = 1, currentPage = snapshot.page, pages = emptyMap(),
                isCacheMode = snapshot.loadCache, isCached = snapshot.loadCache, isAuthorOnly = snapshot.authorId != 0,
                targetPid = focusPid, highlightPid = focusPid,
                pendingAnchor = null, quoteReturnAnchors = emptyList(),
                tid = if (snapshot.tid > 0) snapshot.tid else state.tid,
            )
        }
        selectPage(snapshot.page, forceRefresh = false)
    }

    private fun bookmarkMatchesEnvironment(): Boolean {
        val account = try { environment.captureAccount() } catch (_: ArticleFailure) { null }
        val saved = bookmarkAccount
        if (saved == null) return !_uiState.value.bookmark.needsLogin || account == null || account.owner == "guest"
        return account != null && saved.sameCredentials(account) && bookmarkOrigin == repository.origin()
    }

    private fun resetBookmark() {
        bookmarkJob?.cancel()
        bookmarkJob = null
        bookmarkAccount = null
        bookmarkOrigin = null
        bookmarkPagesDirty = false
        _uiState.update { it.copy(bookmark = ReaderBookmark()) }
    }

    /** All menus consult one account-bound index; opening or composing a reader alone does no lookup. */
    fun prepareBookmark() = bookmarkAction(0, null)
    fun addBookmark(pid: Int = 0) = bookmarkAction(pid, true)
    fun removeBookmark(pid: Int = 0) = bookmarkAction(pid, false)

    private fun bookmarkAction(pid: Int, add: Boolean?) {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0 || pid < 0 || state.isCacheMode) return
        val account = try { environment.captureAccount() } catch (_: ArticleFailure) { null }
        if (account == null || account.owner == "guest") {
            resetBookmark()
            _uiState.update { it.copy(bookmark = ReaderBookmark(needsLogin = true)) }
            return
        }
        val origin = repository.origin()
        if (bookmarkAccount?.sameCredentials(account) != true || bookmarkOrigin != origin) {
            resetBookmark()
            bookmarkAccount = account
            bookmarkOrigin = origin
            // A stale menu must not write under a new account.
            if (add != null && state.bookmark.page != null) return
        }
        val before = _uiState.value.bookmark
        val previous = before.pageFor(pid)
        if (before.pending || (add == null && previous != null && !before.failed) ||
            (add == true && (previous ?: 0) > 0) || (add == false && (previous ?: 0) <= 0)) return
        val busy = before.copy(pending = true, failed = false)
        _uiState.update { it.copy(bookmark = busy) }
        fun current(): Boolean {
            if (_uiState.value.bookmark !== busy) return false
            val active = try { environment.captureAccount() } catch (_: ArticleFailure) { null }
            if (active != null && account.sameCredentials(active) && repository.origin() == origin) return true
            _uiState.update { it.copy(bookmark = ReaderBookmark()) }
            return false
        }
        bookmarkJob = coroutineScope.launch {
            try {
                // Membership stays confirmed locally; list coordinates do not survive a mutation.
                val refreshPages = add == false && bookmarkPagesDirty
                val pages = before.pages?.takeUnless { refreshPages || before.failed } ?: withContext(ioDispatcher) {
                    repository.findBookmark(tid, account, forceRefresh = refreshPages)
                }.getOrNull()
                if (!current()) return@launch
                if (pages == null || (refreshPages && pid !in pages)) {
                    _uiState.update { it.copy(bookmark = before.copy(pending = false, failed = true)) }
                    if (add != null) _events.tryEmit(ArticleReaderEvent.ShowMessage("无法确认收藏状态"))
                    return@launch
                }
                val page = pages[pid]
                if (add == null || add == (page != null)) {
                    val membership = if (bookmarkPagesDirty && add == null) before.pages ?: pages else pages
                    _uiState.update { it.copy(bookmark = ReaderBookmark(membership)) }
                    return@launch
                }
                val result = withContext(ioDispatcher) { repository.changeBookmark(tid, pid, page, account) }
                if (!current()) return@launch
                if (result.isSuccess) bookmarkPagesDirty = true
                val membership = before.pages ?: pages
                val confirmed = when {
                    result.isFailure -> membership
                    add -> membership + (pid to 1)
                    else -> membership - pid
                }
                _uiState.update { it.copy(bookmark = ReaderBookmark(confirmed)) }
                _events.tryEmit(ArticleReaderEvent.ShowMessage(result.getOrNull() ?: "收藏操作失败"))
            } finally {
                _uiState.update { if (it.bookmark === busy) it.copy(bookmark = before) else it }
            }
        }
    }

    fun voteFloor(pid: Int, isUpvote: Boolean) {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0) return
        val owner = environment.currentOwner()
        voteStore.setAccountOwner(owner)
        val floor = state.pages.values.asSequence()
            .filterIsInstance<ArticlePageState.Content>()
            .flatMap { it.floors.asSequence() }
            .firstOrNull { it.pid == pid } ?: return
        val beforeScore = floor.score
        val request = voteStore.begin(tid, pid, isUpvote) ?: return
        val capturedCookie = environment.cookie()
        updateFloorVoteState(pid, request.optimisticChoice, beforeScore + request.optimisticScoreDelta)
        coroutineScope.launch {
            val result = withContext(ioDispatcher) { repository.vote(tid, pid, isUpvote, capturedCookie) }
            result.onSuccess { outcome ->
                val reconciled = voteStore.complete(request, outcome.delta) ?: return@onSuccess
                if (reconciled.success) {
                    updateFloorVoteState(pid, reconciled.finalChoice, beforeScore + reconciled.scoreDeltaFromBefore)
                    _events.tryEmit(ArticleReaderEvent.VoteUpdated(pid, outcome.message))
                } else {
                    updateFloorVoteState(pid, request.beforeChoice, beforeScore)
                    _events.tryEmit(ArticleReaderEvent.ShowMessage("投票失败"))
                }
            }.onFailure { err ->
                voteStore.complete(request, null)?.let {
                    updateFloorVoteState(pid, request.beforeChoice, beforeScore)
                }
                emitFailure(err, "投票失败")
            }
        }
    }

    private fun updateFloorVoteState(pid: Int, voteState: Int, score: Int) {
        _uiState.update { current ->
            current.copy(pages = current.pages.mapValues { (_, pageState) ->
                if (pageState is ArticlePageState.Content) {
                    pageState.copy(floors = pageState.floors.map { floor ->
                        if (floor.pid == pid) {
                            floor.row.voteState = voteState
                            floor.row.score = score
                            floor.copy(voteState = voteState, score = score)
                        } else floor
                    })
                } else pageState
            })
        }
    }

    fun toggleBanUser(floor: ArticleFloorItem) {
        val authorId = floor.authorId.trim()
        if (authorId.isEmpty() || authorId == "0" || floor.isAnonymous) return
        val banned = environment.toggleBlacklist(floor.authorName, authorId)
        val expectedGeneration = generation
        val affected = _uiState.value.pages.values.filterIsInstance<ArticlePageState.Content>()
            .filter { page -> page.floors.any { it.matchesAuthor(authorId) } }
        // A second tap can reverse the first before its parser job returns.
        affected.forEach { page ->
            page.floors.forEach { if (it.matchesAuthor(authorId)) it.row.isInBlackList = banned }
        }
        if (banned == floor.isInBlackList) return
        val ngaHost = repository.origin().trimEnd('/') + "/"
        coroutineScope.launch {
            var rebuilt = affected
            val attached = mutableSetOf<Int>()
            do {
                val prefs = _uiState.value
                val pending = if (banned) emptyMap() else resolvedReplyContexts.filterKeys { it !in attached }
                val firstPass = rebuilt === affected
                rebuilt = withContext(defaultDispatcher) {
                    rebuilt.map { page ->
                        val data = page.pageData
                        val owner = topicOwnerName ?: resolveOwnerName(data)
                        val prefix = data.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
                        val resolved = pending[page.page]
                        val floors = page.floors.map row@{ item ->
                            if (!item.matchesAuthor(authorId)) return@row item
                            val base = if (firstPass) buildFloorItem(
                                row = item.row, rowTid = item.tid, resolvedOwner = owner,
                                effectivePage = data.pagingInfo?.effectivePage ?: page.page,
                                attachmentsPrefix = prefix, ngaHost = ngaHost, showImages = prefs.showImages,
                                showSignatures = prefs.showSignatures, isDark = prefs.isDark, banned = banned,
                            ) else item.updateSignature(prefs.showSignatures, prefix, ngaHost)
                            if (resolved == null) base
                            else attachResolvedReplyContext(base, resolved, prefs.isDark, prefs.showImages, ngaHost)
                        }
                        page.copy(floors = floors)
                    }
                }
                if (expectedGeneration != generation || floor.row.isInBlackList != banned) return@launch
                // While hidden, this author couldn't receive new parents or signature edits.
                // Catch up only those deltas, without parsing the body or a parent twice.
                attached += pending.keys
            } while (!banned && (prefs.showSignatures != _uiState.value.showSignatures ||
                affected.any { it.page !in attached && it.page in resolvedReplyContexts }))
            mergeRebuiltPages(rebuilt) { current, next, _ ->
                if (current.matchesAuthor(authorId) && current.row.isInBlackList == banned) next else current
            }
            val label = floor.authorName.ifBlank { authorId }
            _events.tryEmit(ArticleReaderEvent.ShowMessage(if (banned) "已屏蔽 $label" else "已取消屏蔽 $label"))
        }
    }

    fun jumpToAnchor(page: Int, pid: Int = 0, floor: Int? = null, forceRefresh: Boolean = false) {
        pendingQuoteJump = null
        _uiState.update { it.copy(quoteReturnAnchors = emptyList()) }
        val targetPage = page.coerceAtLeast(1)
        val anchor = ArticleScrollAnchor(targetPage, pid = pid, floor = floor, token = ++anchorToken)
        navigateToAnchor(anchor, forceRefresh)
    }

    /** Only a real body event and an already-known, same-topic target can create return history. */
    fun jumpFromQuote(source: ArticleFloorItem, pid: String?, tid: String?): Boolean {
        val state = _uiState.value
        val activeTid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        val targetPid = if (pid.isNullOrBlank()) 0 else pid.trim().toIntOrNull() ?: return false
        val targetTid = if (tid.isNullOrBlank()) 0 else tid.trim().toIntOrNull() ?: return false
        if (state.isCacheMode || state.isSingleReplyMode || activeTid <= 0 || source.tid != activeTid ||
            targetPid < 0 || targetTid < 0 || (targetPid == 0 && targetTid == 0) ||
            (targetTid > 0 && targetTid != activeTid)) return false
        val current = state.pages[state.currentPage] as? ArticlePageState.Content ?: return false
        if (current.floors.none { it === source } ||
            (source.pid <= 0 && !ArticleRowPresentation.hasFloor(source.row))) return false
        val targetPage = state.pages.entries.sortedBy { if (it.key == state.currentPage) 0 else it.key }.firstOrNull { (_, page) ->
            page is ArticlePageState.Content && page.floors.any {
                it.tid == activeTid && if (targetPid > 0) it.pid == targetPid
                else ArticleRowPresentation.hasFloor(it.row) && it.lou == 0
            }
        }?.key ?: evictedQuotes.pageFor(activeTid, targetPid)?.takeIf { it <= state.totalPages }
            ?: return false // Preserve the existing external/single-post lookup path.
        val anchor = ArticleScrollAnchor(targetPage, pid = targetPid, floor = 0.takeIf { targetPid == 0 }, token = ++anchorToken)
        val sameFloor = if (targetPid > 0) source.pid == targetPid else source.lou == 0 && ArticleRowPresentation.hasFloor(source.row)
        val origin = if (sameFloor) null else ArticleScrollAnchor(state.currentPage, source.pid, source.lou.takeIf { source.pid <= 0 })
        pendingQuoteJump = PendingQuoteJump(anchor.token, origin, returning = false)
        navigateToAnchor(anchor)
        return true
    }

    fun returnFromQuote() {
        val state = _uiState.value
        if (!state.canReturnFromQuote) return
        val anchor = state.quoteReturnAnchors.last().copy(token = ++anchorToken)
        pendingQuoteJump = PendingQuoteJump(anchor.token, origin = null, returning = true)
        navigateToAnchor(anchor)
    }

    private fun navigateToAnchor(anchor: ArticleScrollAnchor, forceRefresh: Boolean = false) {
        _uiState.update {
            it.copy(
                targetPid = anchor.pid,
                highlightPid = anchor.pid,
                pendingAnchor = anchor,
            )
        }
        selectPage(anchor.page, forceRefresh = forceRefresh)
    }

    fun consumePendingAnchor(token: Long) = completePendingAnchor(token, reached = true)

    fun completePendingAnchor(token: Long, reached: Boolean) {
        val pending = _uiState.value.pendingAnchor ?: return
        if (pending.token != token) return
        val quote = pendingQuoteJump?.takeIf { it.token == token }
        pendingQuoteJump = null
        _uiState.update { state ->
            if (state.pendingAnchor?.token != token) return@update state
            val onTargetPage = state.currentPage == pending.page
            val content = state.pages[pending.page] as? ArticlePageState.Content
            val targetExists = content?.floors?.any {
                if (pending.pid > 0) it.pid == pending.pid
                else pending.floor != null && ArticleRowPresentation.hasFloor(it.row) && it.lou == pending.floor
            } == true
            val history = when {
                quote == null -> state.quoteReturnAnchors
                !onTargetPage -> state.quoteReturnAnchors
                // A drag cancelling the animation is retryable. A removed floor is not.
                quote.returning && (reached || !targetExists) -> state.quoteReturnAnchors.dropLast(1)
                reached && targetExists && quote.origin != null -> state.quoteReturnAnchors + quote.origin
                else -> state.quoteReturnAnchors
            }
            state.copy(pendingAnchor = null, quoteReturnAnchors = history)
        }
    }

    fun cacheThread() {
        val state = _uiState.value
        val paramSnapshot = cloneParam(state.requestParam).apply { page = state.currentPage; readerGeneration = generation }
        if (state.currentPage in unverifiedReplyContextPages || !ArticlePageCache.isCacheableContext(paramSnapshot)) {
            _events.tryEmit(ArticleReaderEvent.ShowMessage("当前页面不支持缓存"))
            return
        }
        val currentData = (state.pages[state.currentPage] as? ArticlePageState.Content)?.pageData
        if (currentData == null) {
            _events.tryEmit(ArticleReaderEvent.ShowMessage("页面数据不完整，无法缓存"))
            return
        }
        coroutineScope.launch {
            withContext(ioDispatcher) { repository.cacheThread(paramSnapshot, currentData) }
                .onSuccess {
                    _uiState.update { it.copy(isCached = true) }
                    _events.tryEmit(ArticleReaderEvent.ShowMessage("缓存成功"))
                }
                .onFailure { emitFailure(it, "缓存失败") }
        }
    }

    private fun emitFailure(error: Throwable, fallback: String) {
        _events.tryEmit(ArticleReaderEvent.ShowMessage(error.message?.takeIf { it.isNotBlank() } ?: fallback))
    }

    fun updateDisplayPrefs(
        fontSizeSp: Float? = null,
        showImages: Boolean? = null,
        showAvatars: Boolean? = null,
        showSignatures: Boolean? = null,
        isDark: Boolean? = null,
        webViewTextZoom: Int? = null,
        avatarSizePx: Int? = null,
        emoticonSizePx: Int? = null,
    ) {
        val before = _uiState.value
        val nextShowImages = showImages ?: before.showImages
        val nextShowSignatures = showSignatures ?: before.showSignatures
        if (isDark != null) {
            isDarkMode = isDark
        }
        _uiState.update {
            it.copy(
                isDark = isDarkMode,
                fontSizeSp = fontSizeSp ?: it.fontSizeSp,
                webViewTextZoom = webViewTextZoom ?: it.webViewTextZoom,
                avatarSizePx = avatarSizePx ?: it.avatarSizePx,
                emoticonSizePx = emoticonSizePx ?: it.emoticonSizePx,
                showImages = nextShowImages,
                showAvatars = showAvatars ?: it.showAvatars,
                showSignatures = nextShowSignatures,
            )
        }
        // Dark mode and image visibility are applied reactively by PostDocumentRenderer;
        // only toggling signatures changes whether signature blocks are parsed into the AST.
        if (nextShowSignatures == before.showSignatures) return
        val expectedGeneration = generation
        val loaded = before.pages.values.filterIsInstance<ArticlePageState.Content>()
        if (loaded.isEmpty()) return
        val ngaHost = repository.origin().trimEnd('/') + "/"
        coroutineScope.launch {
            // Parse only signatures. The live body may already contain a newly resolved parent.
            val rebuilt = withContext(defaultDispatcher) {
                loaded.map { page ->
                    val prefix = page.pageData.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
                    page.copy(floors = page.floors.map { it.updateSignature(nextShowSignatures, prefix, ngaHost) })
                }
            }
            if (expectedGeneration != generation || _uiState.value.showSignatures != nextShowSignatures) return@launch
            mergeRebuiltPages(rebuilt) { current, next, _ ->
                when {
                    current.isInBlackList || next.isInBlackList -> current
                    current.document.blocks === next.document.blocks -> next
                    else -> current.withSignature(next.document.signature)
                }
            }
        }
    }

    private fun ArticleFloorItem.matchesAuthor(id: String) = !isAnonymous && authorId == id

    private fun ArticleFloorItem.updateSignature(show: Boolean, prefix: String, ngaHost: String): ArticleFloorItem {
        if (isInBlackList || show == isSignatureVisible || row.signature.isNullOrBlank()) return this
        val blocks = if (show) {
            ForumAstParser.parseBlocks(row.signature, prefix, parseContext(row, tid, ngaHost))
        } else emptyList()
        return withSignature(blocks)
    }

    private fun ArticleFloorItem.withSignature(signature: List<PostBlock>): ArticleFloorItem {
        if (signature === document.signature) return this
        val updated = document.copy(signature = signature)
        return copy(document = updated, isSignatureVisible = signature.isNotEmpty(), hasNativeVideo = updated.canHostNativeVideo())
    }

    private fun mergeRebuiltPages(
        rebuilt: List<ArticlePageState.Content>,
        merge: (ArticleFloorItem, ArticleFloorItem, Int) -> ArticleFloorItem,
    ) {
        _uiState.update { state ->
            val merged = state.pages.toMutableMap()
            for (next in rebuilt) {
                val current = merged[next.page] as? ArticlePageState.Content ?: continue
                // An eviction and reload can reuse the page number within the same generation.
                if (current.pageData !== next.pageData) continue
                val floors = current.floors.mapIndexed { index, floor ->
                    val item = merge(floor, next.floors[index], index)
                    if (floor.score == item.score && floor.voteState == item.voteState) item
                    else item.copy(score = floor.score, voteState = floor.voteState)
                }
                merged[next.page] = current.copy(floors = floors, hasNativeVideo = floors.any { it.hasNativeVideo })
            }
            state.copy(pages = merged)
        }
    }

    fun buildFloorItems(
        data: ThreadData,
        showImages: Boolean,
        showSignatures: Boolean,
        isDark: Boolean,
        page: Int = data.pagingInfo?.effectivePage ?: 1,
    ): List<ArticleFloorItem> {
        val rows = data.rowList.orEmpty()
        if (rows.isEmpty()) return emptyList()
        val resolvedOwner = topicOwnerName ?: resolveOwnerName(data)
        val effectivePage = data.pagingInfo?.effectivePage ?: page
        val ngaHost = repository.origin().trimEnd('/') + "/"
        voteStore.setAccountOwner(environment.currentOwner())
        val pageTid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 }
            ?: data.threadInfo?.tid?.takeIf { it > 0 } ?: _uiState.value.tid
        val attachmentsPrefix = data.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()

        return rows.map { row ->
            val tid = row.tid.takeIf { it > 0 } ?: pageTid
            row.voteState = if (tid > 0) voteStore.choice(tid, row.pid) else 0
            buildFloorItem(
                row = row,
                rowTid = tid,
                resolvedOwner = resolvedOwner,
                effectivePage = effectivePage,
                attachmentsPrefix = attachmentsPrefix,
                ngaHost = ngaHost,
                showImages = showImages,
                showSignatures = showSignatures,
                isDark = isDark,
            )
        }
    }

    private fun parseContext(row: ThreadRowInfo, rowTid: Int, ngaHost: String, body: String? = null) =
        HtmlData.create(body, ngaHost).apply {
            pid = row.pid.toString(); tid = rowTid.toString(); uid = row.authorid.toString()
            vote = row.vote
        }

    private fun buildFloorItem(
        row: ThreadRowInfo,
        rowTid: Int,
        resolvedOwner: String?,
        effectivePage: Int,
        attachmentsPrefix: String,
        ngaHost: String,
        showImages: Boolean,
        showSignatures: Boolean,
        isDark: Boolean,
        banned: Boolean = row.isInBlackList,
    ): ArticleFloorItem {
        val rawBody = ArticleSourceText.renderBody(row)
        val htmlData = parseContext(row, rowTid, ngaHost, rawBody).apply {
            this.attachmentsPrefix = attachmentsPrefix
            isDarkMode = isDark; isShowImage = showImages; isInBackList = banned
            alertInfo = row.alterinfo; signature = if (showSignatures) row.signature else null
            subject = row.subject
            row.attachs?.let { attachmentList = ArticleConvertFactory.buildAttachmentData(it) }
            row.comments?.let { commentList = ArticleConvertFactory.buildCommentData(it) }
        }
        val deviceSummary = formatDeviceSummary(row.fromClient, row.fromClientModel)
        val document = ForumAstParser.buildFromHtmlData(rawBody, htmlData, deviceSummary.ifBlank { null })
        val allImageUrls = buildList {
            addAll(document.imageUrls)
            document.attachments.filter { it.isImage }.forEach { add(it.fullUrl) }
            addAll(row.imageUrls)
        }.filter { it.isNotBlank() }.distinct()
        val hasFloor = ArticleRowPresentation.hasFloor(row)
        val floorLabel = when {
            hasFloor && row.lou == 0 -> "主楼"
            hasFloor -> "${row.lou}楼"
            row.presentation?.kind == ArticleRowKind.COMMENT -> "评论"
            else -> ""
        }
        return ArticleFloorItem(
            row = row, lou = row.lou, pid = row.pid, tid = rowTid,
            authorName = row.author?.takeIf { it.isNotBlank() } ?: "未知用户",
            authorId = row.authorid.toString(), isAnonymous = row.isanonymous,
            isOp = ArticleRowPresentation.isThreadAuthor(row, resolvedOwner),
            postDate = row.postdate.orEmpty(), floorLabel = floorLabel,
            score = row.score, voteState = row.voteState,
            deviceSummary = deviceSummary,
            avatarUrl = FunctionUtils.parseAvatarUrl(row.js_escap_avatar)?.takeIf { it.isNotBlank() },
            isInBlackList = banned,
            document = document, allImageUrls = allImageUrls,
            isSignatureVisible = showSignatures && document.signature.isNotEmpty(),
            isPinned = hasFloor && row.lou == 0 && effectivePage > 1,
            hasAlterInfo = !row.alterinfo.isNullOrBlank(),
            hasNativeVideo = document.canHostNativeVideo(),
        )
    }

    private fun resolveOwnerName(data: ThreadData): String? =
        data.threadInfo?.author?.takeIf { it.isNotBlank() }
            ?: data.rowList?.firstOrNull { ArticleRowPresentation.hasFloor(it) && it.lou == 0 && ArticleRowPresentation.hasUser(it) }?.author

    private fun makeRoomFor(page: Int, requested: Int = page) {
        val state = _uiState.value
        val retired = state.evictionCandidate(
            page, pageJobs.keys, previousPage, pendingQuoteJump?.origin?.page, requested,
        ) ?: return
        val content = state.pages[retired] as? ArticlePageState.Content
        if (content != null && !state.isCacheMode && retired !in unverifiedReplyContextPages) {
            evictedQuotes.remember(content, state.tid)
        }
        pageJobs.remove(retired)?.cancel()
        retirePageData(retired)
        _uiState.update { it.copy(pages = it.pages - retired) }
    }

    private fun launchPageLoad(page: Int, isPrefetch: Boolean, forceRefresh: Boolean, expectedGeneration: Long) {
        makeRoomFor(page)
        val state = _uiState.value
        val session = readerSession
        if (!state.isCacheMode && session != null) {
            launchScopedPageLoad(session, page, isPrefetch, forceRefresh, environment.accountFingerprint())
        } else {
            launchCachedPageLoad(page, isPrefetch, forceRefresh, expectedGeneration)
        }
    }

    private fun launchCachedPageLoad(page: Int, isPrefetch: Boolean, forceRefresh: Boolean, expectedGeneration: Long) {
        val paramSnapshot = cloneParam(_uiState.value.requestParam).apply { this.page = page; readerGeneration = expectedGeneration }
        val query = ArticleQuery.from(paramSnapshot)
        markPageLoading(page, isPrefetch, forceRefresh)
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                val result = withContext(ioDispatcher) { repository.loadCachedPage(paramSnapshot, page) }
                if (expectedGeneration != generation || pageJobs[page] !== currentJob) return@launch
                result.onSuccess { data ->
                    if (data.pagingInfo == null) {
                        data.pagingInfo = ArticlePagingInfo.normal(query, page, data)
                            .withRequest(null, expectedGeneration)
                    }
                    val effectivePage = data.pagingInfo?.effectivePage ?: page
                    if (topicOwnerName == null) topicOwnerName = resolveOwnerName(data)
                    val prefs = _uiState.value
                    val floors = withContext(defaultDispatcher) {
                        buildFloorItems(data, prefs.showImages, prefs.showSignatures, isDarkMode, effectivePage)
                    }
                    if (expectedGeneration != generation || pageJobs[page] !== currentJob) return@launch
                    if (effectivePage != page) makeRoomFor(effectivePage, page)
                    clearPageEnrichment(effectivePage)
                    _uiState.update { state ->
                        val resolvedTotal = if (state.isCacheMode && state.pageNumbers.isNotEmpty()) state.pageNumbers.size
                        else resolveTotalPages(data, state.totalPages, effectivePage)
                        val next = applyPageContent(state, page, effectivePage, data, floors, resolvedTotal, retireOtherPages = false)
                        if (!isPrefetch && effectivePage != page && state.currentPage == page) {
                            next.copy(
                                currentPage = effectivePage,
                                requestParam = cloneParam(next.requestParam).apply {
                                    this.page = effectivePage
                                    readerGeneration = expectedGeneration
                                },
                            )
                        } else {
                            next
                        }
                    }
                    deliverPageLocations(page, effectivePage, data, online = !prefs.isCacheMode)
                    if (!isPrefetch) schedulePageEnrichment(effectivePage, data, expectedGeneration)
                }.onFailure { error ->
                    if (expectedGeneration != generation || isPrefetch) return@launch
                    val message = error.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                    handlePageLoadFailure(page, message, allowWebViewFallback = false)
                }
            } finally {
                if (pageJobs[page] === currentJob) pageJobs.remove(page)
            }
        }
        pageJobs[page] = job
        job.start()
    }

    private fun launchScopedPageLoad(
        session: ArticleReaderSession,
        page: Int,
        isPrefetch: Boolean,
        forceRefresh: Boolean,
        fingerprint: String,
    ) {
        val account = try {
            environment.captureAccount()
        } catch (failure: ArticleFailure) {
            if (session.ensureEnvironment(fingerprint, environment.currentOwner(), repository.origin(), page)) {
                resetForEnvironmentChange(session)
                return
            }
            if (!isPrefetch) {
                val message = failure.message?.takeIf { it.isNotBlank() } ?: "登录状态已失效，请重新登录"
                handlePageLoadFailure(page, message, allowWebViewFallback = false)
            }
            return
        }
        if (session.ensureEnvironment(fingerprint, account.owner, repository.origin(), page)) {
            resetForEnvironmentChange(session)
            return
        }
        if (!isPrefetch) session.select(page)
        val launchKey = session.key(page)
        if (isPrefetch && !session.state().canPrefetch()) return
        val operation = ArticleOperation(launchKey, session.origin() ?: repository.origin(), account, environment.userAgent())
        val focus = _uiState.value.requestParam.focusPid.takeIf {
            it > 0 && !isPrefetch && launchKey.query.kind == ArticleQueryKind.FULL && !_uiState.value.isSingleReplyMode
        }
        val transition = if (isPrefetch || focus != null) null else transitionAnchor(session, launchKey)

        markPageLoading(page, isPrefetch, forceRefresh)
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                val location = if (focus != null) resolveInitialFocus(operation, focus, fingerprint) ?: return@launch else null
                if (location != null && launchKey.query.tid == 0) {
                    if (!session.bindResolvedThread(launchKey, location.tid)) {
                        handlePageLoadFailure(page, "未找到目标回复所在的帖子", allowWebViewFallback = false)
                        return@launch
                    }
                    _uiState.update { state ->
                        state.copy(tid = location.tid, requestParam = cloneParam(state.requestParam).apply {
                            tid = location.tid
                            topicInfo = null // A PID-only list row is not a valid cache descriptor.
                        })
                    }
                }
                val key = if (location == null) launchKey else session.key(page)
                val anchor = location?.anchor ?: transition
                // Keep the selected page as request identity even if the lookup suggests another page.
                val request = if (location == null) operation else ArticleOperation(
                    key, operation.origin, account, operation.userAgent, page = location.anchor.page,
                )
                when (val outcome = executeScopedLoad(request, isPrefetch, fingerprint, anchor, focus)) {
                    ScopedLoadOutcome.Stale -> return@launch
                    is ScopedLoadOutcome.Failure -> {
                        if (isPrefetch || !isScopedCurrent(key, fingerprint)) return@launch
                        val message = outcome.failure.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                        handlePageLoadFailure(page, message, allowWebViewFallback = outcome.allowBrowser)
                    }
                    is ScopedLoadOutcome.Success -> {
                        if (!isScopedCurrent(key, fingerprint)) return@launch
                        val data = outcome.data
                        if (topicOwnerName == null) topicOwnerName = resolveOwnerName(data)
                        val prefs = _uiState.value
                        val floors = withContext(defaultDispatcher) {
                            buildFloorItems(data, prefs.showImages, prefs.showSignatures, isDarkMode, data.pagingInfo?.effectivePage ?: page)
                        }
                        if (!isScopedCurrent(key, fingerprint)) return@launch
                        if (outcome.alternate != null && !hasAlternate(outcome.alternate)) {
                            handlePageLoadFailure(page, "备用账号已变更，请重新加载", allowWebViewFallback = false)
                            return@launch
                        }
                        if (focus != null && session.state().currentPage != page) return@launch
                        if (focus == null && anchor != null && outcome.layoutChanged && !isPrefetch) {
                            data.pagingInfo?.effectivePage?.let { effective ->
                                session.setAnchor(ArticleAnchor(key.generation, effective, anchor.pid, anchor.floor))
                            }
                        }
                        val adoption = session.adopt(key, data, foreground = !isPrefetch)
                        if (adoption == 0) return@launch
                        val paging = data.pagingInfo ?: return@launch
                        clearPageEnrichment(paging.effectivePage)
                        if (outcome.alternate != null) {
                            // This is display-only data. Never persist it under the selected owner.
                            data.rawData = null
                            unverifiedReplyContextPages.add(paging.effectivePage)
                        } else {
                            unverifiedReplyContextPages.remove(paging.effectivePage)
                        }
                        val sessionState = session.state()
                        if (adoption == 2) {
                            session.takeHandoff(sessionState.generation, paging.effectivePage)
                            generation = sessionState.generation
                            evictedQuotes.clear()
                        }
                        evictedQuotes.forget(paging.effectivePage)
                        val sourceOrSizeChanged = key.source != paging.source || key.pageSize != paging.pageSize
                        if (sourceOrSizeChanged) {
                            cancelOtherPageJobs(page, currentJob)
                            retireOtherPageData(paging.effectivePage)
                        } else if (paging.effectivePage != page) {
                            makeRoomFor(paging.effectivePage, page)
                        }
                        var updatedTotalPages = 1
                        _uiState.update { state ->
                            val baseTotal = if (sourceOrSizeChanged) 1 else state.totalPages
                            val resolvedTotal = resolveTotalPages(data, baseTotal, paging.effectivePage)
                            updatedTotalPages = resolvedTotal
                            val next = applyPageContent(
                                state, page, paging.effectivePage, data, floors, resolvedTotal,
                                retireOtherPages = sourceOrSizeChanged,
                            )
                            val pending = next.pendingAnchor
                            val handoffAnchor = when {
                                isPrefetch || state.currentPage != page -> pending
                                // A quote reload may change layout. Keep its exact PID and completion token.
                                pending?.page == page && pending.token == pendingQuoteJump?.token ->
                                    pending.copy(page = paging.effectivePage)
                                anchor != null && (focus != null || outcome.layoutChanged) -> ArticleScrollAnchor(
                                    page = paging.effectivePage,
                                    pid = anchor.pid ?: 0,
                                    floor = anchor.floor,
                                    token = ++anchorToken,
                                )
                                else -> pending
                            }
                            next.copy(
                                currentPage = sessionState.currentPage,
                                pendingAnchor = handoffAnchor,
                                highlightPid = handoffAnchor?.pid?.takeIf { it > 0 } ?: next.highlightPid,
                                requestParam = cloneParam(next.requestParam).apply {
                                    this.page = sessionState.currentPage
                                    readerGeneration = sessionState.generation
                                    if (focus != null) focusPid = 0
                                },
                            )
                        }
                        deliverPageLocations(page, paging.effectivePage, data, online = !prefs.isCacheMode)
                        if (!isPrefetch) {
                            compatNotice(key, data, anchor)?.let { _events.tryEmit(ArticleReaderEvent.ShowMessage(it)) }
                            schedulePageEnrichment(paging.effectivePage, data, generation)
                            if (sourceOrSizeChanged && sessionState.currentPage != paging.effectivePage) {
                                selectPage(sessionState.currentPage, forceRefresh = false)
                            } else if (sessionState.canPrefetch()) {
                                schedulePrefetch(sessionState.currentPage, updatedTotalPages, sessionState.generation)
                            }
                        }
                    }
                }
            } finally {
                if (pageJobs[page] === currentJob) pageJobs.remove(page)
            }
        }
        pageJobs[page] = job
        job.start()
    }

    private fun hasAlternate(account: ArticleAccount) = environment.retryAccounts().any { it.sameCredentials(account) }

    private suspend fun executeScopedLoad(
        initialOperation: ArticleOperation,
        isPrefetch: Boolean,
        fingerprint: String,
        anchor: ArticleAnchor?,
        focusPid: Int?,
    ): ScopedLoadOutcome {
        val policy = ArticleAttemptPolicy()
        var currentOp = initialOperation
        var alignmentFallback: ScopedLoadOutcome.Success? = null
        // Only an explicit full-thread reply target may fetch additional pages.
        val replySearch = focusPid?.takeIf { initialOperation.key.query.kind == ArticleQueryKind.FULL && !isPrefetch }
            ?.let { ReplyPageLocator(initialOperation.key.query, it) }
        val appPrimaryTried = initialOperation.source == ArticleSource.APP_API
        var appCandidate: ArticleFailure? = null
        var primaryAllowsApp = false
        var ambiguousRead = false
        var appAfterAlternates = false
        while (true) {
            val alternate = currentOp.account.takeUnless { it.owner == initialOperation.account.owner }
            if (alternate != null && !hasAlternate(alternate)) {
                return ScopedLoadOutcome.Failure(ArticleFailure(ArticleFailureKind.STALE))
            }
            val result = withContext(ioDispatcher) { repository.loadScopedPage(currentOp) }
            // Keep the response suspended, not adopted, until alignment can run in the foreground.
            if (anchor?.pid != null && currentOp.key.query.kind == ArticleQueryKind.FULL) paused.first { !it }
            if (!isScopedCurrent(currentOp.key, fingerprint)) return ScopedLoadOutcome.Stale
            val foreground = !readerPaused && !isPrefetch && _uiState.value.currentPage == initialOperation.key.page
            if (alternate != null && !hasAlternate(alternate)) {
                return ScopedLoadOutcome.Failure(ArticleFailure(ArticleFailureKind.STALE))
            }
            val allAlternatesUnreadable = appAfterAlternates && policy.allAlternatesUnreadable
            val data = result.getOrNull()
            if (data != null) {
                val paging = data.pagingInfo ?: return alignmentFallback ?: ScopedLoadOutcome.Failure(
                    ArticleFailure(ArticleFailureKind.FORMAT), allowBrowser = allAlternatesUnreadable || !ambiguousRead,
                )
                if (replySearch != null && !replySearch.isValidResponse(
                        data, currentOp.page, currentOp.key.owner, currentOp.key.generation,
                    )
                ) {
                    return alignmentFallback ?: ScopedLoadOutcome.Failure(
                        ArticleFailure(ArticleFailureKind.CONTENT), allowBrowser = false,
                    )
                }
                val layoutChanged = paging.source != currentOp.key.source ||
                    paging.pageSize != currentOp.key.pageSize || paging.effectivePage != currentOp.key.page
                val page = ScopedLoadOutcome.Success(data, layoutChanged, alternate)
                val searchTarget = anchor?.pid != null && anchor.floor != null &&
                    currentOp.key.query.kind == ArticleQueryKind.FULL
                // Correct a trustworthy floor once, before narrowing by PID. Never reapply the
                // lookup's floor to a midpoint or replace the original validated fallback.
                if (alignmentFallback == null && (layoutChanged || searchTarget) && !appAfterAlternates &&
                    (currentOp.source == ArticleSource.APP_API || searchTarget && alternate == null)
                ) {
                    val candidate = ArticleNavigation.alignmentPage(anchor, data)
                    if (policy.tryAlignment(candidate, foreground, current = true)) {
                        alignmentFallback = page
                        currentOp = currentOp.forPage(requireNotNull(candidate))
                        continue
                    }
                }
                if (replySearch != null && foreground && alternate == null && !appAfterAlternates &&
                    anchor != null && anchor.find(data.rowList.orEmpty()) < 0
                ) {
                    val next = replySearch.next(data) ?: return alignmentFallback ?: page
                    if (alignmentFallback == null) alignmentFallback = page
                    currentOp = currentOp.forPage(next)
                    continue
                }
                return page
            }
            // A failed optional request cannot change either the data or its account ownership.
            alignmentFallback?.let { return it }
            val failure = ArticleErrors.failure(result.exceptionOrNull() ?: IllegalStateException())
            if (!foreground) return ScopedLoadOutcome.Failure(failure, allowBrowser = false)
            if (currentOp.source == ArticleSource.APP_API) {
                if (appPrimaryTried) {
                    val next = policy.nextAccount(
                        failure, initialOperation.account.owner, foreground, current = true, candidates = environment::retryAccounts,
                    )
                    if (next != null) {
                        currentOp = currentOp.forAccount(next)
                        continue
                    }
                    if (policy.tryRead(failure, foreground, current = true)) {
                        currentOp = initialOperation.forSource(ArticleSource.READ_PHP)
                        continue
                    }
                }
                // Do not restart account selection or turn a permission/validation stop into a WebView.
                val allowBrowser = when {
                    allAlternatesUnreadable -> failure.allowsBrowser() || failure.kind == ArticleFailureKind.EMPTY ||
                        failure.kind == ArticleFailureKind.NETWORK
                    ambiguousRead -> false
                    else -> failure.allowsBrowser()
                }
                return ScopedLoadOutcome.Failure(failure, allowBrowser)
            }
            if (failure.allowsAppFallback()) {
                if (appCandidate == null) appCandidate = failure
                if (alternate == null) primaryAllowsApp = true
                if (!failure.allowsAccountRetry()) ambiguousRead = true
            }
            val next = policy.nextAccount(
                failure, initialOperation.account.owner, foreground, current = true, candidates = environment::retryAccounts,
            )
            if (next != null) {
                currentOp = currentOp.forAccount(next)
                continue
            }
            val resumePrimary = alternate != null && primaryAllowsApp &&
                (failure.kind == ArticleFailureKind.EMPTY || failure.kind == ArticleFailureKind.NETWORK)
            if (!appPrimaryTried && appCandidate != null &&
                (failure.allowsAppFallback() || failure.kind == ArticleFailureKind.AUTH || resumePrimary) &&
                policy.tryApp(appCandidate, foreground, current = true)
            ) {
                appAfterAlternates = alternate != null
                currentOp = initialOperation.forSource(ArticleSource.APP_API)
                continue
            }
            return ScopedLoadOutcome.Failure(failure, allowBrowser = !ambiguousRead && failure.allowsBrowser())
        }
    }

    private fun transitionAnchor(session: ArticleReaderSession, key: ArticleRequestKey): ArticleAnchor? {
        val pending = session.state().pendingAnchor
        if (pending != null && pending.generation == key.generation && pending.page == key.page) return pending
        if (key.query.pid > 0) return ArticleAnchor(key.generation, key.page, key.query.pid, null)
        val known = session.state().paging
        if (key.query.kind == ArticleQueryKind.FULL && key.pageSize != null &&
            (key.source == ArticleSource.READ_PHP || known?.canEstimateFloorPage == true)
        ) {
            val floor = (key.page.toLong() - 1) * key.pageSize
            if (floor in 0..Int.MAX_VALUE) return ArticleAnchor(key.generation, key.page, null, floor.toInt())
        }
        return null
    }

    private fun compatNotice(key: ArticleRequestKey, data: ThreadData, anchor: ArticleAnchor?): String? {
        val source = data.pagingInfo?.source
        if (key.source != source && source == ArticleSource.APP_API) {
            val prefix = if (data.isContentComplete) "已使用兼容模式显示" else "部分内容暂无法完整显示"
            if (key.page == 1 && key.query.pid == 0) return prefix
            return ArticleNavigation.handoffNotice(data, anchor)
        }
        return if (data.isContentComplete) null else "部分内容暂无法完整显示"
    }

    private suspend fun isScopedCurrent(key: ArticleRequestKey, fingerprint: String): Boolean {
        val session = readerSession ?: return false
        return pageJobs[key.page] === currentCoroutineContext()[Job] && session.accepts(key) &&
            session.environmentMatches(fingerprint) &&
            fingerprint == environment.accountFingerprint()
    }

    private fun resetForEnvironmentChange(session: ArticleReaderSession) {
        pendingQuoteJump = null
        topicOwnerName = null
        voteStore.setAccountOwner(environment.currentOwner())
        resetBookmark()
        cancelAllPageJobs()
        val sessionState = session.state()
        generation = sessionState.generation
        _uiState.update { state ->
            state.copy(
                requestParam = cloneParam(state.requestParam).apply {
                    page = sessionState.currentPage
                    readerGeneration = sessionState.generation
                },
                totalPages = 1,
                currentPage = sessionState.currentPage,
                pages = emptyMap(),
                pendingAnchor = null, quoteReturnAnchors = emptyList(),
            )
        }
        selectPage(sessionState.currentPage, forceRefresh = false)
    }

    private fun handlePageLoadFailure(page: Int, message: String, allowWebViewFallback: Boolean) {
        if (_uiState.value.pendingAnchor?.page == page) {
            pendingQuoteJump = null
            _uiState.update { it.copy(pendingAnchor = null) }
        }
        _uiState.update { state ->
            val existing = state.pages[page]
            val next = if (existing is ArticlePageState.Content) {
                existing.copy(isRefreshing = false)
            } else {
                ArticlePageState.Error(page, message)
            }
            state.copy(pages = state.pages + (page to next))
        }
        if (readerPaused || page != _uiState.value.currentPage) return
        _events.tryEmit(ArticleReaderEvent.ShowMessage(message))
        // A failed refresh already has readable content. Opening the browser would finish it.
        if (allowWebViewFallback && _uiState.value.pages[page] !is ArticlePageState.Content) {
            maybeEmitWebViewFallback(page)
        }
    }

    private fun markPageLoading(page: Int, isPrefetch: Boolean, forceRefresh: Boolean) {
        if (isPrefetch) return
        _uiState.update { state ->
            val existing = state.pages[page]
            val next = if (forceRefresh && existing is ArticlePageState.Content) existing.copy(isRefreshing = true) else ArticlePageState.Loading
            state.copy(pages = state.pages + (page to next))
        }
    }

    private fun applyPageContent(
        state: ArticleReaderUiState,
        requestedPage: Int,
        effectivePage: Int,
        data: ThreadData,
        floors: List<ArticleFloorItem>,
        resolvedTotal: Int,
        retireOtherPages: Boolean,
    ): ArticleReaderUiState {
        val resolvedTitle = data.threadInfo?.subject?.takeIf { it.isNotBlank() }?.let { StringUtils.unEscapeHtml(it) ?: it } ?: state.title
        val content = ArticlePageState.Content(
            page = effectivePage,
            pageData = data,
            floors = floors,
            isRefreshing = false,
            hasNativeVideo = floors.any { it.hasNativeVideo },
        )
        val updatedPages = if (retireOtherPages) {
            mapOf(effectivePage to content)
        } else {
            val base = if (requestedPage != effectivePage &&
                (requestedPage > resolvedTotal || state.pages[requestedPage] is ArticlePageState.Loading)
            ) {
                state.pages - requestedPage
            } else {
                state.pages
            }
            base + (effectivePage to content)
        }
        return state.copy(
            title = resolvedTitle,
            totalPages = resolvedTotal,
            pages = updatedPages,
            boardName = data.threadInfo?.board?.takeIf { it.isNotBlank() } ?: state.boardName,
            fid = data.threadInfo?.fid?.takeIf { it != 0 } ?: data.rowList?.firstOrNull { it.fid != 0 }?.fid ?: state.fid,
            tid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 } ?: data.threadInfo?.tid?.takeIf { it > 0 }
                ?: data.rowList?.firstOrNull { it.tid > 0 }?.tid ?: state.tid,
        )
    }

    private fun schedulePrefetch(currentPage: Int, totalPages: Int, expectedGeneration: Long) {
        if (expectedGeneration != generation) return
        val state = _uiState.value
        if (!ArticlePageCache.isCacheableContext(state.requestParam)) return
        val session = readerSession
        if (session != null && !session.isUnbound() && !session.state().canPrefetch()) return
        for (targetPage in ArticlePagePrefetchPlanner.plan(currentPage, totalPages)) {
            val existing = state.pages[targetPage]
            if ((existing != null && existing !is ArticlePageState.Idle) || pageJobs[targetPage]?.isActive == true) continue
            launchPageLoad(targetPage, isPrefetch = true, forceRefresh = false, expectedGeneration = expectedGeneration)
        }
    }

    private fun resolveTotalPages(data: ThreadData, existingTotalPages: Int, loadedPage: Int): Int {
        val paging = data.pagingInfo
        if (paging != null) {
            return maxOf(paging.totalPages ?: loadedPage, loadedPage, 1)
        }
        val pageSize = data.__R__ROWS_PAGE.takeIf { it > 0 } ?: DEFAULT_PAGE_SIZE
        val computed = if (data.__ROWS > 0) ((data.__ROWS.toLong() + pageSize - 1) / pageSize).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        else existingTotalPages
        return maxOf(computed, loadedPage, 1)
    }

    private fun cancelOtherPageJobs(keepPage: Int, keepJob: Job?) {
        val others = pageJobs.entries.filter { (page, job) -> page != keepPage && job !== keepJob }.toList()
        others.forEach { (page, job) ->
            pageJobs.remove(page)
            job.cancel()
        }
    }

    private fun maybeEmitWebViewFallback(page: Int) {
        val state = _uiState.value
        if (page != state.currentPage || state.isCacheMode || !environment.isWebViewFallbackEnabled()) return
        val query = ArticleQuery.from(state.requestParam).let { query ->
            state.requestParam.focusPid.takeIf { it > 0 }?.let { query.copy(pid = it) } ?: query
        }
        val url = query.browserUrl(repository.origin(), page)
        if (url.isNotBlank()) _events.tryEmit(ArticleReaderEvent.FallbackToWebView(url))
    }

    private fun schedulePageEnrichment(page: Int, pageData: ThreadData, expectedGeneration: Long) {
        val state = _uiState.value
        val rows = pageData.rowList.orEmpty()
        if (rows.isEmpty()) return

        _uiState.update { current ->
            val content = current.pages[page] as? ArticlePageState.Content ?: return@update current
            if (content.replyContextEnriched) current
            else current.copy(pages = current.pages + (page to content.copy(replyContextEnriched = true)))
        }

        // A slow remote parent lookup must not keep every page in this snapshot alive.
        val loadedPages = state.pages.values.filterIsInstance<ArticlePageState.Content>()
            .filter { it.page == page || it.page !in unverifiedReplyContextPages }
            .map { WeakReference(it.pageData) }
        val isCache = state.isCacheMode
        val isUnverified = page in unverifiedReplyContextPages
        val showImages = state.showImages
        val isDark = isDarkMode
        val ngaHost = repository.origin().trimEnd('/') + "/"
        val requestParamSnapshot = cloneParam(state.requestParam)
        val owner = environment.currentOwner()
        val activeSession = readerSession
        val activeSource = pageData.pagingInfo?.source ?: activeSession?.state()?.source
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                val resolved = withContext(ioDispatcher) {
                    ReplyContextResolver.resolveForPage(
                        currentPage = pageData,
                        loadedPages = loadedPages.mapNotNull { it.get() },
                        isCacheMode = isCache || isUnverified,
                        remoteFetch = { param ->
                            val session = activeSession
                            val source = activeSource
                            val account = runCatching { environment.captureAccount() }.getOrNull()
                            if (session != null && source != null && account != null) {
                                val query = ArticleQuery.from(param)
                                val reqKey = ArticleRequestKey(
                                    query = query,
                                    generation = expectedGeneration,
                                    source = source,
                                    pageSize = null,
                                    owner = account.owner,
                                    page = param.page.coerceAtLeast(1),
                                )
                                val op = ArticleOperation(
                                    reqKey,
                                    session.origin() ?: repository.origin(),
                                    account,
                                    environment.userAgent(),
                                    source,
                                    reqKey.page,
                                )
                                repository.loadScopedPage(op)
                            } else {
                                Result.failure(ArticleFailure(ArticleFailureKind.AUTH))
                            }
                        },
                        cachedLookup = { targets ->
                            if (isUnverified) emptyMap()
                            else repository.loadCachedReplyParents(requestParamSnapshot, pageData, owner, targets)
                        },
                    )
                }
                if (resolved.isEmpty() || expectedGeneration != generation || enrichmentJobs[page] !== currentJob) return@launch
                resolvedReplyContexts[page] = resolved
                applyReplyContexts(page, resolved, isDark, showImages, ngaHost, expectedGeneration)
            } finally {
                if (enrichmentJobs[page] === currentJob) enrichmentJobs.remove(page)
            }
        }
        enrichmentJobs[page] = job
        job.start()
    }

    private fun deliverPageLocations(requested: Int, page: Int, data: ThreadData, online: Boolean) {
        if (requested != page && requested !in _uiState.value.pages) retirePageData(requested)
        var handle = locationPages[page]
        if (handle == null) {
            lateinit var created: AuthorLocationPageHandle
            created = locationOwner.bindPage { snapshot ->
                if (locationPages[page] === created) {
                    applyPageLocationSnapshot(page, snapshot)
                }
            }
            locationPages[page] = created
            handle = created
        }
        handle.deliver(data, online)
    }

    private fun applyPageLocationSnapshot(page: Int, snapshot: AuthorLocationRepository.Snapshot) {
        val resolved = snapshot.resolvedLocations(locationClient.now())
        _authorLocations.update { current ->
            val existing = current[page]
            if (resolved.isEmpty()) {
                if (existing.isNullOrEmpty()) current else current - page
            } else if (existing == resolved) {
                current
            } else {
                current + (page to resolved)
            }
        }
    }

    private fun clearPageEnrichment(page: Int) {
        enrichmentJobs.remove(page)?.cancel()
        resolvedReplyContexts.remove(page)
    }

    private fun retirePageData(page: Int) {
        clearPageEnrichment(page)
        unverifiedReplyContextPages.remove(page)
        locationPages.remove(page)?.close()
        _authorLocations.update { if (page in it) it - page else it }
    }

    private fun retireOtherPageData(keepPage: Int) {
        _uiState.value.pages.keys.filter { it != keepPage }.forEach(::retirePageData)
    }

    private fun closeAllLocationPages() {
        val pages = locationPages.values.toList()
        locationPages.clear()
        _authorLocations.value = emptyMap()
        pages.forEach { it.close() }
    }

    private fun attachResolvedReplyContexts(
        floors: List<ArticleFloorItem>,
        resolved: Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent>,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
    ): List<ArticleFloorItem> = floors.map { floor ->
        attachResolvedReplyContext(floor, resolved, isDark, showImages, ngaHost)
    }

    private fun attachResolvedReplyContext(
        floor: ArticleFloorItem,
        resolved: Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent>,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
    ): ArticleFloorItem {
        if (floor.isInBlackList) return floor
        val target = ReplyContextResolver.findTarget(
            ArticleSourceText.renderBody(floor.row),
            floor.tid,
            floor.pid,
        ) ?: return floor
        val parent = resolved[target] ?: return floor
        val extraImages = mutableListOf<String>()
        val newBlocks = ReplyContextResolver.attachToAstBlocks(
            floor.document.blocks, parent, isDark, showImages, ngaHost, extraImages,
        )
        if (newBlocks === floor.document.blocks) return floor
        val mergedImages = (floor.allImageUrls + extraImages).filter { it.isNotBlank() }.distinct()
        val updatedDocument = floor.document.copy(blocks = newBlocks, imageUrls = mergedImages)
        return floor.copy(
            document = updatedDocument,
            allImageUrls = mergedImages,
            hasNativeVideo = updatedDocument.canHostNativeVideo(),
        )
    }

    private suspend fun applyReplyContexts(
        page: Int,
        resolved: Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent>,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
        expectedGeneration: Long,
    ) {
        val currentContent = _uiState.value.pages[page] as? ArticlePageState.Content ?: return
        val updatedFloors = withContext(defaultDispatcher) {
            val next = attachResolvedReplyContexts(currentContent.floors, resolved, isDark, showImages, ngaHost)
            if (next != currentContent.floors) next else null
        } ?: return
        if (expectedGeneration != generation || resolvedReplyContexts[page] !== resolved) return
        mergeRebuiltPages(listOf(currentContent.copy(floors = updatedFloors))) { current, next, index ->
            val original = currentContent.floors[index]
            if (next === original || current.isInBlackList || current.document.blocks !== original.document.blocks) current
            else next.withSignature(current.document.signature)
        }
    }

    private fun cancelAllPageJobs() {
        previousPage = null
        evictedQuotes.clear()
        val jobs = pageJobs.values.toList() + enrichmentJobs.values.toList()
        pageJobs.clear()
        enrichmentJobs.clear()
        resolvedReplyContexts.clear()
        unverifiedReplyContextPages.clear()
        jobs.forEach { it.cancel() }
        closeAllLocationPages()
    }

    private fun cloneParam(param: ArticleListParam): ArticleListParam = param.clone() as ArticleListParam
    override fun onCleared() {
        super.onCleared()
        cancelAllPageJobs()
        locationOwner.close()
    }

    private sealed interface ScopedLoadOutcome {
        data object Stale : ScopedLoadOutcome
        data class Success(
            val data: ThreadData,
            val layoutChanged: Boolean,
            val alternate: ArticleAccount? = null,
        ) : ScopedLoadOutcome
        data class Failure(
            val failure: ArticleFailure,
            val allowBrowser: Boolean = failure.allowsBrowser(),
        ) : ScopedLoadOutcome
    }

    companion object {
        private const val DEFAULT_PAGE_SIZE = 20

        internal fun formatDeviceSummary(fromClient: String?, fromClientModel: String?): String {
            val raw = fromClient?.trim().orEmpty()
            if (raw.isEmpty()) return fromClientModel?.trim().orEmpty()
            val spaceIndex = raw.indexOf(' ')
            val code = if (spaceIndex >= 0) raw.substring(0, spaceIndex) else raw
            val detail = if (spaceIndex >= 0) raw.substring(spaceIndex + 1).trim() else ""
            val normalized = if (code == "8" && detail.startsWith("[") && detail.contains("](Android")) {
                detail.substring(1).replace("](Android", "(Android")
            } else detail
            val prefix = when (code) {
                "1", "7" -> "iOS"
                "8" -> "Android"
                "9", "103" -> if (normalized.isEmpty()) "Windows Phone" else "WP"
                "100" -> "Android Web"
                "101" -> "iOS Web"
                "102" -> "BlackBerry"
                else -> return normalized.ifEmpty { fromClientModel?.trim().orEmpty() }
            }
            return if (normalized.isEmpty()) prefix else "$prefix · $normalized"
        }
    }
}
