package sp.phone.mvp.presenter

import gov.anzong.androidnga.ui.topic.TopicListRepository
import gov.anzong.androidnga.ui.topic.TopicListUiState
import gov.anzong.androidnga.ui.topic.TopicListViewModel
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
import java.io.IOException
import kotlin.coroutines.ContinuationInterceptor

/**
 * Request lifecycle, 24h hot topic atomic ranking & local pagination, single-flight/cancel on refresh,
 * and error handling verified directly against TopicListViewModel.
 */
class TopicListPresenterRequestTest {

    private suspend fun drain() {
        repeat(16) { yield() }
    }

    private fun runVmTest(
        block: suspend CoroutineScope.(CoroutineScope, CoroutineDispatcher) -> Unit,
    ) = runBlocking {
        val dispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
        val vmScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(vmScope, dispatcher)
        } finally {
            vmScope.cancel()
        }
    }

    @Test
    fun firstPageLoadPopulatesItemsMetadataAndNextPageCursor() = runVmTest { vmScope, dispatcher ->
        val requestedUrls = mutableListOf<String>()
        val pages = mapOf(
            "p1" to topicListInfo(
                name = "艾泽拉斯议事厅",
                items = listOf(topic(101), topic(102)),
                subBoards = listOf(SubBoard().apply { fid = 8; name = "子版块" }),
            ),
        )
        val repository = fakeRepository(
            pages = pages,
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

        vm.loadPage(1, board(8))
        drain()

        assertEquals(1, requestedUrls.size)
        assertTrue(requestedUrls[0].contains("fid=8&"))
        assertTrue(requestedUrls[0].contains("page=1&"))
        val state = vm.uiState.value
        assertEquals(listOf(101, 102), state.items.map { it.tid })
        assertEquals("艾泽拉斯议事厅", state.boardName)
        assertEquals(1, state.subBoards.size)
        assertTrue(state.hasNextPage)
        assertEquals(2, state.nextPage)
        assertFalse(state.isPageLoading)
        assertEquals(0, state.failedPage)
        assertNull(state.errorMessage)
    }

    @Test
    fun inFlightRequestBlocksAppendAndRefreshCancelsSupersededJob() = runVmTest { vmScope, dispatcher ->
        val deferreds = mutableListOf<CompletableDeferred<String>>()
        val pages = mapOf(
            "stale" to topicListInfo(items = listOf(topic(999))),
            "fresh" to topicListInfo(items = listOf(topic(200))),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = {
                val deferred = CompletableDeferred<String>()
                deferreds.add(deferred)
                deferred.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        val param = board(8)
        vm.loadPage(1, param)
        drain()
        assertEquals(1, deferreds.size)
        assertTrue(vm.uiState.value.isInitialLoading)
        assertFalse(vm.uiState.value.canAppend)

        // While page 1 is in flight, loadNextPage and retryFailedPage must not start extra requests.
        vm.loadNextPage()
        vm.retryFailedPage()
        drain()
        assertEquals(1, deferreds.size)

        // Triggering refresh cancels the previous load job and starts a single replacement request.
        vm.refresh()
        drain()
        assertEquals(2, deferreds.size)

        // Completing the superseded request cannot publish stale items.
        deferreds[0].complete("stale")
        drain()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertTrue(vm.uiState.value.isInitialLoading)

        deferreds[1].complete("fresh")
        drain()
        assertEquals(listOf(200), vm.uiState.value.items.map { it.tid })
        assertFalse(vm.uiState.value.isPageLoading)
    }

    @Test
    fun newOrdinaryAttemptClearsRetainedFailureBeforeBusyState() = runVmTest { vmScope, dispatcher ->
        var attempt = 0
        val secondAttempt = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = mapOf("ok" to topicListInfo(items = listOf(topic(10)))),
            getString = {
                attempt++
                if (attempt == 1) throw IOException("first failure")
                secondAttempt.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        val param = board(8)
        vm.loadPage(1, param)
        drain()
        assertEquals("first failure", vm.uiState.value.errorMessage)
        assertEquals(1, vm.uiState.value.failedPage)

        val observedStates = mutableListOf<TopicListUiState>()
        val collectJob = vmScope.launch { vm.uiState.collect { observedStates.add(it) } }
        drain()
        observedStates.clear()

        vm.loadPage(1, param)
        drain()

        assertTrue(
            "Loading state must never coincide with a retained prior failure",
            observedStates.none { it.isPageLoading && it.errorMessage != null },
        )
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(0, vm.uiState.value.failedPage)
        assertTrue(vm.uiState.value.isInitialLoading)

        secondAttempt.complete("ok")
        drain()
        collectJob.cancel()

        assertNull(vm.uiState.value.errorMessage)
        assertEquals(0, vm.uiState.value.failedPage)
        assertEquals(listOf(10), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun twentyFourHotTopicsFetchFivePagesAtomicallyAndPaginateLocally() = runVmTest { vmScope, dispatcher ->
        val now = 2_000_000
        val requestedUrls = mutableListOf<String>()
        val pages = LinkedHashMap<String, TopicListInfo>()
        for (pageIndex in 1..TopicListViewModel.HOT_FETCH_PAGES) {
            val base = (pageIndex - 1) * 6
            val batch = mutableListOf<ThreadPageInfo>()
            for (offset in 1..6) {
                val id = base + offset
                batch.add(topic(tid = id, replies = id * 10, postDate = now - 600))
            }
            // Add an expired topic (> 24h) and a cross-page duplicate to verify filtering & dedup.
            batch.add(topic(tid = 900 + pageIndex, replies = 99999, postDate = now - 100_000))
            if (pageIndex > 1) {
                batch.add(topic(tid = 1, replies = 10, postDate = now - 600))
            }
            pages["hot-$pageIndex"] = topicListInfo(
                name = "24小时热帖",
                items = batch,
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

        val hotParam = TopicListParam().apply {
            fid = 7
            twentyfour = 1
        }
        vm.loadPage(1, hotParam)
        drain()

        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, requestedUrls.size)
        val firstState = vm.uiState.value
        assertEquals(TopicListViewModel.HOT_PAGE_SIZE, firstState.items.size)
        assertEquals(30, firstState.items.first().tid)
        assertEquals(11, firstState.items.last().tid)
        assertTrue(firstState.items.none { it.tid >= 900 })
        assertTrue(firstState.hasNextPage)
        assertTrue(firstState.canAppend)

        // Second page slices locally from the ranked buffer with zero network traffic.
        vm.loadNextPage()
        drain()
        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, requestedUrls.size)
        val secondState = vm.uiState.value
        assertEquals(30, secondState.items.size)
        assertEquals(1, secondState.items.last().tid)
        assertEquals(30, secondState.items.map { it.tid }.toSet().size)
        assertFalse(secondState.hasNextPage)
        assertFalse(secondState.canAppend)

        // Exhausted local ranking ignores additional loadNextPage requests.
        vm.loadNextPage()
        drain()
        assertEquals(TopicListViewModel.HOT_FETCH_PAGES, requestedUrls.size)
    }

    @Test
    fun twentyFourHotTopicsMidBatchFailureDoesNotPublishPartialRanking() = runVmTest { vmScope, dispatcher ->
        val now = 2_000_000
        var failPageThree = false
        val requestedUrls = mutableListOf<String>()
        val pages = LinkedHashMap<String, TopicListInfo>()
        for (pageIndex in 1..TopicListViewModel.HOT_FETCH_PAGES) {
            pages["hot-$pageIndex"] = topicListInfo(
                name = "热帖",
                items = listOf(topic(tid = pageIndex, replies = pageIndex * 10, postDate = now - 100)),
                curTime = now,
            )
        }
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                requestedUrls.add(url)
                val pageNum = Regex("page=(\\d+)").find(url)!!.groupValues[1].toInt()
                if (failPageThree && pageNum == 3) throw IOException("page 3 timeout")
                "hot-$pageNum"
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        val hotParam = TopicListParam().apply {
            fid = 7
            twentyfour = 1
        }
        vm.loadPage(1, hotParam)
        drain()
        val initialTids = vm.uiState.value.items.map { it.tid }
        assertEquals(listOf(5, 4, 3, 2, 1), initialTids)

        requestedUrls.clear()
        failPageThree = true
        vm.refresh()
        drain()

        // Stops at page 3, reports failure, and retains the previous complete ranking instead of a partial one.
        assertEquals(3, requestedUrls.size)
        assertEquals(1, vm.uiState.value.failedPage)
        assertEquals("page 3 timeout", vm.uiState.value.errorMessage)
        assertEquals(initialTids, vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun blankErrorMessageFallsBackToDefaultErrorText() = runVmTest { vmScope, dispatcher ->
        val repository = fakeRepository(
            pages = emptyMap(),
            getString = { throw IOException("   ") },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, board(8))
        drain()

        assertEquals("加载失败", vm.uiState.value.errorMessage)
        assertEquals(1, vm.uiState.value.failedPage)
        assertFalse(vm.uiState.value.isPageLoading)
    }

    private fun fakeRepository(
        pages: Map<String, TopicListInfo>,
        getString: suspend (String) -> String,
    ): TopicListRepository {
        val fakeFactory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo? = pages[js]
        }
        return TopicListRepository(
            domainProvider = { "https://nga.test" },
            getString = getString,
            convertFactory = fakeFactory,
            errorMapper = { it.message.orEmpty() },
            bodyErrorMapper = { "" },
        )
    }

    private fun board(fid: Int): TopicListParam = TopicListParam().apply { this.fid = fid }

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

    private fun topic(
        tid: Int,
        replies: Int = 0,
        postDate: Int = 0,
    ): ThreadPageInfo = ThreadPageInfo().apply {
        this.tid = tid
        this.replies = replies
        this.postDate = postDate
        this.subject = "Topic $tid"
    }
}
