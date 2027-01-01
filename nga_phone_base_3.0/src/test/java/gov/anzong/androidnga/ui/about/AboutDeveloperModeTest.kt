package gov.anzong.androidnga.ui.about

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.DeveloperModeActivity
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.MiuixMainActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.welcome.WELCOME_SHOWN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.VersionUpgradeDialogFragment

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h844dp-mdpi",
    instrumentedPackages = ["gov.anzong.androidnga.ui.about"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutDeveloperModeTest {
    private fun forEachStyle(test: MiuixComposeTestWindow.(String) -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        val prefs = PreferenceUtils.getDefaultPreferences()
        for (style in listOf("classic", "expressive", "miuix")) {
            ThemeManager.getInstance().applyWelcomePreferences(style, prefs.edit()
                .putBoolean(WELCOME_SHOWN, true)
                .putBoolean(PreferenceKey.ENABLE_NOTIFIACTION, false)
                .putBoolean(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, false))
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { host ->
                MiuixComposeTestWindow(host.get()).use { frames ->
                    WindowRecomposerPolicy.withFactory({ frames.recomposer }) { frames.test(style) }
                }
            }
        }
    }

    private fun FragmentActivity.nodes() = dialogNodes().filter { it.first.rootView === window.decorView }.map { it.second }
    private fun SemanticsNode.describes(label: String) = config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
    private fun SemanticsNode.hasText(label: String) = config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
    private fun SemanticsNode.click() = assertTrue(config[SemanticsActions.OnClick].action!!.invoke())

    private fun MiuixComposeTestWindow.tap(
        activity: FragmentActivity, point: Offset, end: Int = MotionEvent.ACTION_UP,
    ) {
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, end)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
            drawFrames(3)
        }
    }

    @Test fun appRowCountsTitleWhitespaceAndIconTogetherWithoutOpeningNotes() = forEachStyle { style ->
        if (style == "miuix") return@forEachStyle
        Robolectric.buildActivity(AboutActivity::class.java).setup().use { about ->
            val activity = about.get()
            drawFrames(18)
            val title = activity.getString(R.string.start_title)
            val row = activity.nodes().single { it.hasText(title) }.boundsInWindow
            val text = row.center
            val blank = Offset(row.right - 12f, text.y)
            val icon = activity.nodes().single { it.describes(title) }.boundsInWindow.center
            var notes = 0
            activity.supportFragmentManager.addFragmentOnAttachListener { _, fragment ->
                if (fragment is VersionUpgradeDialogFragment) notes++
            }
            // An interrupted streak must not trigger either action or contribute to the next one.
            tap(activity, text)
            tap(activity, icon)
            drawFrames(42)
            assertEquals(0, notes)
            for (points in listOf(List(5) { text }, List(5) { blank }, listOf(text, icon, blank, icon, text))) {
                tap(activity, text, MotionEvent.ACTION_CANCEL)
                points.take(4).forEach { tap(activity, it) }
                assertNull(style, shadowOf(activity).peekNextStartedActivity())
                tap(activity, points.last())
                drawFrames(42)
                assertEquals("$style: a tap sequence must not open notes", 0, notes)
                assertEquals(DeveloperModeActivity::class.java.name,
                    shadowOf(activity).nextStartedActivity?.component?.className)
                assertNull(style, shadowOf(activity).peekNextStartedActivity())
            }
            tap(activity, text)
            drawFrames(42)
            assertEquals("$style: one tap still opens the changelog", 1, notes)
        }
    }

    @Test fun onlyFiveConsecutiveLogoTapsLaunchOnePrivatePageAndReplayInTheSelectedStyle() = forEachStyle { style ->
        Robolectric.buildActivity(AboutActivity::class.java).setup().use { about ->
            val activity = about.get()
            drawFrames(18)
            val title = activity.getString(R.string.start_title)
            val logo = activity.nodes().singleOrNull { it.describes(title) && it.config.contains(SemanticsActions.OnClick) }
            requireNotNull(logo) { "$style: missing separate NGA logo target" }
            assertEquals(Role.Button, logo.config[SemanticsProperties.Role])
            var changelogs = 0
            activity.supportFragmentManager.addFragmentOnAttachListener { _, fragment ->
                if (fragment is VersionUpgradeDialogFragment) changelogs++
            }
            val icon = logo.boundsInWindow.center
            tap(activity, icon)
            drawFrames(42)
            tap(activity, icon, MotionEvent.ACTION_CANCEL)
            repeat(4) { tap(activity, icon) }
            assertNull(style, shadowOf(activity).peekNextStartedActivity())
            tap(activity, icon)
            drawFrames(42)
            assertEquals("The logo must not click its parent row", 0, changelogs)
            val intent = requireNotNull(shadowOf(activity).nextStartedActivity) { "$style: missing launch" }
            assertEquals(DeveloperModeActivity::class.java.name, intent.component?.className)
            assertFalse(activity.packageManager.getActivityInfo(intent.component!!, 0).exported)
            assertNull(shadowOf(activity).peekNextStartedActivity())
            Robolectric.buildActivity(DeveloperModeActivity::class.java, intent).setup().use { mode ->
                drawFrames(18)
                val destination = mode.get()
                destination.nodes().single { it.hasText(activity.getString(R.string.developer_replay_welcome)) }.click()
                drawFrames(18)
                assertTrue(destination.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "welcome_page_0" })
                destination.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "welcome_skip" }.click()
                drawFrames(18)
                val home = if (style == "miuix") MiuixMainActivity::class.java else MainActivity::class.java
                assertEquals(home.name, shadowOf(destination).nextStartedActivity.component?.className)
                assertTrue(destination.isFinishing)
                assertTrue(PreferenceUtils.getDefaultPreferences().getBoolean(WELCOME_SHOWN, false))
            }
        }
    }

    @Test fun developerPageUsesTheCurrentSettingsLayoutAndBackDoesNotStartTheGuide() = forEachStyle { style ->
        Robolectric.buildActivity(DeveloperModeActivity::class.java).setup().use { mode ->
            drawFrames(18)
            val activity = mode.get()
            shadowOf(activity).setIsTaskRoot(false) // Launched on top of About, not the launcher root.
            assertNull("No second action bar above Compose", activity.supportActionBar)
            val nodes = activity.nodes()
            assertTrue(nodes.any { it.hasText(activity.getString(R.string.developer_mode)) })
            val replay = nodes.single { it.hasText(activity.getString(R.string.developer_replay_welcome)) }
            val back = nodes.single { it.describes("返回") }
            // Classic has flat full-width rows. Expressive and Miuix have inset cards and distinct navigation buttons.
            assertEquals(style, if (style == "classic") 0f else 12f, replay.boundsInWindow.left, 0.5f)
            assertEquals(style, if (style == "miuix") 44f else 40f, back.boundsInWindow.width, 0.5f)
            back.click()
            drawFrames(18)
            assertTrue(activity.isFinishing)
            assertNull(shadowOf(activity).peekNextStartedActivity())
        }
    }
}
