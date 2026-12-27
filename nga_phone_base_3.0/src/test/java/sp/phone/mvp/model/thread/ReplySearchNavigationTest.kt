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

    @Test fun replyToAnotherAuthorsTopicUsesReplyIdentityAndRemainsNativeReadable() {
        val info = searchResult()
        assertEquals(17, info.authorId)
        assertEquals("42", info.replyInfo!!.authorId)
        val param = ArticleNavigation.fromSearchResult(info, replyRequest())
        // An external quote opens by tid + pid alone, independent of the search filters.
        assertEquals(ArticleQuery(100001, 50120, 0, 0), ArticleQuery.from(param))
        assertEquals(ArticleQuery.from(ArticleNavigation.fromQuote(info.tid, info.pid)), ArticleQuery.from(param))
        assertEquals("https://example.invalid/read.php?page=1&tid=100001&pid=50120",
            ArticleQuery.from(param).browserUrl("https://example.invalid", param.page))
        assertEquals(1, param.page)
        assertEquals("topic & title", param.title)
        assertEquals(JSON.toJSONString(info), param.topicInfo)
        val parser = NormalArticleParser(ArticleRowRenderer { _, _ -> }, ArticleBlacklist { false })
        val data = parser.parse(response(), ArticleQuery.from(param), param.page)
        val post = data.rowList!!.single()
        assertEquals(50120, post.pid)
        assertEquals(120, post.lou)
        assertEquals(100001, data.pagingInfo!!.resolvedTid)
        assertEquals(1, ArticleNavigation.showAll(param, data)!!.page)

        // An explicitly filtered deep link must still validate its author; a quote has no author filter.
        for ((query, raw) in listOf(
            ArticleQuery(100001, 50120, 42, 1) to response(author = 17),
            ArticleQuery.from(param) to response(pid = 50121),
            ArticleQuery.from(param) to response(tid = 100002),
        )) {
            try { parser.parse(raw, query, param.page); fail("Wrong identity accepted") }
            catch (failure: ArticleFailure) { assertEquals(ArticleFailureKind.CONTENT, failure.kind) }
        }
    }

    @Test fun ownTopicAndNonReplyNavigationPreserveTheirQueryKinds() {
        val info = searchResult(topicAuthor = 42)
        assertEquals(ArticleQuery(100001, 50120, 0, 0),
            ArticleQuery.from(ArticleNavigation.fromSearchResult(info, replyRequest())))
        val full = ArticleNavigation.fromSearchResult(info, TopicListParam())
        assertEquals(ArticleQuery(100001, 0, 0, 0), ArticleQuery.from(full))
        assertEquals(1, full.page)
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
            assertEquals(ArticleQuery(100001, 50120, 0, 0),
                ArticleQuery.from(ArticleNavigation.fromSearchResult(info, replyRequest())))
        }
        info.replyInfo = null
        assertEquals(ArticleQuery(100001, 50120, 0, 0),
            ArticleQuery.from(ArticleNavigation.fromSearchResult(info, replyRequest())))
    }
}
