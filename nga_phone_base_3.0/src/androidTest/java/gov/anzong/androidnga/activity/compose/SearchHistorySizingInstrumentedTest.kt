package gov.anzong.androidnga.activity.compose

import android.graphics.RectF
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.TextButton
import java.util.concurrent.atomic.AtomicInteger

/** Measures the production history section, not nominal dp or source literals. Requires a device.
 * The explicit narrow content constraint is real Compose measurement; it is not a fake window.
 * No account, history preferences or network state is touched by this fixture.
 */
@RunWith(AndroidJUnit4::class)
class SearchHistorySizingInstrumentedTest {
    @Test fun portraitHasSmallerSurfaceAndTextButFullTouchBounds() = verify(320, 1f)
    @Test fun narrowDoubleFontKeepsFullLabelsAndDenseHistoryDisjoint() = verify(240, 2f)
    @Test fun narrowTripleFontGrowsHeaderInsteadOfClipping() = verify(240, 3f)
    @Test fun veryNarrowTripleFontAllowsRealMultilineMeasurement() = verify(200, 3f)
    @Test fun narrowRtlKeepsTheSameMeasurementAndTouchContract() = verify(240, 2f, rtl = true)

    private fun verify(widthDp: Int, fontScale: Float, rtl: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val strings = instrumentation.targetContext.resources
        val clearLabel = strings.getString(R.string.miuix_search_clear_history)
        val historyLabel = strings.getString(R.string.miuix_search_history)
        val deleteLabel = strings.getString(R.string.delete)
        val cleared = AtomicInteger()
        val searched = AtomicInteger()
        val deleted = AtomicInteger()
        val history = mutableStateOf((1..60).map { "h$it" })
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            var host: ComposeView? = null
            var density = 1f
            scenario.onActivity { activity ->
                host = ComposeView(activity).apply {
                    setContent {
                        val actualDensity = LocalDensity.current
                        CompositionLocalProvider(
                            LocalDensity provides Density(actualDensity.density, fontScale),
                            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                        ) {
                            NgaMiuixTheme {
                                density = LocalDensity.current.density
                                // The root is measured exactly to the window. Give the fixture loose minima.
                                Box {
                                    Column(
                                        Modifier.width(widthDp.dp).fillMaxWidth()
                                            .testTag("history-fixture")
                                            .verticalScroll(rememberScrollState()),
                                    ) {
                                        SearchHistoryContent(
                                            history = history.value,
                                            onSearch = { searched.incrementAndGet() },
                                            onDelete = { deleted.incrementAndGet() },
                                            onClear = {
                                                cleared.incrementAndGet()
                                                history.value = emptyList()
                                            },
                                        )
                                        TextButton(
                                            text = clearLabel,
                                            onClick = {},
                                            modifier = Modifier.testTag("default-clear-reference"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(host)
            }
            await { nodes(requireNotNull(host)).any { it.config.getOrNull(SemanticsProperties.TestTag) == "search-history-clear-visual" } }
            var touch = RectF()
            var visual = RectF()
            instrumentation.runOnMainSync {
                val all = nodes(requireNotNull(host))
                val fixture = all.single { it.config.getOrNull(SemanticsProperties.TestTag) == "history-fixture" }
                val surface = all.single { it.config.getOrNull(SemanticsProperties.TestTag) == "search-history-clear-visual" }
                val reference = all.single { it.config.getOrNull(SemanticsProperties.TestTag) == "default-clear-reference" }
                val action = clickable(surface)
                val title = all.single { it.hasText(historyLabel) }
                val chips = all.filter { node -> (1..60).any { node.hasText("h$it") } }.map(::clickable)
                touch = bounds(action)
                visual = bounds(surface)
                val parent = bounds(fixture)
                val titleBounds = bounds(title)

                assertEquals("All dense history entries stay present", 60, chips.size)
                val chipSurfaces = all.filter { it.config.getOrNull(SemanticsProperties.TestTag) == "search-history-chip-visual" }
                assertEquals(chips.size, chipSurfaces.size)
                assertTrue("Delete is hidden until a long press", all.none {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(deleteLabel) == true
                })
                assertTrue(chips.all { it.config.contains(SemanticsActions.OnLongClick) })
                val firstChip = bounds(chips.first())
                val firstSurface = bounds(chipSurfaces.first())
                assertTrue(firstChip.height() >= 48 * density - 1)
                assertTrue(firstChip.contains(firstSurface))
                if (fontScale == 1f) assertTrue(firstSurface.height() / density in 32f..40f)
                assertTrue("Actual narrow constraint was applied", parent.width() <= widthDp * density + 1)
                assertTrue("Touch width >= 48dp", touch.width() >= 48 * density - 1)
                assertTrue("Touch height >= 48dp", touch.height() >= 48 * density - 1)
                assertTrue("Title stays horizontally inside content", titleBounds.left >= parent.left - 1 && titleBounds.right <= parent.right + 1)
                assertTrue("Action stays horizontally inside content", touch.left >= parent.left - 1 && touch.right <= parent.right + 1)
                assertFalse("Title and action must not overlap", RectF.intersects(titleBounds, touch))
                assertTrue("Surface belongs inside its touch area", touch.contains(visual))
                assertTrue("History starts below the whole header", chips.minOf { bounds(it).top } >= maxOf(titleBounds.bottom, touch.bottom) - 1)
                assertTrue("Scroll host must remain available", all.any { it.config.getOrNull(SemanticsActions.ScrollBy) != null })

                val compactText = descendants(surface).single { it.hasText(clearLabel) }
                val defaultText = descendants(reference).single { it.hasText(clearLabel) }
                val compactLayout = textLayout(compactText)
                val defaultLayout = textLayout(defaultText)
                assertEquals("Full clear label is retained", clearLabel, compactLayout.layoutInput.text.text)
                assertFits(compactLayout)
                if (widthDp == 200) assertTrue("Narrowest case exercises real multiline text", compactLayout.lineCount > 1)
                assertFits(textLayout(title))
                assertTrue("Actual label typography is smaller than default", compactLayout.layoutInput.style.fontSize < defaultLayout.layoutInput.style.fontSize)
                assertTrue("Actual visual width is smaller than default", visual.width() < bounds(reference).width())
                assertTrue("Actual visual height is smaller than default", visual.height() < bounds(reference).height())
                if (fontScale == 1f) assertTrue("Compact surface leaves a real outer hit strip", visual.top > touch.top + density)
            }

            // Hit outside the text bounds, but inside the real 48dp clickable node.
            // At larger font the surface may fill the height, so use its semantic click instead.
            if (fontScale == 1f) {
                val downTime = SystemClock.uptimeMillis()
                val x = touch.centerX()
                val y = touch.top + density
                assertTrue("Pointer is outside the text bounds", y < visual.top)
                listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
                    val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
                    SystemClock.sleep(40)
                }
            } else {
                instrumentation.runOnMainSync {
                    val surface = nodes(requireNotNull(host)).single { it.config.getOrNull(SemanticsProperties.TestTag) == "search-history-clear-visual" }
                    assertTrue(requireNotNull(clickable(surface).config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
                }
            }
            await { nodes(requireNotNull(host)).none { it.hasText(historyLabel) } }
            assertEquals("Clear fires exactly once", 1, cleared.get())
            assertEquals("Clear must not launch a search", 0, searched.get())
            assertEquals("Clear must not invoke per-item deletion", 0, deleted.get())
            instrumentation.runOnMainSync {
                assertTrue(nodes(requireNotNull(host)).none { node -> (1..60).any { node.hasText("h$it") } })
                assertTrue(nodes(requireNotNull(host)).none { it.config.getOrNull(SemanticsProperties.TestTag) == "search-history-clear-visual" })
            }
        }
    }

    private fun bounds(node: SemanticsNode): RectF {
        val position = node.positionOnScreen
        return RectF(position.x, position.y, position.x + node.size.width, position.y + node.size.height)
    }

    private fun SemanticsNode.hasText(text: String): Boolean =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true

    // Compose may retain the whole constraint width for the paragraph, even for one
    // short line. Check the laid-out lines against the actual text box instead.
    private fun assertFits(layout: TextLayoutResult) {
        assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1))
        for (line in 0 until layout.lineCount) {
            assertFalse(layout.isLineEllipsized(line))
            assertTrue(layout.getLineLeft(line) >= -1f)
            assertTrue(layout.getLineRight(line) <= layout.size.width + 1)
            assertTrue(layout.getLineBottom(line) <= layout.size.height + 1)
        }
    }

    private fun textLayout(node: SemanticsNode): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(requireNotNull(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action).invoke(results))
        return results.single()
    }

    private fun clickable(start: SemanticsNode): SemanticsNode {
        var node = start
        while (node.config.getOrNull(SemanticsActions.OnClick) == null && node.parent != null) node = node.parent!!
        assertNotNull("Expected one real click owner", node.config.getOrNull(SemanticsActions.OnClick))
        return node
    }

    private fun descendants(root: SemanticsNode): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) { add(node); node.children.forEach(::visit) }
        visit(root)
    }

    private fun nodes(root: View): List<SemanticsNode> = buildList {
        fun visit(view: View) {
            if (view is ViewRootForTest) addAll(descendants(view.semanticsOwner.unmergedRootSemanticsNode))
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(root)
    }

    private fun await(ready: () -> Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis() + 5_000
        do {
            var complete = false
            instrumentation.runOnMainSync { complete = ready() }
            if (complete) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Compose history fixture did not settle")
    }
}
