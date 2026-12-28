package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.widget.SharedMiuixTabRow
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.reader.ArticleReaderCallbacks
import gov.anzong.androidnga.ui.reader.ArticleReaderScreen
import gov.anzong.androidnga.ui.reader.ArticleReaderUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixReaderPageTabsTest {
    @Test fun pageSlotsUseTheBoardTrackAndSelectionShape() {
        val pages = (1..5).map(Int::toString)
        val pager = PagerState(0) { pages.size }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        Column {
                            SharedMiuixTabRow(pages, pages, 0, {})
                            MiuixReaderPageTabs(ReaderPaginationSelection(pages), pager, {})
                        }
                    }
                }
                window.drawFrames(18)
                val nodes = window.semantics(unmerged = true)
                fun indicator(tag: String) = nodes.single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == tag
                }.boundsInWindow
                val board = indicator("miuix-tab-indicator")
                val reader = indicator("reader-page-indicator")
                assertEquals(board.height, reader.height, 1f)
                assertEquals(board.left, reader.left, 1f)
                assertEquals(52f, reader.top - board.top, 1f)
                val slots = nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                    .map { it.boundsInWindow }.filter { it.top == reader.top }.sortedBy { it.left }
                assertEquals(5, slots.size)
                assertEquals(8f, slots[1].left - slots[0].right, 1f)
                val shot = window.capture()
                try {
                    assertTrue(shot.getPixel(reader.left.toInt() + 22, reader.top.toInt() + 4) !=
                        shot.getPixel(slots[1].left.toInt() + 22, reader.top.toInt() + 4))
                    // Compare rim, curved end and selected fill with the actual board track.
                    for ((dx, dy) in listOf(0 to 1, 2 to 3, 3 to 16, 19 to 4, 24 to -2)) {
                        fun pixel(rect: androidx.compose.ui.geometry.Rect) =
                            shot.getPixel(rect.left.toInt() + dx, rect.top.toInt() + dy)
                        // A shadow composited at a different Y can round an edge channel by one.
                        for (shift in listOf(0, 8, 16)) {
                            fun channel(color: Int) = (color ushr shift) and 255
                            assertEquals("track pixel at $dx,$dy", channel(pixel(board)).toFloat(),
                                channel(pixel(reader)).toFloat(), 1f)
                        }
                    }
                } finally { shot.recycle() }
            }
        }
    }

    @Test fun tappingAcrossTheRealReaderMovesTheIndicatorButExternalJumpsStillSnap() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val state = mutableStateOf(ArticleReaderUiState(
                isMiuixStyle = true,
                isCacheMode = true,
                pageNumbers = listOf(1, 3, 6, 10, 15),
            ))
            val calls = mutableListOf<Int>()
            val callbacks = ArticleReaderCallbacks(onPageSelected = { page ->
                calls += page
                state.value = state.value.copy(currentPage = page)
            })
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent { ArticleReaderScreen(state.value, false, null, callbacks) }
                fun tabs() = window.semantics(unmerged = true).filter {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
                }.sortedBy { it.boundsInWindow.left }
                fun left() = window.semantics(unmerged = true).single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "reader-page-indicator"
                }.boundsInWindow.left
                window.drawFrames(16)
                val first = left()
                val last = tabs().last().boundsInWindow.left
                assertEquals(5, tabs().size)
                assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
                val samples = List(8) { window.drawFrames(1); left() }
                assertTrue("Click 1 -> 15 should animate: $first -> $samples -> $last",
                    samples.distinct().count { it > first && it < last } >= 2)
                assertEquals("The pager must not pre-jump past the first visible slot: $samples", first, samples.first(), 1f)
                window.drawFrames(36)
                assertEquals(last, left(), 1f)
                assertTrue(tabs().last().config[SemanticsProperties.Selected])
                assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(3)
                assertEquals(listOf(15), calls)
                state.value = state.value.copy(currentPage = 1)
                window.drawFrames(3)
                assertEquals("Non-tap jumps keep the reader's direct positioning", first, left(), 1f)
                assertEquals(listOf(15), calls)

                assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(5)
                assertTrue(tabs()[1].config[SemanticsActions.OnClick].action!!.invoke())
                window.drawFrames(36)
                assertEquals("Rapid reselection must not publish intermediate pages", listOf(15, 15, 3), calls)
                assertEquals(tabs()[1].boundsInWindow.left, left(), 1f)

                val pageRight = window.semantics(unmerged = true).mapNotNull {
                    it.config.getOrNull(SemanticsActions.PageRight)?.action
                }.single()
                assertTrue(pageRight())
                window.drawFrames(36)
                assertEquals("Pager navigation works after a tap handoff", listOf(15, 15, 3, 6), calls)
                assertEquals(tabs()[2].boundsInWindow.left, left(), 1f)
            }
        }
    }

    @Test fun longStripCentersTheCurrentPageAndKeepsManualScrolling() {
        val pages = (1..22).map { (it * 3).toString() }
        val pager = PagerState(10) { pages.size }
        val clicks = mutableListOf<Int>()
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        Column {
                            MiuixReaderPageTabs(ReaderPaginationSelection(pages, 10), pager, { clicks += it })
                            HorizontalPager(pager, Modifier.fillMaxWidth().height(96.dp)) { Box(Modifier.fillMaxSize()) }
                        }
                    }
                }
                fun nodes() = window.semantics(unmerged = true)
                fun tabs() = nodes().filter {
                    it.config.getOrNull(SemanticsProperties.Role) == Role.Tab && !it.boundsInRoot.isEmpty
                }.sortedBy { it.boundsInRoot.left }
                window.drawFrames(16)
                assertEquals(5, tabs().size)
                assertTrue(tabs()[2].config[SemanticsProperties.Selected])
                val titleCenter = tabs()[2].boundsInRoot.center
                val strip = nodes().single {
                    it.config.contains(SemanticsActions.ScrollBy) && it.boundsInRoot.contains(titleCenter)
                }
                assertTrue(requireNotNull(strip.config[SemanticsActions.ScrollBy].action).invoke(350f, 0f))
                window.drawFrames(40)
                assertTrue(tabs().none { it.config[SemanticsProperties.Selected] })
                assertTrue(clicks.isEmpty())
                window.scope.launch(start = CoroutineStart.UNDISPATCHED) { pager.scrollToPage(pages.lastIndex) }
                window.drawFrames(12)
                assertTrue(tabs().last().config[SemanticsProperties.Selected])
                assertTrue(requireNotNull(tabs().last().config[SemanticsActions.OnClick].action).invoke())
                assertEquals(listOf(pages.lastIndex), clicks)
            }
        }
    }

    @Test fun fractionalSwipesMoveTheIndicatorWithoutRecomposingTheStrip() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val labels = listOf("1", "2", "3", "4", "5")
            val pager = PagerState(0) { labels.size }
            val selection = ReaderPaginationSelection(labels)
            val clicks = mutableListOf<Int>()
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = false) {
                        Column {
                            MiuixReaderPageTabs(selection, pager, { clicks += it })
                            HorizontalPager(pager, Modifier.fillMaxWidth().height(96.dp)) {
                                Box(Modifier.fillMaxSize())
                            }
                        }
                    }
                }
                fun indicatorX() = window.semantics(unmerged = true).single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "reader-page-indicator"
                }.boundsInWindow.left
                fun tabs() = window.semantics(unmerged = true).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
                fun selectedX() = tabs().single { it.config.getOrNull(SemanticsProperties.Selected) == true }
                    .boundsInWindow.center.x

                window.drawFrames(16)
                val firstSelected = selectedX()
                val offsets = mutableListOf(indicatorX())
                val startChanges = window.recomposer.changeCount
                repeat(12) {
                    pager.dispatchRawDelta(13f)
                    window.drawFrames()
                    offsets += indicatorX()
                }
                val updates = window.recomposer.changeCount - startChanges
                assertEquals(0, pager.currentPage)
                assertTrue("Indicator must follow each fractional step: $offsets", offsets.zipWithNext().all { (a, b) -> b > a })
                assertEquals(firstSelected, selectedX(), 0f)
                assertTrue("Unexpected composition updates during a fractional swipe: $updates", updates < 4)

                val scroll = window.scope.launch(start = CoroutineStart.UNDISPATCHED) { pager.scrollToPage(1) }
                window.drawFrames(8)
                assertTrue("scroll did not finish", scroll.isCompleted && !scroll.isCancelled)
                assertEquals(1, pager.currentPage)
                assertTrue("Page 2 must become the selected tab after settling", selectedX() > firstSelected)
                assertTrue(clicks.isEmpty())
                val third = tabs().sortedBy { it.boundsInWindow.left }[2]
                assertTrue(third.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(listOf(2), clicks)
            }
        }
    }
}
