package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.testutil.drain
import gov.anzong.androidnga.testutil.runVmTest
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticleReaderEnvironment
import java.util.concurrent.Executor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleFailure
import sp.phone.mvp.model.thread.ArticleFailureKind
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.mvp.model.thread.ArticleSource
import sp.phone.param.ArticleListParam
import sp.phone.vote.InMemoryVoteChoiceStorage
import sp.phone.vote.PostVoteStore

class ArticlePageRetentionTest {
    @Test fun longThreadPlateausWithoutLosingForwardPrefetchOrImmediateBacktracking() = runVmTest { scope, dispatcher ->
        for (miuix in listOf(true, false)) {
            val calls = mutableListOf<Int>()
            val vm = reader(scope, dispatcher, FakeArticlePageRepository(onLoadScopedPage = { op ->
                calls += op.page
                Result.success(data(op.page, rows = 20).scoped(op))
            }))
            vm.initialize(param(), isMiuixStyle = miuix)
            val retained = mutableListOf<Int>()
            for (page in 1..100) {
                if (page > 1) vm.selectPage(page)
                drain()
                val state = vm.uiState.value
                assertEquals(page, state.currentPage)
                assertEquals(20, vm.content(page).floors.size)
                if (page <= 97) assertEquals(page + 2, vm.content(page + 2).page)
                retained += state.pages.values.filterIsInstance<ArticlePageState.Content>().size
            }
            assertEquals((1..100).toList(), calls)
            val last = vm.content(100).pageData
            vm.selectPage(1)
            drain()
            assertEquals(1, vm.content(1).page)
            assertEquals(listOf(1, 2, 3), calls.drop(100))
            vm.selectPage(100)
            drain()
            assertSame(last, vm.content(100).pageData)
            assertEquals((3..12).toList(), retained.take(10))
            assertTrue(retained.drop(10).all { it == 12 })
            assertEquals(240, vm.uiState.value.pages.values.filterIsInstance<ArticlePageState.Content>().sumOf { it.floors.size })
        }
    }

    @Test fun evictedQuoteReloadsByKnownPidAndReturnsToTheOriginWithSessionStateIntact() = runVmTest { scope, dispatcher ->
        val env = FakeArticleReaderEnvironment()
        val calls = mutableListOf<Int>()
        val vm = reader(scope, dispatcher, FakeArticlePageRepository(onLoadScopedPage = { op ->
            calls += op.page
            Result.success(data(op.page).scoped(op))
        }), env)
        vm.initialize(param()); drain()
        vm.selectPage(2); drain()
        val pid = vm.content(2).floors.single().pid
        vm.voteFloor(pid, true); vm.addBookmark(pid); drain()
        for (page in 3..20) { vm.selectPage(page); drain() }
        assertTrue(2 !in vm.uiState.value.pages)
        vm.updateDisplayPrefs(showSignatures = true); drain()
        val origin = vm.content(20).floors.single()
        assertTrue(vm.jumpFromQuote(origin, pid.toString(), "10001")); drain()
        assertEquals(2, calls.count { it == 2 })
        assertEquals(pid, vm.uiState.value.pendingAnchor?.pid)
        val reloaded = vm.content(2).floors.single()
        assertEquals(1, reloaded.voteState)
        assertTrue(reloaded.isSignatureVisible)
        assertEquals(1, vm.uiState.value.bookmark.pageFor(pid))
        vm.consumePendingAnchor(vm.uiState.value.pendingAnchor!!.token)
        assertTrue(vm.jumpFromQuote(reloaded, null, "10001")); drain()
        assertEquals(0, vm.uiState.value.pendingAnchor?.floor)
        vm.consumePendingAnchor(vm.uiState.value.pendingAnchor!!.token)
        for (page in 25..40) { vm.selectPage(page); drain() }
        for (target in listOf(reloaded, origin)) {
            vm.returnFromQuote(); drain()
            assertEquals(target.pid, vm.uiState.value.pendingAnchor?.pid)
            assertSame(target, vm.content(vm.uiState.value.currentPage).floors.single())
            vm.consumePendingAnchor(vm.uiState.value.pendingAnchor!!.token)
        }
        assertTrue(vm.uiState.value.quoteReturnAnchors.isEmpty())
        // Even an in-memory hit with both neighbours already prefetched must notice a new account.
        env.account = ArticleAccount.from(true, "43", "replacement")
        env.fingerprint = "fp-43"
        vm.selectPage(20); drain()
        assertEquals("43", vm.content(20).pageData.pagingInfo?.owner)
        assertFalse(vm.jumpFromQuote(vm.content(20).floors.single(), "700100", "10001"))
        assertEquals(null, vm.uiState.value.bookmark.pageFor(pid))
        vm.selectPage(2); drain()
        assertEquals(0, vm.content(2).floors.single().voteState)
    }

