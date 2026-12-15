package sp.phone.ui.fragment.dialog

import org.junit.Assert.*
import org.junit.Test

class BoardSettingsActionGateTest {
    @Test fun successfulConfirmationRunsExactlyOnce() {
        val gate = BoardSettingsActionGate()
        var calls = 0
        assertTrue(gate.submit { calls++; true })
        assertFalse(gate.show)
        assertFalse(gate.submit { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun failedConfirmationKeepsTheFormOpenForRetry() {
        val gate = BoardSettingsActionGate()
        assertFalse(gate.submit { false })
        assertTrue(gate.show)
        assertTrue(gate.submit { true })
        assertFalse(gate.show)
    }

    @Test fun cancellationDoesNotMutateAndFinishesOnlyOnce() {
        val gate = BoardSettingsActionGate()
        var actions = 0
        var dismissals = 0
        gate.requestDismiss()
        gate.requestDismiss()
        assertFalse(gate.submit { actions++; true })
        gate.finishDismiss { dismissals++ }
        gate.finishDismiss { dismissals++ }
        assertEquals(0, actions)
        assertEquals(1, dismissals)
    }

    @Test fun confirmationCannotReenterAndOpenFormsDoNotFinish() {
        val gate = BoardSettingsActionGate()
        var dismissed = false
        gate.finishDismiss { dismissed = true }
        assertFalse(dismissed)
        assertTrue(gate.submit {
            assertFalse(gate.submit { fail("Reentrant mutation"); true })
            true
        })
    }

    @Test fun restoredClosingWindowNeverResubmits() {
        val gate = BoardSettingsActionGate(closing = true)
        assertFalse(gate.show)
        assertFalse(gate.submit { fail("Restored action was replayed"); true })
        var calls = 0
        gate.finishDismiss { calls++ }
        gate.finishDismiss { calls++ }
        assertEquals(1, calls)
    }

    @Test fun failedCallbackReleasesSubmissionGuard() {
        val gate = BoardSettingsActionGate()
        assertThrows(IllegalStateException::class.java) {
            gate.submit { throw IllegalStateException("synthetic failure") }
        }
        assertTrue(gate.show)
        assertTrue(gate.submit { true })
    }
}
