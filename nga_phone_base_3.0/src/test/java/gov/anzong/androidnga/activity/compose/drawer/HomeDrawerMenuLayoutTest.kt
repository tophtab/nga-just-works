package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.ui.unit.dp
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.PagerInteractionState
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import gov.anzong.androidnga.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDrawerMenuLayoutTest {
    @Test
    fun classicBookmarkCreateMenuIsOnlyAvailableOnTheSettledBookmarkPage() {
        assertTrue(isClassicFavoritePageSettled(PagerInteractionState(0, false)))
        assertFalse(isClassicFavoritePageSettled(PagerInteractionState(-1, false)))
        assertFalse(isClassicFavoritePageSettled(PagerInteractionState(0, true)))
        assertFalse(isClassicFavoritePageSettled(PagerInteractionState(1, false)))
        assertFalse(isClassicFavoritePageSettled(null))
    }


    @Test
    fun classicDrawerPrimaryItemsFollowRequestedOrderWithIconsAndBadge() {
        val triggered = mutableListOf<String>()
        val items = buildClassicDrawerPrimaryItems(
            unreadReplyCount = 7,
            onTopics = { triggered += "topics" },
            onReplies = { triggered += "replies" },
            onFavorites = { triggered += "favorites" },
            onCache = { triggered += "cache" },
            onMessages = { triggered += "messages" },
            onNotifications = { triggered += "notifications" },
        )

        assertEquals(
            listOf("我的主题", "我的回复", "我的收藏", "我的缓存", "短消息", "最近被喷"),
            items.map { it.label },
        )
        assertEquals(
            listOf(
                R.drawable.ic_drawer_topics,
                R.drawable.ic_drawer_replies,
                R.drawable.ic_drawer_favorites,
                R.drawable.ic_drawer_cache,
                R.drawable.ic_drawer_messages,
                R.drawable.ic_action_gun,
            ),
            items.map { it.iconId },
        )
        assertEquals(listOf(null, null, null, null, null, "7"), items.map { it.extra })

        items.forEach { it.action() }
        assertEquals(
            listOf("topics", "replies", "favorites", "cache", "messages", "notifications"),
            triggered,
        )

        val zeroBadge = buildClassicDrawerPrimaryItems(
            unreadReplyCount = 0,
            onTopics = {},
            onReplies = {},
            onFavorites = {},
            onCache = {},
            onMessages = {},
            onNotifications = {},
        )
        assertNull(zeroBadge.last().extra)
    }

    @Test
    fun classicDrawerFooterPinsSettingsWithIcon() {
        var clicked = false
        val footer = buildClassicDrawerFooterItem { clicked = true }

        assertEquals("设置", footer.label)
        assertEquals(R.drawable.ic_drawer_settings, footer.iconId)
        assertNull(footer.extra)
        footer.action()
        assertTrue(clicked)
    }

    @Test
    fun classicTopBarOverflowContainsOnlyIconlessBoardTools() {
        val triggered = mutableListOf<String>()
        val menus = buildClassicTopAppBarMenus(
            onSearch = { triggered += "search" },
            onAddBoard = { triggered += "add" },
            onReadUrl = { triggered += "url" },
            onNewBookmarkGroup = { triggered += "group" },
            onClearFavorites = { triggered += "clear" },
        )

        val alwaysShown = menus.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW }
        val overflow = menus.filter { it.type == OptionMenuData.OPTION_MENU_TYPE_HIDDEN }

        assertEquals(listOf("搜索用户"), alwaysShown.map { it.title })
        assertEquals(listOf(R.drawable.btn_ic_search), alwaysShown.map { it.icon })

        assertEquals(
            listOf("添加版面 ID", "由 URL 读取", "新建收藏分组", "清理收藏板块"),
            overflow.map { it.title },
        )
        assertTrue("Top-right overflow items should not carry icons", overflow.all { it.icon == null })

        menus.forEach { it.action() }
        assertEquals(listOf("search", "add", "url", "group", "clear"), triggered)

        val nonBookmarkMenus = buildClassicTopAppBarMenus(
            onSearch = {},
            onAddBoard = {},
            onReadUrl = {},
            onClearFavorites = {},
        )
        assertTrue(nonBookmarkMenus.none { it.title == "新建收藏分组" })

        val topAppBarData = buildClassicHomeTopAppBarData(
            title = "NGA",
            optionMenuData = menus,
        )
        assertEquals(TopAppBarNavigationIcon.Menu, topAppBarData.navigationIcon)
        assertEquals(0.dp, topAppBarData.actionEndPadding)
    }

    @Test
    fun miuixSettingsIsDirectAndOnlySearchMovesToTheBottomBar() {
        var settings = 0
        var searches = 0
        for (bottomSearch in listOf(false, true)) {
            val actions = miuixHomeActions(bottomSearch, { searches++ }, { settings++ })
            assertEquals(if (bottomSearch) listOf("设置") else listOf("搜索用户", "设置"), actions.map { it.title })
            assertTrue(actions.all { it.alwaysShow && it.icon != null })
            actions.forEach { it.onClick() }
        }
        assertEquals(1, searches)
        assertEquals(2, settings)
    }
}
