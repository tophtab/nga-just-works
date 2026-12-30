package sp.phone.profile

import com.alibaba.fastjson2.JSON
import gov.anzong.androidnga.ui.reader.ArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderEnvironment
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.VoteOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleAccount
import sp.phone.mvp.model.thread.ArticleOperation
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.param.ArticleListParam
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executor

class AuthorLocationRepositoryAndStoreTest {

    @Rule
    @JvmField
    val tempDir = TemporaryFolder()

    private val sessionA = ProfileSession.create("https://bbs.nga.cn", "7", "secret-cid-a", "FixtureUA")!!
    private val sessionB = ProfileSession.create("https://bbs.nga.cn", "8", "secret-cid-b", "FixtureUA")!!

    private class PendingCall(
        val session: ProfileSession,
        val author: Int,
        val callback: (ProfileLocationResult) -> Unit,
    ) {
        var cancelled = false
        fun finish(result: ProfileLocationResult) = callback(result)
    }

    private class Scheduled(val deadline: Long, val delay: Long, val action: Runnable) {
        var cancelled = false
    }

    private class Harness(
        var session: ProfileSession? = null,
        var now: Long = 1_700_000_000_000L,
        persistDelayMillis: Long = 2_000L,
    ) {
        var elapsed = 1_000L
        val calls = mutableListOf<PendingCall>()
        val persisted = mutableListOf<List<AuthorLocationCache.Entry>>()
        private val scheduled = mutableListOf<Scheduled>()
        val scheduledDelay: Long? get() = scheduled.filterNot { it.cancelled }.minOfOrNull { it.delay }

        val repo = AuthorLocationRepository(
            transport = AuthorLocationRepository.Transport { s, author, cb ->
                val call = PendingCall(s, author, cb)
                calls.add(call)
                AuthorLocationRepository.Cancellation { call.cancelled = true }
            },
            clock = { now },
            elapsedClock = { elapsed },
            sessionSource = { session },
            completionExecutor = Executor { it.run() },
            scheduler = AuthorLocationRepository.Scheduler { action, delay ->
                val entry = Scheduled(elapsed + delay, delay, action)
                scheduled.add(entry)
                AuthorLocationRepository.Cancellation { entry.cancelled = true }
            },
            persist = { persisted.add(it) },
            interval = { 300L },
            persistDelayMillis = persistDelayMillis,
        ).apply { restore(emptyList()) }

        fun advanceAndRunWakeup(ms: Long) {
            val target = elapsed + ms
            while (true) {
                val next = scheduled.filterNot { it.cancelled }.filter { it.deadline <= target }.minByOrNull { it.deadline }
                    ?: break
                scheduled.remove(next)
                elapsed = next.deadline
                next.action.run()
            }
            elapsed = target
        }
    }

    @Test
    fun storeMatchesFrozenLegacyGoldenAndEnforcesTtlAndRateLimitEviction() {
        val golden = javaClass.getResourceAsStream("/json-legacy/author-locations.json")!!
            .readBytes().toString(StandardCharsets.UTF_8)
        val input = tempDir.newFile("golden-in.json").apply { writeText(golden, StandardCharsets.UTF_8) }
        val entries = AuthorLocationStore(input).read()
        assertEquals(5, entries.size)
        assertEquals(AuthorLocationCache.Kind.NETWORK_FAILURE, entries[3].kind)
        assertNull(entries[1].location)

        val output = File(tempDir.root, "nested/golden-out.json")
        AuthorLocationStore(output).write(entries)
        val writtenText = output.readText(StandardCharsets.UTF_8)
        assertEquals(JSON.parseObject(golden), JSON.parseObject(writtenText))
        assertFalse(JSON.parseObject(writtenText).getJSONArray("entries").getJSONObject(1).containsKey("location"))
        assertFalse(writtenText.contains("secret-cid-a") || writtenText.contains("FixtureUA"))

        // Expiry boundaries & RATE_LIMIT survival under 1000-entry churn.
        val now = 1_700_000_000_000L
        val cache = AuthorLocationCache()
        cache.pause(sessionA, now, now + AuthorLocationCache.RATE_LIMIT_MILLIS)
        for (uid in 1..AuthorLocationCache.MAX_ENTRIES + 5) {
            cache.observe(AuthorLocationCache.Key(sessionB, uid), "上海", now)
        }
        assertTrue(cache.isPaused(sessionA, now + AuthorLocationCache.RATE_LIMIT_MILLIS - 1))
        assertFalse(cache.isPaused(sessionA, now + AuthorLocationCache.RATE_LIMIT_MILLIS))
        assertEquals("上海", cache.get(AuthorLocationCache.Key(sessionB, AuthorLocationCache.MAX_ENTRIES + 5), now + AuthorLocationCache.FRESH_MILLIS - 1)?.location)
        assertNull(cache.get(AuthorLocationCache.Key(sessionB, AuthorLocationCache.MAX_ENTRIES + 5), now + AuthorLocationCache.FRESH_MILLIS))
    }

