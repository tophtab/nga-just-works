package gov.anzong.androidnga.ui.settings

import android.app.Application
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.ui.fragment.SettingsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN")
class ClipboardNgaLinkSettingTest {
    @Test fun attachmentDescriptionStopsAfterTheFirstClause() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertEquals("关闭后隐藏各楼层底部的附件列表",
            app.getString(gov.anzong.androidnga.R.string.summary_show_post_attachments))
    }

    @Test fun enabledByDefaultAndExplicitOptOutSurvivesReopeningReadingSettings() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        val key = PreferenceKey.KEY_CLIPBOARD_NGA_LINK
        val preferences = PreferenceUtils.getDefaultPreferences()
        val previous = preferences.all[key] as? Boolean
        preferences.edit().remove(key).commit()
        try {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
                val fragment = SettingsFragment()
                controller.get().supportFragmentManager.beginTransaction().add(fragment, "settings").commitNow()
                fun setting() = fragment.findCategorySections(SettingsFragment.CATEGORY_READING)
                    .flatMap { it.items }.single { it.key == key } as SettingsItem.Switch
                assertEquals("剪贴板跳转", setting().title)
                assertNull(setting().summary)
                assertTrue("No stored choice should default to on", setting().checked)
                assertFalse(preferences.contains(key))
                setting().onCheckedChange(false)
                assertFalse(preferences.getBoolean(key, true))
                assertFalse(setting().checked)
                setting().onCheckedChange(true)
                assertTrue(preferences.getBoolean(key, false))
                assertTrue(setting().checked)
            }
        } finally {
            preferences.edit().apply { if (previous == null) remove(key) else putBoolean(key, previous) }.commit()
        }
    }
}
