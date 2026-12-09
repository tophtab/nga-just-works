package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.common.PreferenceKey
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.SettingsFragment
import sp.phone.ui.fragment.SettingsLabFragment
import sp.phone.theme.ThemeManager

/** Settings are checked through the actual PreferenceGroup, not only XML token order. */
@RunWith(AndroidJUnit4::class)
class NavigationSettingsPlacementTest {
    @Test fun appearanceRowsFollowRequestedOrderAndHideActionLivesOnlyThere() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()
                val group: PreferenceGroup = requireNotNull(settings.findPreference<Preference>(PreferenceKey.KEY_UI_STYLE)?.parent)
                val visible = (0 until group.preferenceCount).map(group::getPreference).filter { it.isVisible }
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
                )
                val shown = requested.filter { key -> visible.any { it.key == key } }
                assertEquals(requested.size - if (ThemeManager.getInstance().isMiuixStyle) 1 else 0, shown.size)
                shown.zipWithNext().forEach { (earlier, later) ->
                    assertTrue("$earlier must precede $later", indexOf(earlier) < indexOf(later))
                }
                val hide = requireNotNull(settings.findPreference<Preference>(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL))
                assertEquals("Hide action is the last appearance row", visible.size - 1, visible.indexOf(hide))
                assertEquals("下滑隐藏圆形回复按钮", hide.title.toString())

                val style = settings.findPreference<Preference>(MIUIX_BOTTOM_BAR_STYLE_KEY)
                if (ThemeManager.getInstance().isMiuixStyle) {
                    assertNotNull(style)
                    assertEquals("Bar style is the next visible preference", visible.indexOf(
                        settings.findPreference<Preference>(PreferenceKey.KEY_UI_STYLE)) + 1, visible.indexOf(style))
                } else assertNull(style)
            }
        }
        val intent = Intent(context, LauncherSubActivity::class.java).putExtra("fragment", SettingsLabFragment::class.java.name)
        ActivityScenario.launch<LauncherSubActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val laboratory = activity.supportFragmentManager.fragments.filterIsInstance<SettingsLabFragment>().single()
                assertNull("The hide action must not stay in Laboratory", laboratory.findPreference<Preference>(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL))
            }
        }
    }
}
