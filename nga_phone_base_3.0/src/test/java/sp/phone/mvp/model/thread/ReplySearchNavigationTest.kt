package sp.phone.mvp.model.thread

import com.alibaba.fastjson2.JSON
import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.TopicListBean
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.param.TopicListParam

class ReplySearchNavigationTest {
    // Use the wire DTO without the Android/global filtering in TopicConvertFactory.
    private fun searchResult(topicAuthor: Int = 17): ThreadPageInfo {
        val bean = JSON.parseObject("""{"data":{"__T":{"0":{
            "tid":100001,"author":"topic author","authorid":"$topicAuthor","subject":"topic &amp; title",
            "__P":{"pid":50120,"authorid":"42","content":"reply","postdate":123}
        }}}}""", TopicListBean::class.java)
        val topic = bean.data!!.__T!!["0"]!!
        return ThreadPageInfo().apply {
            tid = topic.tid
            authorId = topic.authorid!!.toInt()
            subject = topic.subject
            page = 3
            pid = topic.__P!!.pid
            replyInfo = ThreadPageInfo.ReplyInfo().apply { authorId = topic.__P!!.authorid }
        }
    }

    private fun replyRequest() = TopicListParam().apply { searchPost = 1; authorId = 42 }

    private fun response(author: Int = 42, pid: Int = 50120, tid: Int = 100001) = """
        {"data":{"__ROWS":160,"__R__ROWS":1,"__T":{"tid":$tid,"authorid":17},
        "__R":{"0":{"tid":$tid,"pid":$pid,"lou":120,"authorid":$author,"content":"reply"}}}}
    """

    @Test fun replySearchStartsInTheFullThreadAtTheReplyRequest() {
        val info = searchResult()
        assertEquals(17, info.authorId)
        assertEquals("42", info.replyInfo!!.authorId)
        val param = ArticleNavigation.fromSearchResult(info, replyRequest())
        // Search-list coordinates select the thread and the target PID is a separate scroll anchor.
        assertEquals(ArticleQuery(100001, 0, 0, 0), ArticleQuery.from(param))
        assertEquals(50120, param.focusPid)
        assertEquals(0, param.pid)
        assertEquals(1, param.page)
        assertEquals("topic & title", param.title)
        assertEquals(JSON.toJSONString(info), param.topicInfo)
        val parser = NormalArticleParser(ArticleRowRenderer { _, _ -> }, ArticleBlacklist { false })
        val data = parser.parse(response(), ArticleQuery.from(param), param.page)
        assertEquals(50120, data.rowList!!.single().pid)
        assertEquals(120, data.rowList!!.single().lou)
        assertEquals(100001, data.pagingInfo!!.resolvedTid)

        // Query authors are thread owners, not the matching reply author.
        assertTrue(info.replyInfo!!.authorId != info.authorId.toString())
        assertFalse("the result must not enter the single-reply query", ArticleQuery.from(param).pid > 0)
    }

    @Test fun ownTopicAndNonReplyNavigationPreserveTheirQueryKinds() {
        val info = searchResult(topicAuthor = 42)
        assertEquals(ArticleQuery(100001, 0, 0, 0),
            ArticleQuery.from(ArticleNavigation.fromSearchResult(info, replyRequest())))
        assertEquals(50120, ArticleNavigation.fromSearchResult(info, replyRequest()).focusPid)
        val full = ArticleNavigation.fromSearchResult(info, TopicListParam())
        assertEquals(ArticleQuery(100001, 0, 0, 0), ArticleQuery.from(full))
        assertEquals(0, full.focusPid)
        assertEquals(1, full.page)
    }

    @Test fun fullThreadFocusPageUsesTheActualReplyFloor() {
        assertEquals(1, ArticleNavigation.pageForFloor(0, 20))
        assertEquals(1, ArticleNavigation.pageForFloor(19, 20))
        assertEquals(2, ArticleNavigation.pageForFloor(20, 20))
        assertEquals(7, ArticleNavigation.pageForFloor(120, 20))
        assertNull(ArticleNavigation.pageForFloor(-1, 20))
        assertNull(ArticleNavigation.pageForFloor(20, 0))
    }

    @Test fun externalQuoteStillUsesAnExactReplyLookup() {
        val param = ArticleNavigation.fromQuote(100001, 50120)
        assertEquals(ArticleQuery(100001, 50120, 0, 0), ArticleQuery.from(param))
        val parser = NormalArticleParser(ArticleRowRenderer { _, _ -> }, ArticleBlacklist { false })
        for ((query, raw) in listOf(
            ArticleQuery(100001, 50120, 42, 1) to response(author = 17),
            ArticleQuery.from(param) to response(pid = 50121),
            ArticleQuery.from(param) to response(tid = 100002),
        )) {
            try { parser.parse(raw, query, param.page); fail("Wrong identity accepted") }
            catch (failure: ArticleFailure) { assertEquals(ArticleFailureKind.CONTENT, failure.kind) }
        }
    }

    @Test fun listPageNeverBecomesTheThreadPage() {
        val info = searchResult()
        // The list coordinate stays on the row for list operations such as favorite deletion.
        assertEquals(3, info.page)
        assertEquals(1, ArticleNavigation.fromSearchResult(info, TopicListParam()).page)
        assertEquals(1, ArticleNavigation.fromSearchResult(info, replyRequest()).page)
        assertEquals(3, info.page)
    }

    @Test fun absentOrUnparseableReplyAuthorNeverBecomesTheTopicAuthor() {
        val info = searchResult()
        for (author in listOf(null, "", "#anony_synthetic", "2147483648")) {
            info.replyInfo!!.authorId = author
            assertEquals(ArticleQuery(100001, 0, 0, 0),
                ArticleQuery.from(ArticleNavigation.fromSearchResult(info, replyRequest())))
            assertEquals(50120, ArticleNavigation.fromSearchResult(info, replyRequest()).focusPid)
        }
        info.replyInfo = null
        assertEquals(ArticleQuery(100001, 0, 0, 0),
            ArticleQuery.from(ArticleNavigation.fromSearchResult(info, replyRequest())))
        assertEquals(50120, ArticleNavigation.fromSearchResult(info, replyRequest()).focusPid)
    }
}
