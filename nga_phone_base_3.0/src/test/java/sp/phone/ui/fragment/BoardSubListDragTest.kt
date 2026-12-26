package sp.phone.ui.fragment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSubListDragTest {

    @Test
    fun longPressHitUsesViewportCoordinatesWithTopContentPadding() {
        // With 103 px of content padding, visible row zero still has LazyListItemInfo.offset == 0.
        assertTrue(subBoardRowContains(131f, -103, 0, 68))
        assertFalse(subBoardRowContains(131f, -103, 68, 68))
        assertFalse(subBoardRowContains(98f, -103, 0, 68))
        assertFalse(subBoardRowContains(171f, -103, 0, 68))
        assertTrue(subBoardRowContains(171f, -103, 68, 68))
        assertTrue(subBoardRowContains(12f, 0, -48, 64))
    }

    @Test
    fun clearingWithoutAnActiveDragDoesNotResetFreshGesture() {
        assertEquals(7, nextSubBoardDragResetSignal(signal = 7, hadActiveDrag = false))
        assertEquals(8, nextSubBoardDragResetSignal(signal = 7, hadActiveDrag = true))
    }
}
