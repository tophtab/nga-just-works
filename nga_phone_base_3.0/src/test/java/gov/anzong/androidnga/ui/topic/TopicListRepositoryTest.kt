package gov.anzong.androidnga.ui.topic

import com.justwen.androidnga.base.network.retrofit.converter.NgaGbkDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.TopicListParam
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.Charset
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class TopicListRepositoryTest {

    @Test
    fun buildTopicListUrl_formatsBoardStidRecommendAndAuthorParams() {
        val boardParam = TopicListParam().apply {
            fid = -7
            recommend = 1
        }
        assertEquals(
            "https://bbs.nga.cn/thread.php?fid=-7&page=2&lite=js&noprefix&recommend=1&order_by=postdatedesc&user=1",
            buildTopicListUrl("https://bbs.nga.cn", 2, boardParam),
        )

        val stidParam = TopicListParam().apply {
            fid = -7
            stid = 12345
            favor = 1
        }
        assertEquals(
            "https://bbs.nga.cn/thread.php?favor=1&stid=12345&page=1&lite=js&noprefix",
            buildTopicListUrl("https://bbs.nga.cn", 1, stidParam),
        )
    }

    @Test
    fun loadTwentyFourList_mergesAllPagesAtomicallyAndFailsAtomicallyOnError() = runBlocking {
        val factory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo? {
                if (js == "bad") return null
                val tid = js!!.toInt()
                return TopicListInfo().apply {
                    name = "Board"
                    curTime = tid
                    addThreadPage(ThreadPageInfo().apply { this.tid = tid })
                }
            }
        }

        val okRepo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { url -> if (url.contains("page=1")) "101" else "102" },
            convertFactory = factory,
            errorMapper = { it.message ?: "err" },
            bodyErrorMapper = { "body:$it" },
        )
        val merged = okRepo.loadTwentyFourList(TopicListParam().apply { fid = -7 }, 2)
        assertTrue(merged is TopicRepoResult.Success)
        val info = (merged as TopicRepoResult.Success).data
        assertEquals("Board", info.name)
        assertEquals(102, info.curTime)
        assertEquals(listOf(101, 102), info.threadPageList.map { it.tid })

        val failRepo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { url -> if (url.contains("page=1")) "101" else "bad" },
            convertFactory = factory,
            errorMapper = { it.message ?: "err" },
            bodyErrorMapper = { "body:$it" },
        )
        val failed = failRepo.loadTwentyFourList(TopicListParam().apply { fid = -7 }, 2)
        assertEquals(TopicRepoResult.Failure("body:bad"), failed)
    }

    @Test
    fun loadTwentyFourList_mergesOutOfOrderResponsesInStrictAscendingPageOrder() = runBlocking {
        val completionOrder = Collections.synchronizedList(mutableListOf<Int>())
        val gates = (1..5).associateWith { CompletableDeferred<Unit>() }
        val factory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo {
                val p = js!!.toInt()
                return TopicListInfo().apply {
                    if (p >= 2) {
                        name = "Board-$p"
                        addSubBoard(SubBoard().apply { fid = p * 100 })
                    }
                    curTime = when (p) {
                        1 -> 1000
                        2 -> 1050
                        3 -> 1020
                        4 -> 1090
                        else -> 1010
                    }
                    addThreadPage(ThreadPageInfo().apply { tid = 100 + p })
                }
            }
        }
        val repo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { url ->
                val p = Regex("page=(\\d+)").find(url)!!.groupValues[1].toInt()
                gates.getValue(p).await()
                completionOrder += p
                p.toString()
            },
            convertFactory = factory,
            errorMapper = { it.message ?: "err" },
            bodyErrorMapper = { "body:$it" },
        )

        val deferred = async { repo.loadTwentyFourList(TopicListParam().apply { fid = -7 }, 5) }
        // Release pages in reverse order (5 -> 1); page 5 starts once one of 1..4 completes.
        for (p in listOf(4, 3, 2, 5, 1)) {
            gates.getValue(p).complete(Unit)
            delay(5)
        }
        val result = deferred.await()
        assertTrue(result is TopicRepoResult.Success)
        val info = (result as TopicRepoResult.Success).data
        assertEquals(listOf(4, 3, 2, 5, 1), completionOrder)
        assertEquals("Board-2", info.name)
        assertEquals(listOf(200), info.subBoardList.map { it.fid })
        assertEquals(1090, info.curTime)
        assertEquals(listOf(101, 102, 103, 104, 105), info.threadPageList.map { it.tid })
    }

    @Test
    fun loadTwentyFourList_cancelsSiblingPagesAndFailsAtomicallyOnIoOrParseError() = runBlocking {
        listOf(
            "io" to TopicRepoResult.Failure("page 2 timeout"),
            "parse" to TopicRepoResult.Failure("body:bad"),
        ).forEach { (mode, expected) ->
            val started = Collections.synchronizedSet(mutableSetOf<Int>())
            val cancelled = Collections.synchronizedSet(mutableSetOf<Int>())
            val siblingsReady = CompletableDeferred<Unit>()
            val factory = object : TopicConvertFactory() {
                override fun getTopicListInfo(js: String?, page: Int): TopicListInfo? {
                    if (js == "bad") return null
                    return TopicListInfo().apply {
                        name = "Board"
                        addThreadPage(ThreadPageInfo().apply { tid = js!!.toInt() })
                    }
                }
            }
            val repo = TopicListRepository(
                domainProvider = { "https://bbs.nga.cn" },
                getString = { url ->
                    val p = Regex("page=(\\d+)").find(url)!!.groupValues[1].toInt()
                    if (p == 2) {
                        siblingsReady.await()
                        if (mode == "io") throw IOException("page 2 timeout") else "bad"
                    } else {
                        started += p
                        if (started.containsAll(listOf(1, 3, 4))) {
                            siblingsReady.complete(Unit)
                        }
                        try {
                            CompletableDeferred<Unit>().await()
                            p.toString()
                        } catch (e: CancellationException) {
                            cancelled += p
                            throw e
                        }
                    }
                },
                convertFactory = factory,
                errorMapper = { it.message ?: "err" },
                bodyErrorMapper = { "body:$it" },
            )

            val result = repo.loadTwentyFourList(TopicListParam().apply { fid = -7 }, 5)
            assertEquals("Mode $mode should fail atomically", expected, result)
            assertTrue("Mode $mode should cancel in-flight siblings", cancelled.containsAll(listOf(1, 3, 4)))
        }
    }

    @Test
    fun loadTwentyFourList_propagatesExternalCancellationToInFlightPages() = runBlocking {
        val inFlight = CompletableDeferred<Unit>()
        val cancelledPages = AtomicInteger(0)
        var returnedResult: TopicRepoResult<TopicListInfo>? = null
        val repo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = {
                inFlight.complete(Unit)
                try {
                    CompletableDeferred<Unit>().await()
                    "1"
                } catch (e: CancellationException) {
                    cancelledPages.incrementAndGet()
                    throw e
                }
            },
            convertFactory = testConvertFactory(),
        )

        val job = launch {
            returnedResult = repo.loadTwentyFourList(TopicListParam().apply { fid = -7 }, 5)
        }
        inFlight.await()
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(null, returnedResult)
        assertTrue("Expected in-flight page coroutines to be cancelled", cancelledPages.get() > 0)
    }

    @Test
    fun loadTwentyFourList_fetchesConcurrentlyWithinTwoRoundTripsAndBoundsConcurrency() = runBlocking {
        val perPageDelayMs = 100L
        val totalPages = 5
        val currentInFlight = AtomicInteger(0)
        val peakInFlight = AtomicInteger(0)
        val factory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo {
                val p = js!!.toInt()
                return TopicListInfo().apply {
                    name = "24小时热帖"
                    curTime = 1000 + p
                    addThreadPage(ThreadPageInfo().apply { tid = p })
                }
            }
        }
        val repo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { url ->
                val p = Regex("page=(\\d+)").find(url)!!.groupValues[1].toInt()
                val active = currentInFlight.incrementAndGet()
                peakInFlight.accumulateAndGet(active, ::maxOf)
                try {
                    delay(perPageDelayMs)
                    p.toString()
                } finally {
                    currentInFlight.decrementAndGet()
                }
            },
            convertFactory = factory,
        )

        val startNanos = System.nanoTime()
        val result = repo.loadTwentyFourList(TopicListParam().apply { fid = -7; twentyfour = 1 }, totalPages)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

        assertTrue(result is TopicRepoResult.Success)
        val info = (result as TopicRepoResult.Success).data
        assertEquals(listOf(1, 2, 3, 4, 5), info.threadPageList.map { it.tid })
        assertEquals(TopicListRepository.TWENTY_FOUR_FETCH_CONCURRENCY, peakInFlight.get())
        assertTrue(
            "Expected <= 2 round-trip waves (< ${perPageDelayMs * 3}ms) for $totalPages pages, but took ${elapsedMs}ms",
            elapsedMs < perPageDelayMs * 3,
        )
    }

    @Test
    fun removeFavoriteTopic_handlesPidTidFormattingAndErrors() = runBlocking {
        var captured: Map<String, String>? = null
        val repo = TopicListRepository(
            postForm = { fields ->
                captured = fields
                "操作成功"
            },
        )
        val item = ThreadPageInfo().apply {
            tid = 500
            pid = 99
            page = 3
        }
        val result = repo.removeFavoriteTopic(item)
        assertEquals(TopicRepoResult.Success("操作成功！"), result)
        assertEquals("500_99", captured?.get("tidarray"))
        assertEquals("3", captured?.get("page"))

        val offlineRepo = TopicListRepository(
            postForm = { throw IOException("offline") },
        )
        assertEquals(
            TopicRepoResult.Failure("移出收藏失败，请检查网络后重试"),
            offlineRepo.removeFavoriteTopic(item),
        )
    }

    @Test
    fun loadTopicList_allowsNullErrorMessageFromErrorMappersWithoutThrowing() = runBlocking {
        val factory = object : TopicConvertFactory() {
            override fun getTopicListInfo(js: String?, page: Int): TopicListInfo? = null
        }

        val bodyErrorRepo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { "{}" },
            convertFactory = factory,
            errorMapper = { null },
            bodyErrorMapper = { null },
        )
        assertEquals(
            TopicRepoResult.Failure(null),
            bodyErrorRepo.loadTopicList(1, TopicListParam().apply { fid = -7 }),
        )

        val exceptionRepo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { throw IOException("boom") },
            convertFactory = factory,
            errorMapper = { null },
            bodyErrorMapper = { null },
        )
        assertEquals(
            TopicRepoResult.Failure(null),
            exceptionRepo.loadTopicList(1, TopicListParam().apply { fid = -7 }),
        )
    }

    @Test
    fun loadTopicList_treatsNoMorePagesEnvelopeOnAppendAsEndOfList() = runBlocking {
        val payloads = listOf(
            """window.script_muti_get_var_store={"data":{"__MESSAGE":{"0":"提示信息","1":"无此页"}}};""",
            """{"data":{"__MESSAGE":{"0":"提示信息","1":"该版面中没有符合条件的结果"}}}""",
            """{"error":{"0":"无此页"}}""",
            """{"data":{"__MESSAGE":{"1":"找不到主题"}}}""",
        )
        val converter = testConvertFactory()
        for (payload in payloads) {
            val repo = TopicListRepository(
                domainProvider = { "https://bbs.nga.cn" },
                getString = { payload },
                convertFactory = converter,
                errorMapper = { it.message },
                bodyErrorMapper = { "unexpected error" },
            )
            val result = repo.loadTopicList(2, TopicListParam().apply { favor = 1 })
            assertTrue("Expected end-of-list success for $payload", result is TopicRepoResult.Success)
            val info = (result as TopicRepoResult.Success).data
            assertTrue(info.threadPageList.isEmpty())
            assertFalse(info.hasNextPage())
        }
    }

    @Test
    fun loadTopicList_treatsEmptyFavoritesFirstPageMessageAsEmptySuccess() = runBlocking {
        val repo = TopicListRepository(
            domainProvider = { "https://bbs.nga.cn" },
            getString = { """{"data":{"__MESSAGE":{"0":"提示信息","1":"没有符合条件的结果"}}}""" },
            convertFactory = testConvertFactory(),
            errorMapper = { it.message },
            bodyErrorMapper = { "没有符合条件的结果" },
        )
        val result = repo.loadTopicList(1, TopicListParam().apply { favor = 1 })
        assertTrue(result is TopicRepoResult.Success)
        val info = (result as TopicRepoResult.Success).data
        assertTrue(info.threadPageList.isEmpty())
        assertFalse(info.hasNextPage())
    }

    @Test
    fun loadTopicList_keepsRealServerAndNetworkErrorsAsFailuresOnAppend() = runBlocking {
        val errorPayloads = listOf(
            """{"data":{"__MESSAGE":{"0":"提示信息","1":"未登录"}}}""",
            """{"data":{"__MESSAGE":{"0":"提示信息","1":"没有权限"}}}""",
            "<html>502 Bad Gateway 无此页</html>",
            "",
        )
        val converter = testConvertFactory()
        for (payload in errorPayloads) {
            val repo = TopicListRepository(
                domainProvider = { "https://bbs.nga.cn" },
                getString = { payload },
                convertFactory = converter,
                errorMapper = { it.message },
                bodyErrorMapper = { "server failure" },
            )
            val result = repo.loadTopicList(2, TopicListParam().apply { favor = 1 })
            assertTrue("Expected failure for $payload", result is TopicRepoResult.Failure)
        }
    }

    @Test
    fun topicConvertFactory_computesHasNextPageFromRowsAndPageSize() {
        val converter = testConvertFactory()
        val singlePageJson = """
            {"data":{
                "__ROWS":12,
                "__T__ROWS":1,
                "__T__ROWS_PAGE":35,
                "__T":{"0":{"tid":1001,"author":"甲","authorid":"42","subject":"收藏一"}}
            }}
        """.trimIndent()
        val singlePage = converter.getTopicListInfo(singlePageJson, 1)
        assertNotNull(singlePage)
        assertFalse(singlePage!!.hasNextPage())

        val exactBoundaryJson = """
            {"data":{
                "__ROWS":35,
                "__T__ROWS":1,
                "__T__ROWS_PAGE":35,
                "__T":{"0":{"tid":1002,"author":"甲","authorid":"42","subject":"刚好一页"}}
            }}
        """.trimIndent()
        assertFalse(converter.getTopicListInfo(exactBoundaryJson, 1)!!.hasNextPage())

        val multiPageJson = """
            {"data":{
                "__ROWS":50,
                "__T__ROWS":1,
                "__T__ROWS_PAGE":35,
                "__T":{"0":{"tid":1003,"author":"甲","authorid":"42","subject":"多页收藏"}}
            }}
        """.trimIndent()
        assertTrue(converter.getTopicListInfo(multiPageJson, 1)!!.hasNextPage())
        assertFalse(converter.getTopicListInfo(multiPageJson, 2)!!.hasNextPage())

        val unknownTotalJson = """
            {"data":{
                "__T__ROWS":1,
                "__T":{"0":{"tid":1004,"author":"甲","authorid":"42","subject":"未知总数"}}
            }}
        """.trimIndent()
        assertTrue(converter.getTopicListInfo(unknownTotalJson, 1)!!.hasNextPage())
    }

    @Test
    fun topicConvertFactory_toleratesMissingForumHeaderPhpEmptyArraysAndDeletedFavoriteRows() {
        val converter = testConvertFactory()
        val pageJson = """
            window.script_muti_get_var_store={
                "data":{
                    "__CU":[],
                    "__F":[],
                    "__ROWS":"40",
                    "__T__ROWS":3,
                    "__T__ROWS_PAGE":35,
                    "__T":{
                        "0":{"tid":2001,"author":"","authorid":"","subject":"已删除作者为空","topic_misc_var":[],"__P":[]},
                        "1":{"error":"找不到主题"},
                        "3":{"tid":2002,"author":"#anony_short","authorid":null,"subject":"跳过缺口后的收藏"}
                    }
                },
                "time":1700000000
            };
        """.trimIndent()

        val parsed = converter.getTopicListInfo(pageJson, 2)
        assertNotNull(parsed)
        assertEquals(listOf(2001, 2002), parsed!!.threadPageList.map { it.tid })
        assertEquals(0, parsed.threadPageList[0].authorId)
        assertEquals("#anony_short", parsed.threadPageList[1].author)
        assertFalse(parsed.hasNextPage())

        val emptyArrayTopicsJson = """{"data":{"__T":[]}}"""
        val emptyParsed = converter.getTopicListInfo(emptyArrayTopicsJson, 2)
        assertNotNull(emptyParsed)
        assertTrue(emptyParsed!!.threadPageList.isEmpty())
        assertFalse(emptyParsed.hasNextPage())
    }

    @Test
    fun topicConvertFactory_parsesGbkPayloadWithEmbeddedUtf8JdataAndTj() {
        val gbk = Charset.forName("GBK")
        val raw = ByteArrayOutputStream().apply {
            write("""{"data":{"__F":{"fid":428,"name":"手机/页游讨论"},"__ROWS":55,"__T__ROWS":1,"__T__ROWS_PAGE":35,"__T":{"0":{"tid":11828336,"fid":635,"author":"yeshanglcx","authorid":"6548667","subject":"手游评分版","jdata":"{\"skw\": \"""".toByteArray(gbk))
            write("手游评分版".toByteArray(Charsets.UTF_8))
            write("""\"}","topic_misc_var":{"3":571,"1":33},"parent":{"0":635,"2":"版面镜像"},"__TJ":{"skw":"""".toByteArray(gbk))
            write("手游评分版".toByteArray(Charsets.UTF_8))
            write(""""}}}},"encode":"GBK","time":1700000000}""".toByteArray(gbk))
        }.toByteArray()

        val decoded = NgaGbkDecoder.decode(raw)
        val parsed = testConvertFactory().getTopicListInfo(decoded, 1)
        assertNotNull(parsed)
        assertEquals("手机/页游讨论", parsed!!.name)
        assertEquals(1, parsed.threadPageList.size)
        assertEquals(11828336, parsed.threadPageList[0].tid)
        assertEquals("手游评分版", parsed.threadPageList[0].subject)
        assertEquals("版面镜像", parsed.threadPageList[0].board)
    }

    private fun testConvertFactory(): TopicConvertFactory = object : TopicConvertFactory() {
        override fun filter(data: TopicListInfo) = Unit
        override fun sort(listInfo: TopicListInfo) = Unit
        override fun shouldFilterSubBoard(): Boolean = false
    }
}
