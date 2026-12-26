package sp.phone.ui.fragment.dialog

import org.junit.Assert.*
import org.junit.Test
import java.util.function.BooleanSupplier

/** Executes the actual state holder with cached Compose runtime/foundation, not a replacement. */
class MiuixInputDialogStateTest {
    @Test fun acceptedConfirmRunsOnceAndCloses() {
        val state = MiuixInputDialogState()
        var count = 0
        val action = BooleanSupplier { count++; true }
        state.performAction(true, action)
        state.performAction(true, action)
        assertEquals(1, count)
        assertFalse(state.show)
    }

    @Test fun invalidDraftStaysOpenAndCanBeCorrected() {
        val state = MiuixInputDialogState()
        state.performAction(true, BooleanSupplier { false })
        assertTrue(state.show)
        assertFalse(state.busy)
        state.performAction(true, BooleanSupplier { true })
        assertFalse(state.show)
    }

    @Test fun asyncSendWaitsForResultAndFailureCanRetry() {
        val state = MiuixInputDialogState()
        var sends = 0
        val send = BooleanSupplier { sends++; true }
        state.performAction(false, send)
        state.performAction(false, send)
        assertTrue(state.show)
        assertTrue(state.busy)
        assertEquals(1, sends)
        state.finishRequest()
        state.performAction(false, send)
        assertEquals(2, sends)
        state.requestDismiss()
        state.performAction(false, send)
        assertEquals(2, sends)
    }

    @Test fun backOutsideCancelAndCompletionRemoveOneFragment() {
        val state = MiuixInputDialogState()
        var cleanup = 0
        state.finishDismiss(Runnable { cleanup++ })
        assertEquals(0, cleanup)
        state.requestDismiss()
        state.requestDismiss()
        state.finishDismiss(Runnable { cleanup++ })
        state.finishDismiss(Runnable { cleanup++ })
        assertEquals(1, cleanup)
    }

    @Test fun pageAndFloorRememberTheirOwnDraftAndBounds() {
        val jump = ReaderJump(3, 30, 648, canPage = true, canFloor = true)
        assertEquals(3, jump.value)
        jump.fill(30)
        assertNull(jump.step(1))
        assertEquals(29, jump.step(-1))
        jump.selectPage(false)
        jump.fill(0)
        assertEquals(0, jump.value)
        assertNull(jump.step(-1))
        jump.selectPage(true)
        assertEquals(30, jump.value)
        jump.selectPage(false)
        assertEquals(0, jump.value)
    }

    @Test fun floorOnlyAllowsZeroAndNeverSelectsPages() {
        val jump = ReaderJump(0, 0, 0, canPage = false, canFloor = true)
        jump.selectPage(true)
        assertFalse(jump.page)
        assertEquals(0, jump.value)
        assertNull(jump.step(1))
    }

    @Test fun invalidDraftNeverSubmitsOrOverflows() {
        val jump = ReaderJump(1, Int.MAX_VALUE, 0, canPage = true, canFloor = false)
        jump.fill(Int.MAX_VALUE)
        assertNull(jump.step(1))
        jump.input.edit { replace(0, length, "2147483648") }
        assertFalse(jump.submit { _, _ -> fail("Invalid input dispatched"); true })
        assertTrue(jump.invalid)
        jump.fill(1)
        assertFalse(jump.invalid)
        assertTrue(jump.submit { page, value -> page && value == 1 })
    }
}
