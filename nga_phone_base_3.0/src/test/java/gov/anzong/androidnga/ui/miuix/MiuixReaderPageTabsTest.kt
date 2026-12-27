package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixReaderPageTabsTest {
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