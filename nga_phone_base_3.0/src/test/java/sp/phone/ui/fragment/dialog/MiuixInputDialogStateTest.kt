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

    @Test fun gotoUsesMaxValueAndModeChangeResetsLikeTheOldPicker() {
        val state = MiuixInputDialogState()
        state.initializeGoto(30, 648, true)
        assertTrue(state.page)
        assertEquals("30", state.input.text.toString())
        state.selectPage(false, 30, 648)
        assertFalse(state.page)
        assertEquals("648", state.input.text.toString())
        state.initializeGoto(90, 999, true)
        assertEquals("648", state.input.text.toString())
        state.selectPage(true, 0, 0)
        assertEquals("1", state.input.text.toString())
        state.selectPage(false, 0, 0)
        assertEquals("0", state.input.text.toString())
    }
}
