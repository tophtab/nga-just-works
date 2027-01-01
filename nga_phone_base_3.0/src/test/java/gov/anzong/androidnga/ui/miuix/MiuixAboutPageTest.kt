package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.drawable.toBitmap
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.updatePreferences
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.update.GithubReleaseNotes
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
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32, 35], application = Application::class, qualifiers = "zh-rCN-w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixAboutPageTest {
    private fun MiuixComposeTestWindow.touch(point: Offset, down: Long, action: Int) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
    }

    private fun withLogo(
        motionScale: Float = 1f,
        check: MiuixComposeTestWindow.(FragmentActivity, Rect) -> Unit,
    ) {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val activity = owner.get()
            MiuixComposeTestWindow(activity, motionDurationScale = motionScale).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        MiuixPage("关于", largeTitle = false) { MiuixAboutPage(it, activity, activity.updatePreferences {}) }
                    }
                }
                window.drawFrames(24)
                val logo = window.semantics().single { node ->
                    node.config.contains(SemanticsActions.OnClick) &&
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(activity.getString(R.string.start_title)) == true
                }.boundsInWindow
                window.check(activity, logo)
            }
        }
    }

    // Freeze the fluid backdrop so any changed corner pixel is an escaping press overlay.
    @Test fun heldLogoDarkensInsideItsCornersAndRestoresOnReleaseOrCancel() = withLogo(0f) { _, bounds ->
        val side = bounds.width.roundToInt()
        fun logo() = Bitmap.createBitmap(capture(), bounds.left.roundToInt(), bounds.top.roundToInt(), side, side)
        val before = logo()
        for (end in listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP)) {
            val down = SystemClock.uptimeMillis()
            touch(bounds.center, down, MotionEvent.ACTION_DOWN)
            drawFrames(16)
            val pressed = logo()
            val middle = side / 2
            val inset = side / 10
            for (y in listOf(inset, side - 1 - inset)) {
                assertTrue("The opaque launcher must darken, not just shrink",
                    Color.luminance(pressed.getPixel(middle, y)) < Color.luminance(before.getPixel(middle, y)) - .05f)
            }
            val corners = listOf(4, side - 5)
            for (x in corners) for (y in corners) {
                assertEquals("Press escaped the icon at $x,$y", before.getPixel(x, y), pressed.getPixel(x, y))
            }
            touch(bounds.center, down, end)
            drawFrames(8)
            assertTrue("Logo not restored after $end", before.sameAs(logo()))
        }
    }

    @Test fun onlyFiveConsecutiveIconTapsOpenOneInternalPage() = withLogo { activity, logo ->
        val point = logo.center
        fun tap() {
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                touch(point, down, action)
                drawFrames(3)
            }
        }
        tap()
        drawDialogs(70)
        assertFalse("A logo tap must not open release notes", dialogNodes().any { (_, node) ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains("更新日志 ·") } == true
        })
        repeat(4) { tap() }
        assertNull(shadowOf(activity).peekNextStartedActivity())
        tap()
        val target = requireNotNull(shadowOf(activity).nextStartedActivity)
        val info = activity.packageManager.getActivityInfo(requireNotNull(target.component), 0)
        assertEquals("开发者模式", info.loadLabel(activity.packageManager).toString())
        assertFalse(info.exported)
        assertNull(shadowOf(activity).peekNextStartedActivity())
    }

    @Test fun changelogOpensInstalledVersionOnlyAndDismissesWithoutCheckingForUpdates() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val host = owner.get()
            val items = host.updatePreferences {}.map { item ->
                if (item is SettingsItem.Action) item.copy(onClick = { error("Unexpected update check") }) else item
            }
            for (glass in listOf(false, true)) {
                MiuixComposeTestWindow(host).use { window ->
                    window.setContent {
                        NgaMiuixTheme(glassControls = glass) {
                            MiuixPage("关于", largeTitle = false) { MiuixAboutPage(it, host, items) }
                        }
                    }
                    window.drawFrames(30)
                    fun hasText(label: String) = dialogNodes().any { (_, node) ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                    }
                    fun click(label: String) {
                        val action = dialogNodes().map { it.second }.single { node ->
                            node.config.contains(SemanticsActions.OnClick) && !node.boundsInWindow.isEmpty &&
                                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                        }
                        assertTrue(action.config[SemanticsActions.OnClick].action!!.invoke())
                        window.drawDialogs()
                    }
                    val title = "更新日志 · ${BuildConfig.VERSION_NAME}"
                    assertFalse(hasText(title))
                    click("更新日志")
                    assertTrue("Missing installed-version dialog", hasText(title))
                    val dialog = dialogNodes().first { (_, node) ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
                    }.first.rootView
                    val content = dialogNodes().filter { it.first.rootView === dialog }.map { it.second }
                    val displayed = content.flatMap { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                    }
                    val notes = BuildConfig.INSTALLED_RELEASE_NOTES
                    assertTrue("The current build should bundle its release notes", notes.isNotBlank())
                    for (line in GithubReleaseNotes.parse(notes).filter { it.text.isNotBlank() }) {
                        assertTrue("Missing release text: ${line.text}", line.text in displayed)
                    }
                    assertTrue(content.any { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) })
                    click(host.getString(android.R.string.ok))
                    assertFalse(hasText(title))
                    assertTrue(hasText("检查更新"))
                }
            }
        }
    }

    @Test fun manualCheckRemainsIndependentOfAutomaticUpdatesAndMotion() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            val activity = owner.get()
            val updates = activity.updatePreferences {}
            var checks = 0
            var switches = 0
            val controls = updates.map { item ->
                when (item) {
                    is SettingsItem.Switch -> item.copy(checked = false, onCheckedChange = { switches++ })
                    is SettingsItem.Action -> item.copy(onClick = { checks++ })
                    else -> error("Unexpected update control")
                }
            }
            for (dark in listOf(false, true)) {
                val speed = if (dark) 0f else 1f
                val controller = ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
                MiuixComposeTestWindow(activity, motionDurationScale = speed).use { window ->
                    window.setContent {
                        NgaMiuixTheme(glassControls = dark) {
                            MiuixTheme(controller = controller) {
                                MiuixPage("关于", largeTitle = false) { page -> MiuixAboutPage(page, activity, controls) }
                            }
                        }
                    }
                    window.drawFrames(24)
                    val before = window.capture()
                    window.drawFrames(54)
                    val after = window.capture()
                    // Compare the rendered logo to this app's Miuix launcher, ignoring the system corner mask.
                    val identity = window.semantics().single { node ->
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(activity.getString(R.string.start_title)) == true
                    }.boundsInWindow
                    val side = (88 * activity.resources.displayMetrics.density).roundToInt()
                    val icon = requireNotNull(activity.getDrawable(R.mipmap.ic_miuix_launcher)).toBitmap(side, side)
                    val left = identity.center.x.roundToInt() - side / 2
                    val top = identity.top.roundToInt()
                    val inset = side / 6
                    val inner = side - inset * 2
                    val expected = Bitmap.createBitmap(icon, inset, inset, inner, inner)
                    val rendered = Bitmap.createBitmap(after, left + inset, top + inset, inner, inner)
                    assertTrue("About must use the Miuix launcher artwork in both themes", expected.sameAs(rendered))
                    // Sample clear background beside the logo, away from the input and top bar.
                    val changed = (100..180 step 8).any { y -> before.getPixel(40, y) != after.getPixel(40, y) }
                    assertEquals("Respect system motion settings", speed > 0, changed)
                    val label = "检查更新"
                    val button = window.semantics().single { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                    }
                    assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
                    assertEquals(0, switches)
                }
            }
            assertEquals(2, checks)
        }
    }
}
