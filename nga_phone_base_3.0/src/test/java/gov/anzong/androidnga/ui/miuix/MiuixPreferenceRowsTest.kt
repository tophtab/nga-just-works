package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuColumn
import com.justwen.androidnga.ui.compose.miuix.MiuixMenuItem
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.compose.SearchHistoryContent
import gov.anzong.androidnga.ui.post.PostCategoryPanel
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixPreferenceRowsTest {
    @Test fun settingsKeysSurviveGroupChangesAndDisambiguateRepeatedRows() {
        fun action(key: String, title: String) = SettingsItem.Action(key, title) {}
        val first = SettingsSection("First", listOf(action("shared", "One")))
        val other = SettingsSection("Other", listOf(
            action("shared", "Two"), action("", "Fallback"), action("", "Fallback"),
            action("Fallback", "Named"), action("shared", "Three"),
        ))
        val original = preferenceRowKeys(listOf(first, other))
        val reordered = preferenceRowKeys(listOf(other, first))
        assertEquals(original[1], preferenceRowKeys(listOf(other)).single())
        assertEquals(original.reversed(), reordered)
        assertEquals(first.items.size + other.items.size, original.flatten().toSet().size)
        val filtered = other.copy(items = other.items.drop(1))
        assertEquals(original[1].last(), preferenceRowKeys(listOf(filtered)).single().last())
    }

    @Test fun historyFeedbackStaysInsideTheVisualPillWhileTheFullHitAreaRemainsClickable() {
        val clicks = mutableListOf<String>()
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = false) {
                        CompositionLocalProvider(LocalIndication provides TestPressIndication) {
                            Column {
                                SearchHistoryContent(listOf("example"), { clicks += it }, { clicks += "delete:$it" }, {})
                            }
                        }
                    }
                }
                window.drawFrames(16)
                val bounds = window.semantics(unmerged = true).single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "search-history-chip-visual"
                }.boundsInWindow
                val x = bounds.left.toInt() + 10
                val y = bounds.center.y.toInt()
                fun tap(px: Float, py: Float, hold: Boolean = false) {
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, px, py, 0)
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        try { window.decor.dispatchTouchEvent(event) } finally { event.recycle() }
                        window.drawFrames(if (hold && action == MotionEvent.ACTION_DOWN) 45 else 8)
                    }
                }
                val before = window.capture()
                tap(x.toFloat(), bounds.top - 2f)
                assertEquals(listOf("example"), clicks)
                val pressed = window.capture()
                assertEquals(android.graphics.Color.MAGENTA, pressed.getPixel(x, y))
                for ((px, py) in listOf(bounds.center.x.toInt() to bounds.top.toInt() - 2,
                    bounds.left.toInt() + 1 to bounds.top.toInt() + 1)) {
                    assertEquals("Leaked press at $px,$py", before.getPixel(px, py), pressed.getPixel(px, py))
                }
                before.recycle(); pressed.recycle()
                fun deletes() = window.semantics().filter {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("删除") == true
                }
                assertTrue(deletes().isEmpty())
                tap(bounds.center.x, bounds.center.y, hold = true)
                assertEquals(listOf("example"), clicks)
                val delete = deletes().single().boundsInWindow
                tap(delete.center.x, delete.center.y)
                assertEquals(listOf("example", "delete:example"), clicks)
            }
        }
    }

    @Test fun largeListsStayLazyAndMiddleRowsKeepRoundedPressFeedback() {
        val rows = List(80) { "Row $it" }
        val menu = List(3) { "Option $it" }
        val clicks = mutableListOf<String>()
        val categories = List(80) { "Category $it" }
        val actions = rows.map { title -> SettingsItem.Action(title, title) { clicks += title } }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = false) {
                        CompositionLocalProvider(LocalIndication provides TestPressIndication) {
                            MiuixPage("Settings", largeTitle = false, captureContentForBlur = false) { page ->
                                Column {
                                    Box(Modifier.weight(1f)) {
                                        MiuixPreferenceScreen(listOf(SettingsSection(null, actions)), page, onEditText = {})
                                    }
                                    PostCategoryPanel(categories, false, true, { clicks += it }, {}, Modifier.weight(1f))
                                    MiuixMenuColumn {
                                        menu.forEachIndexed { index, title ->
                                            MiuixMenuItem(title, menu.size, false, index) { clicks += menu[it] }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                for (items in listOf(rows, categories, menu)) {
                    clicks.clear()
                    window.drawFrames(24)
                    val visible = window.semantics().filter { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text in items } == true
                    }
                    if (items !== menu) {
                        assertTrue("Unexpected rows in the first viewport: ${visible.size}", visible.size in 2 until items.size / 2)
                    }
                    val bounds = visible.first { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == items[1] } == true
                    }.boundsInWindow
                    val down = SystemClock.uptimeMillis()
                    fun touch(action: Int) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, bounds.center.x, bounds.center.y, 0)
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        try { window.decor.dispatchTouchEvent(event) } finally { event.recycle() }
                    }
                    val mid = bounds.center.x.toInt()
                    val top = bounds.top.toInt() + 1
                    val before = window.capture()
                    touch(MotionEvent.ACTION_DOWN)
                    window.drawFrames(12)
                    touch(MotionEvent.ACTION_UP)
                    window.drawFrames()
                    assertEquals(listOf(items[1]), clicks)
                    val pressed = window.capture()
                    assertEquals("Tap feedback must be painted on ${items[1]}", android.graphics.Color.MAGENTA, pressed.getPixel(mid, top))
                    for (x in listOf(bounds.left.toInt() + 1, bounds.right.toInt() - 2)) {
                        for (y in listOf(top, bounds.bottom.toInt() - 2)) {
                            assertEquals("Press leaked into corner ($x,$y)", before.getPixel(x, y), pressed.getPixel(x, y))
                        }
                    }
                    before.recycle()
                    pressed.recycle()
                }
            }
            val content = controller.get().findViewById<ViewGroup>(android.R.id.content)
            assertEquals("The test window left its host attached", 0, content.childCount)
        }
    }
}

// A latched press isolates the clip geometry from the stock spring and the render clock.
private data object TestPressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        object : Modifier.Node(), DrawModifierNode {
            private var pressed = false

            override fun onAttach() {
                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    interactionSource.interactions.collect {
                        if (it is PressInteraction.Press) {
                            pressed = true
                            invalidateDraw()
                        }
                    }
                }
            }

            override fun ContentDrawScope.draw() {
                drawContent()
                if (pressed) drawRect(Color.Magenta)
            }
        }
}
