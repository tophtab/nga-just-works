package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.core.ast.PostBlock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticlePageBasis
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.mvp.presenter.ArticlePageCache
import sp.phone.param.ArticleListParam

class ArticleReaderViewModelTest {

    private suspend fun drain() {
        repeat(64) { yield() }
    }

    private fun runVmTest(block: suspend CoroutineScope.(CoroutineScope) -> Unit) = runBlocking {
        val vmScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(vmScope)
        } finally {
            vmScope.cancel()
        }
    }

    private fun createVm(
        repo: ArticlePageRepository,
        vmScope: CoroutineScope,
        env: ArticleReaderEnvironment = FakeArticleReaderEnvironment(),
        source: ArticleSource = ArticleSource.APP_API,
    ) = ArticleReaderViewModel(
        repository = repo,
        environment = env,
        externalScope = vmScope,
        ioDispatcher = Dispatchers.Unconfined,
        defaultDispatcher = Dispatchers.Unconfined,
        defaultSource = source,
    )

    private fun sampleThreadData(
        tid: Int = 10001,
        subject: String = "测试帖子 &amp; 标题",
        totalRows: Int = 20,
        pageSize: Int = 20,
        rows: List<ThreadRowInfo> = listOf(
            ThreadRowInfo().apply {
                this.tid = tid; this.fid = 7; this.pid = 0; this.lou = 0
                this.author = "楼主"; this.authorid = 1001; this.postdate = "2026-12-20 10:00"
                this.content = "[b]主楼内容[/b][img]./mon_202612/20/pic.jpg[/img]"
                this.signature = "这是签名"; this.score = 12; this.fromClient = "8 Pixel 9(Android 15)"
            },
            ThreadRowInfo().apply {
                this.tid = tid; this.fid = 7; this.pid = 50001; this.lou = 1
                this.author = "回复者"; this.authorid = 1002; this.postdate = "2026-12-20 10:05"
                this.content = "一楼回复内容"; this.score = 3
            },
        ),
    ): ThreadData = ThreadData().apply {
        this.rawData = "{\"ok\":true}"
        this.__ROWS = totalRows
        this.__R__ROWS_PAGE = pageSize
        this.rowNum = rows.size
        this.rowList = rows.toMutableList()
        this.threadInfo = ThreadPageInfo().apply {
            this.tid = tid; this.fid = 7; this.subject = subject
            this.author = "楼主"; this.board = "艾泽拉斯议事厅"
        }
    }

    private fun ThreadData.asScopedPage(op: ArticleOperation, reportedPage: Int? = __PAGE.takeIf { it > 0 }): ThreadData = apply {
        if (pagingInfo == null) {
            pagingInfo = ArticlePagingInfo.normal(op.key.query, op.page, this, reportedPage)
                .withRequest(op.key.owner, op.key.generation)
        }
    }

    private fun appApiThreadData(
        query: ArticleQuery,
        page: Int,
        perPage: Int = 10,
        totalPages: Int = 6,
        firstFloor: Int = (page - 1) * perPage,
        complete: Boolean = true,
        owner: String = "42",
        generation: Long = 1L,
    ): ThreadData {
        val row = ThreadRowInfo().apply {
            tid = query.tid; fid = -7; pid = if (firstFloor == 0) 0 else 50000 + firstFloor
            lou = firstFloor; author = "兼容作者"; authorid = 42; content = "兼容正文 p$page"
            presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, true, complete, firstFloor == 0)
        }
        return ThreadData().apply {
            rawData = """{"currentPage":$page,"perPage":$perPage,"totalPage":$totalPages}"""
            __ROWS = totalPages * perPage
            rowNum = 1
            rowList = mutableListOf(row)
            isContentComplete = complete
            threadInfo = ThreadPageInfo().apply { tid = query.tid; fid = -7; subject = "兼容标题"; author = "兼容作者" }
            pagingInfo = ArticlePagingInfo(
                query = query, source = ArticleSource.APP_API, resolvedTid = query.tid,
                requestedPage = page, effectivePage = page, pageSize = perPage,
                totalPages = totalPages, totalRows = totalPages * perPage,
                pageBasis = ArticlePageBasis.REPORTED,
                canEstimateFloorPage = ArticlePagingInfo.floorWindow(query, page, perPage, listOf(row)),
                owner = owner, generation = generation,
            )
        }
    }

    @Test
    fun initialLoadPopulatesPage1FloorsUpdatesTotalPagesAndTitle() = runVmTest { vmScope ->
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                val data = if (op.page == 1) sampleThreadData(totalRows = 45, pageSize = 20)
                else sampleThreadData(totalRows = 45, pageSize = 20, rows = listOf(
                    ThreadRowInfo().apply { tid = 10001; pid = 50020; lou = 20; author = "二页楼友"; authorid = 1020; content = "第二页内容" },
                ))
                Result.success(data.asScopedPage(op))
            },
        )
        val vm = createVm(repo, vmScope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 }, initialTitle = "初始标题")
        drain()

        val state = vm.uiState.value
        assertEquals("测试帖子 & 标题", state.title)
        assertEquals(3, state.totalPages)
        assertEquals(1, state.currentPage)
        assertEquals("艾泽拉斯议事厅", state.boardName)
        assertEquals(7, state.fid)
        assertEquals(10001, state.tid)
        val page1 = state.pages[1] as ArticlePageState.Content
        assertEquals(2, page1.floors.size)
        assertTrue(page1.floors[0].isOp)
        assertEquals("主楼", page1.floors[0].floorLabel)
        assertTrue(page1.floors[0].document.blocks.isNotEmpty())
        assertTrue(page1.floors[0].allImageUrls.any { it.contains("mon_202612/20/pic.jpg") })
        assertFalse(page1.floors[0].isSignatureVisible)
    }

    @Test
    fun searchReplyLoadsTheContainingFullThreadPageAndSetsAnAnchor() = runVmTest { vmScope ->
        val target = ThreadRowInfo().apply {
            tid = 10001; fid = 7; pid = 50120; lou = 120
            author = "目标回复"; authorid = 42; content = "目标楼层内容"
            presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, true, true, false)
        }
        val calls = mutableListOf<ArticleOperation>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { operation ->
            calls += operation
            when (operation.key.query.pid) {
                50120 -> Result.success(sampleThreadData(totalRows = 0, pageSize = 20, rows = listOf(target)).asScopedPage(operation))
                0 -> Result.success(sampleThreadData(totalRows = 0, pageSize = 20, rows = listOf(target)).asScopedPage(operation))
                else -> Result.failure(ArticleFailure(ArticleFailureKind.CONTENT))
            }
        })
        val vm = createVm(repo, vmScope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()

        assertEquals(listOf(50120, 0), calls.map { it.key.query.pid })
        assertEquals(listOf(1, 7), calls.map { it.page })
        val state = vm.uiState.value
        assertEquals(7, state.currentPage)
        assertEquals(50120, state.targetPid)
        assertEquals(50120, state.highlightPid)
        assertEquals(7, state.pendingAnchor?.page)
        assertEquals(50120, state.pendingAnchor?.pid)
        assertFalse(state.isSingleReplyMode)
        assertEquals(50120, (state.pages[7] as ArticlePageState.Content).floors.single().pid)
    }

    @Test fun replyLookupIsOnlyAHintAndFullPagesRealignByPidOnEitherProtocol() = runVmTest { scope ->
        for (source in ArticleSource.entries) {
            val loads = mutableListOf<Int>()
            val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
                val probing = op.key.query.pid != 0
                val size = if (probing) 20 else 10
                val floor = if (probing) 120 else (op.page - 1) * size
                if (!probing) loads += op.page
                val data = appApiThreadData(op.key.query, op.page, size, 15, firstFloor = floor,
                    generation = op.key.generation)
                if (source == ArticleSource.READ_PHP) {
                    data.__R__ROWS_PAGE = size
                    data.pagingInfo = null
                    data.asScopedPage(op, reportedPage = op.page)
                }
                Result.success(data)
            })
            val vm = createVm(repo, scope, source = source)
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
            drain()
            val state = vm.uiState.value
            assertEquals("$source full page size wins over lookup", 13, state.currentPage)
            assertEquals(listOf(7, 13), loads.take(2))
            assertEquals(50120, state.pendingAnchor?.pid)
            assertEquals(13, state.pendingAnchor?.page)
            assertEquals(0, state.requestParam.focusPid)
            assertTrue(state.quoteReturnAnchors.isEmpty())
            vm.consumePendingAnchor(requireNotNull(state.pendingAnchor).token)
            vm.refreshCurrentPage()
            drain()
            assertEquals(null, vm.uiState.value.pendingAnchor)
            assertEquals(13, vm.uiState.value.currentPage)
        }
    }

    @Test fun appSearchWithoutCoordinatesTriesReadMetadataButRendersOnlyFullPages() = runVmTest { scope ->
        for (missing in listOf(true, false)) {
            val calls = mutableListOf<ArticleOperation>()
            val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
                calls += op
                val probe = op.key.query.pid != 0
                val floor = if (probe) 120 else (op.page - 1) * 20
                val data = appApiThreadData(op.key.query, op.page, 20, 10, floor, generation = op.key.generation)
                if (probe && op.source == ArticleSource.APP_API) {
                    if (missing) data.rowList?.clear() else data.rowList!!.single().lou = 0
                }
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source)
                Result.success(data)
            })
            val vm = createVm(repo, scope, source = ArticleSource.APP_API)
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
            drain()
            assertEquals(listOf(ArticleSource.APP_API, ArticleSource.READ_PHP),
                calls.filter { it.key.query.pid != 0 }.map { it.source })
            assertEquals(7, vm.uiState.value.currentPage)
            assertEquals(50120, vm.uiState.value.pendingAnchor?.pid)
            assertTrue(vm.uiState.value.pages.values.filterIsInstance<ArticlePageState.Content>().all {
                it.pageData.pagingInfo?.query?.pid == 0
            })
        }
    }

    @Test fun searchRetryKeepsIntentAndOnlyAnExplicitPageChangeAbandonsIt() = runVmTest { scope ->
        var failing = true
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val probe = op.key.query.pid != 0
            if (!probe && failing) Result.failure(ArticleFailure(ArticleFailureKind.CONTENT))
            else Result.success(appApiThreadData(op.key.query, op.page, 20, 10,
                if (probe) 120 else (op.page - 1) * 20, generation = op.key.generation))
        })
        val vm = createVm(repo, scope, source = ArticleSource.APP_API)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()
        assertTrue(vm.uiState.value.pages.values.any { it is ArticlePageState.Error })
        failing = false
        vm.refreshCurrentPage()
        drain()
        assertEquals(7, vm.uiState.value.currentPage)
        assertEquals(50120, vm.uiState.value.pendingAnchor?.pid)
    }

    @Test fun confirmedPinnedOpDoesNotBlockReplyRealignment() {
        val query = ArticleQuery(10001, 0, 0, 0)
        val data = appApiThreadData(query, 7, 10, 15)
        val pinned = ThreadRowInfo().apply { tid = 10001; pid = 0; lou = 0 }
        data.rowList!!.add(0, pinned)
        assertTrue(ArticlePagingInfo.floorWindow(query, 7, 10, data.rowList!!))
        pinned.pid = 999
        assertFalse(ArticlePagingInfo.floorWindow(query, 7, 10, data.rowList!!))
    }

    @Test fun pidOnlySearchAdoptsOnlyTheExactReplyThreadBeforeRequestingFullPages() = runVmTest { scope ->
        val full = mutableListOf<ArticleQuery>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val probe = op.key.query.pid > 0
            if (!probe) full += op.key.query
            val row = ThreadRowInfo().apply { tid = 10001; pid = 50120; lou = 120; content = "target" }
            Result.success(sampleThreadData(totalRows = 0, rows = listOf(row)).asScopedPage(op))
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 0; page = 1; focusPid = 50120 })
        drain()
        assertEquals(listOf(ArticleQuery(10001, 0, 0, 0)), full)
        assertEquals(10001, vm.uiState.value.requestParam.tid)
        assertEquals(7, vm.uiState.value.currentPage)
        assertEquals(50120, vm.uiState.value.pendingAnchor?.pid)
    }

    @Test fun pausedSearchDefersAlignmentUntilTheSameSessionResumes() = runVmTest { scope ->
        val release = CompletableDeferred<Unit>()
        val calls = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val probe = op.key.query.pid > 0
            if (!probe) {
                calls += op.page
                if (op.page == 7) release.await()
            }
            Result.success(appApiThreadData(op.key.query, op.page, if (probe) 20 else 10, 15,
                if (probe) 120 else (op.page - 1) * 10, generation = op.key.generation))
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()
        vm.onReaderPaused()
        release.complete(Unit)
        drain()
        assertEquals(listOf(7), calls)
        vm.onReaderResumed()
        drain()
        assertEquals(13, vm.uiState.value.currentPage)
        assertEquals(50120, vm.uiState.value.pendingAnchor?.pid)
    }

    @Test fun accountChangeWhileResolvingSearchRestartsWithTheNewOwner() = runVmTest { scope ->
        val env = FakeArticleReaderEnvironment()
        val blocked = CompletableDeferred<Unit>()
        val probes = mutableListOf<String>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val probe = op.key.query.pid > 0
            if (probe) {
                probes += op.account.owner
                if (op.account.owner == "42") blocked.await()
            }
            Result.success(appApiThreadData(op.key.query, op.page, 20, 10,
                if (probe) 120 else (op.page - 1) * 20, owner = op.account.owner, generation = op.key.generation))
        })
        val vm = createVm(repo, scope, env)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()
        vm.onReaderPaused()
        env.account = ArticleAccount.from(true, "17", "fixture")
        env.fingerprint = "fp-17"
        vm.onReaderResumed()
        blocked.complete(Unit)
        drain()
        assertEquals(listOf("42", "17"), probes)
        assertEquals(7, vm.uiState.value.currentPage)
        assertEquals(50120, vm.uiState.value.pendingAnchor?.pid)
    }

    @Test fun missingThreadIdRequiresAnExactReplyBeforeFullLoad() = runVmTest { scope ->
        val loaded = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            loaded += op.key.query.pid
            Result.success(sampleThreadData().asScopedPage(op))
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { page = 1; focusPid = 50120 })
        drain()
        assertTrue(loaded.isNotEmpty() && loaded.all { it == 50120 })
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
    }

    @Test fun browserFallbackAfterAnAnchorUsesTheRequestedPageOnly() = runVmTest { scope ->
        val env = object : FakeArticleReaderEnvironment() {
            override fun isWebViewFallbackEnabled() = true
        }
        val vm = createVm(FakeArticlePageRepository(onLoadScopedPage = { op ->
            if (op.page == 1) Result.success(sampleThreadData().asScopedPage(op))
            else Result.failure(ArticleFailure(ArticleFailureKind.CONTENT))
        }), scope, env)
        val events = mutableListOf<ArticleReaderEvent>()
        val collector = scope.launch(Dispatchers.Unconfined) { vm.events.collect { events += it } }
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()
        vm.jumpToAnchor(1, pid = 50001)
        vm.consumePendingAnchor(requireNotNull(vm.uiState.value.pendingAnchor).token)
        vm.selectPage(2)
        drain()
        val url = events.filterIsInstance<ArticleReaderEvent.FallbackToWebView>().single().url
        assertTrue(url.contains("page=2") && url.contains("tid=10001"))
        assertFalse(url.contains("&pid="))
        collector.cancel()
    }

    @Test fun exactSearchHitWithNoFloorUsesTheReportedPageAsAHint() = runVmTest { scope ->
        val requests = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val lookup = op.key.query.pid > 0
            if (!lookup) requests += op.page
            val data = appApiThreadData(op.key.query, op.page, 20, 10, if (lookup) 120 else (op.page - 1) * 20,
                generation = op.key.generation)
            if (lookup) {
                data.rowList!!.single().lou = 0
                val hint = if (op.source == ArticleSource.APP_API) 7 else 1
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source, totalPages = null,
                    effectivePage = hint, reportedCurrentPage = hint, pageBasis = ArticlePageBasis.LOOKUP_WINDOW)
            }
            Result.success(data)
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()
        assertEquals(7, requests.first())
        assertEquals(7, vm.uiState.value.currentPage)
        val target = requireNotNull(vm.uiState.value.pendingAnchor)
        assertEquals(50120, target.pid)
        assertEquals(7, target.page)
    }

    @Test fun replyWithOnlyPidIsFoundAfterTheFirstPageWithoutScanningTheThread() = runVmTest { scope ->
        for (source in ArticleSource.entries) {
            val requests = mutableListOf<Int>()
            val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
                val probe = op.key.query.pid != 0
                val first = (op.page - 1) * 20
                val data = appApiThreadData(op.key.query, op.page, 20, 80, if (probe) 860 else first,
                    generation = op.key.generation)
                if (probe) {
                    data.rowList!!.single().lou = 0
                    data.pagingInfo = data.pagingInfo!!.copy(source = op.source, totalPages = null,
                        reportedCurrentPage = 1, pageBasis = ArticlePageBasis.LOOKUP_WINDOW)
                } else {
                    requests += op.page
                    data.pagingInfo = data.pagingInfo!!.copy(source = op.source)
                    data.rowList!!.add(ThreadRowInfo().apply {
                        tid = 10001; pid = 50000 + first + 19; lou = first + 19; content = "last"
                    })
                }
                Result.success(data)
            })
            val vm = createVm(repo, scope, source = source)
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50860 })
            repeat(4) { drain() }
            val state = vm.uiState.value
            assertEquals("$source requested $requests", 44, state.currentPage)
            assertEquals(50860, state.pendingAnchor?.pid)
            assertTrue((state.pages[44] as ArticlePageState.Content).floors.any { it.pid == 50860 })
            assertTrue("Only logarithmic probes and normal prefetch: $requests", requests.size <= 12)
            assertFalse(state.pages.containsKey(1))
        }
    }

    @Test fun missingCoordinatesAcrossSparsePagesDoNotStopAtTheOp() = runVmTest { scope ->
        val calls = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val lookup = op.key.query.pid != 0
            if (!lookup) calls += op.page
            val data = appApiThreadData(op.key.query, op.page, 1, 8,
                if (lookup) 6 else op.page - 1, generation = op.key.generation)
            if (lookup) {
                data.rowList!!.single().lou = 0
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source, totalPages = null,
                    reportedCurrentPage = 1, pageBasis = ArticlePageBasis.LOOKUP_WINDOW)
            }
            Result.success(data)
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50006 })
        drain()
        assertEquals("page 1 contains only the OP: $calls", 7, vm.uiState.value.currentPage)
        assertEquals(50006, vm.uiState.value.pendingAnchor?.pid)
        assertTrue((vm.uiState.value.pages[7] as ArticlePageState.Content).floors.any { it.pid == 50006 })
    }

    @Test fun brokenOrStaleProbeDoesNotPublishAnUnrelatedPage() = runVmTest { scope ->
        for (failure in listOf("unavailable", "moved", "unrelated")) {
            val calls = mutableListOf<Int>()
            val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
                val lookup = op.key.query.pid != 0
                if (!lookup) calls += op.page
                val data = appApiThreadData(op.key.query, op.page, 20, 40,
                    if (lookup) 540 else (op.page - 1) * 20 + 1, generation = op.key.generation)
                if (lookup) {
                    data.rowList!!.single().lou = 0
                    data.pagingInfo = data.pagingInfo!!.copy(source = op.source, totalPages = null,
                        reportedCurrentPage = 1, pageBasis = ArticlePageBasis.LOOKUP_WINDOW)
                } else if (op.page > 3) {
                    when (failure) {
                        "unavailable" -> return@FakeArticlePageRepository Result.failure(ArticleFailure(ArticleFailureKind.CONTENT))
                        "moved" -> data.pagingInfo = data.pagingInfo!!.copy(effectivePage = 1)
                        "unrelated" -> {
                            data.rowList!!.single().pid = 50540
                            data.rowList!!.single().tid = 999
                            data.pagingInfo = data.pagingInfo!!.copy(resolvedTid = 999)
                        }
                    }
                }
                Result.success(data)
            })
            val vm = createVm(repo, scope)
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50540 })
            drain()
            assertTrue("$failure $calls", calls.count { it > 3 } == 1)
            assertEquals(failure, 1, vm.uiState.value.currentPage)
            assertTrue(failure, vm.uiState.value.pages[1] is ArticlePageState.Content)
            assertTrue(vm.uiState.value.pages.keys.all { it <= 3 })
        }
    }

    @Test fun searchDoesNotReapplyTheLookupFloorWhileProbingFullPages() = runVmTest { scope ->
        val requested = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val lookup = op.key.query.pid != 0
            if (!lookup) requested += op.page
            val data = appApiThreadData(op.key.query, op.page, perPage = 20, totalPages = 40)
            if (lookup) {
                data.rowList!!.single().apply { pid = 50860; lou = 120 }
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source, totalPages = null,
                    reportedCurrentPage = 1, pageBasis = ArticlePageBasis.LOOKUP_WINDOW)
            } else {
                val (pid, floor) = when (op.page) {
                    7 -> 50900 to 130
                    3 -> 50800 to 40
                    5 -> 50860 to 80
                    else -> (50000 + (op.page - 1) * 20) to ((op.page - 1) * 20)
                }
                data.rowList = mutableListOf(ThreadRowInfo().apply {
                    tid = 10001; fid = -7; this.pid = pid; lou = floor; content = "page ${op.page}"
                    presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, true, true, false)
                })
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source)
            }
            Result.success(data)
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50860 })
        drain()
        assertEquals(listOf(7, 3, 5), requested.take(3))
        assertEquals(5, vm.uiState.value.currentPage)
        assertTrue((vm.uiState.value.pages[5] as ArticlePageState.Content).floors.any { it.pid == 50860 })
    }

    @Test fun missingReplyOnAlternateCannotPersistUnderPrimary() = runVmTest { scope ->
        var writes = 0
        val env = object : FakeArticleReaderEnvironment() {
            override fun retryAccounts() = listOf(ArticleAccount.from(true, "2", "fixture"))
        }
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val lookup = op.key.query.pid != 0
            if (!lookup && op.account.owner == "42") {
                return@FakeArticlePageRepository Result.failure(ArticleFailure(ArticleFailureKind.AUTH, httpStatus = 401))
            }
            Result.success(appApiThreadData(op.key.query, op.page, 20, 1,
                firstFloor = if (lookup) 8 else 1, generation = op.key.generation))
        }, onCacheThread = { _, _ -> writes++; Result.success(Unit) })
        val vm = createVm(repo, scope, env)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50008 })
        drain()
        val page = vm.uiState.value.pages[1] as ArticlePageState.Content
        assertEquals(null, page.pageData.rawData)
        vm.cacheThread()
        drain()
        assertEquals(0, writes)
    }

    @Test fun invalidFirstReplyPageNeverBecomesItsOwnFallback() = runVmTest { scope ->
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val data = appApiThreadData(op.key.query, op.page, 20, 5, 8, generation = op.key.generation)
            if (op.key.query.pid == 0) data.pagingInfo = data.pagingInfo!!.copy(effectivePage = 99, invalidMetadata = true)
            Result.success(data)
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50008 })
        drain()
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
        assertFalse(vm.uiState.value.pages.containsKey(99))
    }

    @Test fun knownFloorAlignsBeforePidSearchEvenWithoutTotalPages() = runVmTest { scope ->
        val calls = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val lookup = op.key.query.pid != 0
            if (!lookup) calls += op.page
            val data = appApiThreadData(op.key.query, op.page, if (lookup) 20 else 10, 15,
                firstFloor = if (lookup) 120 else (op.page - 1) * 10, generation = op.key.generation)
            data.pagingInfo = data.pagingInfo!!.copy(totalPages = null, totalRows = null)
            Result.success(data)
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()
        assertEquals(listOf(7, 13), calls.take(2))
        assertEquals(13, vm.uiState.value.currentPage)
    }

    @Test fun invalidOutOfRangeProbeCannotAdoptAReplyFromTheWrongPage() = runVmTest { scope ->
        val requested = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val lookup = op.key.query.pid != 0
            if (!lookup) requested += op.page
            val data = appApiThreadData(op.key.query, op.page, perPage = 20, totalPages = 40,
                firstFloor = if (lookup) 120 else (op.page - 1) * 20)
            if (lookup) {
                data.rowList!!.single().apply { pid = 50860; lou = 0 }
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source, totalPages = null,
                    reportedCurrentPage = 1, pageBasis = ArticlePageBasis.LOOKUP_WINDOW)
            } else if (op.page == 21) {
                data.rowList!!.single().apply { pid = 50860; lou = 400 }
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source, effectivePage = 99,
                    totalPages = 40, invalidMetadata = true)
            } else {
                data.rowList!!.single().apply { pid = 50000 + (op.page - 1) * 20; lou = (op.page - 1) * 20 }
                data.pagingInfo = data.pagingInfo!!.copy(source = op.source)
            }
            Result.success(data)
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50860 })
        drain()
        assertTrue(requested.contains(21))
        assertEquals(1, vm.uiState.value.currentPage)
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)
        assertFalse(vm.uiState.value.pages.containsKey(99))
        assertFalse((vm.uiState.value.pages[1] as ArticlePageState.Content).floors.any { it.pid == 50860 })
    }

    @Test fun selectingAnotherPageRetiresAnOutstandingReplyLookup() = runVmTest { scope ->
        val probe = CompletableDeferred<Unit>()
        val loads = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            if (op.key.query.pid != 0) probe.await() else loads += op.page
            val floor = if (op.key.query.pid != 0) 120 else (op.page - 1) * 20
            Result.success(appApiThreadData(op.key.query, op.page, 20, 10, floor, generation = op.key.generation)
                .apply { pagingInfo = pagingInfo!!.copy(totalPages = null) })
        })
        val vm = createVm(repo, scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1; focusPid = 50120 })
        drain()
        vm.selectPage(2)
        drain()
        probe.complete(Unit)
        drain()
        assertEquals(listOf(2), loads)
        assertEquals(2, vm.uiState.value.currentPage)
        assertEquals(null, vm.uiState.value.pendingAnchor)
    }

    @Test
    fun adjacentPagePrefetchLoadsPage2AutomaticallyWhenTotalPagesGreaterThanOne() = runVmTest { vmScope ->
        val loadedPages = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                loadedPages.add(op.page)
                val data = sampleThreadData(totalRows = 60, pageSize = 20, rows = listOf(
                    ThreadRowInfo().apply { tid = 10001; pid = 60000 + op.page; lou = (op.page - 1) * 20; author = "用户${op.page}"; authorid = 2000 + op.page; content = "第${op.page}页正文" },
                ))
                Result.success(data.asScopedPage(op))
            },
        )
        val vm = createVm(repo, vmScope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()

        val state = vm.uiState.value
        assertEquals(3, state.totalPages)
        assertEquals(listOf(1, 2), loadedPages)
        assertEquals(60002, (state.pages[2] as ArticlePageState.Content).floors.single().pid)
    }

    @Test
    fun errorStateOnFailedLoadThenRecoversOnRefreshCurrentPage() = runVmTest { vmScope ->
        var attempts = 0
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                attempts++
                when (attempts) {
                    1 -> Result.failure(ArticleFailure(ArticleFailureKind.ACCESS, httpStatus = 403))
                    2 -> Result.success(sampleThreadData(totalRows = 10, pageSize = 20).asScopedPage(op))
                    else -> Result.failure(ArticleFailure(ArticleFailureKind.RATE_LIMIT, httpStatus = 429))
                }
            },
        )
        val vm = createVm(repo, vmScope)
        val events = mutableListOf<ArticleReaderEvent>()
        val collector = launch(Dispatchers.Unconfined) { vm.events.collect { events += it } }
        try {
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
            drain()

            assertEquals("无法访问帖子（HTTP 403）", (vm.uiState.value.pages[1] as ArticlePageState.Error).message)
            assertTrue(events.any { it is ArticleReaderEvent.ShowMessage && it.message == "无法访问帖子（HTTP 403）" })
            assertFalse(events.any { it is ArticleReaderEvent.FallbackToWebView })

            vm.refreshCurrentPage()
            drain()
            assertEquals(2, (vm.uiState.value.pages[1] as ArticlePageState.Content).floors.size)
            assertEquals(2, attempts)

            // Refresh failure on an already-loaded page keeps existing floors and notifies via toast.
            vm.refreshCurrentPage()
            drain()
            val retained = vm.uiState.value.pages[1] as ArticlePageState.Content
            assertEquals(2, retained.floors.size)
            assertFalse(retained.isRefreshing)
            assertTrue(events.any { it is ArticleReaderEvent.ShowMessage && it.message == "请求过于频繁，请稍后重试（HTTP 429）" })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun generationFencingCancelsStaleLoadAndPreventsOverwriteOnUpdateParam() = runVmTest { vmScope ->
        val staleDeferred = CompletableDeferred<Result<ThreadData>>()
        var staleCancelled = false
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                if (op.key.query.tid == 10001) {
                    try { staleDeferred.await() } catch (e: kotlinx.coroutines.CancellationException) { staleCancelled = true; throw e }
                } else {
                    Result.success(sampleThreadData(tid = 20002, subject = "新帖子标题", totalRows = 15, pageSize = 20, rows = listOf(
                        ThreadRowInfo().apply { tid = 20002; pid = 90001; lou = 0; author = "新楼主"; authorid = 3001; content = "新帖子内容" },
                    )).asScopedPage(op))
                }
            },
        )
        val vm = createVm(repo, vmScope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Loading)

        vm.updateParam(ArticleListParam().apply { tid = 20002; page = 1; authorId = 3001 })
        drain()
        staleDeferred.complete(Result.success(sampleThreadData(tid = 10001, subject = "过期旧帖子", totalRows = 10)))
        drain()

        assertTrue(staleCancelled)
        assertEquals(20002, vm.uiState.value.tid)
        assertEquals("新帖子标题", vm.uiState.value.title)
        assertTrue(vm.uiState.value.isAuthorOnly)
        assertEquals(90001, (vm.uiState.value.pages[1] as ArticlePageState.Content).floors.single().pid)
    }

    @Test fun openingTheReaderMenuLoadsMembershipOnceAndDeletesFromTheMatchingPage() = runVmTest { scope ->
        val removed = mutableListOf<Pair<Int, Int>>()
        var reads = 0
        val vm = createVm(FakeArticlePageRepository(
            onFindBookmark = { reads++; Result.success(mapOf(0 to 3)) },
            onAddBookmark = { _, _ -> error("must not add again") },
            onRemoveBookmark = { tid, page -> removed += tid to page; Result.success("操作成功") },
        ), scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        assertEquals(0, reads)
        vm.prepareBookmark(); vm.prepareBookmark(); drain()
        assertTrue(vm.uiState.value.isFavorited)
        vm.removeBookmark(); vm.removeBookmark(); drain()
        assertEquals(listOf(10001 to 3), removed)
        assertFalse(vm.uiState.value.isFavorited)
        assertEquals(1, reads)
    }

    @Test fun deletingAFavoritedReplyDoesNotDeleteTheThreadOrAddItAgain() = runVmTest { scope ->
        val changes = mutableListOf<Triple<Int, Int, Int?>>()
        val vm = createVm(FakeArticlePageRepository(
            onFindBookmark = { Result.success(mapOf(0 to 2, 50120 to 3)) },
            onChange = { tid, pid, page -> changes += Triple(tid, pid, page); Result.success("操作成功") },
        ), scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        vm.prepareBookmark(); drain()
        vm.addBookmark(50120); vm.removeBookmark(50120); vm.removeBookmark(50120); drain()
        assertEquals(0, vm.uiState.value.bookmark.pageFor(50120))
        assertTrue(vm.uiState.value.isFavorited)
        vm.addBookmark(50120); drain()
        assertEquals(1, vm.uiState.value.bookmark.pageFor(50120))
        assertEquals(listOf(Triple(10001, 50120, 3), Triple(10001, 50120, null)), changes)
    }

    @Test fun deletionAfterAMutationRefreshesPagesAcrossBothBoundaryDirections() = runVmTest { scope ->
        for ((firstAdds, oldPage, newPage) in listOf(Triple(false, 3, 2), Triple(true, 2, 3))) {
            val changes = mutableListOf<Triple<Int, Int, Int?>>()
            var reads = 0
            var index = mapOf(50120 to oldPage) + if (firstAdds) emptyMap() else mapOf(0 to 1)
            val vm = createVm(FakeArticlePageRepository(
                onFindBookmark = { reads++; Result.success(index) },
                onChange = { tid, pid, page -> changes += Triple(tid, pid, page); Result.success("操作成功") },
            ), scope)
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
            vm.prepareBookmark(); drain()
            if (firstAdds) vm.addBookmark() else vm.removeBookmark()
            drain()
            assertEquals(if (firstAdds) BookmarkCommand.Remove else BookmarkCommand.Add, vm.uiState.value.bookmark.command(0))
            // Menus and a lagging server index must not undo confirmed membership or add twice.
            vm.prepareBookmark(); vm.prepareBookmark()
            if (firstAdds) vm.addBookmark()
            drain()
            assertEquals(1, reads)
            assertEquals(1, changes.size)
            index = mapOf(50120 to newPage) + if (firstAdds) mapOf(0 to 1) else emptyMap()
            vm.removeBookmark(50120); vm.removeBookmark(50120); drain()
            assertEquals(listOf(Triple(10001, 0, if (firstAdds) null else 1), Triple(10001, 50120, newPage)), changes)
            assertEquals(2, reads)
        }
    }

    @Test fun missingOrFailedPageRefreshNeverMutatesAndCanBeRetried() = runVmTest { scope ->
        for (missing in listOf(false, true)) {
            val changes = mutableListOf<Triple<Int, Int, Int?>>()
            var index: Result<Map<Int, Int>> = Result.success(mapOf(50120 to 3))
            val vm = createVm(FakeArticlePageRepository(
                onFindBookmark = { index },
                onChange = { tid, pid, page -> changes += Triple(tid, pid, page); Result.success("操作成功") },
            ), scope)
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
            vm.prepareBookmark(); drain(); vm.addBookmark(); drain()
            index = if (missing) Result.success(emptyMap()) else Result.failure(IllegalStateException("offline"))
            vm.removeBookmark(50120); drain()
            assertEquals(listOf(Triple(10001, 0, null)), changes)
            assertFalse(vm.uiState.value.bookmark.pending)
            assertTrue(vm.uiState.value.bookmark.failed)
            vm.addBookmark(); drain()
            assertEquals(1, changes.size)
            index = Result.success(mapOf(0 to 1, 50120 to 2))
            vm.prepareBookmark(); drain(); vm.removeBookmark(50120); drain()
            assertEquals(listOf(Triple(10001, 0, null), Triple(10001, 50120, 2)), changes)
        }
    }

    @Test fun bookmarkLookupOrDeleteFailureNeverTurnsIntoAnAdd() = runVmTest { scope ->
        var offline = true
        var adds = 0
        val vm = createVm(FakeArticlePageRepository(
            onFindBookmark = { if (offline) Result.failure(IllegalStateException()) else Result.success(mapOf(0 to 4)) },
            onAddBookmark = { _, _ -> adds++; Result.success("收藏成功") },
            onRemoveBookmark = { _, _ -> Result.failure(IllegalStateException()) },
        ), scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        vm.addBookmark(); drain()
        assertTrue(vm.uiState.value.bookmark.failed)
        offline = false
        vm.prepareBookmark(); drain(); vm.removeBookmark(); drain()
        assertTrue(vm.uiState.value.isFavorited)
        assertFalse(vm.uiState.value.bookmark.pending)
        assertEquals(0, adds)
    }

    @Test fun guestAndStaleMenusCannotWriteUsingTheReplacementAccount() = runVmTest { scope ->
        val env = FakeArticleReaderEnvironment()
        var writes = 0
        val vm = createVm(FakeArticlePageRepository(
            onFindBookmark = { Result.success(mapOf(0 to 3)) },
            onChange = { _, _, _ -> writes++; Result.success("操作成功") },
        ), scope, env)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        vm.prepareBookmark(); drain()
        env.account = ArticleAccount.from(true, "43", "other")
        vm.removeBookmark(); drain()
        assertFalse(vm.uiState.value.bookmark.enabled)
        env.account = ArticleAccount.from(false, null, null)
        vm.prepareBookmark(); drain()
        assertTrue(vm.uiState.value.bookmark.needsLogin)
        assertEquals(0, writes)
    }

    @Test fun obsoleteBookmarkResponsesCannotMarkAnotherReaderOrAccount() = runVmTest { scope ->
        val account = FakeArticleReaderEnvironment()
        val result = CompletableDeferred<Result<String>>()
        val vm = createVm(FakeArticlePageRepository(onAddBookmark = { _, _ -> result.await() }), scope, account)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        vm.addBookmark(); drain()
        account.account = ArticleAccount.from(true, "43", "other")
        result.complete(Result.success("收藏成功")); drain()
        assertFalse(vm.uiState.value.isFavorited)
        vm.prepareBookmark(); drain()
        assertEquals(0, vm.uiState.value.bookmark.page)
        vm.updateParam(ArticleListParam().apply { tid = 20002; page = 1 })
        assertEquals(null, vm.uiState.value.bookmark.page)
    }

    @Test fun readerDoesNotAddAnAlreadyBookmarkedThreadAgain() = runVmTest { scope ->
        var calls = 0
        val result = CompletableDeferred<Result<String>>()
        val vm = createVm(FakeArticlePageRepository(onAddBookmark = { _, _ -> calls++; result.await() }), scope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        vm.addBookmark(); vm.addBookmark(); drain()
        assertEquals(1, calls)
        result.complete(Result.success("收藏成功")); drain()
        assertTrue(vm.uiState.value.isFavorited)
        vm.addBookmark(); drain()
        assertEquals(1, calls)
    }

    @Test fun resumingReaderRetainsBookmarkWhenAccountAndOriginMatchAndResetsOnChange() = runVmTest { scope ->
        val env = FakeArticleReaderEnvironment()
        var currentOrigin = "https://bbs.nga.cn"
        var reads = 0
        val repo = object : ArticlePageRepository by FakeArticlePageRepository(
            onFindBookmark = { reads++; Result.success(mapOf(0 to 2)) },
        ) {
            override fun origin(): String = currentOrigin
        }
        val vm = createVm(repo, scope, env)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        vm.prepareBookmark(); drain()
        assertTrue(vm.uiState.value.isFavorited)
        assertEquals(1, reads)

        // Same account & origin across pause/resume retains bookmark state without rescanning.
        vm.onReaderPaused()
        vm.onReaderResumed()
        vm.prepareBookmark(); drain()
        assertTrue(vm.uiState.value.isFavorited)
        assertEquals(1, reads)

        // Changing origin resets bookmark state on resume.
        vm.onReaderPaused()
        currentOrigin = "https://nga.178.com"
        vm.onReaderResumed()
        assertEquals(null, vm.uiState.value.bookmark.page)

        vm.prepareBookmark(); drain()
        assertEquals(2, reads)

        // Changing account credentials resets bookmark state on resume.
        vm.onReaderPaused()
        env.account = ArticleAccount.from(true, "43", "other-cid")
        env.fingerprint = "fp-43"
        vm.onReaderResumed()
        assertEquals(null, vm.uiState.value.bookmark.page)
    }

    @Test
    fun addBookmarkVoteFloorAndDisplayPrefsUpdateStateAndEvents() = runVmTest { vmScope ->
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op -> Result.success(sampleThreadData(totalRows = 10, pageSize = 20).asScopedPage(op)) },
            onAddBookmark = { _, _ -> Result.success("收藏成功") },
            onVote = { _, _, up -> Result.success(VoteOutcome(if (up) "赞同成功" else "反对成功", if (up) 1 else -1)) },
        )
        val vm = createVm(repo, vmScope)
        val events = mutableListOf<ArticleReaderEvent>()
        val collector = launch(Dispatchers.Unconfined) { vm.events.collect { events.add(it) } }
        try {
            vm.initialize(
                ArticleListParam().apply { tid = 10001; page = 1 },
                fontSizeSp = bodyFontSizeFromZoom(80),
                showSignatures = false,
                webViewTextZoom = 80,
                avatarSizePx = 100,
                emoticonSizePx = 60,
                isSingleReplyMode = true,
            )
            drain()
            assertEquals(19.2f, vm.uiState.value.fontSizeSp, 0.01f)
            assertEquals(80, vm.uiState.value.webViewTextZoom)
            assertEquals(100, vm.uiState.value.avatarSizePx)
            assertEquals(60, vm.uiState.value.emoticonSizePx)
            assertTrue(vm.uiState.value.isSingleReplyMode)
            vm.addBookmark()
            vm.voteFloor(pid = 50001, isUpvote = true)
            drain()
            assertTrue(vm.uiState.value.isFavorited)
            assertEquals(4, (vm.uiState.value.pages[1] as ArticlePageState.Content).floors.first { it.pid == 50001 }.score)
            assertTrue(events.any { it is ArticleReaderEvent.ShowMessage && it.message == "收藏成功" })
            assertTrue(events.any { it is ArticleReaderEvent.VoteUpdated && it.pid == 50001 && it.message == "赞同成功" })

            vm.updateDisplayPrefs(
                fontSizeSp = bodyFontSizeFromZoom(100),
                showImages = false,
                showAvatars = false,
                showSignatures = true,
                webViewTextZoom = 100,
                avatarSizePx = 120,
                emoticonSizePx = 84,
            )
            drain()
            val state = vm.uiState.value
            assertEquals(24f, state.fontSizeSp, 0.01f)
            assertEquals(100, state.webViewTextZoom)
            assertEquals(120, state.avatarSizePx)
            assertEquals(84, state.emoticonSizePx)
            assertFalse(state.showImages)
            assertFalse(state.showAvatars)
            assertTrue(state.showSignatures)
            val page1 = state.pages[1] as ArticlePageState.Content
            assertTrue(page1.floors.first().isSignatureVisible)
            assertTrue(page1.floors.first().document.signature.any { it is PostBlock.Paragraph })
            assertFalse(state.isDark)

            vm.updateDisplayPrefs(isDark = true)
            drain()
            assertTrue(vm.uiState.value.isDark)
            val darkPage1 = vm.uiState.value.pages[1] as ArticlePageState.Content
            assertEquals(page1.floors.first().document, darkPage1.floors.first().document)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun appApiPrimaryPrefetchesLayoutAndKeepsCacheAcrossPagingAndRefresh() = runVmTest { vmScope ->
        val ops = mutableListOf<ArticleOperation>()
        var cachedParam: ArticleListParam? = null
        var cachedData: ThreadData? = null
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                ops.add(op)
                Result.success(appApiThreadData(op.key.query, op.page, perPage = 10, totalPages = 6, generation = op.key.generation))
            },
            onCacheThread = { param, data ->
                cachedParam = param
                cachedData = data
                Result.success(Unit)
            },
        )
        val env = FakeArticleReaderEnvironment()
        val vm = createVm(repo, vmScope, env)
        val messages = mutableListOf<String>()
        val collector = launch(Dispatchers.Unconfined) {
            vm.events.collect { if (it is ArticleReaderEvent.ShowMessage) messages.add(it.message) }
        }
        try {
            vm.initialize(ArticleListParam().apply { tid = 39215028; page = 1 })
            drain()

            assertEquals(
                listOf(ArticleSource.APP_API to 1, ArticleSource.APP_API to 2, ArticleSource.APP_API to 3),
                ops.map { it.source to it.page },
            )
            assertEquals(6, vm.uiState.value.totalPages)
            assertEquals(1, vm.uiState.value.currentPage)
            assertTrue(messages.isEmpty())
            assertTrue(vm.uiState.value.pages.containsKey(2))

            // Next page reuses prefetched content; explicit refresh re-reads the page on APP_API.
            vm.selectPage(2)
            drain()
            vm.refreshCurrentPage()
            drain()
            assertEquals(
                listOf(ArticleSource.APP_API to 1, ArticleSource.APP_API to 2,
                    ArticleSource.APP_API to 3, ArticleSource.APP_API to 4, ArticleSource.APP_API to 2),
                ops.map { it.source to it.page },
            )
            assertTrue(messages.isEmpty())

            vm.cacheThread()
            drain()
            val prepared = ArticlePageCache.prepare(cachedParam, cachedData)
            assertNotNull(prepared)
            assertEquals("42", prepared!!.cacheOwner)
            assertEquals("app_api-10", prepared.cacheLayoutId)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun appApiFallbackHonoursFailurePolicyAndReadPhpHidesIncompleteNotice() = runVmTest { vmScope ->
        // 1. Permission, network and business stops do not switch sources.
        listOf(ArticleFailureKind.ACCESS, ArticleFailureKind.NETWORK, ArticleFailureKind.BUSINESS).forEach { kind ->
            val ops = mutableListOf<ArticleOperation>()
            val repo = FakeArticlePageRepository(
                onLoadScopedPage = { op -> ops.add(op); Result.failure(ArticleFailure(kind)) },
            )
            val vm = createVm(repo, vmScope, FakeArticleReaderEnvironment())
            vm.initialize(ArticleListParam().apply { tid = 39215028; page = 1 })
            drain()
            assertEquals(listOf(ArticleSource.APP_API), ops.map { it.source })
            assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Error)
        }

        // 2. APP_API format failure switches to read.php; incomplete read data is still reported.
        val ops = mutableListOf<ArticleOperation>()
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                ops.add(op)
                if (op.source == ArticleSource.APP_API) {
                    Result.failure(ArticleFailure(ArticleFailureKind.FORMAT))
                } else {
                    Result.success(sampleThreadData(totalRows = 20, pageSize = 20).asScopedPage(op).apply {
                        isContentComplete = false
                    })
                }
            },
        )
        val vm = createVm(repo, vmScope, FakeArticleReaderEnvironment())
        val messages = mutableListOf<String>()
        val collector = launch(Dispatchers.Unconfined) {
            vm.events.collect { if (it is ArticleReaderEvent.ShowMessage) messages.add(it.message) }
        }
        try {
            vm.initialize(ArticleListParam().apply { tid = 39215028; page = 1 })
            drain()
            assertEquals(
                listOf(ArticleSource.APP_API to 1, ArticleSource.READ_PHP to 1),
                ops.map { it.source to it.page },
            )
            assertEquals(ArticleSource.READ_PHP, (vm.uiState.value.pages[1] as ArticlePageState.Content).pageData.pagingInfo?.source)
            assertEquals(listOf("部分内容暂无法完整显示"), messages)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun votePersistenceBanUserAndJumpAnchorUpdateStateCleanly() = runVmTest { vmScope ->
        var nextVoteResult: Result<VoteOutcome> = Result.success(VoteOutcome("赞同成功", 1))
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op -> Result.success(sampleThreadData(totalRows = 40, pageSize = 20).asScopedPage(op)) },
            onVote = { _, _, _ -> nextVoteResult },
        )
        val env = FakeArticleReaderEnvironment()
        val vm = createVm(repo, vmScope, env)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()

        // 1. Upvote (+1), reverse to downvote (-2), cancel (+1), and rollback on failure.
        fun floor1() = (vm.uiState.value.pages[1] as ArticlePageState.Content).floors.first { it.pid == 50001 }
        vm.voteFloor(50001, isUpvote = true)
        drain()
        assertEquals(1, floor1().voteState)
        assertEquals(4, floor1().score)

        nextVoteResult = Result.success(VoteOutcome("反对成功", -2))
        vm.voteFloor(50001, isUpvote = false)
        drain()
        assertEquals(-1, floor1().voteState)
        assertEquals(2, floor1().score)

        nextVoteResult = Result.failure(IllegalStateException("投票失败"))
        vm.voteFloor(50001, isUpvote = false)
        drain()
        assertEquals(-1, floor1().voteState)
        assertEquals(2, floor1().score)

        // 2. Toggle blacklist updates floor blacklisted flag & AST body.
        vm.toggleBanUser(floor1())
        drain()
        assertTrue(floor1().isInBlackList)
        vm.toggleBanUser(floor1())
        drain()
        assertFalse(floor1().isInBlackList)

        // 3. Jump anchor updates currentPage/highlightPid and clears on consume.
        vm.jumpToAnchor(page = 2, pid = 50001, floor = 21)
        drain()
        val anchor = vm.uiState.value.pendingAnchor
        assertNotNull(anchor)
        assertEquals(2, anchor!!.page)
        assertEquals(50001, vm.uiState.value.highlightPid)
        vm.consumePendingAnchor(anchor.token)
        assertEquals(null, vm.uiState.value.pendingAnchor)

        // 4. handleReplySuccess invalidates non-current cached pages even when refreshCurrentPage is false.
        assertTrue(vm.uiState.value.pages.size >= 2)
        vm.handleReplySuccess(tid = 10001, refreshCurrentPage = false)
        assertEquals(setOf(2), vm.uiState.value.pages.keys)
    }

    @Test fun unknownThirdResponseDoesNotSpendAnotherAppRequestOnAlignment() = runVmTest { scope ->
        val ops = mutableListOf<ArticleOperation>()
        val env = object : FakeArticleReaderEnvironment() {
            override fun retryAccounts() = listOf("2", "3").map { ArticleAccount.from(true, it, "fixture") }
        }
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            ops += op
            when {
                op.source == ArticleSource.APP_API -> Result.success(appApiThreadData(op.key.query, op.page, totalPages = 2))
                op.account.owner == "3" -> Result.failure(ArticleFailure(ArticleFailureKind.FORMAT))
                else -> Result.failure(ArticleFailure(ArticleFailureKind.FORMAT, confirmedThread = true))
            }
        })
        val vm = createVm(repo, scope, env, source = ArticleSource.READ_PHP)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 2 }); drain()
        assertEquals(listOf("42", "2", "3", "42"), ops.map { it.account.owner })
        assertEquals(ArticleSource.APP_API, ops.last().source)
        assertTrue(vm.uiState.value.pages[2] is ArticlePageState.Content)
    }

    @Test fun pausedReaderDoesNotStartAlternateRequestsOrOpenWebView() = runVmTest { scope ->
        val pending = CompletableDeferred<Result<ThreadData>>()
        val ops = mutableListOf<ArticleOperation>()
        val env = object : FakeArticleReaderEnvironment() {
            override fun retryAccounts() = listOf(ArticleAccount.from(true, "2", "fixture"))
        }
        val vm = createVm(FakeArticlePageRepository(onLoadScopedPage = { op ->
            ops += op; pending.await()
        }), scope, env)
        val events = mutableListOf<ArticleReaderEvent>()
        val collector = launch(Dispatchers.Unconfined) { vm.events.collect { events += it } }
        try {
            vm.initialize(ArticleListParam().apply { tid = 10001 }); drain()
            vm.onReaderPaused(); pending.complete(Result.failure(ArticleFailure(ArticleFailureKind.FORMAT))); drain()
            assertEquals(1, ops.size)
            assertFalse(events.any { it is ArticleReaderEvent.FallbackToWebView })
        } finally { collector.cancel() }
    }

    @Test fun exhaustedRefreshKeepsTheAlreadyReadablePageInsteadOfOpeningWebView() = runVmTest { scope ->
        var refresh = false
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            if (refresh) Result.failure(ArticleFailure(ArticleFailureKind.FORMAT))
            else Result.success(sampleThreadData().asScopedPage(op))
        })
        val vm = createVm(repo, scope)
        val events = mutableListOf<ArticleReaderEvent>()
        val collector = launch(Dispatchers.Unconfined) { vm.events.collect { events += it } }
        try {
            vm.initialize(ArticleListParam().apply { tid = 10001 })
            drain(); refresh = true; vm.refreshCurrentPage(); drain()
            assertFalse((vm.uiState.value.pages[1] as ArticlePageState.Content).isRefreshing)
            assertFalse(events.any { it is ArticleReaderEvent.FallbackToWebView })
        } finally { collector.cancel() }
    }

    @Test
    fun scopedFailureRetriesNextAccountCookieAndGatesWebViewFallback() = runVmTest { vmScope ->
        val ops = mutableListOf<ArticleOperation>()
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                ops.add(op)
                if (ops.size == 1) Result.failure(ArticleFailure(ArticleFailureKind.AUTH, httpStatus = 401))
                else Result.success(sampleThreadData(totalRows = 20, pageSize = 20).asScopedPage(op))
            },
        )
        val env = object : FakeArticleReaderEnvironment() {
            override fun retryAccounts() = listOf(ArticleAccount.from(true, "2", "b"))
        }
        val vm = createVm(repo, vmScope, env)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()
        assertEquals(2, ops.size)
        assertEquals("ngaPassportUid=42; ngaPassportCid=cid-token", ops[0].account.cookieHeader())
        assertEquals("ngaPassportUid=2; ngaPassportCid=b", ops[1].account.cookieHeader())
        assertEquals(ops[0].key, ops[1].key)
        assertEquals("42", ops[1].key.owner)
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Content)

        // A network error is not account-specific: no second request and no FallbackToWebView.
        var networkAttempts = 0
        val netRepo = FakeArticlePageRepository(
            onLoadScopedPage = { networkAttempts++; Result.failure(java.io.IOException("timeout")) },
        )
        val events = mutableListOf<ArticleReaderEvent>()
        val netVm = createVm(netRepo, vmScope, FakeArticleReaderEnvironment())
        val collector = vmScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { netVm.events.collect { events += it } }
        netVm.initialize(ArticleListParam().apply { tid = 10002; page = 1 })
        drain()
        assertEquals(1, networkAttempts)
        assertFalse(events.any { it is ArticleReaderEvent.FallbackToWebView })
        assertTrue(netVm.uiState.value.pages[1] is ArticlePageState.Error)
        collector.cancel()
    }

    @Test
    fun scopedPagingInfoGuestVoteGuardBackgroundFallbackAndZoomMatchBaseline() = runVmTest { vmScope ->
        assertEquals(9.6f, bodyFontSizeFromZoom(40), 0.01f)

        val page1Deferred = CompletableDeferred<Result<ThreadData>>()
        val repo = FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                if (op.page == 1) page1Deferred.await()
                else Result.success(sampleThreadData(totalRows = 40, pageSize = 20).asScopedPage(op, reportedPage = 2))
            },
        )
        val guestEnv = FakeArticleReaderEnvironment(
            account = ArticleAccount.from(false, "", ""),
        )
        val vm = createVm(repo, vmScope, guestEnv)
        val events = mutableListOf<ArticleReaderEvent>()
        val collector = launch(Dispatchers.Unconfined) { vm.events.collect { events += it } }
        try {
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
            vm.selectPage(2)
            drain()
            // Page 1 fails after user moved to page 2 -> must NOT emit FallbackToWebView
            page1Deferred.complete(Result.failure(ArticleFailure(ArticleFailureKind.PROTOCOL)))
            drain()
            assertFalse(events.any { it is ArticleReaderEvent.FallbackToWebView })

            val page2 = vm.uiState.value.pages[2] as ArticlePageState.Content
            assertNotNull("Strict load must populate pagingInfo", page2.pageData.pagingInfo)
            assertEquals(2, page2.pageData.pagingInfo?.effectivePage)

            // Guest must not optimistically mutate floor score
            val beforeScore = page2.floors.first { it.pid == 50001 }.score
            vm.voteFloor(pid = 50001, isUpvote = true)
            drain()
            assertEquals(beforeScore, (vm.uiState.value.pages[2] as ArticlePageState.Content).floors.first { it.pid == 50001 }.score)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun toggleBanUserRebuildsOnlyMatchingFloorsAndPreservesUnaffectedPagesAndFloors() = runVmTest { vmScope ->
        val page1Rows = listOf(
            ThreadRowInfo().apply {
                tid = 10001; fid = 7; pid = 50000; lou = 0; author = "楼主"; authorid = 1001
                content = "主楼正文"
            },
            ThreadRowInfo().apply {
                tid = 10001; fid = 7; pid = 50001; lou = 1; author = "目标用户"; authorid = 1002
                content = "[flash=video]https://cdn.example.com/clip.mp4[/flash]"
            },
            ThreadRowInfo().apply {
                tid = 10001; fid = 7; pid = 50002; lou = 2; author = "路人"; authorid = 1003
                content = "[b]Reply to [pid=50000,10001,1]Reply[/pid] Post by 楼主 (2026-12-20 10:00)[/b]<br/>无辜回复"
            },
        )
        val page2Rows = listOf(
            ThreadRowInfo().apply {
                tid = 10001; fid = 7; pid = 50020; lou = 20; author = "二页路人"; authorid = 1004
                content = "第二页无匹配作者"
            },
        )
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val rows = if (op.page == 1) page1Rows else page2Rows
            Result.success(sampleThreadData(totalRows = 40, pageSize = 20, rows = rows).asScopedPage(op))
        })
        val vm = createVm(repo, vmScope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()
        vm.selectPage(2)
        drain()
        vm.selectPage(1)
        drain()

        val page1Before = vm.uiState.value.pages[1] as ArticlePageState.Content
        val page2Before = vm.uiState.value.pages[2] as ArticlePageState.Content
        val opBefore = page1Before.floors[0]
        val targetBefore = page1Before.floors[1]
        val bystanderBefore = page1Before.floors[2]
        assertTrue(targetBefore.hasNativeVideo)
        assertTrue(page1Before.hasNativeVideo)
        assertFalse(page2Before.hasNativeVideo)
        assertTrue(bystanderBefore.document.blocks.any { it is PostBlock.Quote })

        vm.toggleBanUser(targetBefore)
        drain()

        val page1AfterBan = vm.uiState.value.pages[1] as ArticlePageState.Content
        val page2AfterBan = vm.uiState.value.pages[2] as ArticlePageState.Content
        assertSame("Unaffected page must preserve object identity", page2Before, page2AfterBan)
        assertSame("Unaffected OP floor must preserve object identity", opBefore, page1AfterBan.floors[0])
        assertSame("Unaffected floor with reply context must preserve object identity", bystanderBefore, page1AfterBan.floors[2])

        val targetAfterBan = page1AfterBan.floors[1]
        assertNotSame(targetBefore, targetAfterBan)
        assertTrue(targetAfterBan.isInBlackList)
        assertTrue(targetAfterBan.row.isInBlackList)
        assertNotSame(targetBefore.document, targetAfterBan.document)
        assertFalse(targetAfterBan.hasNativeVideo)
        assertFalse(page1AfterBan.hasNativeVideo)

        vm.toggleBanUser(targetAfterBan)
        drain()

        val page1AfterUnban = vm.uiState.value.pages[1] as ArticlePageState.Content
        assertSame(page2Before, vm.uiState.value.pages[2])
        assertSame(opBefore, page1AfterUnban.floors[0])
        assertSame(bystanderBefore, page1AfterUnban.floors[2])
        assertFalse(page1AfterUnban.floors[1].isInBlackList)
        assertFalse(page1AfterUnban.floors[1].row.isInBlackList)
        assertTrue(page1AfterUnban.floors[1].hasNativeVideo)
        assertTrue(page1AfterUnban.hasNativeVideo)
    }

    @Test
    fun hasNativeVideoPrecomputesDuringParseAndReplyContextEnrichment() = runVmTest { vmScope ->
        val parentRow = ThreadRowInfo().apply {
            tid = 10001; fid = 7; pid = 50000; lou = 0; author = "楼主"; authorid = 1001
            content = "[flash=video]https://cdn.example.com/parent.mp4[/flash]"
        }
        val replyRow = ThreadRowInfo().apply {
            tid = 10001; fid = 7; pid = 50021; lou = 21; author = "二页回复者"; authorid = 1002
            content = "[b]Reply to [pid=50000,10001,1]Reply[/pid] Post by 楼主 (2026-12-20 10:00)[/b]<br/>纯文字回复"
        }
        val enrichGate = CompletableDeferred<Unit>()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            when (op.page) {
                2 -> Result.success(sampleThreadData(totalRows = 40, pageSize = 20, rows = listOf(replyRow)).asScopedPage(op))
                1 -> {
                    if (op.key.query.pid == 50000) enrichGate.await()
                    Result.success(sampleThreadData(totalRows = 40, pageSize = 20, rows = listOf(parentRow)).asScopedPage(op))
                }
                else -> Result.failure(ArticleFailure(ArticleFailureKind.CONTENT))
            }
        })
        val vm = createVm(repo, vmScope)
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 2; authorId = 1002 })
        drain()

        val beforeEnrich = vm.uiState.value.pages[2] as ArticlePageState.Content
        assertFalse(beforeEnrich.hasNativeVideo)
        assertFalse(beforeEnrich.floors.single().hasNativeVideo)

        enrichGate.complete(Unit)
        drain()

        val afterEnrich = vm.uiState.value.pages[2] as ArticlePageState.Content
        assertTrue(afterEnrich.floors.single().hasNativeVideo)
        assertTrue(afterEnrich.hasNativeVideo)
    }

    @Test
    fun resolvedPageNumbersReusesSameListInstanceWhenPaginationUnchanged() {
        val state = ArticleReaderUiState(totalPages = 5, currentPage = 1)
        val first = state.resolvedPageNumbers
        assertEquals(listOf(1, 2, 3, 4, 5), first)
        assertSame(first, state.resolvedPageNumbers)
        assertSame(first, state.copy(currentPage = 2, title = "Updated").resolvedPageNumbers)

        val cached = ArticleReaderUiState(pageNumbers = listOf(1, 4, 9), totalPages = 3)
        val cachedPages = cached.resolvedPageNumbers
        assertSame(cachedPages, cached.resolvedPageNumbers)
        assertSame(cachedPages, cached.copy(currentPage = 4).resolvedPageNumbers)
    }

    internal open class FakeArticleReaderEnvironment(
        var fingerprint: String = "fp-42",
        var account: ArticleAccount = ArticleAccount.from(true, "42", "cid-token"),
        var ua: String = "Test-UA",
    ) : ArticleReaderEnvironment {
        private val blacklist = linkedSetOf<String>()
        override fun accountFingerprint(): String = fingerprint
        override fun captureAccount(): ArticleAccount = account
        override fun currentOwner(): String? = account.owner
        override fun userAgent(): String = ua
        override fun toggleBlacklist(authorName: String?, authorId: String): Boolean {
            return if (blacklist.remove(authorId)) false else { blacklist.add(authorId); true }
        }
    }

    internal class FakeArticlePageRepository(
        private val onLoadScopedPage: suspend (ArticleOperation) -> Result<ThreadData> = {
            Result.failure(UnsupportedOperationException())
        },
        private val onLoadCachedPage: suspend (ArticleListParam, Int) -> Result<ThreadData> = { _, _ ->
            Result.failure(UnsupportedOperationException())
        },
        private val onFindBookmark: suspend (Int) -> Result<Map<Int, Int>> = { Result.success(emptyMap()) },
        private val onChange: (suspend (Int, Int, Int?) -> Result<String>)? = null,
        private val onRemoveBookmark: suspend (Int, Int) -> Result<String> = { _, _ -> Result.success("操作成功") },
        private val onAddBookmark: suspend (Int, Int) -> Result<String> = { _, _ -> Result.success("收藏成功") },
        private val onVote: suspend (Int, Int, Boolean) -> Result<VoteOutcome> = { _, _, up ->
            Result.success(VoteOutcome("操作成功", if (up) 1 else -1))
        },
        private val onCacheThread: suspend (ArticleListParam, ThreadData?) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    ) : ArticlePageRepository {
        override suspend fun loadCachedPage(param: ArticleListParam, page: Int): Result<ThreadData> =
            onLoadCachedPage(param, page)

        override suspend fun loadScopedPage(operation: ArticleOperation): Result<ThreadData> =
            onLoadScopedPage(operation)

        override suspend fun findBookmark(tid: Int, account: ArticleAccount) = onFindBookmark(tid)
        override suspend fun changeBookmark(tid: Int, pid: Int, removeFromPage: Int?, account: ArticleAccount) =
            onChange?.invoke(tid, pid, removeFromPage)
                ?: if (removeFromPage != null) onRemoveBookmark(tid, removeFromPage) else onAddBookmark(tid, pid)

        override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean): Result<VoteOutcome> =
            onVote(tid, pid, isUpvote)

        override suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData?): Result<Unit> =
            onCacheThread(param, pageData)
    }
}
