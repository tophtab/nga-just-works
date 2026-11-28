package gov.anzong.androidnga.activity.compose.drawer

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.ui.TabletSplit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real layouts and icon vectors, not string snapshots or injected fake UI. */
@RunWith(AndroidJUnit4::class)
class MiuixThreeTabsInstrumentedTest {
    @Test fun selectedAndUnselectedNavigationIconsAreDifferentVectors() {
        for (id in MIUIX_HOME_NAV_IDS) assertNotEquals(id,
            miuixHomeDestinationIcon(id, false), miuixHomeDestinationIcon(id, true))
        assertEquals("AllBoardsOutline", miuixHomeDestinationIcon("all", false).name)
        assertEquals("AllBoardsFilled", miuixHomeDestinationIcon("all", true).name)
        assertEquals(listOf("bookmark", "all", "profile"), MIUIX_HOME_NAV_IDS)
    }

    @Test fun realStylePreferenceMigratesPersistsAndNeverWritesClassicOrder() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val preferences = gov.anzong.androidnga.base.util.PreferenceUtils.getDefaultPreferences()
        val styleBefore = preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null)
        val legacyBefore = preferences.getString(MIUIX_HOME_NAV_KEY, null)
        val classicBefore = preferences.getString(LEGACY_HOME_ORDER_KEY, null)
        try {
            assertTrue(preferences.edit().remove(MIUIX_BOTTOM_BAR_STYLE_KEY)
                .putString(MIUIX_HOME_NAV_KEY, """{"v":1,"style":"floating","hidden":["bookmark"],"order":["club"]}""").commit())
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    org.junit.Assume.assumeTrue(sp.phone.theme.ThemeManager.getInstance().isMiuixStyle)
                    val fragment = activity.supportFragmentManager.fragments
                        .filterIsInstance<sp.phone.ui.fragment.SettingsFragment>().single()
                    val style = requireNotNull(fragment.findPreference<androidx.preference.ListPreference>(MIUIX_BOTTOM_BAR_STYLE_KEY))
                    assertEquals("floating", style.value)
                    assertEquals(listOf("classic", "floating", "os4"), style.entryValues.map { it.toString() })
                    assertNull(fragment.findPreference<androidx.preference.Preference>(MIUIX_HOME_NAV_KEY))
                    style.value = "os4"
                }
                instrumentation.waitForIdleSync()
                assertEquals("os4", preferences.getString(MIUIX_BOTTOM_BAR_STYLE_KEY, null))
                assertEquals("os4", MiuixHomeNavigationRepository.config.value.style)
                assertEquals(classicBefore, preferences.getString(LEGACY_HOME_ORDER_KEY, null))
            }
        } finally {
            assertTrue(preferences.edit().putString(MIUIX_BOTTOM_BAR_STYLE_KEY, styleBefore)
                .putString(MIUIX_HOME_NAV_KEY, legacyBefore).commit())
        }
    }

    @Test fun nightModePreferencesAreAdjacentAndBarStyleFollowsAppearance() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.fragments
                    .filterIsInstance<sp.phone.ui.fragment.SettingsFragment>().single()
                val night = requireNotNull(fragment.findPreference<androidx.preference.Preference>(gov.anzong.androidnga.common.PreferenceKey.NIGHT_MODE))
                val follow = requireNotNull(fragment.findPreference<androidx.preference.Preference>(gov.anzong.androidnga.common.PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM))
                val group = requireNotNull(night.parent)
                val visible = (0 until group.preferenceCount).map { group.getPreference(it) }.filter { it.isVisible }
                assertEquals("Night mode and system following must be adjacent", visible.indexOf(night) + 1, visible.indexOf(follow))
                fragment.findPreference<androidx.preference.Preference>(MIUIX_BOTTOM_BAR_STYLE_KEY)?.let { bar ->
                    val appearance = requireNotNull(fragment.findPreference<androidx.preference.Preference>(gov.anzong.androidnga.common.PreferenceKey.KEY_UI_STYLE))
                    assertEquals("Bar style must immediately follow Appearance", visible.indexOf(appearance) + 1, visible.indexOf(bar))
                }
            }
        }
    }

    @Test fun actualHomeTitleIsCentredInTheWholeTabletWindow() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                org.junit.Assume.assumeTrue(TabletSplit.isTabletDevice(activity))
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        Box(Modifier.fillMaxSize()) {
                            MiuixHomeScreen("NGA Just Works", emptyList(), ForumBoardViewModel,
                                emptyList(), MiuixDrawerEntry("设置", Icons.Outlined.Notifications) {}, {}, {}, { _, _ -> })
                        }
                    }
                })
            }
            frames(scenario)
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val device = instrumentation.uiAutomation
            device.waitForIdle(150, 3_000)
            val root = requireNotNull(device.rootInActiveWindow)
            val candidates = buildList {
                fun visit(node: android.view.accessibility.AccessibilityNodeInfo) {
                    if (node.text?.toString() == "NGA Just Works") add(node)
                    for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
                }
                visit(root)
            }
            assertEquals("The root toolbar must own one title", 1, candidates.size)
            val title = android.graphics.Rect()
            candidates.single().getBoundsInScreen(title)
            val window = android.graphics.Rect()
            root.getBoundsInScreen(window)
            assertEquals("Title centre must include the rail width", window.exactCenterX(), title.exactCenterX(), 2f)
        }
    }

    private fun frames(scenario: ActivityScenario<SettingsActivity>) {
        val done = CountDownLatch(1)
        scenario.onActivity { activity ->
            var count = 0
            val deadline = SystemClock.uptimeMillis() + 2000
            activity.window.decorView.postOnAnimation(object : Runnable {
                override fun run() {
                    if (++count >= 5 || SystemClock.uptimeMillis() >= deadline) done.countDown()
                    else activity.window.decorView.postOnAnimation(this)
                }
            })
        }
        assertTrue(done.await(4, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
}
