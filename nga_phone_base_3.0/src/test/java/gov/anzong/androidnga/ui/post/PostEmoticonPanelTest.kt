package gov.anzong.androidnga.ui.post

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.util.EmoticonOrderStore
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w412dp-h892dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PostEmoticonPanelTest {
    @Test fun firstIconKeepsItsSizeAndFullTouchTargetAcrossDensities() = withWindow {
        for (density in listOf(1f, 2f, 3f)) {
            val inserted = mutableListOf<String>()
            setContent {
                NgaMiuixTheme(previewDark = false) {
                    CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                        Box(Modifier.fillMaxSize()) {
                            PostEmoticonPanel(true, { inserted += it }, Modifier.size(360.dp, 260.dp))
                        }
                    }
                }
            }
            drawFrames(8)
            val cell = icon("blink")
            val image = icon("blink", unmerged = true).size
            assertEquals(90f, cell.size.width / density, 1f)
            assertEquals(69f, cell.size.height / density, 1f)
            assertTrue(cell.config.contains(SemanticsActions.OnClick))
            tap(cell.boundsInWindow.center)
            assertEquals(listOf("[s:ac:blink]"), inserted)
            assertEquals("density=$density image=$image", 69f, image.width / density, 1f)
            assertEquals("density=$density image=$image", 48f, image.height / density, 1f)
        }
    }

    @Test fun unopenedGroupUsesLatestFileOrderAndReloadsAfterPanelReentry() = withWindow {
        var open by mutableStateOf(true)
        val inserted = mutableListOf<String>()
        val key = EmoticonOrderStore.prefKey("dt")
        val prefs = PreferenceUtils.getDefaultPreferences()
        val previous = prefs.getString(key, null)
        try {
            prefs.edit().remove(key).apply()
            setContent {
                NgaMiuixTheme(previewDark = true) {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        Box(Modifier.fillMaxSize()) {
                            val panel = Modifier.size(224.dp, 150.dp)
                            if (open) PostEmoticonPanel(true, { inserted += it }, panel)
                            else PostFormatPanel(true, {}, panel)
                        }
                    }
                }
            }
            drawFrames(8)
            val first = icon("blink").boundsInRoot
            assertEquals(56f, first.width, 1f)
            assertEquals(64f, first.height, 1f)
            val image = icon("blink", unmerged = true).size
            assertTrue(minOf(image.width, image.height) >= 40)

            // Changing a not-yet-visited category must not require reopening the panel.
            PreferenceUtils.putData(key, listOf("dt03.png", "dt03.png", "removed.png"))
            selectTab("外域三人组")
            val moved = icon("傲娇")
            assertEquals(first, moved.boundsInRoot)
            assertTrue(moved.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(listOf("[s:dt:傲娇]"), inserted)
            open = false
            drawFrames()
            prefs.edit().remove(key).apply()
            open = true
            drawFrames(8)
            assertEquals(first, icon("blink").boundsInRoot)
            selectTab("外域三人组")
            assertEquals(first, icon("ROLL").boundsInRoot)
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    @Test fun classicDragCancelsOrPersistsByFilenameAndTapsKeepOriginalCode() = withWindow {
        val inserted = mutableListOf<String>()
        val key = EmoticonOrderStore.prefKey("ac")
        val prefs = PreferenceUtils.getDefaultPreferences()
        val previous = prefs.getString(key, null)
        var open by mutableStateOf(true)
        try {
            prefs.edit().remove(key).apply()
            setContent {
                ClassicTheme(darkTheme = true, previewIndex = 2) {
                    if (open) Box(Modifier.fillMaxSize()) {
                        PostEmoticonPanel(false, { inserted += it }, Modifier.size(360.dp, 260.dp))
                    }
                }
            }
            drawFrames(10)
            val first = icon("blink").boundsInWindow
            val next = icon("goodjob").boundsInWindow.center
            for (cancel in listOf(true, false)) {
                val down = SystemClock.uptimeMillis()
                touch(down, MotionEvent.ACTION_DOWN, first.center)
                drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 5)
                touch(down, MotionEvent.ACTION_MOVE, next)
                drawFrames()
                assertEquals(first, icon("goodjob").boundsInWindow)
                assertTrue(icon("blink").boundsInWindow.width > first.width)
                assertFalse(prefs.contains(key))
                touch(down, if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, next)
                drawFrames()
                assertEquals(first, icon(if (cancel) "blink" else "goodjob").boundsInWindow)
                assertEquals(!cancel, prefs.contains(key))
            }
            assertTrue(inserted.isEmpty())
            assertEquals(listOf("ac1.png", "ac0.png"), PreferenceUtils.getData(key, String::class.java).take(2))
            selectTab("企鹅")
            selectTab("AC娘")
            assertEquals(first, icon("goodjob").boundsInWindow)
            open = false
            drawFrames()
            open = true
            drawFrames(8)
            assertEquals(first, icon("goodjob").boundsInWindow)
            // The padding around the picture must still be tappable.
            tap(Offset(first.left + 4, first.center.y))
            assertEquals(listOf("[s:ac:goodjob]"), inserted)
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    private fun MiuixComposeTestWindow.tap(point: Offset) {
        val down = SystemClock.uptimeMillis()
        touch(down, MotionEvent.ACTION_DOWN, point)
        drawFrames(1)
        touch(down, MotionEvent.ACTION_UP, point)
        drawFrames()
    }

    private fun MiuixComposeTestWindow.touch(down: Long, action: Int, point: Offset) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
    }

    private fun MiuixComposeTestWindow.selectTab(title: String) {
        fun tab() = semantics().single { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text == title }
        assertTrue(tab().config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(65)
        assertTrue(tab().config[SemanticsProperties.Selected])
    }

    private fun MiuixComposeTestWindow.icon(name: String, unmerged: Boolean = false) =
        semantics(unmerged).first { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true }

    private fun withWindow(block: MiuixComposeTestWindow.() -> Unit) {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { it.block() }
        }
    }
}
