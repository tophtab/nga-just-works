package gov.anzong.androidnga.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.http.OnHttpCallBack
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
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
import kotlin.coroutines.resume

interface ArticlePageRepository {
    suspend fun loadPage(param: ArticleListParam, page: Int, forceRefresh: Boolean): Result<ThreadData>
    suspend fun toggleBookmark(tid: Int, pid: Int, currentlyBookmarked: Boolean): Result<Boolean>
    suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<String>
    suspend fun cacheThread(param: ArticleListParam): Result<Unit>
}

class DefaultArticlePageRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ArticlePageRepository {

    private val articleListModel: ArticleListModel by lazy {
        ArticleListModel(ioDispatcher = ioDispatcher, mainDispatcher = ioDispatcher)
    }

    private val loadedPages = ConcurrentHashMap<Pair<Int, Int>, ThreadData>()

    override suspend fun loadPage(
        param: ArticleListParam,
        page: Int,
        forceRefresh: Boolean,
    ): Result<ThreadData> {
        val pageParam = (param.clone() as ArticleListParam).apply {
            this.page = page.coerceAtLeast(1)
        }
        val result = suspendCancellableCoroutine<Result<ThreadData>> { continuation ->
            val callback = object : OnHttpCallBack<ThreadData> {
                override fun onSuccess(data: ThreadData) {
                    if (continuation.isActive) {
                        continuation.resume(Result.success(data))
                    }
                }

                override fun onError(text: String?) {
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(IllegalStateException(text ?: "加载失败")))
                    }
                }

                override fun onError(msg: String?, t: Throwable?) {
                    if (continuation.isActive) {
                        val error = t ?: IllegalStateException(msg ?: "加载失败")
                        val wrapped = if (!msg.isNullOrBlank() && error.message != msg) {
                            IllegalStateException(msg, error)
                        } else {
                            error
                        }
                        continuation.resume(Result.failure(wrapped))
                    }
                }
            }
            if (pageParam.loadCache) {
                articleListModel.loadCachePage(pageParam, callback)
            } else {
                articleListModel.loadPage(pageParam, callback)
            }
        }
        result.onSuccess { data ->
            if (pageParam.tid > 0) {
                loadedPages[pageParam.tid to pageParam.page] = data
            }
        }
        return result
    }

    override suspend fun toggleBookmark(
        tid: Int,
        pid: Int,
        currentlyBookmarked: Boolean,
    ): Result<Boolean> = withContext(ioDispatcher) {
        try {
            val action = if (currentlyBookmarked) "del" else "add"
            val baseUrl = Utils.getNGAHost() +
                "nuke.php?__lib=topic_favor&lite=js&noprefix&__act=topic_favor&action=$action&tid=$tid"
            val url = if (pid > 0) "$baseUrl&pid=$pid" else baseUrl
            val response = RetrofitHelper.getInstance().serviceKt.postUrl(url)
            if (response.contains("\"error\"")) {
                val msg = StringUtils.getStringBetween(response, 0, "{\"0\":\"", "\"},\"time\"").result
                Result.failure(IllegalStateException(msg?.trim()?.ifEmpty { "收藏操作失败" } ?: "收藏操作失败"))
            } else {
                Result.success(!currentlyBookmarked)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun vote(
        tid: Int,
        pid: Int,
        isUpvote: Boolean,
    ): Result<String> = withContext(ioDispatcher) {
        try {
            val command = if (isUpvote) LikeTask.SUPPORT else LikeTask.OPPOSE
            val fields = mapOf(
                "__lib" to "topic_recommend",
                "__act" to "add",
                "raw" to "3",
                "__output" to "8",
                "value" to command.toString(),
                "tid" to tid.toString(),
                "pid" to pid.toString(),
            )
            val cookie = UserManagerImpl.getInstance().cookie
            val headers = if (cookie.isNotBlank()) mapOf("Cookie" to cookie) else emptyMap()
            val payload = RetrofitHelper.getInstance().serviceKt.postString(
                headerMap = headers,
                fieldMap = fields,
            )
            val delta = LikeTask.decodeDelta(payload)
            val message = runCatching { LikeTask.decodeResult(payload) }.getOrNull()?.trim()
            if (delta != null && !message.isNullOrEmpty()) {
                Result.success(message)
            } else {
                Result.failure(IllegalStateException(message?.ifEmpty { null } ?: "投票失败"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun cacheThread(param: ArticleListParam): Result<Unit> {
        val pageParam = (param.clone() as ArticleListParam).apply {
            page = page.coerceAtLeast(1)
        }
        if (!ArticlePageCache.isCacheableContext(pageParam)) {
            return Result.failure(IllegalArgumentException("当前页面不支持缓存"))
        }
        val data = loadedPages[pageParam.tid to pageParam.page]
            ?: loadPage(pageParam, pageParam.page, forceRefresh = false).getOrElse {
                return Result.failure(it)
            }
        val cacheParam = ArticlePageCache.prepare(pageParam, data)
            ?: return Result.failure(IllegalStateException("页面数据不完整，无法缓存"))

        return suspendCancellableCoroutine { continuation ->
            articleListModel.cachePage(
                cacheParam,
                data,
                object : OnHttpCallBack<String> {
                    override fun onSuccess(data: String) {
                        if (continuation.isActive) {
                            continuation.resume(Result.success(Unit))
                        }
                    }

                    override fun onError(text: String?) {
                        if (continuation.isActive) {
                            continuation.resume(Result.failure(IllegalStateException(text ?: "缓存失败")))
                        }
                    }

                    override fun onError(msg: String?, t: Throwable?) {
                        if (continuation.isActive) {
                            continuation.resume(Result.failure(t ?: IllegalStateException(msg ?: "缓存失败")))
                        }
                    }
                },
            )
        }
    }
}

class ArticleReaderViewModel(
    private val repository: ArticlePageRepository = DefaultArticlePageRepository(),
    private val externalScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    constructor() : this(DefaultArticlePageRepository())

    private val coroutineScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private val _uiState = MutableStateFlow(ArticleReaderUiState())
    val uiState: StateFlow<ArticleReaderUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ArticleReaderEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ArticleReaderEvent> = _events.asSharedFlow()

    private var generation: Long = 0L
    private val pageJobs = mutableMapOf<Int, Job>()
    private var topicOwnerName: String? = null
    private var isDarkMode: Boolean = false

    fun initialize(
        param: ArticleListParam,
        initialTitle: String = "",
        fontSizeSp: Float = 16f,
        showImages: Boolean = true,
        showAvatars: Boolean = true,
        showSignatures: Boolean = false,
        isMiuixStyle: Boolean = false,
    ) {
        val snapshot = cloneParam(param).apply {
            page = page.coerceAtLeast(1)
        }
        val nextGeneration = ++generation
        snapshot.readerGeneration = nextGeneration
        cancelAllPageJobs()
        topicOwnerName = null

        _uiState.value = ArticleReaderUiState(
            requestParam = snapshot,
            title = initialTitle.ifBlank { snapshot.title.orEmpty() },
            totalPages = 1,
            currentPage = snapshot.page,
            pages = emptyMap(),
            isFavorited = false,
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
            boardName = "",
            fid = 0,
            tid = snapshot.tid,
        )

        selectPage(snapshot.page, forceRefresh = false)
    }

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
        val initialPage = if (resolvedPages.contains(param.page)) param.page else resolvedPages.first()
        val snapshot = cloneParam(param).apply {
            page = initialPage
            loadCache = true
        }
        val nextGeneration = ++generation
        snapshot.readerGeneration = nextGeneration
        cancelAllPageJobs()
        topicOwnerName = null

        _uiState.value = ArticleReaderUiState(
            requestParam = snapshot,
            title = initialTitle.ifBlank { snapshot.title.orEmpty() },
            pageNumbers = resolvedPages,
            totalPages = resolvedPages.size,
            currentPage = initialPage,
            pages = emptyMap(),
            isFavorited = false,
            isCached = true,
            isCacheMode = true,
            isAuthorOnly = snapshot.authorId != 0,
            targetPid = snapshot.pid,
            highlightPid = snapshot.pid,
            fontSizeSp = fontSizeSp,
            showImages = showImages,
            showAvatars = showAvatars,
            showSignatures = showSignatures,
            isMiuixStyle = isMiuixStyle,
            boardName = "",
            fid = 0,
            tid = snapshot.tid,
        )

        selectPage(initialPage, forceRefresh = false)
    }

    fun selectPage(page: Int, forceRefresh: Boolean = false) {
        if (page < 1) return

        val expectedGeneration = generation
        _uiState.update { state ->
            val updatedParam = cloneParam(state.requestParam).apply {
                this.page = page
                this.readerGeneration = expectedGeneration
            }
            state.copy(
                requestParam = updatedParam,
                currentPage = page,
            )
        }

        val currentState = _uiState.value
        val existingPageState = currentState.pages[page]
        if (!forceRefresh && existingPageState is ArticlePageState.Content) {
            schedulePrefetch(page, currentState.totalPages, expectedGeneration)
            return
        }
        if (!forceRefresh && existingPageState is ArticlePageState.Loading && pageJobs[page]?.isActive == true) {
            return
        }

        pageJobs.remove(page)?.cancel()
        launchPageLoad(
            page = page,
            isPrefetch = false,
            forceRefresh = forceRefresh,
            expectedGeneration = expectedGeneration,
        )
    }

    fun refreshCurrentPage() {
        selectPage(_uiState.value.currentPage, forceRefresh = true)
    }

    fun updateParam(newParam: ArticleListParam) {
        val snapshot = cloneParam(newParam).apply {
            page = page.coerceAtLeast(1)
        }
        val nextGeneration = ++generation
        snapshot.readerGeneration = nextGeneration
        cancelAllPageJobs()
        topicOwnerName = null

        _uiState.update { state ->
            state.copy(
                requestParam = snapshot,
                title = snapshot.title?.takeIf { it.isNotBlank() } ?: state.title,
                pageNumbers = emptyList(),
                totalPages = 1,
                currentPage = snapshot.page,
                pages = emptyMap(),
                isCacheMode = snapshot.loadCache,
                isCached = snapshot.loadCache,
                isAuthorOnly = snapshot.authorId != 0,
                targetPid = snapshot.pid,
                highlightPid = snapshot.pid,
                tid = if (snapshot.tid > 0) snapshot.tid else state.tid,
            )
        }

        selectPage(snapshot.page, forceRefresh = false)
    }

    fun toggleBookmark() {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0) return
        val pid = state.requestParam.pid
        val currentlyBookmarked = state.isFavorited

        coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.toggleBookmark(tid, pid, currentlyBookmarked)
            }
            result.onSuccess { bookmarked ->
                _uiState.update { it.copy(isFavorited = bookmarked) }
                _events.tryEmit(
                    ArticleReaderEvent.ShowMessage(if (bookmarked) "已收藏" else "已取消收藏"),
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _events.tryEmit(
                    ArticleReaderEvent.ShowMessage(error.message?.takeIf { it.isNotBlank() } ?: "收藏操作失败"),
                )
            }
        }
    }

    fun voteFloor(pid: Int, isUpvote: Boolean) {
        val state = _uiState.value
        val tid = state.tid.takeIf { it > 0 } ?: state.requestParam.tid
        if (tid <= 0) return

        coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.vote(tid, pid, isUpvote)
            }
            result.onSuccess { message ->
                val delta = if (isUpvote) 1 else -1
                _uiState.update { current ->
                    val updatedPages = current.pages.mapValues { (_, pageState) ->
                        if (pageState is ArticlePageState.Content) {
                            val updatedFloors = pageState.floors.map { floor ->
                                if (floor.pid == pid) {
                                    floor.copy(score = floor.score + delta)
                                } else {
                                    floor
                                }
                            }
                            pageState.copy(floors = updatedFloors)
                        } else {
                            pageState
                        }
                    }
                    current.copy(pages = updatedPages)
                }
                _events.tryEmit(ArticleReaderEvent.VoteUpdated(pid = pid, message = message))
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _events.tryEmit(
                    ArticleReaderEvent.ShowMessage(error.message?.takeIf { it.isNotBlank() } ?: "投票失败"),
                )
            }
        }
    }

    fun cacheThread() {
        val state = _uiState.value
        val paramSnapshot = cloneParam(state.requestParam).apply {
            page = state.currentPage
            readerGeneration = generation
        }
        if (!ArticlePageCache.isCacheableContext(paramSnapshot)) {
            _events.tryEmit(ArticleReaderEvent.ShowMessage("当前页面不支持缓存"))
            return
        }

        coroutineScope.launch {
            val result = withContext(ioDispatcher) {
                repository.cacheThread(paramSnapshot)
            }
            result.onSuccess {
                _uiState.update { it.copy(isCached = true) }
                _events.tryEmit(ArticleReaderEvent.ShowMessage("缓存成功"))
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _events.tryEmit(
                    ArticleReaderEvent.ShowMessage(error.message?.takeIf { it.isNotBlank() } ?: "缓存失败"),
                )
            }
        }
    }

    fun updateDisplayPrefs(
        fontSizeSp: Float? = null,
        showImages: Boolean? = null,
        showAvatars: Boolean? = null,
        showSignatures: Boolean? = null,
    ) {
        val before = _uiState.value
        val nextFontSize = fontSizeSp ?: before.fontSizeSp
        val nextShowImages = showImages ?: before.showImages
        val nextShowAvatars = showAvatars ?: before.showAvatars
        val nextShowSignatures = showSignatures ?: before.showSignatures

        _uiState.update { state ->
            state.copy(
                fontSizeSp = nextFontSize,
                showImages = nextShowImages,
                showAvatars = nextShowAvatars,
                showSignatures = nextShowSignatures,
            )
        }

        val rebuildRequired = nextShowImages != before.showImages || nextShowSignatures != before.showSignatures
        if (!rebuildRequired) return

        val expectedGeneration = generation
        val loadedContentPages = _uiState.value.pages.filterValues { it is ArticlePageState.Content }
        if (loadedContentPages.isEmpty()) return

        coroutineScope.launch {
            val rebuiltPages = withContext(defaultDispatcher) {
                loadedContentPages.mapValues { (_, pageState) ->
                    val content = pageState as ArticlePageState.Content
                    content.copy(
                        floors = buildFloorItems(
                            data = content.pageData,
                            showImages = nextShowImages,
                            showSignatures = nextShowSignatures,
                            isDark = isDarkMode,
                        ),
                    )
                }
            }
            if (expectedGeneration != generation) return@launch
            _uiState.update { state ->
                val merged = state.pages.toMutableMap()
                for ((pageNum, rebuilt) in rebuiltPages) {
                    if (merged[pageNum] is ArticlePageState.Content) {
                        merged[pageNum] = rebuilt
                    }
                }
                state.copy(pages = merged)
            }
        }
    }

    fun buildFloorItems(
        data: ThreadData,
        showImages: Boolean,
        showSignatures: Boolean,
        isDark: Boolean,
    ): List<ArticleFloorItem> {
        val rows = data.rowList.orEmpty()
        if (rows.isEmpty()) return emptyList()

        val resolvedOwner = topicOwnerName
            ?: data.threadInfo?.author?.takeIf { it.isNotBlank() }
            ?: rows.firstOrNull {
                ArticleRowPresentation.hasFloor(it) && it.lou == 0 && ArticleRowPresentation.hasUser(it)
            }?.author

        val effectivePage = data.pagingInfo?.effectivePage ?: 1

        return rows.map { row ->
            val rawBody = ArticleSourceText.renderBody(row)
            val htmlData = HtmlData(rawBody).apply {
                isDarkMode = isDark
                isShowImage = showImages
                isInBackList = row.isInBlackList
                alertInfo = row.alterinfo
                signature = if (showSignatures) row.signature else null
                vote = row.vote
                subject = row.subject
                pid = row.pid.toString()
                tid = row.tid.toString()
                uid = row.authorid.toString()
                setNGAHost(DEFAULT_NGA_HOST)
                row.attachs?.let { attachs ->
                    attachmentList = ArticleConvertFactory.buildAttachmentData(attachs)
                }
                row.comments?.let { comments ->
                    commentList = ArticleConvertFactory.buildCommentData(comments)
                }
            }

            val deviceSummary = formatDeviceSummary(row.fromClient, row.fromClientModel)
            val document = ForumAstParser.buildFromHtmlData(
                rawContent = rawBody,
                htmlData = htmlData,
                fromClient = deviceSummary.ifBlank { null },
            )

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

            val isOp = ArticleRowPresentation.isThreadAuthor(row, resolvedOwner) ||
                (hasFloor && row.lou == 0)

            val authorName = row.author?.takeIf { it.isNotBlank() } ?: "未知用户"
            val avatarUrl = FunctionUtils.parseAvatarUrl(row.js_escap_avatar)?.takeIf { it.isNotBlank() }

            ArticleFloorItem(
                row = row,
                lou = row.lou,
                pid = row.pid,
                tid = row.tid,
                authorName = authorName,
                authorId = row.authorid.toString(),
                isAnonymous = row.isanonymous,
                isOp = isOp,
                postDate = row.postdate.orEmpty(),
                floorLabel = floorLabel,
                score = row.score,
                deviceSummary = deviceSummary,
                avatarUrl = avatarUrl,
                document = document,
                allImageUrls = allImageUrls,
                isSignatureVisible = showSignatures && document.signature.isNotEmpty(),
                isPinned = hasFloor && row.lou == 0 && effectivePage > 1,
                hasAlterInfo = !row.alterinfo.isNullOrBlank(),
            )
        }
    }

    private fun launchPageLoad(
        page: Int,
        isPrefetch: Boolean,
        forceRefresh: Boolean,
        expectedGeneration: Long,
    ) {
        val paramSnapshot = cloneParam(_uiState.value.requestParam).apply {
            this.page = page
            this.readerGeneration = expectedGeneration
        }

        if (!isPrefetch) {
            _uiState.update { state ->
                val existing = state.pages[page]
                val nextPageState = if (forceRefresh && existing is ArticlePageState.Content) {
                    existing.copy(isRefreshing = true)
                } else {
                    ArticlePageState.Loading
                }
                state.copy(pages = state.pages + (page to nextPageState))
            }
        }

        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                val result = withContext(ioDispatcher) {
                    repository.loadPage(paramSnapshot, page, forceRefresh)
                }
                if (expectedGeneration != generation) return@launch

                result.onSuccess { data ->
                    if (topicOwnerName == null) {
                        topicOwnerName = data.threadInfo?.author?.takeIf { it.isNotBlank() }
                            ?: data.rowList?.firstOrNull {
                                ArticleRowPresentation.hasFloor(it) &&
                                    it.lou == 0 &&
                                    ArticleRowPresentation.hasUser(it)
                            }?.author
                    }

                    val prefs = _uiState.value
                    val floors = withContext(defaultDispatcher) {
                        buildFloorItems(
                            data = data,
                            showImages = prefs.showImages,
                            showSignatures = prefs.showSignatures,
                            isDark = isDarkMode,
                        )
                    }
                    if (expectedGeneration != generation) return@launch

                    var updatedTotalPages = 1
                    _uiState.update { state ->
                        val preserveSparseCache = state.isCacheMode && state.pageNumbers.isNotEmpty()
                        val resolvedTotalPages = if (preserveSparseCache) {
                            state.pageNumbers.size
                        } else {
                            resolveTotalPages(data, state.totalPages, page)
                        }
                        updatedTotalPages = resolvedTotalPages
                        val resolvedTitle = data.threadInfo?.subject
                            ?.takeIf { it.isNotBlank() }
                            ?.let { StringUtils.unEscapeHtml(it) ?: it }
                            ?: state.title
                        val resolvedBoardName = data.threadInfo?.board?.takeIf { it.isNotBlank() }
                            ?: state.boardName
                        val resolvedFid = data.threadInfo?.fid?.takeIf { it != 0 }
                            ?: data.rowList?.firstOrNull { it.fid != 0 }?.fid
                            ?: state.fid
                        val resolvedTid = data.pagingInfo?.resolvedTid?.takeIf { it > 0 }
                            ?: data.threadInfo?.tid?.takeIf { it > 0 }
                            ?: data.rowList?.firstOrNull { it.tid > 0 }?.tid
                            ?: state.tid

                        val content = ArticlePageState.Content(
                            page = page,
                            pageData = data,
                            floors = floors,
                            isRefreshing = false,
                        )
                        state.copy(
                            title = resolvedTitle,
                            totalPages = resolvedTotalPages,
                            pages = state.pages + (page to content),
                            boardName = resolvedBoardName,
                            fid = resolvedFid,
                            tid = resolvedTid,
                        )
                    }

                    if (!isPrefetch) {
                        schedulePrefetch(page, updatedTotalPages, expectedGeneration)
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    if (expectedGeneration != generation) return@launch
                    if (!isPrefetch) {
                        val message = error.message?.takeIf { it.isNotBlank() } ?: "加载失败"
                        _uiState.update { state ->
                            state.copy(
                                pages = state.pages + (page to ArticlePageState.Error(page = page, message = message)),
                            )
                        }
                    }
                }
            } finally {
                if (pageJobs[page] === currentJob) {
                    pageJobs.remove(page)
                }
            }
        }
        pageJobs[page] = job
        job.start()
    }

    private fun schedulePrefetch(currentPage: Int, totalPages: Int, expectedGeneration: Long) {
        if (expectedGeneration != generation) return
        val state = _uiState.value
        if (!ArticlePageCache.isCacheableContext(state.requestParam)) return

        val planned = ArticlePagePrefetchPlanner.plan(currentPage, totalPages)
        for (targetPage in planned) {
            val existing = state.pages[targetPage]
            if (existing is ArticlePageState.Content ||
                existing is ArticlePageState.Loading ||
                existing is ArticlePageState.Error
            ) {
                continue
            }
            if (pageJobs[targetPage]?.isActive == true) {
                continue
            }
            launchPageLoad(
                page = targetPage,
                isPrefetch = true,
                forceRefresh = false,
                expectedGeneration = expectedGeneration,
            )
        }
    }

    private fun resolveTotalPages(data: ThreadData, existingTotalPages: Int, loadedPage: Int): Int {
        data.pagingInfo?.totalPages?.takeIf { it > 0 }?.let { return maxOf(it, loadedPage) }
        val pageSize = data.__R__ROWS_PAGE.takeIf { it > 0 } ?: DEFAULT_PAGE_SIZE
        val computed = if (data.__ROWS > 0) {
            ((data.__ROWS.toLong() + pageSize - 1) / pageSize)
                .coerceIn(1L, Int.MAX_VALUE.toLong())
                .toInt()
        } else {
            existingTotalPages
        }
        return maxOf(computed, loadedPage, 1)
    }

    private fun cancelAllPageJobs() {
        val jobs = pageJobs.values.toList()
        pageJobs.clear()
        jobs.forEach { it.cancel() }
    }

    private fun cloneParam(param: ArticleListParam): ArticleListParam =
        param.clone() as ArticleListParam

    override fun onCleared() {
        super.onCleared()
        cancelAllPageJobs()
    }

    companion object {
        private const val DEFAULT_PAGE_SIZE = 20
        private const val DEFAULT_NGA_HOST = "https://bbs.nga.cn"

        internal fun formatDeviceSummary(fromClient: String?, fromClientModel: String?): String {
            val raw = fromClient?.trim().orEmpty()
            if (raw.isEmpty()) {
                return fromClientModel?.trim().orEmpty()
            }
            val spaceIndex = raw.indexOf(' ')
            val code = if (spaceIndex >= 0) raw.substring(0, spaceIndex) else raw
            val detail = if (spaceIndex >= 0 && spaceIndex + 1 < raw.length) {
                raw.substring(spaceIndex + 1).trim()
            } else {
                ""
            }
            val normalizedDetail = if (code == "8" && detail.startsWith("[") && detail.contains("](Android")) {
                detail.substring(1).replace("](Android", "(Android")
            } else {
                detail
            }
            return when (code) {
                "1" -> if (normalizedDetail.isEmpty()) "iOS" else "iOS · $normalizedDetail"
                "7" -> if (normalizedDetail.isEmpty()) "iOS" else "iOS · $normalizedDetail"
                "8" -> if (normalizedDetail.isEmpty()) "Android" else "Android · $normalizedDetail"
                "9", "103" -> if (normalizedDetail.isEmpty()) "Windows Phone" else "WP · $normalizedDetail"
                "100" -> if (normalizedDetail.isEmpty()) "Android Web" else "Android Web · $normalizedDetail"
                "101" -> if (normalizedDetail.isEmpty()) "iOS Web" else "iOS Web · $normalizedDetail"
                "102" -> if (normalizedDetail.isEmpty()) "BlackBerry" else "BlackBerry · $normalizedDetail"
                else -> normalizedDetail.ifEmpty { fromClientModel?.trim().orEmpty() }
            }
        }
    }
}
