package com.justwen.androidnga.ui.compose.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationDecisionTest {

    @Test
    fun enforcesSingleUseDecisionFinishAndDisposalSemantics() {
        val open = ConfirmationDecision()
        assertFalse(open.finish())
        assertNull(open.action)

        // Each action is single-use and blocks every other action
        for (action in ConfirmationDecision.Action.entries) {
            val d = ConfirmationDecision()
            val counts = IntArray(ConfirmationDecision.Action.entries.size)
            if (d.choose(action)) counts[action.ordinal]++
            for (next in ConfirmationDecision.Action.entries) {
                if (d.choose(next)) counts[next.ordinal]++
            }
            assertEquals(action, d.action)
            for (e in ConfirmationDecision.Action.entries) {
                assertEquals(if (e == action) 1 else 0, counts[e.ordinal])
            }
        }

        // Exit finishes once
        val exiting = ConfirmationDecision()
        assertTrue(exiting.choose(ConfirmationDecision.Action.CANCEL))
        assertTrue(exiting.finish())
        assertFalse(exiting.finish())

        // Disposal before decision closes with DISPOSED; disposal during exit suppresses finish
        val disposed = ConfirmationDecision()
        assertTrue(disposed.dispose())
        assertEquals(ConfirmationDecision.Action.DISPOSED, disposed.action)
        assertFalse(disposed.choose(ConfirmationDecision.Action.CONFIRM) || disposed.finish() || disposed.dispose())

        val disposedMidExit = ConfirmationDecision()
        assertTrue(disposedMidExit.choose(ConfirmationDecision.Action.CONFIRM))
        assertTrue(disposedMidExit.dispose())
        assertEquals(ConfirmationDecision.Action.CONFIRM, disposedMidExit.action)
        assertFalse(disposedMidExit.finish() || disposedMidExit.dispose())
    }
}
