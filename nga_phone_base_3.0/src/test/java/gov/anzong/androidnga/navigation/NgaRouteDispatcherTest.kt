package gov.anzong.androidnga.navigation

import gov.anzong.androidnga.activity.ArticleCacheActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import sp.phone.param.ArticleLinkParser
import sp.phone.param.ParamKey

class NgaRouteDispatcherTest {

    @Test
    fun topicListAndArticleReaderCarryTypedExtras() {
        val topic = NgaRouteDispatcher.resolve(
            NgaRoute.TopicList(fid = -7, stid = 123, title = "晴风村", recommend = 1),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals(ARouterConstants.ACTIVITY_TOPIC_LIST, topic.path)
        assertEquals(-7, topic.intExtras[ParamKey.KEY_FID])
        assertEquals(123, topic.intExtras[ParamKey.KEY_STID])
        assertEquals(1, topic.intExtras[ParamKey.KEY_RECOMMEND])
        assertEquals("晴风村", topic.stringExtras[ParamKey.KEY_TITLE])

        val article = NgaRouteDispatcher.resolve(
            NgaRoute.ArticleReader(tid = 42001, pid = 99, page = 0, authorId = 777),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals(ARouterConstants.ACTIVITY_TOPIC_CONTENT, article.path)
        assertEquals(42001, article.intExtras[ParamKey.KEY_TID])
        assertEquals(99, article.intExtras[ParamKey.KEY_PID])
        assertEquals(1, article.intExtras[ParamKey.KEY_PAGE])
        assertEquals(777, article.intExtras[ParamKey.KEY_AUTHOR_ID])

        val cachedArticle = NgaRouteDispatcher.resolve(
            NgaRoute.ArticleReader(tid = 1, fromCache = true, title = "cached"),
        ) as ResolvedRouteTarget.ActivityTarget
        assertEquals(ArticleCacheActivity::class.java.name, cachedArticle.activityClassName)
        assertEquals(1, cachedArticle.intExtras[ParamKey.KEY_TID])
        assertEquals("cached", cachedArticle.stringExtras[ParamKey.KEY_TITLE])
    }

    @Test
    fun profilePrefersUidThenUsername() {
        val byUid = NgaRouteDispatcher.resolve(
            NgaRoute.Profile(uid = "10086", userName = "ignored"),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals(ARouterConstants.ACTIVITY_PROFILE, byUid.path)
        assertEquals("uid", byUid.stringExtras["mode"])
        assertEquals("10086", byUid.stringExtras["uid"])

        val byName = NgaRouteDispatcher.resolve(
            NgaRoute.Profile(userName = "tester"),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals(ARouterConstants.ACTIVITY_PROFILE, byName.path)
        assertEquals("username", byName.stringExtras["mode"])
        assertEquals("tester", byName.stringExtras["username"])
    }

    @Test
    fun articleLinkParserExtractsTidAndFragmentPid() {
        val parsed = ArticleLinkParser.parse("https://nga.donews.com/read.php?tid=12345#pid67890")
        assertNotNull(parsed)
        assertEquals(12345, parsed?.tid)
        assertEquals(67890, parsed?.pid)
    }
}
