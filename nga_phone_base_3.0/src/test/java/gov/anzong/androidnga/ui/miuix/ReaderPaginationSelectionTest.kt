package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.*
import org.junit.Test

/** Presentation policy only; Compose pixels and ViewPager playback need the Android test. */
class ReaderPaginationSelectionTest {
    private val pages = listOf("1", "2", "3", "4", "5", "6", "7", "8")
    private fun loaded(index: Int = 0) = ReaderPaginationSelection().withPages(pages).syncSelected(index)

    @Test fun initialLoadAndRestoreAreImmediate() {
        val restored = loaded(6)
        assertEquals(6, restored.selected)
        assertFalse(restored.animate)
        assertEquals(pages, restored.pages)
    }

    @Test fun aNumberClickSelectsImmediatelyAndAnimatesWithinTheSameStrip() {
        val initial = loaded()
        val clicked = initial.selectFromUser(3)
        assertEquals(3, clicked.selected)
        assertTrue("A real page-number click must animate its indicator", clicked.animate)
        assertEquals("User clicks must retain the live strip/animation owner", initial.snapGeneration, clicked.snapGeneration)
    }

    @Test fun synchronousPagerAndEqualMetadataEchoDoNotInterruptTheClick() {
        val clicked = loaded().selectFromUser(2)
        val echoed = clicked.withPages(pages.toList()).syncSelected(2)
        assertSame("Equal observer data must preserve the in-flight motion", clicked, echoed)
        assertTrue(echoed.animate)
    }

    @Test fun aDifferentProgrammaticSelectionRetiresTheOldAnimationOwner() {
        val clicked = loaded().selectFromUser(2)
        val restored = clicked.syncSelected(6)
        assertEquals(6, restored.selected)
        assertFalse(restored.animate)
        assertTrue("A restored/state-driven target must dispose the former strip", restored.snapGeneration > clicked.snapGeneration)
    }

    @Test fun aRealPageListChangeIsASnapEvenWhenTheCountIsUnchanged() {
        val clicked = loaded().selectFromUser(2)
        val replaced = clicked.withPages(listOf("2", "7", "12", "18", "22", "25", "30", "41"))
        assertFalse(replaced.animate)
        assertTrue(replaced.snapGeneration > clicked.snapGeneration)
        assertEquals(2, replaced.selected)
    }

    @Test fun latestRapidClickWinsWithoutRecreatingTheStrip() {
        val initial = loaded()
        val first = initial.selectFromUser(4)
        val second = first.selectFromUser(1)
        val last = second.selectFromUser(6)
        assertEquals(6, last.selected)
        assertTrue(last.animate)
        assertEquals(initial.snapGeneration, last.snapGeneration)
        // The renderer only reads these targets; no animation completion writes selection back.
        assertEquals(4, first.selected)
        assertEquals(1, second.selected)
        assertSame(last, last.syncSelected(6))
    }

    @Test fun reselectDoesNotRestartTheTransition() {
        val clicked = loaded().selectFromUser(2)
        assertSame(clicked, clicked.selectFromUser(2))
    }

    @Test fun aStaleOutOfRangeClickCannotSelectARemovedPage() {
        val narrowed = loaded().withPages(listOf("2", "7")).syncSelected(1)
        assertSame(narrowed, narrowed.selectFromUser(7))
        assertSame(narrowed, narrowed.selectFromUser(-1))
        assertEquals(1, narrowed.selected)
    }

    @Test fun sparseCachePageLabelsRemainActualPagesNotNewIndices() {
        val initial = ReaderPaginationSelection().withPages(listOf("2", "7", "12")).syncSelected(1)
        val clicked = initial.selectFromUser(2)
        assertEquals("12", clicked.pages[clicked.selected])
        assertEquals(listOf("2", "7", "12"), clicked.pages)
    }

    @Test fun returningToThePreviouslySettledTabStillRetargetsSmoothly() {
        val motion = ReaderPaginationMotionTarget(0)
        assertFalse(motion.shouldAnimate(0, true))
        assertTrue(motion.shouldAnimate(5, true))
        assertTrue("The last completed index must not cause a snap on rapid reversal", motion.shouldAnimate(0, true))
        assertFalse("A repeated layout/data echo must not start another motion", motion.shouldAnimate(0, true))
        assertFalse("Restore/metadata publications are never user motion", motion.shouldAnimate(7, false))
    }

    @Test fun tabWidthsKeepFivePageViewportProportion() {
        val spacing = 25f
        listOf(900, 1014, 1080, 1440).forEach { available ->
            (1..5).forEach { count ->
                val width = readerTabWidth(count, available, spacing, fallback = 76f)
                val total = count * width + (count - 1) * spacing.toInt()
                assertTrue("available=$available count=$count total=$total", total <= available)
                assertTrue("available=$available count=$count total=$total", available - total < count)
            }
            listOf(6, 8, 20, 120).forEach { count ->
                val width = readerTabWidth(count, available, spacing, fallback = 76f)
                val fiveTotal = 5 * width + 4 * spacing.toInt()
                assertTrue("available=$available count=$count fiveTotal=$fiveTotal", fiveTotal <= available)
                assertTrue("available=$available count=$count fiveTotal=$fiveTotal", available - fiveTotal < 5)
                assertTrue(
                    "6th tab should start past viewport: available=$available count=$count",
                    5 * width + 5 * spacing.toInt() > available,
                )
            }
        }
        assertEquals(76, readerTabWidth(0, 0, spacing, fallback = 76f))
        assertEquals(76, readerTabWidth(8, 0, spacing, fallback = 76f))
    }

    @Test fun fractionalIndicatorPositionUsesMeasuredTabGeometry() {
        assertEquals(109f, readerTabIndicatorOffset(1f, 0, 0, 100, 9), 0.001f)
        assertEquals("The indicator must occupy a real intermediate position", 163.5f,
            readerTabIndicatorOffset(1.5f, 0, 0, 100, 9), 0.001f)
        assertEquals(218f, readerTabIndicatorOffset(2f, 0, 0, 100, 9), 0.001f)
    }

    @Test fun stripScrollingMovesTheIndicatorWithTheMeasuredItems() {
        val before = readerTabIndicatorOffset(4.25f, 2, -15, 76, 9)
        val scrolled = readerTabIndicatorOffset(4.25f, 3, -30, 76, 9)
        assertEquals(176.25f, before, 0.001f)
        assertEquals(76.25f, scrolled, 0.001f)
        assertEquals("Scroll offset is applied once, not animated as a second target", 100f, before - scrolled, 0.001f)
    }
}
