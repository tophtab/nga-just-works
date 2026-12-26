package gov.anzong.androidnga.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Request -> save -> recreate before the popup's exit callback, without Android or a popup timer. */
class GithubUpdateDismissStateTest {
    @Test fun closeThenRecreateDoesNotResurrectAndFinishesWithoutAnExitCallback() {
        val original = GithubUpdateSheetState()
        original.requestDismiss()
        val restored = recreate(savedPendingDismiss = original.pendingDismiss)
        assertFalse("A close request must survive a new host/composition", restored.show)

        var cleanup = 0
        finish(restored) { cleanup++ }
        assertEquals("An initially hidden popup never supplies an exit callback", 1, cleanup)
        finish(restored) { cleanup++ }
        assertEquals("Host start and a late callback cannot release the gate twice", 1, cleanup)
    }

    @Test fun successfulActionThenRecreateDoesNotReplayTheAction() {
        var actions = 0
        val original = GithubUpdateSheetState()
        original.performAction { actions++; true }
        val restored = recreate(savedPendingDismiss = original.pendingDismiss)
        restored.performAction { actions++; true }
        assertEquals("Opening/skipping already succeeded before the host was saved", 1, actions)
        assertFalse(restored.show)
    }

    @Test fun failedActionRestoresAnOpenSheetAndStillAllowsRetry() {
        val original = GithubUpdateSheetState()
        original.performAction { false }
        val restored = recreate(savedPendingDismiss = original.pendingDismiss)
        assertTrue(restored.show)
        var cleanup = 0
        finish(restored) { cleanup++ }
        assertEquals(0, cleanup)
        restored.performAction { true }
        assertFalse(restored.show)
    }

    @Test fun normalCloseKeepsTheGateUntilFinishAndRecoveryReleasesItExactlyOnce() {
        val gate = GithubShownTags().apply { activate("6.3.9") }
        val original = GithubUpdateSheetState()
        original.requestDismiss()
        assertTrue("Requesting a close is not animation completion", gate.isActive("6.3.9"))

        val restored = recreate(original.pendingDismiss)
        var releases = 0
        repeat(2) {
            finish(restored) { releases++; gate.dismiss("6.3.9") }
        }
        assertFalse(gate.isActive("6.3.9"))
        assertEquals(1, releases)
    }

    @Test fun outsideTapPreservesTransfersAndPendingHandoffsButCancelAlwaysStops() {
        for (phase in InstallPhase.entries) {
            val active = phase in setOf(InstallPhase.DOWNLOADING, InstallPhase.CHECKING,
                InstallPhase.READY, InstallPhase.BROWSER_READY)
            assertEquals(phase.name, active, phase.continueOnDismiss(explicitCancel = false))
            assertFalse(phase.name, phase.continueOnDismiss(explicitCancel = true))
        }
    }

    private fun recreate(savedPendingDismiss: Boolean) = GithubUpdateSheetState(savedPendingDismiss)

    private fun finish(state: GithubUpdateSheetState, cleanup: () -> Unit) = state.finishDismiss(cleanup)
}
