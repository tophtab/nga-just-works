package gov.anzong.androidnga.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.data.HtmlData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.common.Constants
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.ArticleListModel
import sp.phone.mvp.model.convert.ArticleConvertFactory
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
) : ViewModel() {
    constructor() : this(DefaultArticlePageRepository(), DefaultArticleReaderEnvironment)

    private val coroutineScope: CoroutineScope get() = externalScope ?: viewModelScope
    private val _uiState = MutableStateFlow(ArticleReaderUiState())
    val uiState: StateFlow<ArticleReaderUiState> = _uiState.asStateFlow()
    private val _events = MutableSharedFlow<ArticleReaderEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ArticleReaderEvent> = _events.asSharedFlow()

    private var generation = 0L
    private var anchorToken = 0L
    private var readerSession: ArticleReaderSession? = null
    private val pageJobs = mutableMapOf<Int, Job>()
    private val enrichmentJobs = mutableMapOf<String, Job>()
    private val locationOwner: AuthorLocationOwner = locationClient.openOwner()
    private val locationPages = mutableMapOf<Int, AuthorLocationPageHandle>()
    private val locationSnapshots = mutableMapOf<Int, AuthorLocationRepository.Snapshot>()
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
        voteStore.setAccountOwner(environment.currentOwner() ?: environment.accountFingerprint())
        readerSession = if (snapshot.loadCache) null else ArticleReaderSession(ArticleQuery.from(snapshot), snapshot.page, generation)
        cancelAllPageJobs()
        topicOwnerName = null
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
            targetPid = snapshot.pid,
            highlightPid = snapshot.pid,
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

    fun onReaderResumed() {
        locationOwner.synchronizeSession()
        locationOwner.setForeground(true)
        locationPages.values.forEach { it.replay() }
        val state = _uiState.value
        val session = readerSession ?: return
        if (state.isCacheMode || session.isUnbound()) return
        val enabled = environment.isCompatEnabled()
        val fingerprint = environment.accountFingerprint()
        if (!session.environmentMatches(fingerprint, enabled)) {
            val owner = if (enabled) environment.currentOwner() else null
            if (session.ensureEnvironment(fingerprint, enabled, owner, repository.origin(), state.currentPage)) {
                resetForEnvironmentChange(session)
            }
        }
    }

    fun onReaderPaused() {
        locationOwner.setForeground(false)
    }

    fun selectPage(page: Int, forceRefresh: Boolean = false) {
        if (page < 1) return
        val expectedGeneration = generation
        readerSession?.select(page)
        _uiState.update { state ->
            state.copy(
                requestParam = cloneParam(state.requestParam).apply { this.page = page; readerGeneration = expectedGeneration },
                currentPage = page,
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
        retireOtherLocationPages(currentPage)
        resolvedReplyContexts.keys.retainAll(setOf(currentPage))
        unverifiedReplyContextPages.retainAll(setOf(currentPage))
        _uiState.update { current ->
            val retained = current.pages[currentPage]?.let { mapOf(currentPage to it) } ?: emptyMap()
            current.copy(pages = retained)
        }
        if (refreshCurrentPage) {
            selectPage(currentPage, forceRefresh = true)
        }
    }

    fun updateParam(newParam: ArticleListParam) {
        val snapshot = cloneParam(newParam).apply { page = page.coerceAtLeast(1); readerGeneration = ++generation }
        readerSession = if (snapshot.loadCache) null else ArticleReaderSession(ArticleQuery.from(snapshot), snapshot.page, generation)
        cancelAllPageJobs()
        topicOwnerName = null
        _uiState.update { state ->
            state.copy(
                requestParam = snapshot,
                title = snapshot.title?.takeIf { it.isNotBlank() } ?: state.title,
                pageNumbers = emptyList(), totalPages = 1, currentPage = snapshot.page, pages = emptyMap(),
                isCacheMode = snapshot.loadCache, isCached = snapshot.loadCache, isAuthorOnly = snapshot.authorId != 0,
                targetPid = snapshot.pid, highlightPid = snapshot.pid,
                tid = if (snapshot.tid > 0) snapshot.tid else state.tid,
            )
        }
        selectPage(snapshot.page, forceRefresh = false)
    }

    fun addBookmark() {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0) return
        coroutineScope.launch {
            withContext(ioDispatcher) { repository.addBookmark(tid, state.requestParam.pid) }
                .onSuccess { message ->
                    _uiState.update { it.copy(isFavorited = true) }
                    val display = message.trim()
                    if (display.isNotEmpty()) {
                        _events.tryEmit(ArticleReaderEvent.ShowMessage(display))
                    }
                }
                .onFailure { emitFailure(it, "收藏操作失败") }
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
        if (banned == floor.isInBlackList) return
        val expectedGeneration = generation
        val state = _uiState.value
        val contentPages = state.pages.filterValues { it is ArticlePageState.Content }
        val ngaHost = repository.origin().trimEnd('/') + "/"
        val cachedContexts = resolvedReplyContexts.toMap()
        coroutineScope.launch {
            val rebuilt = withContext(defaultDispatcher) {
                contentPages.mapValues { (pageNum, pageState) ->
                    val content = pageState as ArticlePageState.Content
                    content.pageData.rowList?.forEach { row ->
                        if (row.authorid.toString() == authorId) row.isInBlackList = banned
                    }
                    val baseFloors = buildFloorItems(content.pageData, state.showImages, state.showSignatures, isDarkMode, pageNum)
                    val resolved = cachedContexts[pageNum]
                    val floors = if (!resolved.isNullOrEmpty()) {
                        attachResolvedReplyContexts(baseFloors, resolved, isDarkMode, state.showImages, ngaHost)
                    } else {
                        baseFloors
                    }
                    content.copy(floors = floors, replyContextEnriched = resolved != null || !content.replyContextEnriched)
                }
            }
            if (expectedGeneration != generation) return@launch
            _uiState.update { current ->
                val merged = current.pages.toMutableMap()
                rebuilt.forEach { (p, next) -> if (merged[p] is ArticlePageState.Content) merged[p] = next }
                current.copy(pages = merged)
            }
            val label = floor.authorName.ifBlank { authorId }
            _events.tryEmit(ArticleReaderEvent.ShowMessage(if (banned) "已屏蔽 $label" else "已取消屏蔽 $label"))
        }
    }

    fun jumpToAnchor(page: Int, pid: Int = 0, floor: Int? = null, forceRefresh: Boolean = false) {
        val targetPage = page.coerceAtLeast(1)
        val anchor = ArticleScrollAnchor(targetPage, pid = pid, floor = floor, token = ++anchorToken)
        _uiState.update {
            it.copy(
                targetPid = if (pid > 0) pid else it.targetPid,
                highlightPid = if (pid > 0) pid else it.highlightPid,
                pendingAnchor = anchor,
            )
        }
        selectPage(targetPage, forceRefresh = forceRefresh)
    }

    fun consumePendingAnchor(token: Long) {
        _uiState.update { state ->
            if (state.pendingAnchor?.token == token) state.copy(pendingAnchor = null) else state
        }
    }

    fun cacheThread() {
        val state = _uiState.value
        val paramSnapshot = cloneParam(state.requestParam).apply { page = state.currentPage; readerGeneration = generation }
        if (!ArticlePageCache.isCacheableContext(paramSnapshot)) {
            _events.tryEmit(ArticleReaderEvent.ShowMessage("当前页面不支持缓存"))
            return
        }
        val currentData = (state.pages[state.currentPage] as? ArticlePageState.Content)?.pageData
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
        val loadedContentPages = _uiState.value.pages.filterValues { it is ArticlePageState.Content }
        if (loadedContentPages.isEmpty()) return
        val ngaHost = repository.origin().trimEnd('/') + "/"
        val cachedContexts = resolvedReplyContexts.toMap()

        coroutineScope.launch {
            val rebuiltPages = withContext(defaultDispatcher) {
                loadedContentPages.mapValues { (pageNum, pageState) ->
                    val content = pageState as ArticlePageState.Content
                    val baseFloors = buildFloorItems(content.pageData, nextShowImages, nextShowSignatures, isDarkMode, pageNum)
                    val resolved = cachedContexts[pageNum]
                    val floors = if (!resolved.isNullOrEmpty()) {
                        attachResolvedReplyContexts(baseFloors, resolved, isDarkMode, nextShowImages, ngaHost)
                    } else {
                        baseFloors
                    }
                    content.copy(floors = floors)
                }
            }
            if (expectedGeneration != generation) return@launch
            _uiState.update { state ->
                val merged = state.pages.toMutableMap()
                rebuiltPages.forEach { (pageNum, rebuilt) -> if (merged[pageNum] is ArticlePageState.Content) merged[pageNum] = rebuilt }
                state.copy(pages = merged)
            }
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
        val origin = repository.origin()
        val accountKey = environment.currentOwner()
        voteStore.setAccountOwner(accountKey)
        val pageTid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 }
            ?: data.threadInfo?.tid?.takeIf { it > 0 } ?: _uiState.value.tid
        val pageSnapshot = locationSnapshots[effectivePage]
        val now = locationClient.now()

        return rows.map { row ->
            val rowTid = row.tid.takeIf { it > 0 } ?: pageTid
            val persistedVote = if (rowTid > 0) voteStore.choice(rowTid, row.pid) else 0
            row.voteState = persistedVote
            val rawBody = ArticleSourceText.renderBody(row)
            val htmlData = HtmlData(rawBody).apply {
                attachmentsPrefix = data.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
                isDarkMode = isDark; isShowImage = showImages; isInBackList = row.isInBlackList
                alertInfo = row.alterinfo; signature = if (showSignatures) row.signature else null
                vote = row.vote; subject = row.subject
                pid = row.pid.toString(); tid = rowTid.toString(); uid = row.authorid.toString()
                setNGAHost(origin.trimEnd('/') + "/")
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
            val cachedLoc = if (!row.isanonymous && row.authorid > 0) {
                pageSnapshot?.location(row.authorid, now)
            } else null
            ArticleFloorItem(
                row = row, lou = row.lou, pid = row.pid, tid = rowTid,
                authorName = row.author?.takeIf { it.isNotBlank() } ?: "未知用户",
                authorId = row.authorid.toString(), isAnonymous = row.isanonymous,
                isOp = ArticleRowPresentation.isThreadAuthor(row, resolvedOwner),
                postDate = row.postdate.orEmpty(), floorLabel = floorLabel,
                score = row.score, voteState = row.voteState,
                deviceSummary = deviceSummary,
                avatarUrl = FunctionUtils.parseAvatarUrl(row.js_escap_avatar)?.takeIf { it.isNotBlank() },
                authorLocation = cachedLoc,
                isInBlackList = row.isInBlackList,
                document = document, allImageUrls = allImageUrls,
                isSignatureVisible = showSignatures && document.signature.isNotEmpty(),
                isPinned = hasFloor && row.lou == 0 && effectivePage > 1,
                hasAlterInfo = !row.alterinfo.isNullOrBlank(),
            )
        }
    }

    private fun resolveOwnerName(data: ThreadData): String? =
        data.threadInfo?.author?.takeIf { it.isNotBlank() }
            ?: data.rowList?.firstOrNull { ArticleRowPresentation.hasFloor(it) && it.lou == 0 && ArticleRowPresentation.hasUser(it) }?.author

    private fun launchPageLoad(page: Int, isPrefetch: Boolean, forceRefresh: Boolean, expectedGeneration: Long) {
        val state = _uiState.value
        val session = readerSession
        if (!state.isCacheMode && session != null) {
            val enabled = environment.isCompatEnabled()
            val fingerprint = environment.accountFingerprint()
            if (enabled) {
                launchScopedPageLoad(session, page, isPrefetch, forceRefresh, fingerprint)
                return
            }
            if (session.ensureEnvironment(fingerprint, enabled = false, owner = null, modelOrigin = repository.origin(), page = page)) {
                resetForEnvironmentChange(session)
                return
            }
        }
        launchLegacyPageLoad(page, isPrefetch, forceRefresh, expectedGeneration)
    }

    private fun launchLegacyPageLoad(page: Int, isPrefetch: Boolean, forceRefresh: Boolean, expectedGeneration: Long) {
        val paramSnapshot = cloneParam(_uiState.value.requestParam).apply { this.page = page; readerGeneration = expectedGeneration }
        val query = ArticleQuery.from(paramSnapshot)
        val session = if (paramSnapshot.loadCache) null else readerSession
        val legacyKey = session?.key(page)
        val originalCookie = if (paramSnapshot.loadCache) "" else environment.cookie()
        markPageLoading(page, isPrefetch, forceRefresh)
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                var retriedWithAlternateCookie = false
                var result = withContext(ioDispatcher) { repository.loadPage(paramSnapshot, page, forceRefresh) }
                if (expectedGeneration != generation) return@launch
                if (!isPrefetch && !paramSnapshot.loadCache && result.exceptionOrNull() is ArticleListModel.ServerException) {
                    val retryCookie = environment.retryCookie(originalCookie)
                    if (retryCookie != null) {
                        retriedWithAlternateCookie = true
                        result = withContext(ioDispatcher) {
                            repository.loadPage(paramSnapshot, page, forceRefresh, mapOf("Cookie" to retryCookie))
                        }
                        if (expectedGeneration != generation) return@launch
                    }
                }
                result.onSuccess { data ->
                    if (!paramSnapshot.loadCache) {
                        if (data.pagingInfo == null) {
                            data.pagingInfo = ArticlePagingInfo.normal(query, page, data)
                                .withRequest(null, legacyKey?.generation ?: expectedGeneration)
                        }
                        if (session != null && legacyKey != null) {
                            val adoption = session.adopt(legacyKey, data, foreground = !isPrefetch)
                            if (adoption == 0) return@launch
                        }
                    }
                    val effectivePage = if (paramSnapshot.loadCache) page else (data.pagingInfo?.effectivePage ?: page)
                    if (retriedWithAlternateCookie) unverifiedReplyContextPages.add(effectivePage)
                    else unverifiedReplyContextPages.remove(effectivePage)
                    if (topicOwnerName == null) topicOwnerName = resolveOwnerName(data)
                    val prefs = _uiState.value
                    val floors = withContext(defaultDispatcher) {
                        buildFloorItems(data, prefs.showImages, prefs.showSignatures, isDarkMode, effectivePage)
                    }
                    if (expectedGeneration != generation) return@launch
                    var updatedTotalPages = 1
                    _uiState.update { state ->
                        val resolvedTotal = if (state.isCacheMode && state.pageNumbers.isNotEmpty()) state.pageNumbers.size
                        else resolveTotalPages(data, state.totalPages, effectivePage)
                        updatedTotalPages = resolvedTotal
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
                    deliverPageLocations(effectivePage, data, online = !prefs.isCacheMode)
                    if (!isPrefetch) {
                        schedulePrefetch(effectivePage, updatedTotalPages, expectedGeneration)
                        schedulePageEnrichment(effectivePage, data, expectedGeneration)
                    }
                }.onFailure { error ->
                    if (expectedGeneration != generation || isPrefetch) return@launch
                    val message = error.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                    handlePageLoadFailure(page, message, allowWebViewFallback = error is ArticleListModel.ServerException)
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
            if (session.ensureEnvironment(fingerprint, true, environment.currentOwner(), repository.origin(), page)) {
                resetForEnvironmentChange(session)
                return
            }
            if (!isPrefetch) {
                val message = failure.message?.takeIf { it.isNotBlank() } ?: "登录状态已失效，请重新登录"
                handlePageLoadFailure(page, message, allowWebViewFallback = false)
            }
            return
        }
        if (session.ensureEnvironment(fingerprint, true, account.owner, repository.origin(), page)) {
            resetForEnvironmentChange(session)
            return
        }
        if (!isPrefetch) session.select(page)
        val key = session.key(page)
        if (isPrefetch && (!session.state().canPrefetch() || key.source != ArticleSource.READ_PHP)) return
        val operation = ArticleOperation(key, session.origin() ?: repository.origin(), account, environment.userAgent(), key.source, key.page)
        val anchor = if (isPrefetch) null else transitionAnchor(session, key)

        markPageLoading(page, isPrefetch, forceRefresh)
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                when (val outcome = executeScopedLoad(operation, isPrefetch, fingerprint, anchor)) {
                    ScopedLoadOutcome.Stale -> return@launch
                    is ScopedLoadOutcome.Failure -> {
                        if (isPrefetch || !isScopedCurrent(key, fingerprint)) return@launch
                        val message = outcome.failure.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                        handlePageLoadFailure(page, message, allowWebViewFallback = outcome.failure.allowsBrowser())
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
                        if (anchor != null && outcome.layoutChanged && !isPrefetch) {
                            data.pagingInfo?.effectivePage?.let { effective ->
                                session.setAnchor(ArticleAnchor(key.generation, effective, anchor.pid, anchor.floor))
                            }
                        }
                        val adoption = session.adopt(key, data, foreground = !isPrefetch)
                        if (adoption == 0) return@launch
                        val paging = data.pagingInfo ?: return@launch
                        val sessionState = session.state()
                        if (adoption == 2) {
                            session.takeHandoff(sessionState.generation, paging.effectivePage)
                            generation = sessionState.generation
                        }
                        val sourceOrSizeChanged = key.source != paging.source || key.pageSize != paging.pageSize
                        if (sourceOrSizeChanged) {
                            cancelOtherPageJobs(page, currentJob)
                            retireOtherLocationPages(paging.effectivePage)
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
                            val handoffAnchor = if (anchor != null && outcome.layoutChanged && !isPrefetch) {
                                ArticleScrollAnchor(
                                    page = paging.effectivePage,
                                    pid = anchor.pid ?: 0,
                                    floor = anchor.floor,
                                    token = ++anchorToken,
                                )
                            } else {
                                next.pendingAnchor
                            }
                            next.copy(
                                currentPage = sessionState.currentPage,
                                pendingAnchor = handoffAnchor,
                                highlightPid = handoffAnchor?.pid?.takeIf { it > 0 } ?: next.highlightPid,
                                requestParam = cloneParam(next.requestParam).apply {
                                    this.page = sessionState.currentPage
                                    readerGeneration = sessionState.generation
                                },
                            )
                        }
                        deliverPageLocations(paging.effectivePage, data, online = !prefs.isCacheMode)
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

    private suspend fun executeScopedLoad(
        initialOperation: ArticleOperation,
        isPrefetch: Boolean,
        fingerprint: String,
        anchor: ArticleAnchor?,
    ): ScopedLoadOutcome {
        val policy = ArticleAttemptPolicy()
        var currentOp = initialOperation
        var alignmentFallback: ThreadData? = null
        while (true) {
            val result = withContext(ioDispatcher) { repository.loadScopedPage(currentOp) }
            if (!isScopedCurrent(currentOp.key, fingerprint)) return ScopedLoadOutcome.Stale
            val data = result.getOrNull()
            if (data != null) {
                val paging = data.pagingInfo ?: return ScopedLoadOutcome.Failure(ArticleFailure(ArticleFailureKind.FORMAT))
                val layoutChanged = paging.source != currentOp.key.source ||
                    paging.pageSize != currentOp.key.pageSize ||
                    paging.effectivePage != currentOp.key.page
                val candidate = if (layoutChanged) ArticleNavigation.alignmentPage(anchor, data) else null
                if (currentOp.source == ArticleSource.APP_API &&
                    policy.tryAlignment(candidate, foreground = !isPrefetch, current = true)
                ) {
                    alignmentFallback = data
                    currentOp = currentOp.forPage(candidate!!)
                    continue
                }
                return ScopedLoadOutcome.Success(data, layoutChanged)
            }
            val failure = ArticleErrors.failure(result.exceptionOrNull() ?: IllegalStateException())
            if (currentOp.source == ArticleSource.READ_PHP &&
                policy.tryApp(failure, foreground = !isPrefetch, enabled = environment.isCompatEnabled(), current = true)
            ) {
                currentOp = currentOp.forSource(ArticleSource.APP_API)
                continue
            }
            if (alignmentFallback != null && !isPrefetch) {
                return ScopedLoadOutcome.Success(alignmentFallback, layoutChanged = true)
            }
            return ScopedLoadOutcome.Failure(failure)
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

    private fun isScopedCurrent(key: ArticleRequestKey, fingerprint: String): Boolean {
        val session = readerSession ?: return false
        return session.accepts(key) &&
            session.environmentMatches(fingerprint, true) &&
            fingerprint == environment.accountFingerprint() &&
            environment.isCompatEnabled()
    }

    private fun resetForEnvironmentChange(session: ArticleReaderSession) {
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
            )
        }
        selectPage(sessionState.currentPage, forceRefresh = false)
    }

    private fun handlePageLoadFailure(page: Int, message: String, allowWebViewFallback: Boolean) {
        _uiState.update { state ->
            val existing = state.pages[page]
            val next = if (existing is ArticlePageState.Content) {
                existing.copy(isRefreshing = false)
            } else {
                ArticlePageState.Error(page, message)
            }
            state.copy(pages = state.pages + (page to next))
        }
        _events.tryEmit(ArticleReaderEvent.ShowMessage(message))
        if (allowWebViewFallback) maybeEmitWebViewFallback(page)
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
        val content = ArticlePageState.Content(effectivePage, data, floors, isRefreshing = false)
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
        if (session != null && !session.isUnbound() && environment.isCompatEnabled() && !session.state().canPrefetch()) return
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
        val url = ArticleQuery.from(state.requestParam).browserUrl(repository.origin(), page)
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

        val rcKey = "rc:$page"
        enrichmentJobs.remove(rcKey)?.cancel()
        val loadedPages = state.pages.values.filterIsInstance<ArticlePageState.Content>().map { it.pageData }
        val isCache = state.isCacheMode
        val isUnverified = page in unverifiedReplyContextPages
        val showImages = state.showImages
        val isDark = isDarkMode
        val ngaHost = repository.origin().trimEnd('/') + "/"
        val requestParamSnapshot = cloneParam(state.requestParam)
        val owner = environment.currentOwner()
        val activeSession = readerSession
        val useScopedRemote = environment.isCompatEnabled() && activeSession != null
        val activeSource = pageData.pagingInfo?.source ?: activeSession?.state()?.source
        enrichmentJobs[rcKey] = coroutineScope.launch {
            try {
                val resolved = withContext(ioDispatcher) {
                    ReplyContextResolver.resolveForPage(
                        currentPage = pageData,
                        loadedPages = loadedPages,
                        isCacheMode = isCache || isUnverified,
                        remoteFetch = { param ->
                            if (useScopedRemote && activeSession != null && activeSource != null) {
                                val account = runCatching { environment.captureAccount() }.getOrNull()
                                if (account != null) {
                                    val query = ArticleQuery.from(param)
                                    val reqKey = ArticleRequestKey(
                                        query = query,
                                        generation = expectedGeneration,
                                        source = activeSource,
                                        pageSize = null,
                                        owner = account.owner,
                                        page = param.page.coerceAtLeast(1),
                                    )
                                    val op = ArticleOperation(
                                        reqKey,
                                        activeSession.origin() ?: repository.origin(),
                                        account,
                                        environment.userAgent(),
                                        activeSource,
                                        reqKey.page,
                                    )
                                    repository.loadScopedPage(op)
                                } else {
                                    repository.loadPage(param, param.page.coerceAtLeast(1), forceRefresh = false)
                                }
                            } else {
                                repository.loadPage(param, param.page.coerceAtLeast(1), forceRefresh = false)
                            }
                        },
                        cachedLookup = { targets ->
                            if (isUnverified) emptyMap()
                            else repository.loadCachedReplyParents(requestParamSnapshot, pageData, owner, targets)
                        },
                    )
                }
                if (resolved.isEmpty() || expectedGeneration != generation) return@launch
                resolvedReplyContexts[page] = resolved
                applyReplyContexts(page, resolved, isDark, showImages, ngaHost, expectedGeneration)
            } finally {
                enrichmentJobs.remove(rcKey)
            }
        }
    }

    private fun deliverPageLocations(page: Int, data: ThreadData, online: Boolean) {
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
        locationSnapshots[page] = snapshot
        val now = locationClient.now()
        _uiState.update { state ->
            val content = state.pages[page] as? ArticlePageState.Content ?: return@update state
            var changed = false
            val updated = content.floors.map { floor ->
                val resolved = if (!floor.isAnonymous && floor.row.authorid > 0) {
                    snapshot.location(floor.row.authorid, now)
                } else null
                if (floor.authorLocation != resolved) {
                    changed = true
                    floor.copy(authorLocation = resolved)
                } else floor
            }
            if (!changed) state else state.copy(pages = state.pages + (page to content.copy(floors = updated)))
        }
    }

    private fun retireOtherLocationPages(keepPage: Int) {
        val others = locationPages.keys.filter { it != keepPage }
        for (page in others) {
            locationPages.remove(page)?.close()
            locationSnapshots.remove(page)
        }
    }

    private fun closeAllLocationPages() {
        val pages = locationPages.values.toList()
        locationPages.clear()
        locationSnapshots.clear()
        pages.forEach { it.close() }
    }

    private fun attachResolvedReplyContexts(
        floors: List<ArticleFloorItem>,
        resolved: Map<ReplyContextResolver.Target, ReplyContextResolver.ResolvedParent>,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
    ): List<ArticleFloorItem> = floors.map { floor ->
        val target = ReplyContextResolver.findTarget(
            ArticleSourceText.renderBody(floor.row),
            floor.tid,
            floor.pid,
        ) ?: return@map floor
        val parent = resolved[target] ?: return@map floor
        val extraImages = mutableListOf<String>()
        val newBlocks = ReplyContextResolver.attachToAstBlocks(
            floor.document.blocks, parent, isDark, showImages, ngaHost, extraImages,
        )
        if (newBlocks === floor.document.blocks) return@map floor
        val mergedImages = (floor.allImageUrls + extraImages).filter { it.isNotBlank() }.distinct()
        floor.copy(
            document = floor.document.copy(blocks = newBlocks, imageUrls = mergedImages),
            allImageUrls = mergedImages,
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
        if (expectedGeneration != generation) return
        _uiState.update { state ->
            val content = state.pages[page] as? ArticlePageState.Content ?: return@update state
            state.copy(pages = state.pages + (page to content.copy(floors = updatedFloors)))
        }
    }

    private fun cancelAllPageJobs() {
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
        data class Success(val data: ThreadData, val layoutChanged: Boolean) : ScopedLoadOutcome
        data class Failure(val failure: ArticleFailure) : ScopedLoadOutcome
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
