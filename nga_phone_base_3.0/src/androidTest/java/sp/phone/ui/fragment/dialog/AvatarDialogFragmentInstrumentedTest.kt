package sp.phone.ui.fragment.dialog

import android.content.DialogInterface
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants

@RunWith(AndroidJUnit4::class)
class AvatarDialogFragmentInstrumentedTest {
    private var previousUiStyle: String? = null

    @Before
    fun selectClassic() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val prefs = PreferenceUtils.getDefaultPreferences()
            previousUiStyle = prefs.getString(PreferenceKey.KEY_UI_STYLE, null)
            prefs.edit().putString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_CLASSIC).commit()
        }
    }

    @After
    fun restoreStyle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val editor = PreferenceUtils.getDefaultPreferences().edit()
            if (previousUiStyle == null) editor.remove(PreferenceKey.KEY_UI_STYLE)
            else editor.putString(PreferenceKey.KEY_UI_STYLE, previousUiStyle)
            editor.commit()
        }
    }

    @Test
    fun avatarDialog_dismissesCleanlyBeforeAndAfterRecreation() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                AvatarDialogFragment().apply {
                    arguments = Bundle().apply { putString("name", "Avatar"); putString("url", "") }
                }.showNow(activity.supportFragmentManager, "avatar-tag")
            }
            scenario.recreate()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("avatar-tag") as AvatarDialogFragment
                val dialog = fragment.requireDialog() as AlertDialog
                assertTrue(dialog.isShowing)
                assertTrue(dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick())
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertNull(activity.supportFragmentManager.findFragmentByTag("avatar-tag"))
                assertFalse(activity.isFinishing)
            }
        }
    }
}
