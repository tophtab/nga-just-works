package sp.phone.mvp.presenter

import gov.anzong.androidnga.ui.topic.TopicListEvent
import gov.anzong.androidnga.ui.topic.TopicListRepository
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
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.TopicListParam
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.coroutines.ContinuationInterceptor

/**
 * All 9 favorite/cache topic removal boundary invariants verified directly against TopicListViewModel.
 */
class TopicRemovalBoundaryTest {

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
    fun favoriteFailureDoesNotPreventLoadingTheNextPage() = runVmTest { vmScope, dispatcher ->
        val row = topic(71)
        val nextRow = topic(72)
        val requestedUrls = mutableListOf<String>()
        val pages = mapOf(
            "p1" to page(row),
            "p2" to page(nextRow),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                requestedUrls.add(url)
                if (url.contains("page=1&")) "p1" else "p2"
            },
            postForm = { "操作失败" },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "acc-1" },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
        drain()

        val favorite = favoriteParam()
        vm.loadPage(1, favorite)
        drain()

        vm.removeFavoriteTopic(row)
        drain()

        val removalResults = events.filterIsInstance<TopicListEvent.RemovalResult>()
        assertEquals(1, removalResults.size)
        assertFalse(removalResults[0].success)
        assertEquals(row, removalResults[0].info)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(0, vm.uiState.value.failedPage)
        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })
        assertTrue(vm.uiState.value.canAppend)

        vm.loadNextPage()
        drain()
        eventJob.cancel()

        assertEquals(2, requestedUrls.size)
        assertTrue(requestedUrls[1].contains("page=2&"))
        assertEquals(listOf(71, 72), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun cacheFailureDoesNotRemoveTheRowOrBecomeAPageFailure() = runVmTest { vmScope, dispatcher ->
        val tempDir = Files.createTempDirectory("topic-removal-cache-test").toFile()
        try {
            val row = topic(71) // missing cacheEntry causes removeCacheTopic to fail
            val repository = fakeRepository(
                pages = emptyMap(),
                filesDirProvider = { tempDir },
            )
            val vm = TopicListViewModel(
                repository = repository,
                ioDispatcher = dispatcher,
                accountOwnerProvider = { "acc-1" },
                externalScope = vmScope,
            )
            val events = mutableListOf<TopicListEvent>()
            val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
            drain()

            // Verify with row visible in local cache list: removal failure preserves row & page state.
            vm.setLocalItems(listOf(row))
            vm.removeCacheTopic(row, "acc-1")
            drain()

            val localResults = events.filterIsInstance<TopicListEvent.RemovalResult>()
            assertEquals(1, localResults.size)
            assertFalse(localResults[0].success)
            assertEquals("删除失败！", localResults[0].message)
            assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(0, vm.uiState.value.failedPage)

            // Verify under loadCache = true source as well: removal failure does not become a page error.
            events.clear()
            vm.loadPage(1, TopicListParam().apply { loadCache = true })
            drain()
            vm.removeCacheTopic(row, "acc-1")
            drain()
            eventJob.cancel()

            val cacheResults = events.filterIsInstance<TopicListEvent.RemovalResult>()
            assertEquals(1, cacheResults.size)
            assertFalse(cacheResults[0].success)
            assertEquals("删除失败！", cacheResults[0].message)
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(0, vm.uiState.value.failedPage)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun retryingRemovalClearsOnlyItsOwnFailure() = runVmTest { vmScope, dispatcher ->
        val row = topic(71)
        var removalAttempt = 0
        val repository = fakeRepository(
            pages = mapOf("p1" to page(row)),
            getString = { url ->
                if (url.contains("page=1&")) "p1" else throw IOException("load failed")
            },
            postForm = {
                removalAttempt++
                if (removalAttempt == 1) "操作失败" else "操作成功"
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "acc-1" },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
        drain()

        val favorite = favoriteParam()
        vm.loadPage(1, favorite)
        drain()

        // First removal fails; then page-2 append fails.
        vm.removeFavoriteTopic(row)
        drain()
        vm.loadNextPage()
        drain()
        assertEquals("load failed", vm.uiState.value.errorMessage)
        assertEquals(2, vm.uiState.value.failedPage)

        // Retrying removal succeeds, removes the row, and leaves the page-load error intact.
        vm.removeFavoriteTopic(row)
        drain()
        eventJob.cancel()

        val removalResults = events.filterIsInstance<TopicListEvent.RemovalResult>()
        assertEquals(2, removalResults.size)
        assertFalse(removalResults[0].success)
        assertTrue(removalResults[1].success)
        assertEquals(row, removalResults[1].info)
        assertTrue(vm.uiState.value.items.isEmpty())
        assertEquals("load failed", vm.uiState.value.errorMessage)
        assertEquals(2, vm.uiState.value.failedPage)
    }

    @Test
    fun oldAccountSuccessCannotRemoveTheSameTopicFromTheNewAccount() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "acc-1"
        val oldRow = topic(71)
        val newRow = topic(71)
        val oldRemovalDeferred = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = mapOf(
                "acc1" to page(oldRow),
                "acc2" to page(newRow),
            ),
            getString = { if (currentAccount == "acc-1") "acc1" else "acc2" },
            postForm = { oldRemovalDeferred.await() },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
        drain()

        val favorite = favoriteParam()
        vm.loadPage(1, favorite)
        drain()
        vm.removeFavoriteTopic(oldRow)
        drain()

        // Switch account and load the same favorite topic under the new account.
        currentAccount = "acc-2"
        vm.loadPage(1, favorite)
        drain()
        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })

        // Old account's removal succeeds late: must neither remove newRow nor emit an event.
        oldRemovalDeferred.complete("操作成功")
        drain()
        eventJob.cancel()

        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })
        assertTrue(events.filterIsInstance<TopicListEvent.RemovalResult>().isEmpty())
    }

    @Test
    fun oldAccountFailureCannotReplaceCurrentRemovalFeedback() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "acc-1"
        val oldRow = topic(71)
        val newRow = topic(71)
        val oldRemovalDeferred = CompletableDeferred<String>()
        val newRemovalDeferred = CompletableDeferred<String>()
        var postCount = 0
        val repository = fakeRepository(
            pages = mapOf(
                "acc1" to page(oldRow),
                "acc2" to page(newRow),
            ),
            getString = { if (currentAccount == "acc-1") "acc1" else "acc2" },
            postForm = {
                postCount++
                if (postCount == 1) oldRemovalDeferred.await() else newRemovalDeferred.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
        drain()

        val favorite = favoriteParam()
        vm.loadPage(1, favorite)
        drain()
        vm.removeFavoriteTopic(oldRow)
        drain()

        currentAccount = "acc-2"
        vm.loadPage(1, favorite)
        drain()
        vm.removeFavoriteTopic(newRow)
        drain()

        // Current account's removal fails with network error; then old account's removal fails later.
        newRemovalDeferred.completeExceptionally(IOException("current network error"))
        drain()
        oldRemovalDeferred.complete("操作失败")
        drain()
        eventJob.cancel()

        val removalResults = events.filterIsInstance<TopicListEvent.RemovalResult>()
        assertEquals(1, removalResults.size)
        assertFalse(removalResults[0].success)
        assertEquals("移出收藏失败，请检查网络后重试", removalResults[0].message)
    }

    @Test
    fun confirmedRemovalFromAnOldBoardCannotRemoveTheSameTopicFromTheNewBoard() = runVmTest { vmScope, dispatcher ->
        val favRow = topic(71)
        val boardRow = topic(71)
        val removalDeferred = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = mapOf(
                "favor" to page(favRow),
                "board88" to page(boardRow),
            ),
            getString = { url -> if (url.contains("favor=1&")) "favor" else "board88" },
            postForm = { removalDeferred.await() },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "acc-1" },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
        drain()

        vm.loadPage(1, favoriteParam())
        drain()
        vm.removeFavoriteTopic(favRow)
        drain()

        // Switch to another board containing the same tid while favorite removal is in flight.
        vm.switchBoard(TopicListParam().apply { fid = 88 })
        drain()
        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })

        removalDeferred.complete("操作成功")
        drain()
        eventJob.cancel()

        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })
        assertTrue(events.filterIsInstance<TopicListEvent.RemovalResult>().isEmpty())
    }

    @Test
    fun replacingTheAccountClearsUnconsumedRemovalFeedback() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "acc-1"
        val row = topic(71)
        val pendingOldRemoval = CompletableDeferred<String>()
        var postCall = 0
        val repository = fakeRepository(
            pages = mapOf(
                "acc1" to page(row),
                "acc2" to page(topic(72)),
            ),
            getString = { if (currentAccount == "acc-1") "acc1" else "acc2" },
            postForm = {
                postCall++
                if (postCall == 1) "操作失败" else pendingOldRemoval.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )

        val favorite = favoriteParam()
        vm.loadPage(1, favorite)
        drain()

        // Emit an unconsumed removal failure and also leave a second old-account removal in flight.
        vm.removeFavoriteTopic(row)
        drain()
        vm.removeFavoriteTopic(row)
        drain()

        // Switch account and reload under the new account, then attach a fresh event collector.
        currentAccount = "acc-2"
        vm.loadPage(1, favorite)
        drain()

        val newAccountEvents = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { newAccountEvents.add(it) } }
        drain()
        assertTrue("Non-replaying events must not leak old account failure", newAccountEvents.isEmpty())
        assertNull(vm.uiState.value.errorMessage)

        // Late failure from the old account must also emit nothing to the new account.
        pendingOldRemoval.complete("操作失败")
        drain()
        eventJob.cancel()

        assertTrue(newAccountEvents.isEmpty())
        assertEquals(listOf(72), vm.uiState.value.items.map { it.tid })
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun confirmationAfterAnAccountSwitchDoesNotSendARemoval() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "acc-1"
        val row = topic(71)
        var removalCalls = 0
        val repository = fakeRepository(
            pages = mapOf("p1" to page(row)),
            getString = { "p1" },
            postForm = {
                removalCalls++
                "操作成功"
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )

        vm.loadPage(1, favoriteParam())
        drain()

        // Rotate account before the user confirms removal: request must not be dispatched.
        currentAccount = "acc-2"
        vm.removeFavoriteTopic(row)
        drain()

        assertEquals(0, removalCalls)
        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun sameAccountRefreshDoesNotInvalidateAConfirmedRemoval() = runVmTest { vmScope, dispatcher ->
        val initialRow = topic(71)
        val refreshedRow = topic(71)
        var pageCall = 0
        val removalDeferred = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = mapOf(
                "initial" to page(initialRow),
                "refreshed" to page(refreshedRow),
            ),
            getString = {
                pageCall++
                if (pageCall == 1) "initial" else "refreshed"
            },
            postForm = { removalDeferred.await() },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "acc-1" },
            externalScope = vmScope,
        )
        val events = mutableListOf<TopicListEvent>()
        val eventJob = vmScope.launch { vm.events.collect { events.add(it) } }
        drain()

        val favorite = favoriteParam()
        vm.loadPage(1, favorite)
        drain()
        vm.removeFavoriteTopic(initialRow)
        drain()

        // Refresh the same source under the same account while removal is still in flight.
        vm.refresh()
        drain()
        assertEquals(listOf(71), vm.uiState.value.items.map { it.tid })

        removalDeferred.complete("操作成功")
        drain()
        eventJob.cancel()

        assertTrue(vm.uiState.value.items.isEmpty())
        val removalResults = events.filterIsInstance<TopicListEvent.RemovalResult>()
        assertEquals(1, removalResults.size)
        assertTrue(removalResults[0].success)
        assertEquals(initialRow, removalResults[0].info)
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
            errorMapper = { it.message.orEmpty() },
            bodyErrorMapper = { "解析失败" },
        )
    }

    private fun favoriteParam(): TopicListParam = TopicListParam().apply { favor = 1 }

    private fun page(vararg rows: ThreadPageInfo): TopicListInfo = TopicListInfo().apply {
        threadPageList = rows.toMutableList()
    }

    private fun topic(tid: Int): ThreadPageInfo = ThreadPageInfo().apply {
        this.tid = tid
        this.subject = "Topic $tid"
    }
}