    @Test fun fallbackOnAnEvictedQuotePreservesItsPidAndReturnOperation() = runVmTest { scope, dispatcher ->
        var fallback = false
        val vm = reader(scope, dispatcher, FakeArticlePageRepository(onLoadScopedPage = { op ->
            Result.success(data(op.page).scoped(op).apply {
                if (fallback) pagingInfo = pagingInfo!!.copy(source = ArticleSource.READ_PHP)
            })
        }))
        vm.initialize(param()); drain()
        for (page in 2..20) { vm.selectPage(page); drain() }
        fallback = true
        val origin = vm.content(20).floors.single()
        assertTrue(vm.jumpFromQuote(origin, "700020", "10001"))
        val pending = vm.uiState.value.pendingAnchor!!
        drain()
        assertEquals(pending, vm.uiState.value.pendingAnchor)
        vm.consumePendingAnchor(pending.token)
        vm.returnFromQuote(); drain()
        assertEquals(origin.pid, vm.uiState.value.pendingAnchor?.pid)
    }

    @Test fun sparseOfflinePagesProtectPagerNeighboursAndNativeVideoWithoutGoingOnline() = runVmTest { scope, dispatcher ->
        val pages = listOf(1, 4, 17) + (50..80)
        val reads = mutableListOf<Int>()
        val vm = reader(scope, dispatcher, FakeArticlePageRepository(
            onLoadScopedPage = { error("Offline navigation issued an online request") },
            onLoadCachedPage = { _, page ->
                reads += page
                Result.success(data(page).apply { if (page == 1 || page >= 60) rowList!!.single().content = video })
            },
        ))
        vm.initializeCached(param(), pages); drain()
        for (page in listOf(4) + (50..59) + 17) { vm.selectPage(page); drain() }
        assertTrue(vm.uiState.value.pages.keys.containsAll(listOf(1, 4, 17, 50, 51, 59)))
        assertTrue(vm.content(1).hasNativeVideo)
        for (page in 60..80) { vm.selectPage(page); drain() }
        assertTrue(vm.uiState.value.pages.size <= 12)
        vm.selectPage(4); drain()
        assertEquals(pages, vm.uiState.value.resolvedPageNumbers)
        assertEquals(2, reads.count { it == 4 })
        assertEquals(4, vm.content(4).page)
    }

    @Test fun retiredLoaderCannotRecreateAnErrorOrClearANewerAnchorForTheSamePage() = runVmTest { scope, dispatcher ->
        for (offline in listOf(false, true)) {
            val gate = CompletableDeferred<Unit>()
            var loads = 0
            suspend fun load(page: Int, op: ArticleOperation? = null): Result<ThreadData> {
                if (page == 2 && ++loads == 1) {
                    withContext(NonCancellable) { gate.await() }
                    return Result.failure(ArticleFailure(ArticleFailureKind.NETWORK))
                }
                return Result.success(data(page).apply { if (op != null) scoped(op) })
            }
            val vm = reader(scope, dispatcher, FakeArticlePageRepository(
                onLoadScopedPage = { load(it.page, it) }, onLoadCachedPage = { _, page -> load(page) },
            ))
            if (offline) vm.initializeCached(param(), (1..30).toList()) else vm.initialize(param().apply { authorId = 42 })
            drain()
            try {
                for (page in 2..20) { vm.selectPage(page); drain() }
                assertTrue(2 !in vm.uiState.value.pages)
                if (offline) vm.jumpToAnchor(2, floor = 20)
                drain()
            } finally {
                gate.complete(Unit)
            }
            drain()
            if (offline) {
                assertEquals(20, vm.uiState.value.pendingAnchor?.floor)
                assertEquals(2, vm.content(2).page)
            } else {
                assertTrue(2 !in vm.uiState.value.pages)
            }
        }
    }

    @Test fun delayedSignatureOrBlacklistRebuildCannotRestoreEvictedBodies() = runVmTest { scope, _ ->
        for (signatures in listOf(true, false)) {
            var holdNext = false
            lateinit var held: Runnable
            val parser = Executor { task ->
                if (holdNext) { held = task; holdNext = false } else task.run()
            }.asCoroutineDispatcher()
            val vm = reader(scope, parser, FakeArticlePageRepository(onLoadScopedPage = { op ->
                Result.success(data(op.page).scoped(op))
            }))
            vm.initialize(param()); drain()
            holdNext = true
            if (signatures) vm.updateDisplayPrefs(showSignatures = true) else vm.toggleBanUser(vm.content(1).floors.single())
            drain()
            for (page in 2..20) { vm.selectPage(page); drain() }
            assertTrue(1 !in vm.uiState.value.pages)
            vm.selectPage(1); drain()
            val fresh = vm.content(1).pageData
            held.run(); drain()
            assertSame(fresh, vm.content(1).pageData)
        }
    }

