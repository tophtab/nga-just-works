package sp.phone.ui.adapter

import gov.anzong.androidnga.ui.topic.TopicListRepository
import gov.anzong.androidnga.ui.topic.TopicListViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.param.TopicListParam
import kotlin.coroutines.ContinuationInterceptor

/**
 * Deduplication by tid, (tid, pid), and cacheEntry, duplicate-only page handling,
 * removal/reinsertion, and append/clear boundary invariants tested directly on TopicListViewModel.
 */
class AppendableAdapterBoundaryTest {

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
    fun deduplicatesTopicsByTidWithinAndAcrossPages() = runVmTest { vmScope, dispatcher ->
        val pages = mapOf(
            "p1" to page(
                topic(tid = 1, subject = "first-1"),
                topic(tid = 2, subject = "first-2"),
                topic(tid = 1, subject = "dup-1"),
            ),
            "p2" to page(
                topic(tid = 2, subject = "dup-2"),
                topic(tid = 3, subject = "first-3"),
                topic(tid = 4, subject = "first-4"),
                topic(tid = 3, subject = "dup-3"),
            ),
        )
        val vm = createViewModel(vmScope, dispatcher, pages)

        vm.loadPage(1, board(7))
        drain()
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })
        assertEquals("first-1", vm.uiState.value.items[0].subject)

        vm.loadNextPage()
        drain()
        assertEquals(listOf(1, 2, 3, 4), vm.uiState.value.items.map { it.tid })
        assertEquals("first-2", vm.uiState.value.items[1].subject)
        assertEquals("first-3", vm.uiState.value.items[2].subject)
    }

    @Test
    fun distinguishesRepliesByTidAndPidPair() = runVmTest { vmScope, dispatcher ->
        val pages = mapOf(
            "p1" to page(
                topic(tid = 10, pid = 101),
                topic(tid = 10, pid = 102),
                topic(tid = 10, pid = 101),
            ),
            "p2" to page(
                topic(tid = 10, pid = 102),
                topic(tid = 10, pid = 103),
            ),
        )
        val vm = createViewModel(vmScope, dispatcher, pages)

        val replySearch = TopicListParam().apply {
            fid = 7
            searchPost = 1
        }
        vm.loadPage(1, replySearch)
        drain()
        assertEquals(
            listOf(10 to 101, 10 to 102),
            vm.uiState.value.items.map { it.tid to it.pid },
        )

        vm.loadNextPage()
        drain()
        assertEquals(
            listOf(10 to 101, 10 to 102, 10 to 103),
            vm.uiState.value.items.map { it.tid to it.pid },
        )
    }

    @Test
    fun distinguishesCachedTopicsByCacheEntryIdentity() = runVmTest { vmScope, dispatcher ->
        val legacy = ArticleCacheEntry(50, null, null)
        val ownedReadPhp = ArticleCacheEntry(50, "guest", "read_php-20")
        val ownedAppApi = ArticleCacheEntry(50, "guest", "app_api-20")
        val duplicateOwnedReadPhp = ArticleCacheEntry(50, "guest", "read_php-20")

        val pages = mapOf(
            "p1" to page(
                topic(tid = 50, cacheEntry = legacy),
                topic(tid = 50, cacheEntry = ownedReadPhp),
                topic(tid = 50, cacheEntry = duplicateOwnedReadPhp),
            ),
            "p2" to page(
                topic(tid = 50, cacheEntry = ownedAppApi),
                topic(tid = 50, cacheEntry = ownedReadPhp),
                topic(tid = 50, cacheEntry = null),
            ),
        )
        val vm = createViewModel(vmScope, dispatcher, pages)

        vm.loadPage(1, board(7))
        drain()
        assertEquals(2, vm.uiState.value.items.size)
        assertEquals(listOf(legacy, ownedReadPhp), vm.uiState.value.items.map { it.cacheEntry })

        vm.loadNextPage()
        drain()
        assertEquals(4, vm.uiState.value.items.size)
        assertEquals(
            listOf(legacy, ownedReadPhp, ownedAppApi, null),
            vm.uiState.value.items.map { it.cacheEntry },
        )
    }

    @Test
    fun duplicateOnlyAppendedPagePreservesItemsAndAdvancesPagination() = runVmTest { vmScope, dispatcher ->
        val pages = mapOf(
            "p1" to page(topic(tid = 1), topic(tid = 2)),
            "p2" to page(topic(tid = 1), topic(tid = 2)),
            "p3" to page(topic(tid = 3)),
            "p4" to page(),
        )
        val vm = createViewModel(vmScope, dispatcher, pages)

        vm.loadPage(1, board(7))
        drain()
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })
        assertEquals(2, vm.uiState.value.nextPage)
        assertTrue(vm.uiState.value.hasNextPage)

        // Page 2 has only duplicates: item list stays deduplicated, pagination still advances to page 3.
        vm.loadNextPage()
        drain()
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })
        assertEquals(3, vm.uiState.value.nextPage)
        assertTrue(vm.uiState.value.hasNextPage)
        assertTrue(vm.uiState.value.canAppend)

        // Page 3 appends the next unique item.
        vm.loadNextPage()
        drain()
        assertEquals(listOf(1, 2, 3), vm.uiState.value.items.map { it.tid })
        assertEquals(4, vm.uiState.value.nextPage)
        assertTrue(vm.uiState.value.hasNextPage)

        // Empty page 4 closes pagination cleanly.
        vm.loadNextPage()
        drain()
        assertEquals(listOf(1, 2, 3), vm.uiState.value.items.map { it.tid })
        assertFalse(vm.uiState.value.hasNextPage)
        assertFalse(vm.uiState.value.canAppend)
    }

    @Test
    fun deletionRemovesOnlyMatchingCacheIdentityAndAllowsReinsertion() = runVmTest { vmScope, dispatcher ->
        val entryA = ArticleCacheEntry(50, "guest", "read_php-20")
        val entryB = ArticleCacheEntry(50, "guest", "app_api-20")
        val itemA = topic(tid = 50, cacheEntry = entryA)
        val itemB = topic(tid = 50, cacheEntry = entryB)
        val pages = mapOf(
            "p1" to page(itemA, itemB),
            "p2" to page(topic(tid = 50, cacheEntry = entryA)),
        )
        val vm = createViewModel(vmScope, dispatcher, pages)

        vm.loadPage(1, TopicListParam().apply { favor = 1 })
        drain()
        assertEquals(listOf(entryA, entryB), vm.uiState.value.items.map { it.cacheEntry })

        // Removing entryA leaves entryB intact in the list.
        vm.removeFavoriteTopic(itemA)
        drain()
        assertEquals(listOf(entryB), vm.uiState.value.items.map { it.cacheEntry })

        // Appending entryA later reinserts only the previously removed identity.
        vm.loadNextPage()
        drain()
        assertEquals(listOf(entryB, entryA), vm.uiState.value.items.map { it.cacheEntry })
    }

    @Test
    fun boardSwitchClearsItemsWhileSameBoardRefreshRetainsUntilReplacement() = runVmTest { vmScope, dispatcher ->
        val refreshDeferred = CompletableDeferred<String>()
        val switchDeferred = CompletableDeferred<String>()
        var board7Calls = 0
        val pages = mapOf(
            "b7-initial" to page(topic(tid = 1), topic(tid = 2)),
            "b7-refresh" to page(topic(tid = 20), topic(tid = 21)),
            "b8-initial" to page(topic(tid = 30)),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                if (url.contains("fid=7&")) {
                    board7Calls++
                    if (board7Calls == 1) "b7-initial" else refreshDeferred.await()
                } else {
                    switchDeferred.await()
                }
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, board(7))
        drain()
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })

        // Same-board refresh retains existing rows while refreshing.
        vm.refresh()
        drain()
        assertTrue(vm.uiState.value.isRefreshing)
        assertFalse(vm.uiState.value.isInitialLoading)
        assertEquals(listOf(1, 2), vm.uiState.value.items.map { it.tid })

        refreshDeferred.complete("b7-refresh")
        drain()
        assertEquals(listOf(20, 21), vm.uiState.value.items.map { it.tid })
        assertFalse(vm.uiState.value.isPageLoading)

        // Switching to another board immediately clears existing rows.
        vm.switchBoard(board(8))
        drain()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertTrue(vm.uiState.value.isInitialLoading)
        assertFalse(vm.uiState.value.isRefreshing)
        assertFalse(vm.uiState.value.hasNextPage)

        switchDeferred.complete("b8-initial")
        drain()
        assertEquals(listOf(30), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun thousandRowsPlusTwentyDeduplicatesCleanly() = runVmTest { vmScope, dispatcher ->
        val firstThousand = (1..1000).map { topic(tid = it) }
        val nextTwenty = (991..1010).map { topic(tid = it) }
        val pages = mapOf(
            "p1" to TopicListInfo().apply { threadPageList = firstThousand.toMutableList() },
            "p2" to TopicListInfo().apply { threadPageList = nextTwenty.toMutableList() },
        )
        val vm = createViewModel(vmScope, dispatcher, pages)

        vm.loadPage(1, board(7))
        drain()
        assertEquals(1000, vm.uiState.value.items.size)

        vm.loadNextPage()
        drain()
        assertEquals(1010, vm.uiState.value.items.size)
        assertEquals(1, vm.uiState.value.items.first().tid)
        assertEquals(1010, vm.uiState.value.items.last().tid)
    }

    private fun createViewModel(
        vmScope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        pages: Map<String, TopicListInfo>,
    ): TopicListViewModel {
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                val pageNum = Regex("page=(\\d+)").find(url)!!.groupValues[1]
                "p$pageNum"
            },
        )
        return TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "user-1" },
            externalScope = vmScope,
        )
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
            postForm = { "操作成功" },
            convertFactory = fakeFactory,
            errorMapper = { it.message.orEmpty() },
            bodyErrorMapper = { "解析失败" },
        )
    }

    private fun board(fid: Int): TopicListParam = TopicListParam().apply { this.fid = fid }

    private fun page(vararg rows: ThreadPageInfo): TopicListInfo = TopicListInfo().apply {
        threadPageList = rows.toMutableList()
    }

    private fun topic(
        tid: Int,
        pid: Int = 0,
        subject: String = "Topic $tid",
        cacheEntry: ArticleCacheEntry? = null,
    ): ThreadPageInfo = ThreadPageInfo().apply {
        this.tid = tid
        this.pid = pid
        this.subject = subject
        this.cacheEntry = cacheEntry
    }
}
