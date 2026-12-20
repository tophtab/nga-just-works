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
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.param.ArticleListParam

class ArticleReaderViewModelTest {

    private suspend fun drain() {
        repeat(16) { yield() }
    }

    private fun runVmTest(block: suspend CoroutineScope.(CoroutineScope) -> Unit) = runBlocking {
        val vmScope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(vmScope)
        } finally {
            vmScope.cancel()
        }
    }

    private fun sampleThreadData(
        tid: Int = 10001,
        subject: String = "测试帖子 &amp; 标题",
        totalRows: Int = 20,
        pageSize: Int = 20,
        rows: List<ThreadRowInfo> = listOf(
            ThreadRowInfo().apply {
                this.tid = tid
                this.fid = 7
                this.pid = 0
                this.lou = 0
                this.author = "楼主"
                this.authorid = 1001
                this.postdate = "2026-12-20 10:00"
                this.content = "[b]主楼内容[/b][img]./mon_202612/20/pic.jpg[/img]"
                this.signature = "这是签名"
                this.score = 12
                this.fromClient = "8 Pixel 9(Android 15)"
            },
            ThreadRowInfo().apply {
                this.tid = tid
                this.fid = 7
                this.pid = 50001
                this.lou = 1
                this.author = "回复者"
                this.authorid = 1002
                this.postdate = "2026-12-20 10:05"
                this.content = "一楼回复内容"
                this.score = 3
            },
        ),
    ): ThreadData = ThreadData().apply {
        this.rawData = "{\"ok\":true}"
        this.__ROWS = totalRows
        this.__R__ROWS_PAGE = pageSize
        this.rowNum = rows.size
        this.rowList = rows.toMutableList()
        this.threadInfo = ThreadPageInfo().apply {
            this.tid = tid
            this.fid = 7
            this.subject = subject
            this.author = "楼主"
            this.board = "艾泽拉斯议事厅"
        }
    }

    @Test
    fun initialLoadPopulatesPage1FloorsUpdatesTotalPagesAndTitle() = runVmTest { vmScope ->
        val repo = FakeArticlePageRepository(
            onLoadPage = { _, page, _ ->
                if (page == 1) {
                    Result.success(sampleThreadData(totalRows = 45, pageSize = 20))
                } else {
                    Result.success(
                        sampleThreadData(
                            totalRows = 45,
                            pageSize = 20,
                            rows = listOf(
                                ThreadRowInfo().apply {
                                    tid = 10001
                                    pid = 50020
                                    lou = 20
                                    author = "二页楼友"
                                    authorid = 1020
                                    content = "第二页内容"
                                },
                            ),
                        ),
                    )
                }
            },
        )
        val vm = ArticleReaderViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        vm.initialize(
            param = ArticleListParam().apply {
                tid = 10001
                page = 1
            },
            initialTitle = "初始标题",
        )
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
        val opFloor = page1.floors[0]
        assertEquals(0, opFloor.lou)
        assertEquals("主楼", opFloor.floorLabel)
        assertTrue(opFloor.isOp)
        assertEquals("楼主", opFloor.authorName)
        assertTrue(opFloor.document.blocks.isNotEmpty())
        assertTrue(opFloor.allImageUrls.any { it.contains("mon_202612/20/pic.jpg") })
        assertFalse(opFloor.isSignatureVisible)
    }

    @Test
    fun adjacentPagePrefetchLoadsPage2AutomaticallyWhenTotalPagesGreaterThanOne() = runVmTest { vmScope ->
        val loadedPages = mutableListOf<Int>()
        val repo = FakeArticlePageRepository(
            onLoadPage = { _, page, _ ->
                loadedPages.add(page)
                Result.success(
                    sampleThreadData(
                        totalRows = 60,
                        pageSize = 20,
                        rows = listOf(
                            ThreadRowInfo().apply {
                                tid = 10001
                                pid = 60000 + page
                                lou = (page - 1) * 20
                                author = "用户$page"
                                authorid = 2000 + page
                                content = "第${page}页正文"
                            },
                        ),
                    ),
                )
            },
        )
        val vm = ArticleReaderViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()

        val state = vm.uiState.value
        assertEquals(3, state.totalPages)
        assertTrue(state.pages[1] is ArticlePageState.Content)
        assertTrue(state.pages[2] is ArticlePageState.Content)
        assertEquals(listOf(1, 2), loadedPages)
        val page2 = state.pages[2] as ArticlePageState.Content
        assertEquals(60002, page2.floors.single().pid)
    }

    @Test
    fun errorStateOnFailedLoadThenRecoversOnRefreshCurrentPage() = runVmTest { vmScope ->
        var attempts = 0
        val repo = FakeArticlePageRepository(
            onLoadPage = { _, _, _ ->
                attempts++
                if (attempts == 1) {
                    Result.failure(IllegalStateException("网络超时"))
                } else {
                    Result.success(sampleThreadData(totalRows = 10, pageSize = 20))
                }
            },
        )
        val vm = ArticleReaderViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()

        val failed = vm.uiState.value.pages[1]
        assertTrue(failed is ArticlePageState.Error)
        assertEquals("网络超时", (failed as ArticlePageState.Error).message)

        vm.refreshCurrentPage()
        drain()

        val recovered = vm.uiState.value.pages[1]
        assertTrue(recovered is ArticlePageState.Content)
        assertEquals(2, (recovered as ArticlePageState.Content).floors.size)
        assertEquals(2, attempts)
    }

    @Test
    fun generationFencingCancelsStaleLoadAndPreventsOverwriteOnUpdateParam() = runVmTest { vmScope ->
        val staleDeferred = CompletableDeferred<Result<ThreadData>>()
        var staleCancelled = false

        val repo = FakeArticlePageRepository(
            onLoadPage = { param, _, _ ->
                if (param.tid == 10001) {
                    try {
                        staleDeferred.await()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        staleCancelled = true
                        throw e
                    }
                } else {
                    Result.success(
                        sampleThreadData(
                            tid = 20002,
                            subject = "新帖子标题",
                            totalRows = 15,
                            pageSize = 20,
                            rows = listOf(
                                ThreadRowInfo().apply {
                                    tid = 20002
                                    pid = 90001
                                    lou = 0
                                    author = "新楼主"
                                    authorid = 3001
                                    content = "新帖子内容"
                                },
                            ),
                        ),
                    )
                }
            },
        )
        val vm = ArticleReaderViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
        drain()
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Loading)

        vm.updateParam(ArticleListParam().apply { tid = 20002; page = 1; authorId = 3001 })
        drain()

        // Even if the deferred completes late, stale data must never overwrite the new state.
        staleDeferred.complete(
            Result.success(
                sampleThreadData(
                    tid = 10001,
                    subject = "过期旧帖子",
                    totalRows = 10,
                ),
            ),
        )
        drain()

        assertTrue(staleCancelled)
        val state = vm.uiState.value
        assertEquals(20002, state.tid)
        assertEquals("新帖子标题", state.title)
        assertTrue(state.isAuthorOnly)
        val page1 = state.pages[1] as ArticlePageState.Content
        assertEquals(90001, page1.floors.single().pid)
    }

    @Test
    fun toggleBookmarkAndVoteFloorUpdateStateAndEmitEvents() = runVmTest { vmScope ->
        val repo = FakeArticlePageRepository(
            onLoadPage = { _, _, _ -> Result.success(sampleThreadData(totalRows = 10, pageSize = 20)) },
            onToggleBookmark = { _, _, currentlyBookmarked -> Result.success(!currentlyBookmarked) },
            onVote = { _, _, isUpvote -> Result.success(if (isUpvote) "赞同成功" else "反对成功") },
        )
        val vm = ArticleReaderViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        val collectedEvents = mutableListOf<ArticleReaderEvent>()
        val collector = launch(Dispatchers.Unconfined) {
            vm.events.collect { collectedEvents.add(it) }
        }
        try {
            vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 })
            drain()
            assertFalse(vm.uiState.value.isFavorited)

            vm.toggleBookmark()
            drain()
            assertTrue(vm.uiState.value.isFavorited)
            assertTrue(collectedEvents.any { it is ArticleReaderEvent.ShowMessage && it.message == "已收藏" })

            vm.voteFloor(pid = 50001, isUpvote = true)
            drain()
            val page1 = vm.uiState.value.pages[1] as ArticlePageState.Content
            val votedFloor = page1.floors.first { it.pid == 50001 }
            assertEquals(4, votedFloor.score)
            assertTrue(
                collectedEvents.any {
                    it is ArticleReaderEvent.VoteUpdated && it.pid == 50001 && it.message == "赞同成功"
                },
            )
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun updateDisplayPrefsUpdatesFontImagesAvatarsAndSignatures() = runVmTest { vmScope ->
        val repo = FakeArticlePageRepository(
            onLoadPage = { _, _, _ -> Result.success(sampleThreadData(totalRows = 10, pageSize = 20)) },
        )
        val vm = ArticleReaderViewModel(
            repository = repo,
            externalScope = vmScope,
            ioDispatcher = Dispatchers.Unconfined,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        vm.initialize(
            param = ArticleListParam().apply { tid = 10001; page = 1 },
            fontSizeSp = 16f,
            showImages = true,
            showAvatars = true,
            showSignatures = false,
        )
        drain()

        val beforeOp = (vm.uiState.value.pages[1] as ArticlePageState.Content).floors.first()
        assertFalse(beforeOp.isSignatureVisible)

        vm.updateDisplayPrefs(
            fontSizeSp = 19f,
            showImages = false,
            showAvatars = false,
            showSignatures = true,
        )
        drain()

        val state = vm.uiState.value
        assertEquals(19f, state.fontSizeSp, 0.01f)
        assertFalse(state.showImages)
        assertFalse(state.showAvatars)
        assertTrue(state.showSignatures)

        val afterOp = (state.pages[1] as ArticlePageState.Content).floors.first()
        assertTrue(afterOp.isSignatureVisible)
        assertTrue(afterOp.document.signature.any { it is PostBlock.Paragraph })
    }

    private class FakeArticlePageRepository(
        private val onLoadPage: suspend (ArticleListParam, Int, Boolean) -> Result<ThreadData>,
        private val onToggleBookmark: suspend (Int, Int, Boolean) -> Result<Boolean> = { _, _, cur -> Result.success(!cur) },
        private val onVote: suspend (Int, Int, Boolean) -> Result<String> = { _, _, _ -> Result.success("操作成功") },
        private val onCacheThread: suspend (ArticleListParam) -> Result<Unit> = { Result.success(Unit) },
    ) : ArticlePageRepository {
        override suspend fun loadPage(
            param: ArticleListParam,
            page: Int,
            forceRefresh: Boolean,
        ): Result<ThreadData> = onLoadPage(param, page, forceRefresh)

        override suspend fun toggleBookmark(
            tid: Int,
            pid: Int,
            currentlyBookmarked: Boolean,
        ): Result<Boolean> = onToggleBookmark(tid, pid, currentlyBookmarked)

        override suspend fun vote(
            tid: Int,
            pid: Int,
            isUpvote: Boolean,
        ): Result<String> = onVote(tid, pid, isUpvote)

        override suspend fun cacheThread(param: ArticleListParam): Result<Unit> = onCacheThread(param)
    }
}
