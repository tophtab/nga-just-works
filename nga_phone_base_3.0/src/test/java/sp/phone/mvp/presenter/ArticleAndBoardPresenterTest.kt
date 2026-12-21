package sp.phone.mvp.presenter

import com.alibaba.fastjson2.JSON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.viewmodel.ArticlePagePrefetchPlanner
import sp.phone.param.ArticleLinkParser
import sp.phone.param.ArticleListParam

class ArticleAndBoardPresenterTest {

    private companion object {
        const val TID = 420001
        const val SUBJECT = "离线缓存回归帖"
    }

    private fun fullThread(page: Int) = ArticleListParam().apply { tid = TID; title = SUBJECT; this.page = page }
    private fun info(tid: Int, subject: String?) = ThreadPageInfo().apply { this.tid = tid; this.subject = subject }
    private fun loadedPage() = ThreadData().apply {
        rowList = mutableListOf(ThreadRowInfo().apply { tid = TID }); rowNum = 1
        threadInfo = info(TID, SUBJECT)
        rawData = "{\"data\":{\"__T\":{\"tid\":$TID,\"subject\":\"$SUBJECT\"},\"__ROWS\":146}}"
    }

    @Test
    fun pageCacheValidatesContextMetadataRoundTripAndSnapshotIsolation() {
        assertTrue(ArticlePageCache.isCacheableContext(fullThread(0)))
        assertFalse(ArticlePageCache.isCacheableContext(null))
        assertNull(ArticlePageCache.prepare(null, loadedPage()))

        for (p in listOf(
            fullThread(3).apply { pid = 900001 }, fullThread(3).apply { authorId = 23 }, fullThread(3).apply { authorId = -1 },
            fullThread(3).apply { searchPost = 1 }, fullThread(3).apply { loadCache = true },
            fullThread(1).apply { tid = 0 }, fullThread(1).apply { tid = -1 },
        )) {
            p.topicInfo = JSON.toJSONString(info(TID, SUBJECT))
            assertFalse(ArticlePageCache.isCacheableContext(p))
            assertNull(ArticlePageCache.prepare(p, loadedPage()))
        }
        for (page in listOf(0, -1)) assertNull(ArticlePageCache.prepare(fullThread(page), loadedPage()))

        val valid = fullThread(1).apply { topicInfo = JSON.toJSONString(info(TID, SUBJECT)) }
        assertNull(ArticlePageCache.prepare(valid, null))
        for (raw in listOf(null, "", " \t\n", "\u3000", "\u00a0")) assertNull(ArticlePageCache.prepare(valid, loadedPage().apply { rawData = raw }))
        assertNull(ArticlePageCache.prepare(valid, loadedPage().apply { threadInfo = info(TID + 1, SUBJECT) }))
        for (bad in listOf(null, info(0, SUBJECT), info(TID + 1, SUBJECT), info(TID, null), info(TID, ""), info(TID, " \t\n"), info(TID, "\u3000"), info(TID, "\u00a0"))) {
            assertNull(ArticlePageCache.prepare(fullThread(1), loadedPage().apply { threadInfo = bad }))
        }
        for (desc in listOf("not-json", "{", "null", "[]", "{}", JSON.toJSONString(info(TID + 1, SUBJECT)), JSON.toJSONString(info(TID, null)), JSON.toJSONString(info(TID, "\u3000")))) {
            val p = fullThread(1).apply { topicInfo = desc }
            assertNull(ArticlePageCache.prepare(p, loadedPage())); assertEquals(desc, p.topicInfo)
        }

        val p = fullThread(7)
        val page = loadedPage().apply {
            threadInfo!!.apply { fid = -7; author = "a"; authorId = 23; lastPoster = "b"; replies = 145; postDate = 1700000000 }
        }
        val saved = ArticlePageCache.prepare(p, page)!!
        val restored = JSON.parseObject(saved.topicInfo, ThreadPageInfo::class.java)
        assertEquals(listOf(TID, SUBJECT, -7, "a", 23, "b", 145, 1700000000),
            listOf(restored.tid, restored.subject, restored.fid, restored.author, restored.authorId, restored.lastPoster, restored.replies, restored.postDate))
        val oldReader = com.alibaba.fastjson.JSON.parseObject(saved.topicInfo, ThreadPageInfo::class.java)
        assertEquals(JSON.parseObject(saved.topicInfo), JSON.parseObject(JSON.toJSONString(oldReader)))
        assertNull(p.topicInfo)

        val supplied = """{ "tid": $TID, "subject": "topic-list title", "author": "list-author", "extra": true }"""
        val p2 = fullThread(2).apply { topicInfo = supplied }
        assertEquals(supplied, ArticlePageCache.prepare(p2, loadedPage())!!.topicInfo)
        assertEquals(supplied, ArticlePageCache.prepare(p2, loadedPage().apply { threadInfo = null })!!.topicInfo)

        val selected = (fullThread(0).apply { content = "nav" }.clone() as ArticleListParam).apply { this.page = 7 }
        val data = loadedPage().apply { threadInfo!!.page = 1 }
        val snap = ArticlePageCache.prepare(selected, data)!!
        assertNotSame(selected, snap)
        selected.page = 9; selected.tid = TID + 1; selected.title = "mutated"; selected.topicInfo = "mutated"; data.threadInfo!!.subject = "mutated"
        assertEquals(listOf(7, TID, SUBJECT, "nav", SUBJECT),
            listOf(snap.page, snap.tid, snap.title, snap.content, JSON.parseObject(snap.topicInfo, ThreadPageInfo::class.java).subject))
    }

