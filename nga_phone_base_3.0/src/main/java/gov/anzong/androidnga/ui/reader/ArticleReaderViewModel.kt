package gov.anzong.androidnga.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.common.util.suspendRunCatching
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
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.ArticleListModel
import sp.phone.mvp.model.convert.ArticleConvertFactory
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.mvp.presenter.ArticlePageCache
import sp.phone.mvp.viewmodel.ArticlePagePrefetchPlanner
import sp.phone.param.ArticleListParam
import sp.phone.task.LikeTask
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils
import java.util.concurrent.ConcurrentHashMap

interface ArticlePageRepository {
    suspend fun loadPage(param: ArticleListParam, page: Int, forceRefresh: Boolean): Result<ThreadData>
    suspend fun toggleBookmark(tid: Int, pid: Int, currentlyBookmarked: Boolean): Result<Boolean>
    suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<String>
    suspend fun cacheThread(param: ArticleListParam): Result<Unit>
}

class DefaultArticlePageRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ArticlePageRepository {
    private val articleListModel by lazy { ArticleListModel(ioDispatcher = ioDispatcher) }
    private val loadedPages = ConcurrentHashMap<Pair<Int, Int>, ThreadData>()

    override suspend fun loadPage(param: ArticleListParam, page: Int, forceRefresh: Boolean): Result<ThreadData> {
        val pageParam = (param.clone() as ArticleListParam).apply { this.page = page.coerceAtLeast(1) }
        val result = if (pageParam.loadCache) articleListModel.loadCachePage(pageParam) else articleListModel.loadPage(pageParam)
        return result.onSuccess { if (pageParam.tid > 0) loadedPages[pageParam.tid to pageParam.page] = it }
    }

    override suspend fun toggleBookmark(tid: Int, pid: Int, currentlyBookmarked: Boolean): Result<Boolean> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val action = if (currentlyBookmarked) "del" else "add"
                val baseUrl = "${Utils.getNGAHost()}nuke.php?__lib=topic_favor&lite=js&noprefix&__act=topic_favor&action=$action&tid=$tid"
                val response = RetrofitHelper.getInstance().serviceKt.postUrl(if (pid > 0) "$baseUrl&pid=$pid" else baseUrl)
                if (response.contains("\"error\"")) {
                    val msg = StringUtils.getStringBetween(response, 0, "{\"0\":\"", "\"},\"time\"").result?.trim()?.ifEmpty { null }
                    throw IllegalStateException(msg ?: "收藏操作失败")
                }
                !currentlyBookmarked
            }
        }

    override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<String> =
        withContext(ioDispatcher) {
            suspendRunCatching {
                val fields = mapOf(
                    "__lib" to "topic_recommend", "__act" to "add", "raw" to "3", "__output" to "8",
                    "value" to (if (isUpvote) LikeTask.SUPPORT else LikeTask.OPPOSE).toString(),
                    "tid" to tid.toString(), "pid" to pid.toString(),
                )
                val cookie = UserManagerImpl.getInstance().cookie
                val headers = if (cookie.isNotBlank()) mapOf("Cookie" to cookie) else emptyMap()
                val payload = RetrofitHelper.getInstance().serviceKt.postString(headerMap = headers, fieldMap = fields)
                val delta = LikeTask.decodeDelta(payload)
                val message = runCatching { LikeTask.decodeResult(payload) }.getOrNull()?.trim()
                if (delta != null && !message.isNullOrEmpty()) message
                else throw IllegalStateException(message?.ifEmpty { null } ?: "投票失败")
            }
        }

    override suspend fun cacheThread(param: ArticleListParam): Result<Unit> {
        val pageParam = (param.clone() as ArticleListParam).apply { page = page.coerceAtLeast(1) }
        if (!ArticlePageCache.isCacheableContext(pageParam)) return Result.failure(IllegalArgumentException("当前页面不支持缓存"))
        val data = loadedPages[pageParam.tid to pageParam.page]
            ?: loadPage(pageParam, pageParam.page, forceRefresh = false).getOrElse { return Result.failure(it) }
        val cacheParam = ArticlePageCache.prepare(pageParam, data)
            ?: return Result.failure(IllegalStateException("页面数据不完整，无法缓存"))
        return articleListModel.cachePage(cacheParam, data)
    }
}

