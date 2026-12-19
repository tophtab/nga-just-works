package gov.anzong.androidnga.ui.topic

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.TopicListParam
import java.io.IOException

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
}
