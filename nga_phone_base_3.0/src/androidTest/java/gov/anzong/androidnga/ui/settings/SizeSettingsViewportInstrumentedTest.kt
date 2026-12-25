package gov.anzong.androidnga.ui.settings

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import gov.anzong.androidnga.ui.reader.bodyFontSizeFromZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.common.Constants
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.SettingsSizeFragment
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class SizeSettingsViewportInstrumentedTest {
    @Test fun classicToolbarHostAllowsDraggingTheEntireLastSlider() {
        assumeTrue(onMain { ThemeManager.getInstance().getUiStyle() == Constants.UI_STYLE_CLASSIC })
        val prefs = PreferenceUtils.getDefaultPreferences()
        val key = PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM
        val previous = prefs.all[key] as? Int
        val intent = Intent(instrumentation.targetContext, LauncherSubActivity::class.java)
            .putExtra("fragment", SettingsSizeFragment::class.java.name)
        try {
            assertTrue(prefs.edit().putInt(key, 64).commit())
            ActivityScenario.launch<LauncherSubActivity>(intent).use { scenario ->
                lateinit var root: View
                scenario.onActivity { root = it.findViewById(R.id.main_content) }
                await("Size page composed") { nodes(root).any { it.tag() == "size_control_BODY" } }
                val decor = onMain { root.rootView }
                val area = onMain { Rect().also { assertTrue(root.getGlobalVisibleRect(it)) } }
                // Compose alone cannot see the part clipped by the toolbar's CoordinatorLayout.
                fun reachable() = onMain {
                    val slider = lastSlider(root)
                    val track = slider.boundsInWindow
                    slider.fullyVisible() && track.top >= area.top && track.bottom <= area.bottom + 1f
                }
                for (i in 0 until 8) {
                    if (reachable()) break
                    swipeUp(decor, area.exactCenterX(), area.bottom - area.height() * .15f, area.height() * .7f)
                }
                assertTrue("Entire body slider must fit in the visible host", reachable())
                val track = onMain { lastSlider(root).boundsInWindow }
                swipe(decor, track.left + track.width * .64f, track.center.y, -track.width * .36f, 0f)
                await("Body zoom persisted after dragging") { prefs.getInt(key, -1) in 20..35 }
            }
        } finally {
            assertTrue(prefs.edit().apply { if (previous == null) remove(key) else putInt(key, previous) }.commit())
        }
    }

    @Test fun classicShortViewportReachesTheLastRow() =
        shortViewport(Constants.UI_STYLE_CLASSIC, heightDp = 220)

    @Test fun expressiveShortViewportReachesTheLastRow() =
        shortViewport(Constants.UI_STYLE_EXPRESSIVE, heightDp = 180)

    @Test fun miuixShortViewportReachesTheLastRow() =
        shortViewport(Constants.UI_STYLE_MIUIX, heightDp = 260)

    @Test fun everyAppearanceResetsOnlyTheTappedRow() {
        val rows = listOf(
            ResetRow(R.string.text_size, PreferenceKey.KEY_TOPIC_TITLE_SIZE, 16, Constants.TOPIC_TITLE_SIZE_DEFAULT),
            ResetRow(R.string.avatar_size, PreferenceKey.KEY_AVATAR_SIZE, 55, Constants.AVATAR_SIZE_DEFAULT),
            ResetRow(R.string.emotion_size, PreferenceKey.KEY_EMOTICON_SIZE, 30, Constants.EMOTICON_SIZE_DEFAULT),
            ResetRow(R.string.miuix_size_body, PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM, 65,
                Constants.WEBVIEW_DEFAULT_TEXT_ZOOM, "${Constants.WEBVIEW_DEFAULT_TEXT_ZOOM}%"),
        )
        val preferences = PreferenceUtils.getDefaultPreferences()
        val saved = preferences.all.filterKeys { key -> rows.any { it.key == key } }
        val styles = listOf(Constants.UI_STYLE_CLASSIC, Constants.UI_STYLE_EXPRESSIVE, Constants.UI_STYLE_MIUIX)
        try {
            styles.forEach { style ->
                val expected = rows.associate { it.key to it.initial }.toMutableMap()
                assertTrue(preferences.edit().apply { expected.forEach { (key, value) -> putInt(key, value) } }.commit())
                withPage(style, heightDp = 640) { root ->
                    rows.forEach { row ->
                        onMain {
                            val button = resetButton(root, row.title)
                            val minTarget = dp(root, 48) - 1
                            assertTrue("$style reset has a 48dp touch target",
                                button.size.width >= minTarget && button.size.height >= minTarget)
                            assertTrue(checkNotNull(button.config[SemanticsActions.OnClick].action).invoke())
                        }
                        expected[row.key] = row.reset
                        assertEquals("$style reset for ${row.key} must persist only this row", expected,
                            rows.associate { it.key to preferences.getInt(it.key, -1) })
                        await("$style displays reset value ${row.display}") {
                            nodes(root).any { node ->
                                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == row.display } == true
                            }
                        }
                    }
                    assertEquals(bodyFontSizeFromZoom(Constants.WEBVIEW_DEFAULT_TEXT_ZOOM),
                        bodyFontSizeFromZoom(preferences.getInt(PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM, -1)), 0f)
                }
            }
        } finally {
            assertTrue(preferences.edit().apply {
                rows.forEach { row ->
                    val value = saved[row.key] as? Int
                    if (value == null) remove(row.key) else putInt(row.key, value)
                }
            }.commit())
        }
    }

    private data class ResetRow(
        @StringRes val title: Int,
        val key: String,
        val initial: Int,
        val reset: Int,
        val display: String = reset.toString(),
    )

    private fun shortViewport(style: String, heightDp: Int) = withPage(style, heightDp) { root ->
        val density = root.resources.displayMetrics.density
        val (start, before) = onMain {
            assertFalse("Fixture starts above the last slider", lastSlider(root).fullyVisible())
            val topic = nodes(root).single { it.tag() == "size_preview_topic" }
            assertTrue("The preview starts on screen", topic.boundsInRoot.height > 0f)
            topic.boundsInRoot.center to topic.positionInRoot.y
        }
        swipeUp(root, start.x, start.y, minOf(85 * density, start.y - 2 * density))
        await("Drag over the preview moves it vertically") {
            nodes(root).single { it.tag() == "size_preview_topic" }.positionInRoot.y < before - 10 * density
        }
        fun scrollOwners() = nodes(root).filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
        assertEquals("$style must have one scroll owner in a short viewport", 1, onMain { scrollOwners().size })
        for (i in 0 until 12) {
            if (onMain { lastSlider(root).fullyVisible() && resetButton(root, R.string.miuix_size_body).fullyVisible() }) break
            val scrollBounds = onMain { scrollOwners().single().boundsInRoot }
            swipeUp(root, scrollBounds.left + 6 * density, scrollBounds.bottom - 12 * density,
                scrollBounds.height - 24 * density)
        }
        onMain {
            assertTrue("$style last slider is fully reachable", lastSlider(root).fullyVisible())
            assertTrue("$style last reset button is fully reachable", resetButton(root, R.string.miuix_size_body).fullyVisible())
        }
    }

    private fun withPage(style: String, heightDp: Int, check: (View) -> Unit) {
        val original = ServiceRegistry.get<IThemeManagerService>()
        onMain {
            ServiceRegistry.register<IThemeManagerService>(object : IThemeManagerService by original {
                override fun isMiuixStyle() = style == Constants.UI_STYLE_MIUIX
                override fun isExpressiveStyle() = style == Constants.UI_STYLE_EXPRESSIVE
            })
        }
        try {
            ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
                lateinit var root: View
                scenario.onActivity { activity ->
                    val host = FrameLayout(activity).apply { id = View.generateViewId() }
                    activity.setContentView(FrameLayout(activity).apply {
                        addView(host, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity.window.decorView, heightDp)))
                    })
                    val fragment = SettingsSizeFragment()
                    activity.supportFragmentManager.beginTransaction().add(host.id, fragment).commitNow()
                    root = fragment.requireView()
                }
                await("$style size controls composed") { nodes(root).any { it.tag() == "size_control_BODY" } }
                check(root)
            }
        } finally {
            onMain { ServiceRegistry.register(original) }
        }
    }

    private fun lastSlider(root: View) = nodes(root).single { it.tag() == "size_control_BODY" }

    private fun resetButton(root: View, @StringRes title: Int): SemanticsNode {
        val description = root.context.getString(R.string.miuix_size_reset, root.context.getString(title))
        val icon = nodes(root).single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true }
        return generateSequence(icon) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
    }

    private fun SemanticsNode.fullyVisible() = size.height > 0 && boundsInRoot.height >= size.height - 1f
    private fun SemanticsNode.tag() = config.getOrNull(SemanticsProperties.TestTag)
    private fun dp(root: View, amount: Int) = (amount * root.resources.displayMetrics.density).roundToInt()

    private fun swipeUp(target: View, x: Float, y: Float, distance: Float) = swipe(target, x, y, 0f, -distance)

    private fun swipe(target: View, x: Float, y: Float, dx: Float, dy: Float) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, fraction: Float) = onMain {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                x + dx * fraction, y + dy * fraction, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            try { target.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, 0f)
        repeat(10) { step ->
            SystemClock.sleep(16)
            send(MotionEvent.ACTION_MOVE, (step + 1) / 10f)
        }
        SystemClock.sleep(110)
        send(MotionEvent.ACTION_UP, 1f)
        instrumentation.waitForIdleSync()
    }

    private fun await(message: String, ready: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            if (onMain(ready)) return
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError(message)
    }

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return checkNotNull(result).getOrThrow()
    }

    private fun nodes(root: View): List<SemanticsNode> = buildList {
        fun visit(view: View) {
            if (view is ViewRootForTest) addAll(flatten(view.semanticsOwner.unmergedRootSemanticsNode))
            if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        visit(root)
    }

    private fun flatten(root: SemanticsNode): List<SemanticsNode> = listOf(root) + root.children.flatMap(::flatten)
}
