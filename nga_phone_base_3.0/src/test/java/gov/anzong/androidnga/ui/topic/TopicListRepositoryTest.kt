package gov.anzong.androidnga.ui.topic

import com.justwen.androidnga.base.network.retrofit.converter.NgaGbkDecoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.TopicListParam
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.Charset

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
