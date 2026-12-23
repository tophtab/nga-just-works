package gov.anzong.androidnga.ui.topic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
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
import sp.phone.common.User
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.ThreadPageKey
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.param.TopicListParam
import sp.phone.task.SubBoardSubscriptionOperations
import sp.phone.ui.fragment.BoardSubTabs
import java.util.Objects

class TopicListViewModel(
    private val repository: TopicListRepository = TopicListRepository(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val accountOwnerProvider: () -> Any? = { SubBoardSubscriptionOperations.session() },
    private val externalScope: CoroutineScope? = null,
) : ViewModel() {

    constructor() : this(TopicListRepository())

    private val coroutineScope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private val _uiState = MutableStateFlow(TopicListUiState())
    val uiState: StateFlow<TopicListUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<TopicListEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TopicListEvent> = _events.asSharedFlow()

    private var currentParam: TopicListParam? = null
    private var activeAccountOwner: Any? = null
    private var hasCapturedAccountOwner: Boolean = false
    private var requestGeneration: Long = 0L
    private var activeLoadJob: Job? = null

    private val hotRanking = mutableListOf<ThreadPageInfo>()
    private var hotCursor: Int = 0

    val requestParam: TopicListParam?
        get() = currentParam?.let(::cloneParam)

    fun switchBoard(param: TopicListParam) {
        loadPage(page = 1, param = param, isBoardSwitch = true)
    }

    fun invalidateBoardRequests() {
        activeLoadJob?.cancel()
        activeLoadJob = null
        requestGeneration++
        hotRanking.clear()
        hotCursor = 0
        _uiState.update { state ->
            state.copy(
                isInitialLoading = false,
                isRefreshing = false,
                isAppending = false,
            )
        }
    }

    fun loadPage(page: Int, param: TopicListParam, isBoardSwitch: Boolean = false) {
        if (page < 1) return

        val paramSnapshot = cloneParam(param)
        val currentOwner = accountOwnerProvider()

        if (page == 1) {
            val sourceChanged = isBoardSwitch ||
                !sameSource(currentParam, paramSnapshot) ||
                (hasCapturedAccountOwner && !Objects.equals(currentOwner, activeAccountOwner))

            activeLoadJob?.cancel()
            activeLoadJob = null
            val generation = ++requestGeneration

            currentParam = paramSnapshot
            activeAccountOwner = currentOwner
            hasCapturedAccountOwner = true
            hotRanking.clear()
            hotCursor = 0

            val clearExisting = isBoardSwitch || sourceChanged
            val isCache = paramSnapshot.loadCache
            _uiState.update { state ->
                val effectiveItems = if (clearExisting) emptyList() else state.items
                val initial = isBoardSwitch || effectiveItems.isEmpty()
                state.copy(
                    items = effectiveItems,
                    isInitialLoading = initial,
                    isRefreshing = !initial && !isCache,
                    isAppending = false,
                    failedPage = 0,
                    errorMessage = null,
                    hasNextPage = if (clearExisting) false else state.hasNextPage,
                    nextPage = if (clearExisting) 1 else state.nextPage,
                    boardName = if (clearExisting) paramSnapshot.title else state.boardName,
                    subBoards = if (clearExisting) emptyList() else state.subBoards,
                    isLocalSource = isCache,
                    localEmptyText = if (isCache) CACHE_EMPTY_TEXT else null,
                )
            }

            activeLoadJob = coroutineScope.launch {
                val result = fetchFirstPage(paramSnapshot, currentOwner)
                if (!isRequestCurrent(generation, currentOwner)) return@launch
                activeLoadJob = null
                when (result) {
                    is TopicRepoResult.Success -> applyFirstPage(paramSnapshot, result.data)
                    is TopicRepoResult.Failure -> applyFailure(page = 1, rawMessage = result.message)
                }
            }
            return
        }

        if (currentParam == null || !sameSource(currentParam, paramSnapshot)) return
        if (hasCapturedAccountOwner && !Objects.equals(currentOwner, activeAccountOwner)) return
        if (paramSnapshot.loadCache) return
        if (paramSnapshot.twentyfour == 1 && hotCursor >= hotRanking.size) return

        activeLoadJob?.cancel()
        activeLoadJob = null
        val generation = ++requestGeneration

        _uiState.update { state ->
            state.copy(
                isInitialLoading = false,
                isRefreshing = false,
                isAppending = true,
                failedPage = 0,
                errorMessage = null,
            )
        }

        activeLoadJob = coroutineScope.launch {
            val result = if (paramSnapshot.twentyfour == 1) {
                if (!isRequestCurrent(generation, currentOwner)) return@launch
                TopicRepoResult.Success(nextHotBatch())
            } else {
                fetchNetworkPage(page, paramSnapshot)
            }
            if (!isRequestCurrent(generation, currentOwner)) return@launch
            activeLoadJob = null
            when (result) {
                is TopicRepoResult.Success -> applyAppendedPage(page = page, pageInfo = result.data)
                is TopicRepoResult.Failure -> applyFailure(page = page, rawMessage = result.message)
            }
        }
    }

    fun loadNextPage() {
        val param = currentParam ?: return
        val state = _uiState.value
        if (!state.canAppend || param.loadCache) return
        if (hasCapturedAccountOwner && !Objects.equals(accountOwnerProvider(), activeAccountOwner)) return
        if (param.twentyfour == 1 && hotCursor >= hotRanking.size) return
        loadPage(page = state.nextPage, param = param, isBoardSwitch = false)
    }

    fun retryFailedPage() {
        val param = currentParam ?: return
        val state = _uiState.value
        val pageToRetry = state.failedPage
        if (pageToRetry <= 0 || state.isPageLoading) return
        if (hasCapturedAccountOwner && !Objects.equals(accountOwnerProvider(), activeAccountOwner)) return
        if (param.loadCache && pageToRetry > 1) return
        loadPage(page = pageToRetry, param = param, isBoardSwitch = false)
    }

    fun refresh() {
        val param = currentParam ?: return
        loadPage(page = 1, param = param, isBoardSwitch = false)
    }

    fun removeFavoriteTopic(info: ThreadPageInfo) {
        val expectedAccount = if (hasCapturedAccountOwner) activeAccountOwner else accountOwnerProvider()
        if (hasCapturedAccountOwner && !Objects.equals(accountOwnerProvider(), expectedAccount)) return
        val expectedSource = currentParam?.let(::cloneParam)

        coroutineScope.launch {
            val result = suspendRunCatching {
                withContext(ioDispatcher) { repository.removeFavoriteTopic(info) }
            }.getOrElse { TopicRepoResult.Failure("移出收藏失败，请检查网络后重试") }

            if (!isRemovalCurrent(expectedAccount, expectedSource)) return@launch
            handleRemovalResult(info, result)
        }
    }

    fun removeCacheTopic(info: ThreadPageInfo, owner: String?) {
        val expectedAccount = if (hasCapturedAccountOwner) activeAccountOwner else accountOwnerProvider()
        if (hasCapturedAccountOwner && !Objects.equals(accountOwnerProvider(), expectedAccount)) return
        val expectedSource = currentParam?.let(::cloneParam)

        coroutineScope.launch {
            val result = suspendRunCatching {
                withContext(ioDispatcher) { repository.removeCacheTopic(info, owner) }
            }.getOrElse { TopicRepoResult.Failure("删除失败！") }

            if (!isRemovalCurrent(expectedAccount, expectedSource)) return@launch
            handleRemovalResult(info, result)
        }
    }

    fun setLocalItems(items: List<ThreadPageInfo>, localEmptyText: String? = null) {
        activeLoadJob?.cancel()
        activeLoadJob = null
        requestGeneration++
        hotRanking.clear()
        hotCursor = 0
        currentParam = null
        activeAccountOwner = accountOwnerProvider()
        hasCapturedAccountOwner = true
        _uiState.update { state ->
            state.copy(
                items = items.toList(),
                isInitialLoading = false,
                isRefreshing = false,
                isAppending = false,
                failedPage = 0,
                errorMessage = null,
                hasNextPage = false,
                nextPage = 1,
                isLocalSource = true,
                localEmptyText = localEmptyText,
            )
        }
    }

    fun updateSubBoardTabs(
        tabs: List<BoardSubTabs.Tab>,
        selectedKey: String,
        ownerToken: String,
    ) {
        _uiState.update { state ->
            state.copy(
                subBoardTabs = tabs.toList(),
                selectedTabKey = selectedKey,
                boardOwnerToken = ownerToken,
            )
        }
    }

    fun requestScrollToTop() {
        _uiState.update { state ->
            state.copy(scrollToTopSignal = state.scrollToTopSignal + 1)
        }
    }

    private suspend fun fetchFirstPage(
        param: TopicListParam,
        accountOwner: Any?,
    ): TopicRepoResult<TopicListInfo> = suspendRunCatching {
        withContext(ioDispatcher) {
            when {
                param.loadCache -> repository.loadCache(resolveCacheOwner(accountOwner))
                param.twentyfour == 1 -> repository.loadTwentyFourList(param, HOT_FETCH_PAGES)
                else -> repository.loadTopicList(1, param)
            }
        }
    }.getOrElse { TopicRepoResult.Failure(it.message.orEmpty()) }

    private suspend fun fetchNetworkPage(
        page: Int,
        param: TopicListParam,
    ): TopicRepoResult<TopicListInfo> = suspendRunCatching {
        withContext(ioDispatcher) { repository.loadTopicList(page, param) }
    }.getOrElse { TopicRepoResult.Failure(it.message.orEmpty()) }

    private fun applyFirstPage(param: TopicListParam, rawPageInfo: TopicListInfo) {
        val pageInfo = if (param.twentyfour == 1) replaceHotRanking(rawPageInfo) else rawPageInfo
        val deduped = deduplicateItems(existing = emptyList(), incoming = pageInfo.threadPageList)
        val isCache = param.loadCache
        val hasNext = !isCache &&
            pageInfo.threadPageList.isNotEmpty() &&
            pageInfo.hasNextPage() &&
            pageInfo.hasMoreHotTopics()

        _uiState.update { state ->
            val replacedExisting = state.items.isNotEmpty()
            state.copy(
                items = deduped,
                isInitialLoading = false,
                isRefreshing = false,
                isAppending = false,
                failedPage = 0,
                errorMessage = null,
                hasNextPage = hasNext,
                nextPage = 2,
                boardName = pageInfo.name?.takeIf { it.isNotEmpty() } ?: param.title ?: state.boardName,
                subBoards = pageInfo.subBoardList.toList(),
                scrollToTopSignal = if (replacedExisting) state.scrollToTopSignal + 1 else state.scrollToTopSignal,
                page1SyncVersion = state.page1SyncVersion + 1L,
                isLocalSource = isCache,
                localEmptyText = if (isCache && deduped.isEmpty()) CACHE_EMPTY_TEXT else null,
            )
        }
    }

    private fun applyAppendedPage(page: Int, pageInfo: TopicListInfo) {
        _uiState.update { state ->
            val mergedItems = deduplicateItems(existing = state.items, incoming = pageInfo.threadPageList)
            val hasNext = pageInfo.threadPageList.isNotEmpty() &&
                pageInfo.hasNextPage() &&
                pageInfo.hasMoreHotTopics()
            state.copy(
                items = mergedItems,
                isInitialLoading = false,
                isRefreshing = false,
                isAppending = false,
                failedPage = 0,
                errorMessage = null,
                hasNextPage = hasNext,
                nextPage = page + 1,
            )
        }
    }

    private fun applyFailure(page: Int, rawMessage: String?) {
        val isCache = currentParam?.loadCache == true
        val message = rawMessage?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_ERROR_MESSAGE
        _uiState.update { state ->
            state.copy(
                isInitialLoading = false,
                isRefreshing = false,
                isAppending = false,
                failedPage = page,
                errorMessage = message,
                isLocalSource = isCache || state.isLocalSource,
                localEmptyText = if (isCache) CACHE_FAILED_TEXT else state.localEmptyText,
            )
        }
    }

    private fun handleRemovalResult(info: ThreadPageInfo, result: TopicRepoResult<String>) {
        when (result) {
            is TopicRepoResult.Success -> {
                val targetKey = ThreadPageKey.from(info)
                hotRanking.removeAll { it == info || ThreadPageKey.from(it) == targetKey }
                _uiState.update { state ->
                    state.copy(
                        items = state.items.filterNot { it == info || ThreadPageKey.from(it) == targetKey },
                    )
                }
                _events.tryEmit(TopicListEvent.Toast(result.data))
                _events.tryEmit(TopicListEvent.RemovalResult(info, success = true, message = result.data))
            }
            is TopicRepoResult.Failure -> {
                val message = result.message.orEmpty()
                _events.tryEmit(TopicListEvent.Toast(message))
                _events.tryEmit(TopicListEvent.RemovalResult(info, success = false, message = message))
            }
        }
    }

    private fun replaceHotRanking(batch: TopicListInfo): TopicListInfo {
        val cutoffBase = batch.curTime.toLong()
        val candidates = batch.threadPageList
            .filter { cutoffBase - it.postDate.toLong() <= HOT_WINDOW_SECONDS }
            .sortedByDescending { it.replies }

        val seenTids = HashSet<Int>()
        hotRanking.clear()
        for (candidate in candidates) {
            if (seenTids.add(candidate.tid)) {
                hotRanking.add(candidate)
            }
            if (hotRanking.size == HOT_LIMIT) break
        }
        hotCursor = 0

        val first = nextHotBatch()
        first.name = batch.name
        first.subBoardList.addAll(batch.subBoardList)
        first.curTime = batch.curTime
        return first
    }

    private fun nextHotBatch(): TopicListInfo {
        val end = minOf(hotCursor + HOT_PAGE_SIZE, hotRanking.size)
        val page = TopicListInfo()
        page.threadPageList = ArrayList(hotRanking.subList(hotCursor, end))
        hotCursor = end
        page.setMoreHotTopics(end < hotRanking.size)
        return page
    }

    private fun deduplicateItems(
        existing: List<ThreadPageInfo>,
        incoming: List<ThreadPageInfo>,
    ): List<ThreadPageInfo> {
        val result = ArrayList<ThreadPageInfo>(existing.size + incoming.size)
        val seenKeys = HashSet<ThreadPageKey>(existing.size + incoming.size)
        for (item in existing) {
            result.add(item)
            seenKeys.add(ThreadPageKey.from(item))
        }
        for (item in incoming) {
            if (seenKeys.add(ThreadPageKey.from(item))) {
                result.add(item)
            }
        }
        return result
    }

    private fun isRequestCurrent(generation: Long, expectedAccount: Any?): Boolean {
        return generation == requestGeneration &&
            Objects.equals(accountOwnerProvider(), expectedAccount)
    }

    private fun isRemovalCurrent(expectedAccount: Any?, expectedSource: TopicListParam?): Boolean {
        if (!Objects.equals(accountOwnerProvider(), expectedAccount)) return false
        if (hasCapturedAccountOwner && !Objects.equals(activeAccountOwner, expectedAccount)) return false
        return if (expectedSource == null) {
            currentParam == null
        } else {
            sameSource(currentParam, expectedSource)
        }
    }

    internal fun resolveCacheOwner(accountOwner: Any?): String? = when (accountOwner) {
        null -> null
        is SubBoardSubscriptionOperations.Session ->
            if (!accountOwner.selected) "guest" else ArticleAccount.owner(accountOwner.uid)
        is User -> ArticleAccount.owner(accountOwner.userId)
        is String -> accountOwner.ifBlank { null }
        else -> accountOwner.toString().ifBlank { null }
    }

    private fun cloneParam(param: TopicListParam): TopicListParam =
        param.clone() as TopicListParam

    private fun sameSource(a: TopicListParam?, b: TopicListParam?): Boolean {
        return a != null && b != null &&
            a.fid == b.fid &&
            a.stid == b.stid &&
            a.twentyfour == b.twentyfour &&
            a.authorId == b.authorId &&
            a.content == b.content &&
            a.favor == b.favor &&
            a.searchPost == b.searchPost &&
            a.recommend == b.recommend &&
            a.loadCache == b.loadCache &&
            a.key == b.key &&
            a.author == b.author &&
            a.fidGroup == b.fidGroup
    }

    companion object {
        internal const val HOT_FETCH_PAGES = 5
        internal const val HOT_LIMIT = 50
        internal const val HOT_PAGE_SIZE = 20
        private const val HOT_WINDOW_SECONDS = 86_400L
        private const val DEFAULT_ERROR_MESSAGE = "加载失败"
        internal const val CACHE_EMPTY_TEXT = "还没有缓存的帖子"
        internal const val CACHE_FAILED_TEXT = "读取本机缓存失败"
    }
}
