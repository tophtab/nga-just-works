package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.ui.topic.TopicListRepository
import gov.anzong.androidnga.ui.topic.TopicRepoResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleAccount
import java.util.concurrent.atomic.AtomicInteger

class FavoriteBookmarkCacheTest {

    private fun pageJson(totalRows: Int?, perPage: Int?, vararg entries: Pair<Int, Int>): String {
        val rows = entries.mapIndexed { idx, (tid, pid) ->
            val postPart = if (pid > 0) ""","__P":{"pid":$pid}""" else ""","__P":[]"""
            """"$idx":{"tid":$tid$postPart}"""
        }.joinToString(",")
        val meta = buildList {
            if (totalRows != null) add(""""__ROWS":$totalRows""")
            if (perPage != null) add(""""__T__ROWS_PAGE":$perPage""")
        }.joinToString(",")
        val prefix = if (meta.isEmpty()) "" else "$meta,"
        return """{"data":{$prefix"__T":{$rows}}}"""
    }

    @Test fun parallelScanFetchesPageOneFirstThenPagesTwoToTwentyWithMaxConcurrencyFourAndLowestPageWins() = runBlocking(Dispatchers.Default) {
        val inFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val requested = mutableListOf<Int>()
        val pageOneFinished = AtomicInteger(0)
        var pageTwoStartedBeforePageOneFinished = false

        val index = loadFavoriteIndex { page ->
            synchronized(requested) { requested += page }
            if (page > 1 && pageOneFinished.get() == 0) pageTwoStartedBeforePageOneFinished = true
            val current = inFlight.incrementAndGet()
            maxConcurrent.accumulateAndGet(current, ::maxOf)
            try {
                // Reverse delay so higher pages finish earlier in each batch, exercising ascending merge order.
                delay((5L - (page % 4)) * 10L)
                when (page) {
                    3 -> pageJson(20, 1, 77 to 42, 300 to 0)
                    15 -> pageJson(20, 1, 77 to 42, 77 to 0, 1500 to 0)
                    else -> pageJson(20, 1, 1000 + page to 0)
                }
            } finally {
                if (page == 1) pageOneFinished.set(1)
                inFlight.decrementAndGet()
            }
        }

        assertFalse(pageTwoStartedBeforePageOneFinished)
        assertEquals(1, requested.first())
        assertEquals((1..20).toSet(), requested.toSet())
        assertEquals(20, requested.size)
        assertTrue("Expected parallel batches, saw maxConcurrent=${maxConcurrent.get()}", maxConcurrent.get() in 2..4)
        assertEquals(mapOf(42 to 3, 0 to 15), index[77])
        assertEquals(mapOf(0 to 3), index[300])
        assertEquals(mapOf(0 to 15), index[1500])
    }

    @Test fun missingOrNonPositiveTotalsFallBackToSequentialProbing() = runBlocking(Dispatchers.Default) {
        for ((rows, perPage) in listOf(null to null, 0 to 1, 2 to 0, -5 to 1)) {
            val inFlight = AtomicInteger(0)
            val maxConcurrent = AtomicInteger(0)
            val order = mutableListOf<Int>()
            val index = loadFavoriteIndex { page ->
                val cur = inFlight.incrementAndGet()
                maxConcurrent.accumulateAndGet(cur, ::maxOf)
                try {
                    order += page
                    delay(5L)
                    when (page) {
                        1 -> pageJson(rows, perPage, 101 to 0)
                        2 -> pageJson(rows, perPage, 102 to 5)
                        else -> """{"error":{"0":"无此页"}}"""
                    }
                } finally {
                    inFlight.decrementAndGet()
                }
            }
            assertEquals(1, maxConcurrent.get())
            assertEquals(listOf(1, 2, 3), order)
            assertEquals(mapOf(101 to mapOf(0 to 1), 102 to mapOf(5 to 2)), index)
        }
    }

    @Test fun duplicateOrErrorPagesInParallelBatchRejectScan() = runBlocking(Dispatchers.Default) {
        val invalidPages = listOf(
            pageJson(5, 1, 101 to 0), // duplicate of page 1
            """{"error":{"0":"需要登录"}}""",
            """{"data":{"__T":[],"__ROWS":5,"__T__ROWS_PAGE":1}}""",
            "<html>502</html>",
        )
        for (badBody in invalidPages) {
            val result = runCatching {
                loadFavoriteIndex { page ->
                    when (page) {
                        1 -> pageJson(5, 1, 101 to 0)
                        3 -> badBody
                        else -> pageJson(5, 1, 100 + page to 0)
                    }
                }
            }
            assertTrue("Expected failure for $badBody", result.isFailure)
        }
    }

    @Test fun storeTtlExpiryAndSingleFlightDeduplication() = runBlocking(Dispatchers.Default) {
        var now = 1_000L
        val store = FavoriteBookmarkStore(clock = { now })
        val key = FavoriteBookmarkStore.Key("42", FavoriteBookmarkStore.normalizeOrigin("https://bbs.nga.cn/"))
        val calls = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()

        val concurrent = (1..5).map {
            async {
                store.getOrLoad(key) {
                    calls.incrementAndGet()
                    gate.await()
                    mapOf(77 to mapOf(0 to 2))
                }
            }
        }
        delay(20L)
        gate.complete(Unit)
        val results = concurrent.awaitAll()
        assertEquals(1, calls.get())
        assertTrue(results.all { it == mapOf(77 to mapOf(0 to 2)) })

        now += FavoriteBookmarkStore.DEFAULT_TTL_MS - 1L
        assertEquals(mapOf(77 to mapOf(0 to 2)), store.getOrLoad(key) { calls.incrementAndGet(); emptyMap() })
        assertEquals(1, calls.get())

        now += 1L
        assertEquals(mapOf(88 to mapOf(0 to 1)), store.getOrLoad(key) { calls.incrementAndGet(); mapOf(88 to mapOf(0 to 1)) })
        assertEquals(2, calls.get())
    }

