package gov.anzong.androidnga.navigation

import com.justwen.androidnga.base.activity.ARouterConstants as BaseRouterConstants
import gov.anzong.androidnga.arouter.ARouterConstants
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaRouteContractTest {

    private val json = Json { encodeDefaults = true }

    @Test
    fun jsonRoundTripPreservesKeyNgaRouteDestinations() {
        val routes: List<NgaRoute> = listOf(
            NgaRoute.Home,
            NgaRoute.TopicList(
                fid = -7,
                stid = 1001,
                title = "大漩涡",
                authorId = 42,
                key = "Compose",
                favor = 1,
                recommend = 1,
                searchPost = 1,
            ),
            NgaRoute.ArticleReader(
                tid = 41234567,
                pid = 76543210,
                page = 4,
                authorId = 99,
                fromCache = true,
                title = "迁移记录",
            ),
            NgaRoute.PostEditor(
                action = "reply",
                fid = 7,
                tid = "41234567",
                pid = "76543210",
                stid = "1001",
                title = "回复标题",
                prefix = "[quote]",
            ),
            NgaRoute.Profile(
                userName = "tester",
                uid = "10001",
                selfProfile = true,
            ),
            NgaRoute.ImageZoom(
                urls = listOf(
                    "https://img.nga.178.com/attachments/a.png",
                    "https://img.nga.178.com/attachments/b.jpg",
                ),
                initialIndex = 1,
            ),
            NgaRoute.WebBrowser(
                url = "https://bbs.nga.cn/read.php?tid=1",
                title = "Built-in Browser",
            ),
        )

        for (route in routes) {
            val encoded = json.encodeToString<NgaRoute>(route)
            val decoded = json.decodeFromString<NgaRoute>(encoded)
            assertEquals("Polymorphic round-trip failed for $route", route, decoded)
        }
    }

    @Test
    fun concreteRouteSerializationMatchesTypedArguments() {
        val topic = NgaRoute.TopicList(fid = 310, title = "议事厅")
        assertEquals(topic, json.decodeFromString<NgaRoute.TopicList>(json.encodeToString(topic)))

        val zoom = NgaRoute.ImageZoom(urls = listOf("https://a.test/1.png"), initialIndex = 0)
        assertEquals(zoom, json.decodeFromString<NgaRoute.ImageZoom>(json.encodeToString(zoom)))
    }

    @Test
    fun toAppRouterPathAlignsWithAppRouterConstantsAndIsUniquePerDestination() {
        val expectedAppRouterMappings: List<Pair<NgaRoute, String>> = listOf(
            NgaRoute.TopicList(fid = -7) to ARouterConstants.ACTIVITY_TOPIC_LIST,
            NgaRoute.ArticleReader(tid = 1) to ARouterConstants.ACTIVITY_TOPIC_CONTENT,
            NgaRoute.PostEditor() to ARouterConstants.ACTIVITY_POST,
            NgaRoute.Profile(uid = "1") to ARouterConstants.ACTIVITY_PROFILE,
            NgaRoute.Search(fid = -7) to ARouterConstants.ACTIVITY_SEARCH,
            NgaRoute.RecentNotifications to ARouterConstants.ACTIVITY_NOTIFICATION,
            NgaRoute.MessageList to BaseRouterConstants.ACTIVITY_MESSAGE_LIST,
            NgaRoute.MessageDetail(mid = 1) to BaseRouterConstants.ACTIVITY_MESSAGE_DETAIL,
            NgaRoute.MessagePost(mid = 1) to BaseRouterConstants.ACTIVITY_MESSAGE_POST,
            NgaRoute.Login to BaseRouterConstants.ACTIVITY_LOGIN,
            NgaRoute.Debug to BaseRouterConstants.ACTIVITY_DEBUG,
        )

        for ((route, expectedPath) in expectedAppRouterMappings) {
            assertEquals(expectedPath, route.toAppRouterPath())
        }

        val allRoutes: List<NgaRoute> = listOf(
            NgaRoute.Home,
            NgaRoute.TopicList(),
            NgaRoute.ArticleReader(),
            NgaRoute.PostEditor(),
            NgaRoute.Profile(),
            NgaRoute.AvatarChange,
            NgaRoute.SignPost(),
            NgaRoute.Settings,
            NgaRoute.SettingsSize,
            NgaRoute.SettingsAi,
            NgaRoute.SettingsLab,
            NgaRoute.Search(),
            NgaRoute.FilterWords,
            NgaRoute.RecentNotifications,
            NgaRoute.ImageZoom(),
            NgaRoute.TopicCache,
            NgaRoute.ArticleCache(),
            NgaRoute.MessageList,
            NgaRoute.MessageDetail(),
            NgaRoute.MessagePost(),
            NgaRoute.UserManager,
            NgaRoute.Login,
            NgaRoute.About,
            NgaRoute.Debug,
            NgaRoute.WebBrowser(),
        )

        val paths = allRoutes.map { it.toAppRouterPath() }
        assertTrue(paths.all { it.startsWith("/") && it.length > 1 })
        assertEquals(
            "Every NgaRoute destination must map to a distinct AppRouter path",
            allRoutes.size,
            paths.toSet().size,
        )
    }
}