    @Test fun anOldParentMustNotReappearAfterSourceSwitchAndSignatureRebuild() = runVmTest { scope, dispatcher ->
        var switch = false
        val vm = reader(scope, dispatcher, FakeArticlePageRepository(onLoadScopedPage = { op ->
            when {
                op.key.query.pid == 0 -> Result.success(reply().scoped(op).apply {
                    if (switch) pagingInfo = pagingInfo!!.copy(source = ArticleSource.READ_PHP)
                })
                switch -> Result.failure(ArticleFailure(ArticleFailureKind.ACCESS))
                else -> Result.success(data(46).scoped(op).apply { rowList!!.single().content = video })
            }
        }))
        vm.initialize(param().apply { authorId = 42 }); drain()
        assertTrue(vm.content(1).hasNativeVideo)
        switch = true
        vm.refreshCurrentPage(); drain()
        assertEquals(ArticleSource.READ_PHP, vm.content(1).pageData.pagingInfo?.source)
        assertFalse(vm.content(1).hasNativeVideo)
        vm.updateDisplayPrefs(showSignatures = true); drain()
        assertFalse(vm.content(1).hasNativeVideo)
    }

    @Test fun lateParentCompletionCannotDetachTheReplacementJobFromEviction() = runVmTest { scope, dispatcher ->
        val old = CompletableDeferred<Unit>()
        val replacement = CompletableDeferred<Unit>()
        var lookups = 0
        var cancelled = false
        val vm = reader(scope, dispatcher, FakeArticlePageRepository(onLoadScopedPage = { op ->
            when {
                op.key.query.pid > 0 -> {
                    if (++lookups == 1) withContext(NonCancellable) { old.await() }
                    else try { replacement.await() } finally { cancelled = !replacement.isCompleted }
                    Result.success(data(46).scoped(op))
                }
                op.page == 1 -> Result.success(reply().scoped(op))
                else -> Result.success(data(op.page).scoped(op))
            }
        }))
        try {
            vm.initialize(param().apply { authorId = 42 }); drain()
            for (page in 2..16) { vm.selectPage(page); drain() }
            vm.selectPage(1); drain()
            assertEquals(2, lookups)
            old.complete(Unit); drain()
            for (page in 17..32) { vm.selectPage(page); drain() }
            assertTrue(1 !in vm.uiState.value.pages)
            assertTrue(cancelled)
        } finally {
            old.complete(Unit); replacement.complete(Unit)
        }
    }

    @Test fun savingDuringAReloadNeverFallsBackToAnEvictedPage() = runVmTest { scope, dispatcher ->
        val gate = CompletableDeferred<Unit>()
        val writes = mutableListOf<ThreadData?>()
        var firstLoads = 0
        val vm = reader(scope, dispatcher, FakeArticlePageRepository(
            onLoadScopedPage = { op ->
                if (op.page == 1 && ++firstLoads == 2) gate.await()
                Result.success(data(op.page).scoped(op))
            },
            onCacheThread = { _, loaded -> writes += loaded; Result.success(Unit) },
        ))
        vm.initialize(param())
        drain()
        for (page in 2..20) { vm.selectPage(page); drain() }
        assertFalse(1 in vm.uiState.value.pages)
        vm.selectPage(1)
        drain()
        assertTrue(vm.uiState.value.pages[1] is ArticlePageState.Loading)
        vm.cacheThread()
        drain()
        val attemptsBeforeLoad = writes.size
        gate.complete(Unit)
        drain()
        assertEquals(0, attemptsBeforeLoad)
        vm.cacheThread()
        drain()
        assertSame(vm.content(1).pageData, writes.single())
    }

    private val video = "[flash=video]https://cdn.example.com/parent.mp4[/flash]"
    private fun reply() = data(1).apply {
        rowList!!.single().content = "[b]Reply to [pid=700900,10001,46]Reply[/pid] Post by 楼主 (2026-12-20 10:00)[/b]<br/>回复"
    }

    private fun reader(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        repo: ArticlePageRepository,
        env: FakeArticleReaderEnvironment = FakeArticleReaderEnvironment(),
    ) = ArticleReaderViewModel(
        repository = repo, environment = env, externalScope = scope,
        ioDispatcher = dispatcher, defaultDispatcher = dispatcher,
        voteStore = PostVoteStore(InMemoryVoteChoiceStorage()),
    )

    private fun param() = ArticleListParam().apply { tid = 10001; page = 1 }
    private fun ArticleReaderViewModel.content(page: Int) = uiState.value.pages.getValue(page) as ArticlePageState.Content
    private fun ThreadData.scoped(op: ArticleOperation) = apply {
        pagingInfo = ArticlePagingInfo.normal(op.key.query, op.page, this).copy(source = op.source)
            .withRequest(op.key.owner, op.key.generation)
    }

    private fun data(page: Int, rows: Int = 1) = ThreadData().apply {
        __ROWS = 2000; __R__ROWS_PAGE = 20; rowNum = rows
        rowList = MutableList(rows) { i ->
            ThreadRowInfo().apply {
                tid = 10001; lou = (page - 1) * 20 + i; pid = if (lou == 0) 0 else 700000 + lou
                authorid = 1000 + page; author = "楼友$page"; signature = "签名$page"; content = "[b]第 $lou 楼[/b]"
            }
        }
    }
}
