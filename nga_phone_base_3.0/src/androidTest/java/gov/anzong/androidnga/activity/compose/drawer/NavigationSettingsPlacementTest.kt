package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.SettingsItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.SettingsFragment
import sp.phone.ui.fragment.SettingsLabFragment
import sp.phone.theme.ThemeManager

/** Settings are checked through the actual SettingsSection model, not only static source order. */
@RunWith(AndroidJUnit4::class)
class NavigationSettingsPlacementTest {
    @Test fun appearanceRowsFollowRequestedOrderAndHideActionLivesOnlyThere() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = PreferenceUtils.getDefaultPreferences()
        val existed = preferences.contains(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON)
        val previousValue = preferences.getBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true)
        try {
            assertTrue(preferences.edit().remove(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON).commit())
            ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
                scenario.onActivity { activity ->
                    val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()
                    val appearanceSection = requireNotNull(settings.currentSections().firstOrNull { section ->
                        section.items.any { it.key == PreferenceKey.KEY_UI_STYLE }
                    })
                    val visible = appearanceSection.items
                    fun indexOf(key: String) = visible.indexOfFirst { it.key == key }

                    val requested = listOf(
                        PreferenceKey.KEY_UI_STYLE,
                        PreferenceKey.MATERIAL_THEME,
                        PreferenceKey.KEY_USE_SOLID_COLOR_BG,
                        PreferenceKey.KEY_PREDICTIVE_BACK,
                        PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM,
                        PreferenceKey.NIGHT_MODE,
                        PreferenceKey.ADJUST_SIZE,
                        PreferenceKey.HIDE_POST_REPLY_ON_SCROLL,
                        PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON,
                    )
                    val shown = requested.filter { key -> visible.any { it.key == key } }
                    assertEquals(requested.size - if (ThemeManager.getInstance().isMiuixStyle) 1 else 0, shown.size)
                    shown.zipWithNext().forEach { (earlier, later) ->
                        assertTrue("$earlier must precede $later", indexOf(earlier) < indexOf(later))
                    }
                    val hide = requireNotNull(settings.findSettingItem(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL))
                    assertEquals("Hide action precedes floating send button", visible.size - 2, indexOf(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL))
                    assertEquals("下滑隐藏圆形回复按钮", hide.title)

                    val floatingSend = requireNotNull(
                        settings.findSettingItem(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON) as? SettingsItem.Switch,
                    )
                    assertEquals("Floating send button is the last appearance row", visible.size - 1, indexOf(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON))
                    assertEquals("发送按钮悬浮", floatingSend.title)
                    assertTrue("Floating send button defaults to enabled", floatingSend.checked)

                    floatingSend.onCheckedChange(false)
                    assertFalse(preferences.getBoolean(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true))

                    val style = settings.findSettingItem(MIUIX_BOTTOM_BAR_STYLE_KEY)
                    if (ThemeManager.getInstance().isMiuixStyle) {
                        assertNotNull(style)
                        assertEquals(
                            "Bar style is the next visible setting",
                            indexOf(PreferenceKey.KEY_UI_STYLE) + 1,
                            indexOf(MIUIX_BOTTOM_BAR_STYLE_KEY),
                        )
                    } else assertNull(style)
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
        val intent = Intent(context, LauncherSubActivity::class.java).putExtra("fragment", SettingsLabFragment::class.java.name)
        ActivityScenario.launch<LauncherSubActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val laboratory = activity.supportFragmentManager.fragments.filterIsInstance<SettingsLabFragment>().single()
                val attachments = laboratory.findSettingItem(PreferenceKey.SHOW_POST_ATTACHMENTS)
                assertTrue("Footer display must be a switch", attachments is SettingsItem.Switch)
                assertEquals(sp.phone.common.PhoneConfiguration.getInstance().showPostAttachments,
                    (attachments as SettingsItem.Switch).checked)
                assertNull("The hide action must not stay in Laboratory", laboratory.findSettingItem(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL))
            }
        }
    }
}
