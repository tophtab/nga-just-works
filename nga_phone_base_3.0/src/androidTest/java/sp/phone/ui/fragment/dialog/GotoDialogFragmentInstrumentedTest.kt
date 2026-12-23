package sp.phone.ui.fragment.dialog

import android.os.Bundle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants

@RunWith(AndroidJUnit4::class)
class GotoDialogFragmentInstrumentedTest {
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
    fun gotoDialog_showsAndSurvivesRecreationInClassicHost() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            listOf(
                Triple(1, 0, false),
                Triple(12, 235, true),
            ).forEach { (maxPage, maxFloor, canFloor) ->
                scenario.onActivity { activity ->
                    GotoDialogFragment().apply {
                        arguments = Bundle().apply {
                            putInt("page", maxPage)
                            putInt("floor_max", maxFloor)
                            putBoolean("can_page", true)
                            putBoolean("can_floor", canFloor)
                        }
                    }.showNow(activity.supportFragmentManager, "goto-test")
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val dialog = (activity.supportFragmentManager.findFragmentByTag("goto-test") as GotoDialogFragment)
                        .requireDialog()
                    assertTrue(dialog.isShowing)
                }
                scenario.recreate()
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("goto-test") as GotoDialogFragment
                    assertTrue(fragment.requireDialog().isShowing)
                    fragment.dismissAllowingStateLoss()
                    assertFalse(activity.isFinishing)
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            }
        }
    }
}
