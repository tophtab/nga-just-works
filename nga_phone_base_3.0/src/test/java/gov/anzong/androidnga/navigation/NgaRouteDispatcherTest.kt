package gov.anzong.androidnga.navigation

import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.ArticleCacheActivity
import gov.anzong.androidnga.activity.AvatarPostActivity
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.SignPostActivity
import gov.anzong.androidnga.activity.TopicCacheActivity
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.gallery.ImageZoomActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.param.ParamKey

class NgaRouteDispatcherTest {

    @Test
    fun homeResolvesToStayHome() {
        assertEquals(ResolvedRouteTarget.StayHome, NgaRouteDispatcher.resolve(NgaRoute.Home))
    }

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
    }

    @Test
    fun profilePrefersUidThenUsername() {
        val byUid = NgaRouteDispatcher.resolve(
            NgaRoute.Profile(uid = "10086", userName = "ignored"),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals("uid", byUid.stringExtras["mode"])
        assertEquals("10086", byUid.stringExtras["uid"])

        val byName = NgaRouteDispatcher.resolve(
            NgaRoute.Profile(userName = "tester"),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals("username", byName.stringExtras["mode"])
        assertEquals("tester", byName.stringExtras["username"])
    }

    @Test
    fun imageZoomSelectsCurrentUrlFromInitialIndex() {
        val urls = listOf("https://img.nga.178.com/a.jpg", "https://img.nga.178.com/b.jpg")
        val target = NgaRouteDispatcher.resolve(
            NgaRoute.ImageZoom(urls = urls, initialIndex = 1),
        ) as ResolvedRouteTarget.ActivityTarget
        assertEquals(ImageZoomActivity::class.java.name, target.activityClassName)
        assertEquals("https://img.nga.178.com/b.jpg", target.stringExtras[ImageZoomActivity.KEY_GALLERY_CUR_URL])
        assertEquals(urls, target.stringArrayExtras[ImageZoomActivity.KEY_GALLERY_URLS])
    }

    @Test
    fun everyRouteVariantResolvesCleanly() {
        val allRoutes: List<NgaRoute> = listOf(
            NgaRoute.Home,
            NgaRoute.TopicList(fid = 7),
            NgaRoute.ArticleReader(tid = 100),
            NgaRoute.PostEditor(action = "reply", fid = 7, tid = "100"),
            NgaRoute.Profile(uid = "1"),
            NgaRoute.AvatarChange,
            NgaRoute.SignPost(uid = "1", currentSign = "sig"),
            NgaRoute.Settings,
            NgaRoute.SettingsSize,
            NgaRoute.SettingsAi,
            NgaRoute.SettingsLab,
            NgaRoute.Search(fid = 7),
            NgaRoute.FilterWords,
            NgaRoute.RecentNotifications,
            NgaRoute.ImageZoom(listOf("https://a.test/1.png"), 0),
            NgaRoute.TopicCache,
            NgaRoute.ArticleCache(tid = 100, title = "cached"),
            NgaRoute.MessageList,
            NgaRoute.MessageDetail(mid = 5),
            NgaRoute.MessagePost(action = "reply", mid = 5, to = "alice"),
            NgaRoute.UserManager,
            NgaRoute.Login,
            NgaRoute.About,
            NgaRoute.Debug,
            NgaRoute.WebBrowser(url = "https://bbs.nga.cn", title = "NGA"),
        )
        allRoutes.forEach { route ->
            assertNotNull("Expected non-null target for $route", NgaRouteDispatcher.resolve(route))
        }
        assertEquals(
            SettingsActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.Settings) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        assertEquals(
            LauncherSubActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.SettingsAi) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        assertEquals(
            AvatarPostActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.AvatarChange) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        assertEquals(
            SignPostActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.SignPost()) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        assertEquals(
            TopicCacheActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.TopicCache) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        assertEquals(
            ArticleCacheActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.ArticleCache(tid = 1)) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        assertEquals(
            ArticleCacheActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.ArticleReader(tid = 1, fromCache = true)) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        listOf(NgaRoute.FilterWords, NgaRoute.UserManager).forEach { route ->
            assertEquals(
                TemplateComposeActivity::class.java.name,
                (NgaRouteDispatcher.resolve(route) as ResolvedRouteTarget.ActivityTarget).activityClassName,
            )
        }
        assertEquals(
            AboutActivity::class.java.name,
            (NgaRouteDispatcher.resolve(NgaRoute.About) as ResolvedRouteTarget.ActivityTarget).activityClassName,
        )
        val web = NgaRouteDispatcher.resolve(NgaRoute.WebBrowser("https://bbs.nga.cn", "NGA")) as ResolvedRouteTarget.RouterTarget
        assertEquals(BaseRouterConstants.ACTIVITY_FRAGMENT_TEMPLATE, web.path)
        assertTrue(web.stringExtras["fragment"]?.endsWith("ForumWebFragment") == true)

        val post = NgaRouteDispatcher.resolve(
            NgaRoute.PostEditor(action = "modify", fid = 7, tid = "100", title = "编辑标题"),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals("编辑标题", post.stringExtras["title"])

        val msgPost = NgaRouteDispatcher.resolve(
            NgaRoute.MessagePost(action = "reply", mid = 5, to = "alice", title = "Re: hi"),
        ) as ResolvedRouteTarget.RouterTarget
        assertEquals("Re: hi", msgPost.stringExtras["title"])

        val parsed = sp.phone.param.ArticleLinkParser.parse("https://nga.donews.com/read.php?tid=12345#pid67890")
        assertNotNull(parsed)
        assertEquals(12345, parsed?.tid)
        assertEquals(67890, parsed?.pid)
    }
}