    @Test
    fun prefetchPlannerAndLinkParser() {
        // ArticlePagePrefetchPlanner
        for ((cur, tot, exp) in listOf(
            Triple(3, 6, listOf(4, 5)), Triple(3, 5, listOf(4)), Triple(3, 4, emptyList()), Triple(1, 5, listOf(2, 3)),
            Triple(4, 5, emptyList()), Triple(5, 5, emptyList()), Triple(0, 5, emptyList()), Triple(1, 0, emptyList()),
            Triple(6, 5, emptyList()), Triple(Int.MAX_VALUE - 2, Int.MAX_VALUE, listOf(Int.MAX_VALUE - 1)),
        )) assertEquals(exp, ArticlePagePrefetchPlanner.plan(cur, tot))

        // ArticleLinkParser
        assertEquals(47649154 to 1, ArticleLinkParser.parse("nga://openType=2?page=1&tid=47649154&")!!.let { it.tid to it.page })
        assertEquals(listOf(Int.MAX_VALUE, 23, 4), ArticleLinkParser.parse("nga://openType=5?pid=2147483647&tid=23&page=4")!!.let { listOf(it.pid, it.tid, it.page) })
        assertEquals(1, ArticleLinkParser.parse("nga://openType=5?pid=8")!!.page)
        assertEquals(listOf(3, 0, 0), ArticleLinkParser.parse("nga://openType=2?tid=3&tid=3&authorid=88&searchpost=1&url=https://other.test")!!.let { listOf(it.tid, it.authorId, it.searchPost) })
        assertEquals(3, ArticleLinkParser.parse("nga://openType=2?%74id=%33")!!.tid)
        for (host in listOf("nga.178.com", "bbs.ngacn.cc", "bbs.nga.cn", "ngabbs.com")) for (scheme in listOf("http", "https")) {
            val lp = ArticleLinkParser.parse("$scheme://$host/read.php?tid=10&pid=20&authorid=30&page=4&searchpost=1#reply")!!
            assertEquals(listOf(10, 20, 30, 4, 1), listOf(lp.tid, lp.pid, lp.authorId, lp.page, lp.searchPost))
        }
        for (bad in listOf(
            null, "", "nga://openType=1?tid=1", "nga://openType=3?tid=1", "nga://openType=2?pid=2", "nga://openType=5?tid=2",
            "nga://openType=2?tid=0", "nga://openType=2?tid=-1", "nga://openType=2?tid=2147483648", "nga://openType=2?tid=1&tid=2",
            "nga://openType=2?tid=1&page=0", "nga://openType=2?tid=1&page=x", "nga://openType=2?tid=1&pid=-2", "nga://openType=2?tid=",
            "nga://openType=2?tid=%31%ZZ", "nga://user@openType=2?tid=1", "nga://openType=2:80?tid=1", "nga://openType=2/read.php?tid=1",
            "nga://openType=2/?tid=1", "nga://openType%3D2?tid=1", "nga://openType=2?tid=1#extra", "nga:openType=2?tid=1",
            "other://openType=2?tid=1", "https://other.test/read.php?tid=1", "https://bbs.nga.cn.other.test/read.php?tid=1",
            "https://bbs.nga.cn@other.test/read.php?tid=1", "https://user@bbs.nga.cn/read.php?tid=1", "https://bbs.nga.cn:444/read.php?tid=1",
            "https://bbs.nga.cn/thread.php?tid=1", "https://bbs.nga.cn/%72ead.php?tid=1", "https://bbs.nga.cn/read.php?authorid=1",
            "https://bbs.nga.cn/read.php?tid=1&authorid=x",
        )) assertNull(bad, ArticleLinkParser.parse(bad))

        for (host in listOf("bbs.nga.cn", "NGA.178.COM", "ngabbs.com", "bbs.ngacn.cc")) {
            assertTrue(host, ArticleLinkParser.isNgaHost(host))
        }
        for (host in listOf(null, "", "evil.example", "bbs.nga.cn.evil.example")) {
            assertFalse(host.orEmpty(), ArticleLinkParser.isNgaHost(host))
        }
    }
}
