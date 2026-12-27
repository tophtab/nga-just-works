package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.content.SharedPreferences
import android.os.SystemClock
import android.preference.PreferenceManager
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import com.justwen.androidnga.ui.compose.miuix.MiuixHorizontalPager
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.glassControlsEnabled
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.settings.DarkModeControl
import gov.anzong.androidnga.ui.settings.DarkModeOption
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Suppress("DEPRECATION") // Same default SharedPreferences namespace as the production app.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixAppearanceOptionsTest {
    private var preferenceStore: SharedPreferences? = null
    private val previousValues = linkedMapOf<String, String?>()

    private fun preserve(prefs: SharedPreferences, key: String) {
        if (!previousValues.containsKey(key)) previousValues[key] = prefs.getString(key, null)
        preferenceStore = prefs
    }

    @After fun restorePreferences() {
        preferenceStore?.let { prefs ->
            previousValues.forEach { (key, value) ->
                val editor = prefs.edit()
                if (value == null) editor.remove(key) else editor.putString(key, value)
                editor.commit()
            }
        }
    }

    @Test fun glassDefaultsOnAndTheOldStringChoiceStillControlsTheLiveTheme() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val prefs = PreferenceManager.getDefaultSharedPreferences(controller.get())
            val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
            preserve(prefs, key)
            prefs.edit().remove(key).commit()
            var enabled = false
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        val glass = glassControlsEnabled
                        SideEffect { enabled = glass }
                    }
                }
                window.drawFrames(12)
                assertTrue(enabled)
                assertTrue(MiuixControls.isGlassEnabled(prefs))
                prefs.edit().putString(key, "miuix").commit() // Input written by the old dropdown.
                window.drawFrames()
                assertFalse(enabled)
                assertFalse(MiuixControls.isGlassEnabled(prefs))

                for ((checked, stored) in listOf(true to "glass", false to "miuix")) {
                    MiuixControls.setGlassEnabled(checked, prefs)
                    window.drawFrames()
                    assertEquals(stored, prefs.getString(key, null))
                    assertEquals(checked, enabled)
                    assertEquals(checked, MiuixControls.isGlassEnabled(prefs))
                }
                prefs.edit().remove(key).commit()
                window.drawFrames()
                assertTrue(enabled)
            }
        }
    }

    @Test fun theFloatingGlassControlIsPresentedAsAToggleAndUpdatesTheOldPreference() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val context = controller.get()
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
            preserve(prefs, key)
            prefs.edit().remove(key).commit()
            var observedGlass = false
            MiuixComposeTestWindow(context).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        val checked = glassControlsEnabled
                        SideEffect { observedGlass = checked }
                        MiuixPage("Appearance", largeTitle = false, captureContentForBlur = false) { page ->
                            MiuixPreferenceScreen(
                                sections = listOf(SettingsSection(null, listOf(
                                    SettingsItem.Switch(
                                        key = key,
                                        title = "液态玻璃悬浮",
                                        checked = checked,
                                        onCheckedChange = { MiuixControls.setGlassEnabled(it, prefs) },
                                    ),
                                ))),
                                page = page,
                                onEditText = {},
                            )
                        }
                    }
                }
                window.drawFrames(16)
                fun toggle() = window.semantics().single {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
                        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "液态玻璃悬浮" } == true
                }
                assertEquals("液态玻璃悬浮",
                    toggle().config.getOrNull(SemanticsProperties.Text)?.single()?.text)
                assertTrue(observedGlass)
                assertTrue(toggle().config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(6)
                assertEquals("miuix", prefs.getString(key, null))
                assertFalse(observedGlass)
                assertTrue(toggle().config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(6)
                assertEquals("glass", prefs.getString(key, null))
                assertTrue(observedGlass)
            }
        }
    }

    @Test fun pagerObservesTheModeAndDoesNotBypassSwipeLocksOrClassic() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val prefs = PreferenceManager.getDefaultSharedPreferences(controller.get())
            val key = PreferenceKey.KEY_MIUIX_PAGER_GESTURE
            preserve(prefs, key)
            prefs.edit().remove(key).commit()
            val pager = PagerState(0) { 4 }
            val allowSwipe = mutableStateOf(true)
            val useMiuix = mutableStateOf(true)
            var takeovers = 0
            MiuixComposeTestWindow(controller.get()).use { window ->
                val lists = mutableMapOf<Int, LazyListState>()
                val pages: @Composable () -> Unit = {
                    MiuixHorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = allowSwipe.value,
                        onCrossAxisSwipeStarted = { takeovers++ },
                    ) { page ->
                        val list = rememberLazyListState()
                        SideEffect { lists[page] = list }
                        LazyColumn(Modifier.fillMaxSize(), state = list) {
                            items(100) { Box(Modifier.fillParentMaxWidth().fillParentMaxHeight(0.1f)) }
                        }
                    }
                }
                window.setContent { if (useMiuix.value) NgaMiuixTheme(glassControls = false, content = pages) else pages() }
                window.drawFrames(16)
                window.swipe(horizontal = true)
                assertEquals(1, pager.settledPage)
                assertEquals(0, takeovers)

                prefs.edit().putString(key, MiuixPagerGesture.CrossAxis.value).commit()
                window.drawFrames(4)
                val visibleList = lists.getValue(1)
                window.swipe(horizontal = false, settleFrames = 2)
                assertTrue("Vertical swipes must keep scrolling the visible list", visibleList.firstVisibleItemIndex > 0)
                assertTrue("The horizontal swipe must interrupt a real vertical fling", visibleList.isScrollInProgress)
                assertEquals(1, pager.settledPage)
                assertEquals(0, takeovers)
                window.swipe(horizontal = true)
                assertEquals(2, pager.settledPage)
                assertEquals(1, takeovers)

                allowSwipe.value = false
                window.drawFrames()
                window.swipe(horizontal = true)
                assertEquals(2, pager.settledPage)
                assertEquals(1, takeovers)

                allowSwipe.value = true
                prefs.edit().putString(key, MiuixPagerGesture.Default.value).commit()
                window.drawFrames(4)
                window.swipe(horizontal = true, reverse = true)
                assertEquals(1, pager.settledPage)
                assertEquals("Default must restore the native pager", 1, takeovers)

                prefs.edit().putString(key, MiuixPagerGesture.CrossAxis.value).commit()
                useMiuix.value = false
                window.drawFrames(12)
                window.swipe(horizontal = true)
                assertEquals(2, pager.settledPage)
                assertEquals("Classic must retain the native pager", 1, takeovers)
            }
        }
    }

    @Test fun darkModePreviewCardsAndFollowSystemSwitchControlTheSameStoredMode() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            var selectedMode by mutableStateOf(DarkModeOption.SYSTEM)
            var systemNight by mutableStateOf(false)
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = false) {
                        MiuixPage("Appearance", largeTitle = false, captureContentForBlur = false) { page ->
                            val effectiveMode = if (systemNight) DarkModeOption.DARK else DarkModeOption.LIGHT
                            val entries = listOf("跟随系统", "浅色", "深色")
                            MiuixPreferenceScreen(
                                sections = listOf(SettingsSection("主题与风格", listOf(
                                    SettingsItem.Choice(
                                        key = PreferenceKey.KEY_DARK_MODE_OPTION,
                                        title = "深色模式",
                                        entries = entries,
                                        values = DarkModeOption.values,
                                        selectedValue = selectedMode,
                                        inlineDarkMode = DarkModeControl(
                                            followSystemTitle = "跟随系统",
                                            effectiveValue = effectiveMode,
                                            followSystem = selectedMode == DarkModeOption.SYSTEM,
                                            onFollowSystemChange = { enabled ->
                                                selectedMode = DarkModeOption.afterFollowSystemChange(
                                                    enabled, selectedMode, effectiveMode,
                                                )
                                            },
                                        ),
                                        onValueSelected = { selectedMode = it },
                                    ),
                                ))),
                                page = page,
                                onEditText = {},
                            )
                        }
                    }
                }
                window.drawFrames(16)
                fun tagged(tag: String) = window.semantics().single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == tag
                }
                val light = tagged("dark_mode_preview_light")
                val right = tagged("dark_mode_preview_dark").boundsInRoot
                val switch = tagged("dark_mode_follow_system").boundsInRoot
                assertTrue(light.boundsInRoot.right < right.left && right.bottom < switch.top)
                assertEquals(light.boundsInRoot.left, switch.left, 1f)
                assertEquals(right.right, switch.right, 1f)
                assertEquals(Role.Button, light.config.getOrNull(SemanticsProperties.Role))
                assertEquals(true, light.config.getOrNull(SemanticsProperties.Selected))
                assertEquals(false, tagged("dark_mode_preview_dark").config.getOrNull(SemanticsProperties.Selected))
                assertTrue(tagged("dark_mode_preview_dark").config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(6)
                assertEquals(DarkModeOption.DARK, selectedMode)
                val follow = tagged("dark_mode_follow_system")
                assertTrue(follow.config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(6)
                assertEquals(DarkModeOption.SYSTEM, selectedMode)
                assertEquals(true, tagged("dark_mode_preview_light").config.getOrNull(SemanticsProperties.Selected))
                systemNight = true
                window.drawFrames(4)
                assertEquals(true, tagged("dark_mode_preview_dark").config.getOrNull(SemanticsProperties.Selected))
                assertTrue(tagged("dark_mode_follow_system").config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(4)
                assertEquals(DarkModeOption.DARK, selectedMode)
                systemNight = false
                window.drawFrames(4)
                assertEquals(true, tagged("dark_mode_preview_dark").config[SemanticsProperties.Selected])
                assertTrue(tagged("dark_mode_preview_light").config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(DarkModeOption.LIGHT, selectedMode)
            }
        }
    }

    private fun MiuixComposeTestWindow.swipe(horizontal: Boolean, settleFrames: Int = 50, reverse: Boolean = false) {
        val down = SystemClock.uptimeMillis()
        for (step in 0..15) {
            val movement = .85f - .70f * step / 15f
            val fraction = if (reverse) 1f - movement else movement
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                15 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val x = decor.width * if (horizontal) fraction else .5f
            val y = decor.height * if (horizontal) .55f else fraction
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
            drawFrames(1)
        }
        drawFrames(settleFrames)
    }
}
