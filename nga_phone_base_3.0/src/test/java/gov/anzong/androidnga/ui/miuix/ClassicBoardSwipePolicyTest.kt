package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.assertEquals
import org.junit.Test
import sp.phone.view.ClassicBoardSwipePolicy

class ClassicBoardSwipePolicyTest {
    @Test fun sequentialSwipesMoveBetweenTabsWithoutWrapping() {
        val start = 200f
        val steps = listOf(
            // (endX, expectedSelectedIndex) across 3 tabs starting at index 0
            320f to 0, // swipe right at first tab stays at 0 (no wrap)
            80f to 1,  // swipe left advances 0 -> 1
            80f to 2,  // swipe left advances 1 -> 2
            80f to 2,  // swipe left at last tab stays at 2 (no wrap)
            320f to 1, // swipe right returns 2 -> 1
            320f to 0, // swipe right returns 1 -> 0
        )
        var selected = 0
        steps.forEachIndexed { step, (end, expected) ->
            val direction = ClassicBoardSwipePolicy.direction(end - start, 1f, 12f)
            selected = ClassicBoardSwipePolicy.target(selected, 3, direction) ?: selected
            assertEquals("step $step, x=$start to $end", expected, selected)
        }
    }

    @Test fun directionRequiresHorizontalTravelBeyondSlopAndDominance() {
        val slop = 12f
        assertEquals(ClassicBoardSwipePolicy.Direction.NONE, ClassicBoardSwipePolicy.direction(12f, 0f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.NONE, ClassicBoardSwipePolicy.direction(20f, 20f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.NONE, ClassicBoardSwipePolicy.direction(8f, -30f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.NEXT, ClassicBoardSwipePolicy.direction(-40f, 4f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.PREVIOUS, ClassicBoardSwipePolicy.direction(40f, -4f, slop))
    }

    @Test fun targetsAreNonWrappingAndIgnoreInvalidOrSingleTabScopes() {
        val previous = ClassicBoardSwipePolicy.Direction.PREVIOUS
        val next = ClassicBoardSwipePolicy.Direction.NEXT
        val none = ClassicBoardSwipePolicy.Direction.NONE
        assertEquals(null, ClassicBoardSwipePolicy.target(0, 3, previous))
        assertEquals(1, ClassicBoardSwipePolicy.target(0, 3, next))
        assertEquals(0, ClassicBoardSwipePolicy.target(1, 3, previous))
        assertEquals(2, ClassicBoardSwipePolicy.target(1, 3, next))
        assertEquals(1, ClassicBoardSwipePolicy.target(2, 3, previous))
        assertEquals(null, ClassicBoardSwipePolicy.target(2, 3, next))
        assertEquals(null, ClassicBoardSwipePolicy.target(0, 1, next))
        assertEquals(null, ClassicBoardSwipePolicy.target(3, 3, previous))
        assertEquals(null, ClassicBoardSwipePolicy.target(0, 3, none))
    }
}
