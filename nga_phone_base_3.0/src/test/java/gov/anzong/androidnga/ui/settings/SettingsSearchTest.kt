package gov.anzong.androidnga.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    private fun sampleCategories(
        onOpenAi: () -> Unit = {},
    ): List<SettingsCategory> = listOf(
        SettingsCategory(
            id = "cat_account",
            title = "账号与提醒",
            summary = "测试用户 · 自动签到已开",
            groupIndex = 0,
            keywords = listOf("登录", "签到", "通知"),
            sections = listOf(
                SettingsSection(
                    title = "账号与签到",
                    items = listOf(
                        SettingsItem.Action("pref_user_compose", "账号管理", showChevron = true, keywords = listOf("登录")) {},
                        SettingsItem.Action("pref_check_in", "每日签到", keywords = listOf("打卡")) {},
                        SettingsItem.Switch("pref_auto_check_in", "自动签到", checked = true, keywords = listOf("打卡")) {},
                    ),
                ),
            ),
        ),
        SettingsCategory(
            id = "cat_appearance",
            title = "外观与显示",
            summary = "Material 3 Expressive · 跟随系统",
            groupIndex = 0,
            keywords = listOf("主题", "夜间"),
            sections = listOf(
                SettingsSection(
                    title = "主题与风格",
                    items = listOf(
                        SettingsItem.Choice(
                            key = "key_dark_mode_option",
                            title = "深色模式",
                            entries = DarkModeOption.entries,
                            values = DarkModeOption.values,
                            selectedValue = DarkModeOption.SYSTEM,
                            keywords = listOf("夜间", "暗色", "护眼"),
                        ),
                        SettingsItem.Switch("use_solid_color_bg", "使用纯色背景", summary = "使用纯色背景代替渐变", checked = true) {},
                    ),
                ),
            ),
        ),
        SettingsCategory(
            id = "cat_board",
            title = "版面与屏蔽",
            groupIndex = 0,
            sections = listOf(
                SettingsSection(
                    title = "内容过滤",
                    items = listOf(
                        SettingsItem.Action("pref_black_list_new", "屏蔽规则", keywords = listOf("黑名单", "屏蔽词")) {},
                    ),
                ),
            ),
        ),
        SettingsCategory(
            id = "cat_network",
            title = "网络与存储",
            groupIndex = 1,
            sections = listOf(
                SettingsSection(
                    title = "连接与接口",
                    items = listOf(
                        SettingsItem.TextInput("preference_key_ua", "USER AGENT", keywords = listOf("UA", "浏览器")),
                    ),
                ),
            ),
        ),
        SettingsCategory(
            id = "pref_ai_settings",
            title = "AI 设置",
            summary = "gpt-4o-mini",
            groupIndex = 1,
            keywords = listOf("AI", "模型", "接口", "提示词"),
            onOpen = onOpenAi,
        ),
        SettingsCategory(
            id = "cat_about",
            title = "关于与更新",
            groupIndex = 2,
            sections = listOf(
                SettingsSection(
                    title = null,
                    items = listOf(
                        SettingsItem.Action("about", "关于") {},
                    ),
                ),
            ),
        ),
    )

    @Test
    fun blankQueriesReturnNoResultsAndUnmatchedQueryIsEmpty() {
        val categories = sampleCategories()
        listOf("", "   ", "\t\n", "完全不存在的设置项XYZ").forEach { query ->
            assertTrue("Expected empty results for '$query'", searchSettingsCategories(categories, query).isEmpty())
        }
    }

    @Test
    fun aliasAndCaseInsensitiveSearchMatchesExpectedItemsAcrossCategories() {
        var aiOpened = false
        val categories = sampleCategories(onOpenAi = { aiOpened = true })

        listOf(
            "暗色" to listOf("key_dark_mode_option"),
            "ua" to listOf("preference_key_ua"),
            "黑名单" to listOf("pref_black_list_new"),
            "打卡" to listOf("pref_check_in", "pref_auto_check_in"),
            "渐变" to listOf("use_solid_color_bg"),
            "模型" to listOf("pref_ai_settings"),
        ).forEach { (query, expectedKeys) ->
            val results = searchSettingsCategories(categories, query)
            val matchedKeys = results.flatMap { it.items }.map { it.key }
            assertEquals("Query '$query' matched wrong keys", expectedKeys, matchedKeys)
            results.forEach { section ->
                assertTrue(section.items.all { it.categoryLabel == section.title })
            }
        }

        val aiItem = searchSettingsCategories(categories, "提示词")
            .single().items.single() as SettingsItem.Action
        aiItem.onClick()
        assertTrue(aiOpened)
    }

    @Test
    fun crossCategoryQueryGroupsResultsByCategoryTitle() {
        val results = searchSettingsCategories(sampleCategories(), "接口")
        assertEquals(listOf("网络与存储", "AI 设置"), results.map { it.title })
        assertEquals(listOf("preference_key_ua"), results[0].items.map { it.key })
        assertEquals(listOf("pref_ai_settings"), results[1].items.map { it.key })
    }

    @Test
    fun specificLeafMatchDoesNotPullInUnrelatedSiblingsWhenCategoryKeywordsOverlap() {
        val categories = sampleCategories()

        // "夜间" is on both cat_appearance.keywords and key_dark_mode_option.keywords;
        // only dark mode should be returned, not sibling "use_solid_color_bg".
        val nightResults = searchSettingsCategories(categories, "夜间")
        assertEquals(listOf("外观与显示"), nightResults.map { it.title })
        assertEquals(listOf("key_dark_mode_option"), nightResults.single().items.map { it.key })

        // "签到" is on cat_account.keywords, section "账号与签到", and both check-in items;
        // only the two check-in items should be returned, not "pref_user_compose".
        val checkInResults = searchSettingsCategories(categories, "签到")
        assertEquals(listOf("账号与提醒"), checkInResults.map { it.title })
        assertEquals(listOf("pref_check_in", "pref_auto_check_in"), checkInResults.single().items.map { it.key })

        // Searching a broad category name with no direct item/section match falls back to the full category.
        val categoryFallback = searchSettingsCategories(categories, "外观与显示")
        assertEquals(listOf("外观与显示"), categoryFallback.map { it.title })
        assertEquals(
            listOf("key_dark_mode_option", "use_solid_color_bg"),
            categoryFallback.single().items.map { it.key },
        )
    }

    @Test
    fun hubSectionsGroupCategoriesAndDispatchOpen() {
        var openedCategory: String? = null
        var aiOpened = false
        val categories = sampleCategories(onOpenAi = { aiOpened = true })
        val hub = buildHubSections(categories) { openedCategory = it }

        assertEquals(3, hub.size)
        assertEquals(listOf("cat_account", "cat_appearance", "cat_board"), hub[0].items.map { it.key })
        assertEquals(listOf("cat_network", "pref_ai_settings"), hub[1].items.map { it.key })
        assertEquals(listOf("cat_about"), hub[2].items.map { it.key })

        (hub[0].items[1] as SettingsItem.Action).onClick()
        assertEquals("cat_appearance", openedCategory)
        (hub[1].items[1] as SettingsItem.Action).onClick()
        assertTrue(aiOpened)
    }

    @Test
    fun findSettingInCategoriesFindsBothLeafAndDirectItems() {
        val categories = sampleCategories()
        assertNotNull(findSettingInCategories(categories, "key_dark_mode_option"))
        assertNotNull(findSettingInCategories(categories, "pref_ai_settings"))
        assertNull(findSettingInCategories(categories, "pref_lab_settings"))
    }

    @Test
    fun darkModeOptionMapsBidirectionallyWithLegacyBooleanKeys() {
        listOf(
            Triple(true, false, DarkModeOption.SYSTEM),
            Triple(true, true, DarkModeOption.SYSTEM),
            Triple(false, false, DarkModeOption.LIGHT),
            Triple(false, true, DarkModeOption.DARK),
        ).forEach { (followSystem, nightMode, expected) ->
            assertEquals(expected, DarkModeOption.fromPreferences(followSystem, nightMode))
        }

        listOf(
            DarkModeOption.SYSTEM to DarkModePrefs(followSystem = true, nightMode = false),
            DarkModeOption.LIGHT to DarkModePrefs(followSystem = false, nightMode = false),
            DarkModeOption.DARK to DarkModePrefs(followSystem = false, nightMode = true),
            "unknown" to DarkModePrefs(followSystem = true, nightMode = false),
        ).forEach { (option, expectedPrefs) ->
            val prefs = DarkModeOption.toPreferences(option)
            assertEquals(expectedPrefs, prefs)
            val expectedRoundTrip = if (option in DarkModeOption.values) option else DarkModeOption.SYSTEM
            assertEquals(expectedRoundTrip, DarkModeOption.fromPreferences(prefs.followSystem, prefs.nightMode))
        }
    }
}