    @Test
    fun repositoryEnforcesSingleFlightPacingBackoffCircuitBreakAndLifecycle() {
        val h = Harness(session = sessionA)
        val owner = h.repo.createOwner().apply { setForeground(true) }
        var latest: AuthorLocationRepository.Snapshot = AuthorLocationRepository.Snapshot.empty()
        val sub = h.repo.subscribe(listOf(10, 20, 30), online = true, owner = owner, listener = { latest = it })

        // Single-flight: only author 10 starts; after completion 300ms pacing delays author 20.
        assertEquals(listOf(10), h.calls.map { it.author })
        h.calls[0].finish(ProfileLocationResult.success("广东"))
        assertEquals("广东", latest.location(10, h.now))
        assertEquals(300L, h.scheduledDelay)
        assertEquals(1, h.calls.size)

        // Network failure re-enqueues to tail (after 30) and retries once before 30s cooldown.
        h.advanceAndRunWakeup(300L)
        assertEquals(20, h.calls.last().author)
        h.calls.last().finish(ProfileLocationResult.networkFailure())
        h.advanceAndRunWakeup(300L)
        assertEquals(30, h.calls.last().author)

        // Backgrounding cancels in-flight call (30); resuming re-dispatches without consuming attempt.
        owner.setForeground(false)
        assertTrue(h.calls.last().cancelled)
        h.calls.last().finish(ProfileLocationResult.networkFailure())
        owner.setForeground(true)
        h.advanceAndRunWakeup(300L)
        assertEquals(20, h.calls.last().author) // retry #1 of 20
        h.calls.last().finish(ProfileLocationResult.networkFailure()) // 2nd failure -> 30s cooldown
        h.advanceAndRunWakeup(300L)
        assertEquals(30, h.calls.last().author) // 30 retried after background cancel

        // 429 rate limit pauses session for >= 30 min and persists pause.
        h.calls.last().finish(ProfileLocationResult.rateLimit(h.now + AuthorLocationCache.RATE_LIMIT_MILLIS))
        assertTrue(h.persisted.last().any { it.kind == AuthorLocationCache.Kind.RATE_LIMIT })
        val countAfter429 = h.calls.size
        h.repo.subscribe(listOf(40), online = true, owner = owner, listener = {})
        h.advanceAndRunWakeup(300L)
        assertEquals(countAfter429, h.calls.size)
        sub.close()

        // SESSION_REJECTED stops all subsequent requests for that session.
        h.session = sessionB
        h.repo.synchronizeSession()
        h.repo.subscribe(listOf(50, 60), online = true, owner = owner, listener = {})
        h.advanceAndRunWakeup(300L)
        assertEquals(50, h.calls.last().author)
        val beforeReject = h.calls.size
        h.calls.last().finish(ProfileLocationResult.rejected())
        h.advanceAndRunWakeup(300L)
        assertEquals(beforeReject, h.calls.size)
        owner.close()
    }

    @Test
    fun coalescesBurstWritesAndFlushesOnIdleTimerBackgroundAndRateLimit() {
        // Short burst finishes within persistDelayMillis -> 0 writes mid-burst, 1 write on idle.
        val shortH = Harness(session = sessionA)
        val shortOwner = shortH.repo.createOwner().apply { setForeground(true) }
        shortH.repo.subscribe(listOf(1, 2, 3), online = true, owner = shortOwner, listener = {})
        for (i in 0 until 3) {
            shortH.calls.last().finish(ProfileLocationResult.success("地$i"))
            if (i < 2) {
                assertEquals(0, shortH.persisted.size)
                shortH.advanceAndRunWakeup(300L)
            }
        }
        assertEquals(1, shortH.persisted.size)
        assertEquals(3, shortH.persisted.single().size)
        shortH.advanceAndRunWakeup(2_000L)
        assertEquals(1, shortH.persisted.size) // stale/cancelled timer does not double-flush

        // 20-author burst with 300ms pacing & 2000ms window coalesces 20 writes down to 3 (timer + idle).
        val burstH = Harness(session = sessionA)
        val burstOwner = burstH.repo.createOwner().apply { setForeground(true) }
        burstH.repo.subscribe((1..20).toList(), online = true, owner = burstOwner, listener = {})
        for (i in 0 until 20) {
            burstH.calls.last().finish(ProfileLocationResult.success("省$i"))
            if (i < 19) burstH.advanceAndRunWakeup(300L)
        }
        assertTrue("expected 1..3 writes, got ${burstH.persisted.size}", burstH.persisted.size in 1..3)
        assertEquals(20, burstH.persisted.last().size)

        // Backgrounding and RATE_LIMIT flush dirty observations immediately.
        val lifeH = Harness(session = sessionA)
        val lifeOwner = lifeH.repo.createOwner().apply { setForeground(true) }
        lifeH.repo.subscribe(listOf(10, 20, 30), online = true, owner = lifeOwner, listener = {})
        lifeH.calls.last().finish(ProfileLocationResult.success("北京"))
        assertEquals(0, lifeH.persisted.size)
        lifeOwner.setForeground(false)
        assertEquals(1, lifeH.persisted.size)
        lifeOwner.setForeground(true)
        lifeH.advanceAndRunWakeup(300L)
        lifeH.calls.last().finish(ProfileLocationResult.rateLimit(lifeH.now + AuthorLocationCache.RATE_LIMIT_MILLIS))
        assertEquals(2, lifeH.persisted.size)
        assertTrue(lifeH.persisted.last().any { it.kind == AuthorLocationCache.Kind.RATE_LIMIT })
        lifeOwner.close()
    }

