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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.TopicListParam
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.coroutines.ContinuationInterceptor

/**
 * Board-switch error suppression, failed-page retry recovery, account-switch fencing,
 * and TopicListBaseFragment host contract verified directly against TopicListViewModel.
 */
class BoardErrorReplayTest {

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
    fun accountChangeReplacesPendingAppendAndIgnoresLateReceipts() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "account-1"
        val pendingPages = ArrayDeque<CompletableDeferred<String>>()
        val requestedUrls = mutableListOf<String>()
        val pages = mapOf(
            "acc1-p1" to page(topic(1)),
            "acc1-p2" to page(topic(2)),
            "acc2-p1" to page(topic(3)),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                requestedUrls.add(url)
                val deferred = CompletableDeferred<String>()
                pendingPages.addLast(deferred)
                deferred.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )

        val home = board(8)
        vm.loadPage(1, home)
        drain()
        assertEquals(1, requestedUrls.size)
        pendingPages.removeFirst().complete("acc1-p1")
        drain()
        assertEquals(listOf(1), vm.uiState.value.items.map { it.tid })

        // Start page 2 append under account-1, then rotate to account-2 before it completes.
        vm.loadNextPage()
        drain()
        assertEquals(2, requestedUrls.size)
        assertTrue(vm.uiState.value.isAppending)
        val retiredAppend = pendingPages.removeFirst()

        currentAccount = "account-2"
        // Reloading page 1 for the new account must clear previous items and supersede the old append.
        vm.loadPage(1, home)
        drain()
        assertEquals(3, requestedUrls.size)
        assertTrue(requestedUrls[2].contains("page=1&"))
        assertTrue(vm.uiState.value.items.isEmpty())
        assertFalse(vm.uiState.value.isAppending)
        assertTrue(vm.uiState.value.isInitialLoading)
        val freshPage1 = pendingPages.removeFirst()

        // Late failure from the retired account cannot pollute the new account's state.
        retiredAppend.completeExceptionally(IOException("retired account"))
        drain()
        assertTrue(vm.uiState.value.isInitialLoading)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(0, vm.uiState.value.failedPage)

        freshPage1.complete("acc2-p1")
        drain()
        assertEquals(listOf(3), vm.uiState.value.items.map { it.tid })
        assertFalse(vm.uiState.value.isPageLoading)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun lateSuccessAfterAccountSwitchWithoutReloadIsFencedOut() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "account-1"
        val page2Deferred = CompletableDeferred<String>()
        val pages = mapOf(
            "p1" to page(topic(1)),
            "p2" to page(topic(2)),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                if (url.contains("page=1&")) "p1" else page2Deferred.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )

        val home = board(8)
        vm.loadPage(1, home)
        drain()
        vm.loadNextPage()
        drain()
        assertTrue(vm.uiState.value.isAppending)

        currentAccount = "account-2"
        page2Deferred.complete("p2")
        drain()

