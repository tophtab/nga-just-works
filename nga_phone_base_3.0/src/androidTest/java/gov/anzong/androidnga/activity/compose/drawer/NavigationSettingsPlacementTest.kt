package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.DarkModeOption
import gov.anzong.androidnga.ui.settings.SettingsItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.SettingsFragment
import sp.phone.theme.ThemeManager

/** Settings are checked through the actual SettingsSection model, not only static source order. */
@RunWith(AndroidJUnit4::class)
class NavigationSettingsPlacementTest {
    @Test fun settingsHubAndSubpagesPlaceAppearanceReadingAndMigratedLabItems() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = PreferenceUtils.getDefaultPreferences()
        val existed = preferences.contains(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON)
        val previousValue = preferences.getBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true)
        try {
            assertTrue(preferences.edit().remove(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON).commit())
            ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
                scenario.onActivity { activity ->
                    val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()

                    val hubSections = settings.currentSections()
                    assertEquals("Hub should have 3 groups", 3, hubSections.size)
                    assertEquals(
                        listOf(
                            SettingsFragment.CATEGORY_ACCOUNT,
                            SettingsFragment.CATEGORY_APPEARANCE,
                            SettingsFragment.CATEGORY_BOARD,
                            SettingsFragment.CATEGORY_READING,
                            SettingsFragment.CATEGORY_NETWORK,
                            SettingsFragment.AI_SETTINGS_KEY,
                            SettingsFragment.CATEGORY_ABOUT,
                        ),
                        hubSections.flatMap { it.items }.map { it.key },
                    )
                    for (item in hubSections.flatMap { it.items }) {
                        val paths = requireNotNull(item.icon).root
                        assertTrue("${item.title} needs an outline icon", paths.size > 0 && paths.all {
                            it is VectorPath && it.fill == null && it.stroke != null
                        })
                    }
                    assertNull("Laboratory entry must be removed", settings.findSettingItem("pref_lab_settings"))

                    val appearanceSections = settings.findCategorySections(SettingsFragment.CATEGORY_APPEARANCE)
                    assertEquals(listOf("主题与风格", "排版与手势"), appearanceSections.map { it.title })
                    val themeKeys = appearanceSections[0].items.map { it.key }
                    assertEquals(PreferenceKey.KEY_UI_STYLE, themeKeys.first())
                    assertTrue(PreferenceKey.KEY_DARK_MODE_OPTION in themeKeys)
                    assertTrue(PreferenceKey.KEY_USE_SOLID_COLOR_BG in themeKeys)
                    assertFalse(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM in themeKeys)
                    assertFalse(PreferenceKey.NIGHT_MODE in themeKeys)
                    val darkMode = requireNotNull(
                        settings.findSettingItem(PreferenceKey.KEY_DARK_MODE_OPTION) as? SettingsItem.Choice,
                    )
                    assertEquals(DarkModeOption.values, darkMode.values)

                    val style = settings.findSettingItem(MIUIX_BOTTOM_BAR_STYLE_KEY)
                    if (ThemeManager.getInstance().isMiuixStyle) {
                        assertNotNull(style)
                        assertEquals(
                            "Bar style is the next visible setting",
                            themeKeys.indexOf(PreferenceKey.KEY_UI_STYLE) + 1,
                            themeKeys.indexOf(MIUIX_BOTTOM_BAR_STYLE_KEY),
                        )
                    } else {
                        assertNull(style)
                    }

                    val layoutKeys = appearanceSections[1].items.map { it.key }
                    assertTrue(PreferenceKey.ADJUST_SIZE in layoutKeys)
                    assertTrue(PreferenceKey.KEY_PREDICTIVE_BACK in layoutKeys)

                    val readingSections = settings.findCategorySections(SettingsFragment.CATEGORY_READING)
                    assertEquals(listOf("看帖", "回帖"), readingSections.map { it.title })
                    val readKeys = readingSections[0].items.map { it.key }
                    assertEquals(
                        listOf(
                            PreferenceKey.SHOW_SIGNATURE,
                            PreferenceKey.SHOW_POST_ATTACHMENTS,
                            PreferenceKey.HIDE_POST_REPLY_ON_SCROLL,
                            context.getString(gov.anzong.androidnga.common.R.string.pref_show_with_webview),
                        ),
                        readKeys,
                    )
                    val attachments = settings.findSettingItem(PreferenceKey.SHOW_POST_ATTACHMENTS)
                    assertTrue("Footer display must be a switch", attachments is SettingsItem.Switch)
                    assertEquals(
                        sp.phone.common.PhoneConfiguration.getInstance().showPostAttachments,
                        (attachments as SettingsItem.Switch).checked,
                    )

                    val replyKeys = readingSections[1].items.map { it.key }
                    assertEquals(
                        listOf(
                            PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON,
                            PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE,
                            PreferenceKey.SHOW_COLORTXT,
                            PreferenceKey.KEY_RESET_EMOTICON_ORDER,
                        ),
                        replyKeys,
                    )
                    val floatingSend = requireNotNull(
                        settings.findSettingItem(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON) as? SettingsItem.Switch,
                    )
                    assertEquals("发送按钮悬浮", floatingSend.title)
                    assertTrue("Floating send button defaults to enabled", floatingSend.checked)

                    floatingSend.onCheckedChange(false)
                    assertFalse(preferences.getBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true))

                    val accountKeys = settings.findCategorySections(SettingsFragment.CATEGORY_ACCOUNT).flatMap { it.items }.map { it.key }
                    assertTrue(context.getString(gov.anzong.androidnga.common.R.string.pref_check_in) in accountKeys)
                    assertTrue(context.getString(gov.anzong.androidnga.common.R.string.pref_auto_check_in) in accountKeys)

                    val networkKeys = settings.findCategorySections(SettingsFragment.CATEGORY_NETWORK).flatMap { it.items }.map { it.key }
                    assertTrue(PreferenceKey.USER_AGENT in networkKeys)
                }
            }
        } finally {
            val editor = preferences.edit()
            if (existed) {
                editor.putBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, previousValue)
            } else {
                editor.remove(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON)
            }
            assertTrue(editor.commit())
        }
    }

    @Test fun subpageBackNavigationReturnsToHubAfterActivityRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()
                settings.openCategory(SettingsFragment.CATEGORY_APPEARANCE)
                assertEquals(SettingsFragment.CATEGORY_APPEARANCE, settings.activeCategoryId())
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()
                assertEquals(SettingsFragment.CATEGORY_APPEARANCE, settings.activeCategoryId())
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse("Back from recreated subpage must return to hub, not finish SettingsActivity", activity.isFinishing)
                assertNull(settings.activeCategoryId())
            }
        }
    }
}