    @Test
    fun readerViewModelDeliversPrefetchedPagesRespectsCacheModeAndClearsOnSessionInvalidation() = runBlocking {
        val h = Harness(session = sessionA)
        val client = AuthorLocationService.clientFor(h.repo, clock = { h.now })
        fun pageData(uid: Int, totalRows: Int = 60) = ThreadData().apply {
            __ROWS = totalRows; __R__ROWS_PAGE = 20; rowNum = 1
            rowList = mutableListOf(ThreadRowInfo().apply {
                tid = 1; pid = uid; lou = 0; author = "u$uid"; authorid = uid; content = "hi"
            })
        }
        fun ThreadData.withScopedPaging(op: ArticleOperation) = apply {
            pagingInfo = ArticlePagingInfo.normal(op.key.query, op.page, this)
                .withRequest(op.key.owner, op.key.generation)
        }
        val repo = object : ArticlePageRepository {
            override suspend fun loadCachedPage(param: ArticleListParam, page: Int) =
                Result.success(pageData(101))
            override suspend fun loadScopedPage(operation: ArticleOperation) =
                Result.success(pageData(if (operation.page == 1) 101 else 202).withScopedPaging(operation))
            override suspend fun findBookmark(tid: Int, account: ArticleAccount) = Result.success(emptyMap<Int, Int>())
            override suspend fun changeBookmark(tid: Int, pid: Int, removeFromPage: Int?, account: ArticleAccount) = Result.success("ok")
            override suspend fun vote(tid: Int, pid: Int, isUpvote: Boolean) = Result.success(VoteOutcome("ok", 1))
            override suspend fun cacheThread(param: ArticleListParam, pageData: ThreadData?) = Result.success(Unit)
        }
        val env = object : ArticleReaderEnvironment {
            override fun accountFingerprint() = "7"
            override fun captureAccount(): ArticleAccount = ArticleAccount.from(true, "7", "cid")
            override fun currentOwner() = "7"
            override fun userAgent() = "FixtureUA"
        }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val vm = ArticleReaderViewModel(repo, env, locationClient = client, externalScope = scope, ioDispatcher = Dispatchers.Unconfined, defaultDispatcher = Dispatchers.Unconfined)
            vm.initialize(ArticleListParam().apply { tid = 1; page = 1 })
            repeat(8) { yield() }
            // Still backgrounded before onReaderResumed -> no network requests yet.
            assertTrue(h.calls.isEmpty())

            val pagesBeforeLocations = vm.uiState.value.pages
            vm.onReaderResumed()
            // Page 1 (101) and prefetched page 2 (202) both delivered -> single-flight fetches 101 then 202.
            assertEquals(listOf(101), h.calls.map { it.author })
            h.calls.last().finish(ProfileLocationResult.success("北京"))
            h.advanceAndRunWakeup(300L)
            assertEquals(202, h.calls.last().author)
            h.calls.last().finish(ProfileLocationResult.success("上海"))

            // Delivering author locations must not emit a new uiState.pages map.
            assertSame(pagesBeforeLocations, vm.uiState.value.pages)
            assertEquals("北京", vm.authorLocations.value[1]?.get(101))
            assertEquals("上海", vm.authorLocations.value[2]?.get(202))

            // Account invalidation immediately clears displayed author locations without touching uiState.pages.
            h.repo.invalidateSession()
            assertSame(pagesBeforeLocations, vm.uiState.value.pages)
            assertNull(vm.authorLocations.value[1]?.get(101))
            assertNull(vm.authorLocations.value[2]?.get(202))

            // Offline cache mode shows cached location without issuing any network call.
            h.repo.synchronizeSession()
            val callsBeforeCache = h.calls.size
            val cacheVm = ArticleReaderViewModel(repo, env, locationClient = client, externalScope = scope, ioDispatcher = Dispatchers.Unconfined, defaultDispatcher = Dispatchers.Unconfined)
            cacheVm.initializeCached(ArticleListParam().apply { tid = 1; page = 1; loadCache = true }, listOf(1))
            repeat(8) { yield() }
            cacheVm.onReaderResumed()
            assertEquals(callsBeforeCache, h.calls.size)
            assertEquals("北京", cacheVm.authorLocations.value[1]?.get(101))
            assertNotNull(cacheVm.uiState.value.pages[1])
        } finally {
            scope.cancel()
        }
    }
}
