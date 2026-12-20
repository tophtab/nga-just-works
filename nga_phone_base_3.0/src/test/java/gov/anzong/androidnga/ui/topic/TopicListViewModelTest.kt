package gov.anzong.androidnga.ui.topic

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.TopicListParam
import sp.phone.ui.fragment.BoardSubTabs
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.coroutines.ContinuationInterceptor

class TopicListViewModelTest {

    private suspend fun drain() {
        repeat(16) { yield() }
    }

    private fun runVmTest(block: suspend CoroutineScope.(CoroutineScope, CoroutineDispatcher) -> Unit) = runBlocking {
        val dispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
        val vmScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(vmScope, dispatcher)
        } finally {
            vmScope.cancel()
        }
    }

    @Test
    fun loadFirstPage_appendNextPage_deduplicatesByThreadKey() = runVmTest { vmScope, dispatcher ->
        val pages = mapOf(
            "p1" to topicListInfo(
                name = "艾泽拉斯议事厅",
                items = listOf(thread(tid = 101), thread(tid = 102), thread(tid = 101)),
                subBoards = listOf(SubBoard().apply { fid = 7; name = "子版" }),
            ),
            "p2" to topicListInfo(
                name = "艾泽拉斯议事厅",
                items = listOf(thread(tid = 102), thread(tid = 103), thread(tid = 104)),
            ),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url -> if (url.contains("page=1&")) "p1" else "p2" },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )
        val param = TopicListParam().apply { fid = 7; title = "默认标题" }

        vm.loadPage(1, param)
        assertTrue(vm.uiState.value.isInitialLoading)
        assertFalse(vm.uiState.value.isRefreshing)

        drain()
        val afterFirst = vm.uiState.value
        assertFalse(afterFirst.isPageLoading)
        assertEquals(listOf(101, 102), afterFirst.items.map { it.tid })
        assertEquals("艾泽拉斯议事厅", afterFirst.boardName)
        assertEquals(1, afterFirst.subBoards.size)
        assertTrue(afterFirst.hasNextPage)
        assertEquals(2, afterFirst.nextPage)
        assertTrue(afterFirst.canAppend)

        vm.loadNextPage()
        assertTrue(vm.uiState.value.isAppending)
        assertFalse(vm.uiState.value.canAppend)

        drain()
        val afterSecond = vm.uiState.value
        assertFalse(afterSecond.isPageLoading)
        assertEquals(listOf(101, 102, 103, 104), afterSecond.items.map { it.tid })
        assertEquals(3, afterSecond.nextPage)
        assertEquals(0, afterSecond.failedPage)
        assertNull(afterSecond.errorMessage)
    }

    @Test
    fun replySearch_deduplicatesByTidAndPid() = runVmTest { vmScope, dispatcher ->
        val pages = mapOf(
            "p1" to topicListInfo(
                items = listOf(thread(tid = 200, pid = 1), thread(tid = 200, pid = 2)),
            ),
            "p2" to topicListInfo(
                items = listOf(thread(tid = 200, pid = 2), thread(tid = 200, pid = 3)),
            ),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url -> if (url.contains("page=1&")) "p1" else "p2" },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )
        val param = TopicListParam().apply { authorId = 42; searchPost = 1 }

        vm.loadPage(1, param)
        drain()
        vm.loadNextPage()
        drain()

        assertEquals(
            listOf(200 to 1, 200 to 2, 200 to 3),
            vm.uiState.value.items.map { it.tid to it.pid },
        )
    }

    @Test
    fun boardSwitch_fencesStaleResponseAndStaleError() = runVmTest { vmScope, dispatcher ->
        val boardAResponse = CompletableDeferred<String>()
        val boardAError = CompletableDeferred<String>()
        var requestCountA = 0

        val pages = mapOf(
            "boardA" to topicListInfo(name = "Board A", items = listOf(thread(tid = 1))),
            "boardB" to topicListInfo(name = "Board B", items = listOf(thread(tid = 2))),
            "boardC" to topicListInfo(name = "Board C", items = listOf(thread(tid = 3))),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                when {
                    url.contains("fid=1&") -> {
                        requestCountA++
                        if (requestCountA == 1) boardAResponse.await() else boardAError.await()
                    }
                    url.contains("fid=2&") -> "boardB"
                    else -> "boardC"
                }
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        val boardA = TopicListParam().apply { fid = 1; title = "Board A" }
        val boardB = TopicListParam().apply { fid = 2; title = "Board B" }
        val boardC = TopicListParam().apply { fid = 3; title = "Board C" }

        // Start board A (suspends), then switch to board B.
        vm.loadPage(1, boardA)
        drain()
        vm.switchBoard(boardB)
        assertTrue(vm.uiState.value.items.isEmpty())
        assertTrue(vm.uiState.value.isInitialLoading)

        drain()
        assertEquals(listOf(2), vm.uiState.value.items.map { it.tid })
        assertEquals("Board B", vm.uiState.value.boardName)

        // Late completion of board A must be ignored.
        boardAResponse.complete("boardA")
        drain()
        assertEquals(listOf(2), vm.uiState.value.items.map { it.tid })
        assertEquals("Board B", vm.uiState.value.boardName)
        assertNull(vm.uiState.value.errorMessage)

        // Start board A again (will fail late), switch to board C immediately.
        vm.switchBoard(boardA)
        drain()
        assertTrue(vm.uiState.value.items.isEmpty())
        vm.switchBoard(boardC)
        drain()
        assertEquals(listOf(3), vm.uiState.value.items.map { it.tid })

        boardAError.completeExceptionally(IOException("stale board A failure"))
        drain()
        assertEquals(listOf(3), vm.uiState.value.items.map { it.tid })
        assertEquals(0, vm.uiState.value.failedPage)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun accountSwitch_fencesStaleResponse() = runVmTest { vmScope, dispatcher ->
        var currentOwner: Any? = "account-1"
        val pending = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = mapOf("p1" to topicListInfo(items = listOf(thread(tid = 99)))),
            getString = { pending.await() },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentOwner },
            externalScope = vmScope,
        )

        vm.loadPage(1, TopicListParam().apply { fid = 10 })
        drain()
        // Switch active account while request is in flight.
        currentOwner = "account-2"
        pending.complete("p1")
        drain()

        assertTrue(vm.uiState.value.items.isEmpty())
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun appendFailure_retainsExistingItems_andRetryRecovers() = runVmTest { vmScope, dispatcher ->
        var failPage2 = true
        val pages = mapOf(
            "p1" to topicListInfo(items = listOf(thread(tid = 10), thread(tid = 11))),
            "p2" to topicListInfo(items = listOf(thread(tid = 12), thread(tid = 13))),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                if (url.contains("page=1&")) {
                    "p1"
                } else {
                    if (failPage2) throw IOException("timeout on page 2")
                    "p2"
                }
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, TopicListParam().apply { fid = 7 })
        drain()
        assertEquals(listOf(10, 11), vm.uiState.value.items.map { it.tid })

        vm.loadNextPage()
        drain()
        val failed = vm.uiState.value
        assertEquals(listOf(10, 11), failed.items.map { it.tid })
        assertEquals(2, failed.failedPage)
        assertEquals("timeout on page 2", failed.errorMessage)
        assertFalse(failed.isPageLoading)
        assertFalse(failed.canAppend)

        failPage2 = false
        vm.retryFailedPage()
        assertTrue(vm.uiState.value.isAppending)
        assertEquals(0, vm.uiState.value.failedPage)

        drain()
        val recovered = vm.uiState.value
        assertEquals(listOf(10, 11, 12, 13), recovered.items.map { it.tid })
        assertEquals(0, recovered.failedPage)
        assertNull(recovered.errorMessage)
        assertEquals(3, recovered.nextPage)
        assertTrue(recovered.canAppend)
    }

    @Test
    fun favoriteSinglePage_stopsAppendingWithoutRequestingPageTwo() = runVmTest { vmScope, dispatcher ->
        val requestedUrls = mutableListOf<String>()
        val singlePage = topicListInfo(items = listOf(thread(tid = 801), thread(tid = 802))).apply {
            setHasNextPage(false)
        }
        val repository = fakeRepository(
            pages = mapOf("p1" to singlePage),
            getString = { url ->
                requestedUrls.add(url)
                "p1"
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, TopicListParam().apply { favor = 1 })
        drain()

        val state = vm.uiState.value
        assertEquals(listOf(801, 802), state.items.map { it.tid })
        assertFalse(state.hasNextPage)
        assertFalse(state.canAppend)
        assertEquals(0, state.failedPage)
        assertNull(state.errorMessage)

        vm.loadNextPage()
        drain()
        assertEquals(1, requestedUrls.size)
    }

    @Test
    fun favoriteAppend_reachesNoMorePagesResponseWithoutAppendFailure() = runVmTest { vmScope, dispatcher ->
        val converter = object : TopicConvertFactory() {
            override fun filter(data: TopicListInfo) = Unit
            override fun sort(listInfo: TopicListInfo) = Unit
            override fun shouldFilterSubBoard(): Boolean = false
        }
        val repository = TopicListRepository(
            domainProvider = { "https://nga.test" },
            getString = { url ->
                if (url.contains("page=1&")) {
                    """{"data":{"__T":{"0":{"tid":901,"author":"甲","authorid":"1","subject":"收藏一"}}}}"""
                } else {
                    """window.script_muti_get_var_store={"data":{"__MESSAGE":{"0":"提示信息","1":"无此页"}}};"""
                }
            },
            convertFactory = converter,
            errorMapper = { it.message ?: "网络错误" },
            bodyErrorMapper = { "已加载到最后一页" },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, TopicListParam().apply { favor = 1 })
        drain()
        assertEquals(listOf(901), vm.uiState.value.items.map { it.tid })
        assertTrue(vm.uiState.value.hasNextPage)

        vm.loadNextPage()
        drain()

        val state = vm.uiState.value
        assertEquals(listOf(901), state.items.map { it.tid })
        assertFalse(state.hasNextPage)
        assertFalse(state.canAppend)
        assertFalse(state.isPageLoading)
        assertEquals(0, state.failedPage)
        assertNull(state.errorMessage)
    }

    @Test
    fun removeFavoriteTopic_removesOnlyOnSuccess_andKeepsOnFailure() = runVmTest { vmScope, dispatcher ->
        var shouldSucceed = false
        val item1 = thread(tid = 501)
        val item2 = thread(tid = 502)
        val repository = fakeRepository(
            pages = mapOf("p1" to topicListInfo(items = listOf(item1, item2))),
            getString = { "p1" },
            postForm = { if (shouldSucceed) "操作成功" else "操作失败" },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val collectJob = vmScope.launch {
            vm.events.collect { events.add(it) }
        }
        drain()

        vm.loadPage(1, TopicListParam().apply { favor = 1 })
        drain()
        assertEquals(listOf(501, 502), vm.uiState.value.items.map { it.tid })

        // Failure case: item must stay and page error channel stays untouched.
        vm.removeFavoriteTopic(item1)
        drain()
        assertEquals(listOf(501, 502), vm.uiState.value.items.map { it.tid })
        assertEquals(0, vm.uiState.value.failedPage)
        assertNull(vm.uiState.value.errorMessage)
        assertTrue(events.any { it is TopicListEvent.RemovalResult && it.info == item1 && !it.success })
        assertTrue(events.any { it is TopicListEvent.Toast && it.message == "操作失败!" })

        // Success case: item is removed and success event + toast are emitted.
        events.clear()
        shouldSucceed = true
        vm.removeFavoriteTopic(item1)
        drain()
        assertEquals(listOf(502), vm.uiState.value.items.map { it.tid })
        assertTrue(events.any { it is TopicListEvent.RemovalResult && it.info == item1 && it.success })
        assertTrue(events.any { it is TopicListEvent.Toast && it.message == "操作成功！" })

        collectJob.cancel()
    }

    @Test
    fun loadTwentyFourList_fetchesFivePages_ranksAndPaginatesLocally() = runVmTest { vmScope, dispatcher ->
        val now = 200_000
        val requestedUrls = mutableListOf<String>()
        val pages = mutableMapOf<String, TopicListInfo>()
        for (page in 1..TopicListViewModel.HOT_FETCH_PAGES) {
            val items = (1..6).map { idx ->
                val id = (page - 1) * 6 + idx
                thread(
                    tid = id,
                    replies = id * 10,
                    postDate = now - 3600,
                )
            } + listOf(
                // Duplicate tid with lower reply count (must be deduped by tid keeping highest).
                thread(tid = 30, replies = 1, postDate = now - 3600),
                // Expired topic older than 24h (must be filtered out).
                thread(tid = 900 + page, replies = 9999, postDate = now - 90_000),
            )
            pages["hot-$page"] = topicListInfo(
                name = "24小时热帖",
                items = items,
                curTime = now,
            )
        }
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                requestedUrls.add(url)
                val pageNum = Regex("page=(\\d+)").find(url)!!.groupValues[1]
                "hot-$pageNum"
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        val param = TopicListParam().apply { fid = 7; twentyfour = 1 }
        vm.loadPage(1, param)
        drain()

        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, requestedUrls.size)
        val firstState = vm.uiState.value
        assertEquals(20, firstState.items.size)
        assertEquals(30, firstState.items.first().tid)
        assertEquals(11, firstState.items.last().tid)
        assertTrue(firstState.hasNextPage)
        assertTrue(firstState.items.none { it.tid >= 900 })

        // Second page comes from local hot ranking without new network requests.
        vm.loadNextPage()
        drain()
        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, requestedUrls.size)
        val secondState = vm.uiState.value
        assertEquals(30, secondState.items.size)
        assertEquals(1, secondState.items.last().tid)
        assertFalse(secondState.hasNextPage)
        assertFalse(secondState.canAppend)
    }

    @Test
    fun loadCache_andLocalHelpers_updateUiStateProperly() = runVmTest { vmScope, dispatcher ->
        val tempDir: File = Files.createTempDirectory("topic-vm-cache-test").toFile()
        try {
            var cacheInvoked = false
            val repository = fakeRepository(
                pages = emptyMap(),
                filesDirProvider = {
                    cacheInvoked = true
                    tempDir
                },
            )
            val vm = TopicListViewModel(
                repository = repository,
                ioDispatcher = dispatcher,
                accountOwnerProvider = { "user-cache" },
                externalScope = vmScope,
            )

            vm.loadPage(1, TopicListParam().apply { loadCache = true; title = "离线缓存" })
            drain()

            assertTrue(cacheInvoked)
            val cacheState = vm.uiState.value
            assertFalse(cacheState.isPageLoading)
            assertFalse(cacheState.hasNextPage)
            assertEquals(0, cacheState.failedPage)
            assertNull(cacheState.errorMessage)
            assertEquals("离线缓存", cacheState.boardName)

            val historyItems = listOf(thread(tid = 701), thread(tid = 702))
            vm.setLocalItems(historyItems, localEmptyText = "暂无历史记录")
            val localState = vm.uiState.value
            assertTrue(localState.isLocalSource)
            assertEquals("暂无历史记录", localState.localEmptyText)
            assertEquals(listOf(701, 702), localState.items.map { it.tid })
            assertFalse(localState.hasNextPage)

            val tabs = listOf(BoardSubTabs.Tab("fid=7", "主页", 7, 0, null))
            vm.updateSubBoardTabs(tabs, selectedKey = "fid=7", ownerToken = "owner-7")
            assertEquals(tabs, vm.uiState.value.subBoardTabs)
            assertEquals("fid=7", vm.uiState.value.selectedTabKey)
            assertEquals("owner-7", vm.uiState.value.boardOwnerToken)

            assertEquals(0, vm.uiState.value.scrollToTopSignal)
            vm.requestScrollToTop()
            assertEquals(1, vm.uiState.value.scrollToTopSignal)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun fakeRepository(
        pages: Map<String, TopicListInfo>,
        getString: suspend (String) -> String = { "" },
        postForm: suspend (Map<String, String>) -> String = { "操作成功" },
        filesDirProvider: () -> File = { File(".") },
    ): TopicListRepository {
        val fakeFactory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo? = pages[js]
        }
        return TopicListRepository(
            domainProvider = { "https://nga.test" },
            getString = getString,
            postForm = postForm,
            filesDirProvider = filesDirProvider,
            convertFactory = fakeFactory,
            errorMapper = { it.message ?: "网络错误" },
            bodyErrorMapper = { "解析失败" },
        )
    }

    private fun topicListInfo(
        name: String? = null,
        items: List<ThreadPageInfo>,
        subBoards: List<SubBoard> = emptyList(),
        curTime: Int = 0,
    ): TopicListInfo = TopicListInfo().apply {
        this.name = name
        this.curTime = curTime
        this.threadPageList = items.toMutableList()
        this.subBoardList.addAll(subBoards)
    }

    private fun thread(
        tid: Int,
        pid: Int = 0,
        replies: Int = 0,
        postDate: Int = 0,
    ): ThreadPageInfo = ThreadPageInfo().apply {
        this.tid = tid
        this.pid = pid
        this.replies = replies
        this.postDate = postDate
        this.subject = "Topic $tid"
    }
}