    @Test fun repositoryCachesAcrossThreadsIsolatesAccountAndOriginAndRefreshesDirtyPagesOnDelete() = runBlocking {
        var now = 0L
        val store = FavoriteBookmarkStore(clock = { now })
        var activeAccount = ArticleAccount.from(true, "42", "cid-42")
        var activeDomain = "https://bbs.nga.cn"
        val pageRequests = AtomicInteger(0)
        val postCalls = mutableListOf<Map<String, String>>()
        var serverPages = mapOf(
            1 to pageJson(2, 1, 1001 to 0),
            2 to pageJson(2, 1, 1002 to 0, 1001 to 55),
        )

        fun createRepo() = DefaultArticlePageRepository(
            ioDispatcher = Dispatchers.Unconfined,
            favoriteStore = store,
            originProvider = { activeDomain },
            activeDomainProvider = { activeDomain },
            isCurrentAccount = { it.sameCredentials(activeAccount) },
            favoritePageLoader = { _, page, _ ->
                pageRequests.incrementAndGet()
                serverPages[page] ?: """{"error":{"0":"无此页"}}"""
            },
            bookmarkPoster = { _, fields ->
                postCalls += fields
                """{"data":{"0":"操作成功"}}"""
            },
        )

        val repo1 = createRepo()
        val repo2 = createRepo()
        // Cold scan populates full index (2 HTTP calls).
        assertEquals(mapOf(0 to 1, 55 to 2), repo1.findBookmark(1001, activeAccount).getOrThrow())
        assertEquals(2, pageRequests.get())
        // Second reader / thread hits memory with 0 HTTP calls.
        assertEquals(mapOf(0 to 2), repo2.findBookmark(1002, activeAccount).getOrThrow())
        assertEquals(2, pageRequests.get())

        // Adding a bookmark updates cached membership for menu opens (0 scan calls) and marks pages dirty.
        assertTrue(repo1.changeBookmark(1003, 0, null, activeAccount).isSuccess)
        assertEquals(mapOf(0 to 1), repo2.findBookmark(1003, activeAccount).getOrThrow())
        assertEquals(2, pageRequests.get())

        // Server page coordinates shifted after add; deleting refreshes coordinates before posting.
        serverPages = mapOf(
            1 to pageJson(3, 1, 1003 to 0),
            2 to pageJson(3, 1, 1001 to 0),
            3 to pageJson(3, 1, 1002 to 0, 1001 to 55),
        )
        assertTrue(repo2.changeBookmark(1002, 0, 2, activeAccount).isSuccess)
        assertEquals(5, pageRequests.get()) // 2 initial + 3 refresh pages
        assertEquals("3", postCalls.last()["page"])
        assertEquals("1002", postCalls.last()["tidarray"])

        // Switching account never leaks previous account's cache.
        val accountB = ArticleAccount.from(true, "99", "cid-99")
        activeAccount = accountB
        serverPages = mapOf(1 to pageJson(1, 1, 2001 to 0))
        assertEquals(emptyMap<Int, Int>(), repo1.findBookmark(1001, accountB).getOrThrow())
        assertEquals(mapOf(0 to 1), repo1.findBookmark(2001, accountB).getOrThrow())
        assertEquals(6, pageRequests.get())

        // Switching origin isolates cache and rejects mismatched domain.
        activeDomain = "https://nga.178.com"
        serverPages = mapOf(1 to pageJson(1, 1, 3001 to 0))
        assertEquals(emptyMap<Int, Int>(), repo1.findBookmark(2001, accountB).getOrThrow())
        assertEquals(mapOf(0 to 1), repo1.findBookmark(3001, accountB).getOrThrow())
        assertEquals(7, pageRequests.get())
    }

    @Test fun removingFavoriteFromTopicListInvalidatesSharedStoreForActiveAccount() = runBlocking {
        val store = FavoriteBookmarkStore(clock = { 0L })
        val account = ArticleAccount.from(true, "42", "cid-42")
        val requests = AtomicInteger(0)
        val readerRepo = DefaultArticlePageRepository(
            ioDispatcher = Dispatchers.Unconfined,
            favoriteStore = store,
            originProvider = { "https://bbs.nga.cn" },
            activeDomainProvider = { "https://bbs.nga.cn" },
            isCurrentAccount = { it.sameCredentials(account) },
            favoritePageLoader = { _, _, _ ->
                if (requests.incrementAndGet() == 1) pageJson(1, 35, 500 to 0) else """{"data":{"__T":[]}}"""
            },
        )
        val topicRepo = TopicListRepository(
            postForm = { "操作成功" },
            favoriteStore = store,
            currentOwnerProvider = { "42" },
        )

        assertEquals(mapOf(0 to 1), readerRepo.findBookmark(500, account).getOrThrow())
        assertEquals(1, requests.get())

        val removed = topicRepo.removeFavoriteTopic(ThreadPageInfo().apply { tid = 500; page = 1 })
        assertEquals(TopicRepoResult.Success("操作成功！"), removed)

        assertEquals(emptyMap<Int, Int>(), readerRepo.findBookmark(500, account).getOrThrow())
        assertEquals(2, requests.get())
    }
}