        // Late page-2 receipt from account-1 must not be appended after switching to account-2.
        assertEquals(listOf(1), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun switchingAccountCannotRetryPreviousFailure() = runVmTest { vmScope, dispatcher ->
        var currentAccount = "account-1"
        val requestedUrls = mutableListOf<String>()
        val pages = mapOf(
            "acc1-p1" to page(topic(1)),
            "acc2-p1" to page(topic(10)),
        )
        val repository = fakeRepository(
            pages = pages,
            getString = { url ->
                requestedUrls.add(url)
                when {
                    url.contains("page=2&") -> throw IOException("append failed")
                    currentAccount == "account-1" -> "acc1-p1"
                    else -> "acc2-p1"
                }
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { currentAccount },
            externalScope = vmScope,
        )

        val home = board(8)
        vm.loadPage(1, home)
        drain()
        vm.loadNextPage()
        drain()
        assertEquals(2, requestedUrls.size)
        assertEquals(2, vm.uiState.value.failedPage)
        assertEquals("append failed", vm.uiState.value.errorMessage)

        currentAccount = "account-2"
        // Retrying or appending under the new account must be blocked before a fresh page-1 load.
        vm.retryFailedPage()
        vm.loadNextPage()
        drain()
        assertEquals(2, requestedUrls.size)

        // Loading page 1 for the new account clears the prior failure and fetches page 1.
        vm.loadPage(1, home)
        drain()
        assertEquals(3, requestedUrls.size)
        assertTrue(requestedUrls[2].contains("page=1&"))
        assertEquals(0, vm.uiState.value.failedPage)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(listOf(10), vm.uiState.value.items.map { it.tid })
    }

    @Test
    fun retryAndObserverRecreationDoNotReplayPreviousFailure() = runVmTest { vmScope, dispatcher ->
        var attempt = 0
        val retryDeferred = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = mapOf("ok" to page(topic(101))),
            getString = {
                attempt++
                if (attempt == 1) throw IOException("home failure")
                retryDeferred.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "account-1" },
            externalScope = vmScope,
        )

        val home = board(8)
        vm.loadPage(1, home)
        drain()
        assertEquals("home failure", vm.uiState.value.errorMessage)
        assertEquals(1, vm.uiState.value.failedPage)

        vm.retryFailedPage()
        drain()
        assertEquals(0, vm.uiState.value.failedPage)
        assertNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.isInitialLoading)

        // Simulate view recreation by attaching a fresh collector while the retry is in flight.
        val recreatedStates = mutableListOf<TopicListUiState>()
        val collectJob = vmScope.launch { vm.uiState.collect { recreatedStates.add(it) } }
        drain()
        assertTrue(recreatedStates.isNotEmpty())
        assertTrue("Recreated observer must never replay the prior failure", recreatedStates.all { it.errorMessage == null })
        assertTrue("Pending retry remains active after view recreation", recreatedStates.last().isInitialLoading)

        retryDeferred.complete("ok")
        drain()
        collectJob.cancel()
        assertEquals(listOf(101), vm.uiState.value.items.map { it.tid })
        assertFalse(vm.uiState.value.isPageLoading)
        assertEquals(0, vm.uiState.value.failedPage)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun oldBoardFailureCannotChangeNewBoardAfterObserverRecreation() = runVmTest { vmScope, dispatcher ->
        val oldBoardDeferred = CompletableDeferred<String>()
        val newBoardDeferred = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = emptyMap(),
            getString = { url ->
                if (url.contains("fid=8&")) oldBoardDeferred.await() else newBoardDeferred.await()
            },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "account-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, board(8))
        drain()
        vm.switchBoard(board(88))
        drain()

        // Late failure from board 8 must be completely suppressed after switching to board 88.
        oldBoardDeferred.completeExceptionally(IOException("old board failure"))
        drain()
        assertNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.isInitialLoading)
        assertEquals(0, vm.uiState.value.failedPage)

        val recreatedErrors = mutableListOf<String?>()
        val collectJob = vmScope.launch { vm.uiState.collect { recreatedErrors.add(it.errorMessage) } }
        drain()
        assertEquals(listOf<String?>(null), recreatedErrors)

        newBoardDeferred.completeExceptionally(IOException("new board failure"))
        drain()
        collectJob.cancel()
        assertEquals("new board failure", vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isPageLoading)
        assertEquals(1, vm.uiState.value.failedPage)
    }

    @Test
    fun invalidateBoardRequestsSuppressesInFlightFailure() = runVmTest { vmScope, dispatcher ->
        val deferred = CompletableDeferred<String>()
        val repository = fakeRepository(
            pages = emptyMap(),
            getString = { deferred.await() },
        )
        val vm = TopicListViewModel(
            repository = repository,
            ioDispatcher = dispatcher,
            accountOwnerProvider = { "account-1" },
            externalScope = vmScope,
        )

        vm.loadPage(1, board(8))
        drain()
        assertTrue(vm.uiState.value.isInitialLoading)

        vm.invalidateBoardRequests()
        assertFalse(vm.uiState.value.isPageLoading)

        deferred.completeExceptionally(IOException("stale invalidated failure"))
        drain()
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(0, vm.uiState.value.failedPage)
    }

    @Test
    fun actualKotlinHostBindsViewLifecycleAndRetriesTheFailedPage() {
        val root = locateRepoRoot()
        assertNotNull("Cannot locate current production sources", root)
        val host = Files.readString(
            root!!.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/ui/fragment/TopicListBaseFragment.kt"),
            StandardCharsets.UTF_8,
        ).replace(Regex("\\s+"), "")

        assertTrue("The host must use the unified TopicListViewModel", host.contains("ViewModelProvider(this)[TopicListViewModel::class.java]"))
        assertTrue("The host must bind compose rendering to viewLifecycleOwner", host.contains("lifecycleOwner=viewLifecycleOwner"))
        assertTrue("The host must expose TopicListViewModel uiState directly", host.contains("uiStateFlow=viewModel.uiState"))
        assertTrue("Retry must delegate to TopicListViewModel.retryFailedPage", host.contains("onRetry={viewModel.retryFailedPage()}"))
        assertTrue("Next-page loading must delegate to TopicListViewModel.loadNextPage", host.contains("onLoadNextPage={viewModel.loadNextPage()}"))
        assertTrue("Refresh must guard against concurrent page loading", host.contains("!viewModel.uiState.value.isPageLoading"))
    }

    private fun locateRepoRoot(): Path? {
        var dir: Path? = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
        while (dir != null && !Files.isDirectory(dir.resolve("nga_phone_base_3.0/src/main"))) {
            dir = dir.parent
        }
        return dir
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
            bodyErrorMapper = { "解析失败" },
        )
    }

    private fun board(fid: Int): TopicListParam = TopicListParam().apply { this.fid = fid }

    private fun page(vararg rows: ThreadPageInfo): TopicListInfo = TopicListInfo().apply {
        threadPageList = rows.toMutableList()
    }

    private fun topic(tid: Int): ThreadPageInfo = ThreadPageInfo().apply {
        this.tid = tid
        this.subject = "Topic $tid"
    }
}
