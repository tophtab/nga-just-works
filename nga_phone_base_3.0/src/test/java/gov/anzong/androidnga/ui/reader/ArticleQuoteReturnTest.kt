package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.testutil.drain
import gov.anzong.androidnga.testutil.runVmTest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.param.ArticleListParam

class ArticleQuoteReturnTest {
    @Test fun samePageReturnsToClickedPostOnlyAfterArrival() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        val source = vm.floor(102)
        assertTrue(vm.jumpFromQuote(source, "101", "1001"))
        assertFalse(vm.uiState.value.canReturnFromQuote)
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
        vm.arrive()
        assertEquals(102, vm.uiState.value.quoteReturnAnchors.single().pid)
        vm.returnFromQuote()
        assertEquals(102, vm.uiState.value.pendingAnchor?.pid)
        assertFalse(vm.uiState.value.canReturnFromQuote)
        vm.arrive()
        assertFalse(vm.uiState.value.canReturnFromQuote)
    }

    @Test fun interruptedReturnCanBeRetriedWithoutLosingTheOrigin() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpFromQuote(vm.floor(102), "101", "1001")
        vm.arrive()
        vm.returnFromQuote()
        val interrupted = vm.uiState.value.pendingAnchor!!.token
        vm.completePendingAnchor(interrupted, false)
        assertTrue(vm.uiState.value.canReturnFromQuote)
        vm.returnFromQuote()
        assertEquals(102, vm.uiState.value.pendingAnchor?.pid)
        vm.completePendingAnchor(interrupted, true)
        assertNotNull(vm.uiState.value.pendingAnchor)
        vm.arrive()
        assertFalse(vm.uiState.value.canReturnFromQuote)
    }

    @Test fun crossPageAndNestedQuotesUnwindInReverseOrder() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        assertTrue(vm.jumpFromQuote(vm.floor(102), "201", "1001"))
        vm.arrive()
        assertEquals(2, vm.uiState.value.currentPage)
        assertTrue(vm.jumpFromQuote(vm.floor(201), "101", null))
        vm.arrive()
        assertEquals(listOf(102, 201), vm.uiState.value.quoteReturnAnchors.map { it.pid })
        for ((page, pid) in listOf(2 to 201, 1 to 102)) {
            vm.returnFromQuote()
            assertEquals(page, vm.uiState.value.currentPage)
            assertEquals(pid, vm.uiState.value.pendingAnchor?.pid)
            vm.arrive()
        }
        assertFalse(vm.uiState.value.canReturnFromQuote)
    }

    @Test fun rapidReplacementRejectsStaleCompletion() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpFromQuote(vm.floor(102), "101", "1001")
        val old = vm.uiState.value.pendingAnchor!!.token
        vm.jumpFromQuote(vm.floor(101), "102", "1001")
        vm.completePendingAnchor(old, true)
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
        assertNotNull(vm.uiState.value.pendingAnchor)
        vm.arrive()
        assertEquals(101, vm.uiState.value.quoteReturnAnchors.single().pid)
    }

    @Test fun completionAfterLeavingTargetCannotCreateFalseReturn() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpFromQuote(vm.floor(102), "101", "1001")
        val token = vm.uiState.value.pendingAnchor!!.token
        vm.selectPage(2)
        assertNull("A manual page change must retire the in-flight quote", vm.uiState.value.pendingAnchor)
        vm.completePendingAnchor(token, true)
        assertFalse(vm.uiState.value.canReturnFromQuote)
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
    }

    @Test fun failedAndSelfQuotesDoNotInventHistory() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpFromQuote(vm.floor(102), "101", "1001")
        vm.completePendingAnchor(vm.uiState.value.pendingAnchor!!.token, false)
        assertFalse(vm.uiState.value.canReturnFromQuote)
        vm.jumpFromQuote(vm.floor(102), "102", "1001")
        vm.arrive()
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
    }

    @Test fun unknownOtherThreadAndStaleSourceKeepExistingNavigationWithoutHistory() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        val source = vm.floor(102)
        for ((pid, tid) in listOf("99999" to "1001", "101" to "2002", null to null, "-1" to "1001",
            "bad" to "1001", "101" to "bad", "2147483648" to "1001")) {
            assertFalse(vm.jumpFromQuote(source, pid, tid))
            assertNull(vm.uiState.value.pendingAnchor)
            assertFalse(vm.uiState.value.canReturnFromQuote)
        }
        assertFalse(vm.jumpFromQuote(source.copy(tid = 2002), "101", "1001"))
        vm.updateParam(ArticleListParam().apply { tid = 2002; page = 1 })
        drain()
        assertFalse(vm.jumpFromQuote(source, "101", "1001"))
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
    }

    @Test fun ordinaryAnchorsAndThreadChangesRetireQuoteHistory() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpToAnchor(1, pid = 101)
        vm.arrive()
        assertFalse(vm.uiState.value.canReturnFromQuote)
        vm.jumpFromQuote(vm.floor(102), "101", "1001")
        vm.arrive()
        vm.jumpToAnchor(2, pid = 201)
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
        vm.arrive()
        vm.jumpFromQuote(vm.floor(201), "101", "1001")
        vm.arrive()
        vm.updateParam(ArticleListParam().apply { tid = 2002; page = 1 })
        drain()
        assertFalse(vm.uiState.value.canReturnFromQuote)
        assertNull(vm.uiState.value.pendingAnchor)
    }

    @Test fun rootQuotesReturnByFloorEvenWhenPidIsZero() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpFromQuote(vm.floor(0), "101", "1001")
        vm.arrive()
        vm.returnFromQuote()
        assertEquals(0, vm.uiState.value.pendingAnchor?.floor)
        vm.arrive()
        vm.jumpFromQuote(vm.floor(102), null, "1001")
        assertEquals(0, vm.uiState.value.pendingAnchor?.floor)
        vm.arrive()
        assertEquals(102, vm.uiState.value.quoteReturnAnchors.single().pid)
    }

    @Test fun failedReturnLoadHidesActionAndRetryDoesNotLoseOrigin() = runVmTest { scope, dispatcher ->
        var failedPage = 0
        val vm = reader(scope, dispatcher) { failedPage }
        drain()
        vm.jumpFromQuote(vm.floor(102), "201", "1001")
        vm.arrive()
        vm.handleReplySuccess(1001, refreshCurrentPage = false)
        failedPage = 1
        vm.returnFromQuote()
        drain()
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
        assertFalse(vm.uiState.value.canReturnFromQuote)
        assertNull(vm.uiState.value.pendingAnchor)
        assertEquals(102, vm.uiState.value.quoteReturnAnchors.single().pid)
        failedPage = 0
        vm.refreshCurrentPage()
        drain()
        vm.returnFromQuote()
        assertEquals(102, vm.uiState.value.pendingAnchor?.pid)
        vm.arrive()
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
    }

    @Test fun cacheSingleReplyAndLoadingStatesHideReturn() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        vm.jumpFromQuote(vm.floor(102), "101", "1001")
        vm.arrive()
        val s = vm.uiState.value
        assertTrue(s.canReturnFromQuote)
        listOf(s.copy(isCacheMode = true), s.copy(isSingleReplyMode = true),
            s.copy(pages = mapOf(1 to ArticlePageState.Loading)),
            s.copy(pages = mapOf(1 to ArticlePageState.Error(1, "failed")))).forEach { assertFalse(it.canReturnFromQuote) }
    }

    @Test fun bodyCallbackUsesLatestContainingPostAndDoesNotTreatAuthorsAsQuotes() = runVmTest { scope, dispatcher ->
        val vm = reader(scope, dispatcher)
        drain()
        var current = vm.floor(101)
        var quoted: ArticleFloorItem? = null
        var authors = 0
        var fallback = 0
        val callbacks = ArticleReaderCallbacks(
            onFloorQuoteJump = { source, _, _ -> quoted = source },
            onAuthorClick = { _, _ -> authors++ }, onQuoteJump = { _, _ -> fallback++ },
        )
        val body = callbacks.floorBodyCallbacks { current }
        body.onUserClick("42", "parent author")
        assertNull(quoted)
        assertEquals(1, authors)
        current = vm.floor(102)
        body.onQuoteJump("201", "1001")
        assertSame(current, quoted)
        assertEquals(0, fallback)
        callbacks.copy(onFloorQuoteJump = null).floorBodyCallbacks { current }.onQuoteJump("201", "1001")
        assertEquals(1, fallback)
    }

    private fun ArticleReaderViewModel.floor(pid: Int) =
        (uiState.value.pages[uiState.value.currentPage] as ArticlePageState.Content).floors.first { it.pid == pid }
    private fun ArticleReaderViewModel.arrive() = completePendingAnchor(uiState.value.pendingAnchor!!.token, true)

    private fun reader(scope: CoroutineScope, dispatcher: CoroutineDispatcher, failedPage: () -> Int = { 0 }) = ArticleReaderViewModel(
        repository = object : ArticlePageRepository {
            override suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> {
                val p = operation.page
                if (p == failedPage()) return Result.failure(ArticleFailure(ArticleFailureKind.ACCESS, httpStatus = 403))
                val data = ThreadData().apply {
                    rawData = "{}"; __ROWS = 60; __R__ROWS_PAGE = 20
                    threadInfo = ThreadPageInfo().apply { tid = operation.key.query.tid; subject = "Local fixture" }
                    rowList = (if (p == 1) listOf(0, 101, 102) else listOf(201, 202)).map { id ->
                        ThreadRowInfo().apply {
                            tid = operation.key.query.tid; pid = id; lou = if (id == 0) 0 else if (id < 200) id - 100 else id - 181
                            authorid = 42; author = "fixture"; content = "body $id"
                        }
                    }.toMutableList()
                    pagingInfo = ArticlePagingInfo.normal(operation.key.query, p, this).withRequest(operation.key.owner, operation.key.generation)
                }
                return Result.success(data)
            }
            override suspend fun loadCachedPage(param: ArticleListParam, page: Int) = Result.failure<ThreadData>(ArticleFailure(ArticleFailureKind.CACHE))
            override suspend fun findBookmark(tid: Int, account: ArticleAccount) = Result.success(emptyMap<Int, Int>())
            override suspend fun changeBookmark(tid: Int, pid: Int, removeFromPage: Int?, account: ArticleAccount) = Result.success("ok")
            override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean) = Result.success(VoteOutcome("", 0))
            override suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData?) = Result.success(Unit)
        },
        environment = object : ArticleReaderEnvironment {
            override fun accountFingerprint() = "local"
            override fun captureAccount() = ArticleAccount.from(true, "42", "fixture")
            override fun currentOwner() = "42"
            override fun userAgent() = "fixture"
        },
        externalScope = scope, ioDispatcher = dispatcher, defaultDispatcher = dispatcher,
    ).also { it.initialize(ArticleListParam().apply { tid = 1001; page = 1 }) }
}