class ArticleReaderViewModel(
    private val repository: ArticlePageRepository = DefaultArticlePageRepository(),
    private val externalScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    constructor() : this(DefaultArticlePageRepository())

    private val coroutineScope: CoroutineScope get() = externalScope ?: viewModelScope
    private val _uiState = MutableStateFlow(ArticleReaderUiState())
    val uiState: StateFlow<ArticleReaderUiState> = _uiState.asStateFlow()
    private val _events = MutableSharedFlow<ArticleReaderEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ArticleReaderEvent> = _events.asSharedFlow()

    private var generation = 0L
    private val pageJobs = mutableMapOf<Int, Job>()
    private var topicOwnerName: String? = null
    private var isDarkMode = false

    fun initialize(
        param: ArticleListParam,
        initialTitle: String = "",
        fontSizeSp: Float = 16f,
        showImages: Boolean = true,
        showAvatars: Boolean = true,
        showSignatures: Boolean = false,
        isMiuixStyle: Boolean = false,
    ) = resetSession(
        cloneParam(param).apply { page = page.coerceAtLeast(1) },
        emptyList(), 1, initialTitle, fontSizeSp, showImages, showAvatars, showSignatures, isMiuixStyle,
    )

    fun initializeCached(
        param: ArticleListParam,
        pages: List<Int>,
        initialTitle: String = "",
        fontSizeSp: Float = 16f,
        showImages: Boolean = true,
        showAvatars: Boolean = true,
        showSignatures: Boolean = false,
        isMiuixStyle: Boolean = false,
    ) {
        val resolvedPages = pages.filter { it >= 1 }.distinct().ifEmpty { listOf(1) }
        val snapshot = cloneParam(param).apply {
            page = if (resolvedPages.contains(param.page)) param.page else resolvedPages.first()
            loadCache = true
        }
        resetSession(snapshot, resolvedPages, resolvedPages.size, initialTitle, fontSizeSp, showImages, showAvatars, showSignatures, isMiuixStyle)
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
    ) {
        snapshot.readerGeneration = ++generation
        cancelAllPageJobs()
        topicOwnerName = null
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
            fontSizeSp = fontSizeSp,
            showImages = showImages,
            showAvatars = showAvatars,
            showSignatures = showSignatures,
            isMiuixStyle = isMiuixStyle,
            tid = snapshot.tid,
        )
        selectPage(snapshot.page, forceRefresh = false)
    }

    fun selectPage(page: Int, forceRefresh: Boolean = false) {
        if (page < 1) return
        val expectedGeneration = generation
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
            return
        }
        if (!forceRefresh && existing is ArticlePageState.Loading && pageJobs[page]?.isActive == true) return
        pageJobs.remove(page)?.cancel()
        launchPageLoad(page, isPrefetch = false, forceRefresh = forceRefresh, expectedGeneration = expectedGeneration)
    }

    fun refreshCurrentPage() = selectPage(_uiState.value.currentPage, forceRefresh = true)

    fun updateParam(newParam: ArticleListParam) {
        val snapshot = cloneParam(newParam).apply { page = page.coerceAtLeast(1); readerGeneration = ++generation }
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

    fun toggleBookmark() {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0) return
        coroutineScope.launch {
            withContext(ioDispatcher) { repository.toggleBookmark(tid, state.requestParam.pid, state.isFavorited) }
                .onSuccess { bookmarked ->
                    _uiState.update { it.copy(isFavorited = bookmarked) }
                    _events.tryEmit(ArticleReaderEvent.ShowMessage(if (bookmarked) "已收藏" else "已取消收藏"))
                }
                .onFailure { emitFailure(it, "收藏操作失败") }
        }
    }

    fun voteFloor(pid: Int, isUpvote: Boolean) {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0) return
        coroutineScope.launch {
            withContext(ioDispatcher) { repository.vote(tid, pid, isUpvote) }
                .onSuccess { message ->
                    val delta = if (isUpvote) 1 else -1
                    _uiState.update { current ->
                        current.copy(pages = current.pages.mapValues { (_, pageState) ->
                            if (pageState is ArticlePageState.Content) {
                                pageState.copy(floors = pageState.floors.map { if (it.pid == pid) it.copy(score = it.score + delta) else it })
                            } else pageState
                        })
                    }
                    _events.tryEmit(ArticleReaderEvent.VoteUpdated(pid, message))
                }
                .onFailure { emitFailure(it, "投票失败") }
        }
    }

    fun cacheThread() {
        val state = _uiState.value
        val paramSnapshot = cloneParam(state.requestParam).apply { page = state.currentPage; readerGeneration = generation }
        if (!ArticlePageCache.isCacheableContext(paramSnapshot)) {
            _events.tryEmit(ArticleReaderEvent.ShowMessage("当前页面不支持缓存"))
            return
        }
        coroutineScope.launch {
            withContext(ioDispatcher) { repository.cacheThread(paramSnapshot) }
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
    ) {
        val before = _uiState.value
        val nextShowImages = showImages ?: before.showImages
        val nextShowSignatures = showSignatures ?: before.showSignatures
        _uiState.update {
            it.copy(
                fontSizeSp = fontSizeSp ?: it.fontSizeSp,
                showImages = nextShowImages,
                showAvatars = showAvatars ?: it.showAvatars,
                showSignatures = nextShowSignatures,
            )
        }
        if (nextShowImages == before.showImages && nextShowSignatures == before.showSignatures) return
        val expectedGeneration = generation
        val loadedContentPages = _uiState.value.pages.filterValues { it is ArticlePageState.Content }
        if (loadedContentPages.isEmpty()) return

        coroutineScope.launch {
            val rebuiltPages = withContext(defaultDispatcher) {
                loadedContentPages.mapValues { (_, pageState) ->
                    val content = pageState as ArticlePageState.Content
                    content.copy(floors = buildFloorItems(content.pageData, nextShowImages, nextShowSignatures, isDarkMode))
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

    fun buildFloorItems(data: ThreadData, showImages: Boolean, showSignatures: Boolean, isDark: Boolean): List<ArticleFloorItem> {
        val rows = data.rowList.orEmpty()
        if (rows.isEmpty()) return emptyList()
        val resolvedOwner = topicOwnerName ?: resolveOwnerName(data)
        val effectivePage = data.pagingInfo?.effectivePage ?: 1

        return rows.map { row ->
            val rawBody = ArticleSourceText.renderBody(row)
            val htmlData = HtmlData(rawBody).apply {
                isDarkMode = isDark; isShowImage = showImages; isInBackList = row.isInBlackList
                alertInfo = row.alterinfo; signature = if (showSignatures) row.signature else null
                vote = row.vote; subject = row.subject
                pid = row.pid.toString(); tid = row.tid.toString(); uid = row.authorid.toString()
                setNGAHost(DEFAULT_NGA_HOST)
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
            ArticleFloorItem(
                row = row, lou = row.lou, pid = row.pid, tid = row.tid,
                authorName = row.author?.takeIf { it.isNotBlank() } ?: "未知用户",
                authorId = row.authorid.toString(), isAnonymous = row.isanonymous,
                isOp = ArticleRowPresentation.isThreadAuthor(row, resolvedOwner) || (hasFloor && row.lou == 0),
                postDate = row.postdate.orEmpty(), floorLabel = floorLabel, score = row.score,
                deviceSummary = deviceSummary,
                avatarUrl = FunctionUtils.parseAvatarUrl(row.js_escap_avatar)?.takeIf { it.isNotBlank() },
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
        val paramSnapshot = cloneParam(_uiState.value.requestParam).apply { this.page = page; readerGeneration = expectedGeneration }
        if (!isPrefetch) {
            _uiState.update { state ->
                val existing = state.pages[page]
                val next = if (forceRefresh && existing is ArticlePageState.Content) existing.copy(isRefreshing = true) else ArticlePageState.Loading
                state.copy(pages = state.pages + (page to next))
            }
        }
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                val result = withContext(ioDispatcher) { repository.loadPage(paramSnapshot, page, forceRefresh) }
                if (expectedGeneration != generation) return@launch
                result.onSuccess { data ->
                    if (topicOwnerName == null) topicOwnerName = resolveOwnerName(data)
                    val prefs = _uiState.value
                    val floors = withContext(defaultDispatcher) { buildFloorItems(data, prefs.showImages, prefs.showSignatures, isDarkMode) }
                    if (expectedGeneration != generation) return@launch
                    var updatedTotalPages = 1
                    _uiState.update { state ->
                        val resolvedTotal = if (state.isCacheMode && state.pageNumbers.isNotEmpty()) state.pageNumbers.size
                        else resolveTotalPages(data, state.totalPages, page)
                        updatedTotalPages = resolvedTotal
                        val resolvedTitle = data.threadInfo?.subject?.takeIf { it.isNotBlank() }?.let { StringUtils.unEscapeHtml(it) ?: it } ?: state.title
                        state.copy(
                            title = resolvedTitle, totalPages = resolvedTotal,
                            pages = state.pages + (page to ArticlePageState.Content(page, data, floors, isRefreshing = false)),
                            boardName = data.threadInfo?.board?.takeIf { it.isNotBlank() } ?: state.boardName,
                            fid = data.threadInfo?.fid?.takeIf { it != 0 } ?: data.rowList?.firstOrNull { it.fid != 0 }?.fid ?: state.fid,
                            tid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 } ?: data.threadInfo?.tid?.takeIf { it > 0 }
                                ?: data.rowList?.firstOrNull { it.tid > 0 }?.tid ?: state.tid,
                        )
                    }
                    if (!isPrefetch) schedulePrefetch(page, updatedTotalPages, expectedGeneration)
                }.onFailure { error ->
                    if (expectedGeneration != generation || isPrefetch) return@launch
                    val message = error.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                    _uiState.update { it.copy(pages = it.pages + (page to ArticlePageState.Error(page, message))) }
                }
            } finally {
                if (pageJobs[page] === currentJob) pageJobs.remove(page)
            }
        }
        pageJobs[page] = job
        job.start()
    }

    private fun schedulePrefetch(currentPage: Int, totalPages: Int, expectedGeneration: Long) {
        if (expectedGeneration != generation) return
        val state = _uiState.value
        if (!ArticlePageCache.isCacheableContext(state.requestParam)) return
        for (targetPage in ArticlePagePrefetchPlanner.plan(currentPage, totalPages)) {
            val existing = state.pages[targetPage]
            if ((existing != null && existing !is ArticlePageState.Idle) || pageJobs[targetPage]?.isActive == true) continue
            launchPageLoad(targetPage, isPrefetch = true, forceRefresh = false, expectedGeneration = expectedGeneration)
        }
    }

    private fun resolveTotalPages(data: ThreadData, existingTotalPages: Int, loadedPage: Int): Int {
        data.pagingInfo?.totalPages?.takeIf { it > 0 }?.let { return maxOf(it, loadedPage) }
        val pageSize = data.__R__ROWS_PAGE.takeIf { it > 0 } ?: DEFAULT_PAGE_SIZE
        val computed = if (data.__ROWS > 0) ((data.__ROWS.toLong() + pageSize - 1) / pageSize).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        else existingTotalPages
        return maxOf(computed, loadedPage, 1)
    }

    private fun cancelAllPageJobs() {
        val jobs = pageJobs.values.toList()
        pageJobs.clear()
        jobs.forEach { it.cancel() }
    }

    private fun cloneParam(param: ArticleListParam): ArticleListParam = param.clone() as ArticleListParam
    override fun onCleared() { super.onCleared(); cancelAllPageJobs() }

    companion object {
        private const val DEFAULT_PAGE_SIZE = 20
        private const val DEFAULT_NGA_HOST = "https://bbs.nga.cn"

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
