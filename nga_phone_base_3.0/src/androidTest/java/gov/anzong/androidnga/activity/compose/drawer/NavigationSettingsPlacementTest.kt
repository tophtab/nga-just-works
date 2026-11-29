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
    @Test fun barStyleImmediatelyFollowsAppearanceAndHideActionLivesOnlyInLaboratory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val settings = activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single()
                assertNull("Hide action must not stay in the main settings", settings.findPreference<Preference>(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL))
                val appearance = requireNotNull(settings.findPreference<Preference>(PreferenceKey.KEY_UI_STYLE))
                val night = requireNotNull(settings.findPreference<Preference>(PreferenceKey.NIGHT_MODE))
                val follow = requireNotNull(settings.findPreference<Preference>(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM))
                val group = requireNotNull(appearance.parent)
                val visible = (0 until group.preferenceCount).map(group::getPreference).filter { it.isVisible }
                assertEquals(visible.indexOf(night) + 1, visible.indexOf(follow))
                val style = settings.findPreference<Preference>(MIUIX_BOTTOM_BAR_STYLE_KEY)
                if (ThemeManager.getInstance().isMiuixStyle) {
                    assertNotNull(style)
                    assertEquals("Bar style is the next visible preference", visible.indexOf(appearance) + 1, visible.indexOf(style))
                } else assertNull(style)
            }
        }
        val intent = Intent(context, LauncherSubActivity::class.java).putExtra("fragment", SettingsLabFragment::class.java.name)
        ActivityScenario.launch<LauncherSubActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val laboratory = activity.supportFragmentManager.fragments.filterIsInstance<SettingsLabFragment>().single()
                val toggle = laboratory.findPreference<Preference>(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL)
                assertNotNull("The existing key must be available in Laboratory", toggle)
                assertEquals("下滑时自动隐藏发帖或回复按键", toggle!!.title.toString())
            }
        }
    }
}
