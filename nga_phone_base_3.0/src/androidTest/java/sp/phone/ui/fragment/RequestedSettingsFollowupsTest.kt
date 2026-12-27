package sp.phone.ui.fragment

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.DarkModeOption
import gov.anzong.androidnga.ui.settings.SettingsItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.AlertDialogFragment

/** Exercises the real category builder and dialog action; no source-text assertions. */
@RunWith(AndroidJUnit4::class)
class RequestedSettingsFollowupsTest {
    @Test fun appearanceSettingsOnlyHideSolidBackgroundForMiuix() {
        val theme = ThemeManager.getInstance()
        val miuixField = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        val styleField = ThemeManager::class.java.getDeclaredField("mUiStyle").apply { isAccessible = true }
        val oldMiuix = miuixField.getBoolean(theme)
        val oldStyle = styleField.get(theme)
        try {
            listOf(
                Constants.UI_STYLE_MIUIX to false,
                Constants.UI_STYLE_CLASSIC to true,
                Constants.UI_STYLE_EXPRESSIVE to true,
            ).forEach { (style, keepsSolidBackground) ->
                miuixField.setBoolean(theme, style == Constants.UI_STYLE_MIUIX)
                styleField.set(theme, style)
                withSettings { settings ->
                    val sections = settings.findCategorySections(SettingsFragment.CATEGORY_APPEARANCE)
                    val themeRows = sections.first().items
                    val keys = themeRows.map { it.key }
                    if (style == Constants.UI_STYLE_MIUIX) {
                        assertEquals(PreferenceKey.KEY_DARK_MODE_OPTION, keys.first())
                        assertTrue(themeRows.single { it.key == PreferenceKey.KEY_MIUIX_CONTROL_STYLE } is SettingsItem.Switch)
                        assertTrue(sections.flatMap { it.items }.any { it.key == PreferenceKey.KEY_MIUIX_PAGER_GESTURE })
                    } else {
                        assertEquals(PreferenceKey.KEY_UI_STYLE, keys.first())
                    }
                    assertEquals(keepsSolidBackground, PreferenceKey.KEY_USE_SOLID_COLOR_BG in keys)
                    assertTrue(PreferenceKey.KEY_DARK_MODE_OPTION in keys)
                    val darkMode = themeRows.single { it.key == PreferenceKey.KEY_DARK_MODE_OPTION } as SettingsItem.Choice
                    assertEquals(DarkModeOption.values, darkMode.values)
                    assertEquals(style == Constants.UI_STYLE_MIUIX, darkMode.inlineDarkMode != null)
                }
            }
        } finally {
            miuixField.setBoolean(theme, oldMiuix)
            styleField.set(theme, oldStyle)
        }
    }

    @Test fun miuixResetConfirmationHasAnExplicitTitleAndKeepsTheScopeInItsMessage() {
        withStyle(Constants.UI_STYLE_MIUIX) {
            withSettings { settings ->
                val activity = settings.requireActivity()
                (settings.findSettingItem(PreferenceKey.KEY_RESET_EMOTICON_ORDER) as SettingsItem.Action).onClick()
                activity.supportFragmentManager.executePendingTransactions()
                val dialog = activity.supportFragmentManager.findFragmentByTag("reset_emoticon_order") as AlertDialogFragment
                assertEquals(activity.getString(R.string.settings_reset_emoticon_order_title), dialog.requireArguments().getString("title"))
                assertEquals(activity.getString(R.string.settings_reset_emoticon_order_message), dialog.requireArguments().getString("message"))
                dialog.dismissNow()
            }
        }
    }

    private fun withStyle(style: String, block: () -> Unit) {
        val theme = ThemeManager.getInstance()
        val miuixField = ThemeManager::class.java.getDeclaredField("mMiuixStyle").apply { isAccessible = true }
        val styleField = ThemeManager::class.java.getDeclaredField("mUiStyle").apply { isAccessible = true }
        val oldMiuix = miuixField.getBoolean(theme)
        val oldStyle = styleField.get(theme)
        try {
            miuixField.setBoolean(theme, style == Constants.UI_STYLE_MIUIX)
            styleField.set(theme, style)
            block()
        } finally {
            miuixField.setBoolean(theme, oldMiuix)
            styleField.set(theme, oldStyle)
        }
    }

    private fun withSettings(block: (SettingsFragment) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<SettingsActivity>(Intent(context, SettingsActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                block(activity.supportFragmentManager.fragments.filterIsInstance<SettingsFragment>().single())
            }
        }
    }
}
