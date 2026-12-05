package gov.anzong.androidnga.appearance

import org.junit.Assert.*
import org.junit.Test

class MiuixRecommendationSheetStateTest {
    @Test fun freshSheetStaysOpenUntilDismissRequested() {
        val state = MiuixRecommendationSheetState()
        assertTrue(state.show)
        state.finishDismiss { fail("An open sheet cannot detach") }
        assertTrue(state.show)
    }

    @Test fun cancelledSheetNeverRunsASettingWrite() {
        val state = MiuixRecommendationSheetState()
        state.requestDismiss()
        state.performAction { fail("Back/outside dismissal must not change preferences"); true }
        assertFalse(state.show)
    }

    @Test fun failedSaveKeepsSheetOpenAndCanBeRetried() {
        val state = MiuixRecommendationSheetState()
        var writes = 0
        state.performAction { writes++; false }
        assertTrue(state.show)
        state.finishDismiss { fail("A failed save must not close the host") }
        state.performAction { writes++; true }
        assertFalse(state.show)
        assertEquals(2, writes)
    }

    @Test fun successfulSaveBlocksDoubleTapUntilExitFinishes() {
        val state = MiuixRecommendationSheetState()
        var writes = 0
        var cleanups = 0
        repeat(2) { state.performAction { writes++; true } }
        assertEquals(1, writes)
        assertEquals(0, cleanups)
        state.finishDismiss { cleanups++ }
        state.finishDismiss { cleanups++ }
        assertEquals(1, cleanups)
    }

    @Test fun viewRecreationDuringExitDoesNotReopenOrWaitForMissingAnimation() {
        val owner = MiuixRecommendationSheetState()
        owner.requestDismiss()
        assertFalse(owner.show)
        var detached = 0
        // Fragment retains the state; onStart directly cleans an unmounted closing host.
        owner.finishDismiss { detached++ }
        owner.finishDismiss { detached++ }
        assertEquals(1, detached)
    }

    @Test fun acceptedOptOutNeverRunsConfirmAndCleanupWaitsForOfficialExit() {
        val state = MiuixRecommendationSheetState()
        var optOutWrites = 0
        var confirmWrites = 0
        var detached = 0
        state.performAction { optOutWrites++; true }
        assertFalse(state.show)
        assertEquals("A setting write is not an animation-completion callback", 0, detached)
        state.performAction { confirmWrites++; true }
        assertEquals(1, optOutWrites)
        assertEquals(0, confirmWrites)
        state.finishDismiss { detached++ }
        state.finishDismiss { detached++ }
        assertEquals(1, detached)
    }

    @Test fun failedOptOutLeavesThePopupOpenAndAllowsExactlyOneAcceptedRetry() {
        val state = MiuixRecommendationSheetState()
        var writes = 0
        var detached = 0
        state.performAction { writes++; false }
        assertTrue(state.show)
        state.finishDismiss { fail("Failed persistence cannot detach the popup") }
        state.performAction { writes++; true }
        state.performAction { writes++; true }
        assertFalse(state.show)
        assertEquals(2, writes)
        state.finishDismiss { detached++ }
        assertEquals(1, detached)
    }

    @Test fun acceptedAppearanceSwitchCannotReplayWhenTheSameStateIsReused() {
        val owner = MiuixRecommendationSheetState()
        var switches = 0
        var detached = 0
        owner.performAction { switches++; true }
        val recreatedViewState = owner
        assertFalse(recreatedViewState.show)
        recreatedViewState.performAction { switches++; true }
        recreatedViewState.finishDismiss { detached++ }
        owner.finishDismiss { detached++ }
        assertEquals(1, switches)
        assertEquals(1, detached)
    }

    @Test fun failedConfirmCanBeFollowedByOptOutWithoutAnotherSwitchWrite() {
        val state = MiuixRecommendationSheetState()
        var switches = 0
        var optOutWrites = 0
        state.performAction { switches++; false }
        assertTrue(state.show)
        state.performAction { optOutWrites++; true }
        state.performAction { switches++; true }
        assertFalse(state.show)
        assertEquals(1, switches)
        assertEquals(1, optOutWrites)
    }

    @Test fun lateActionsAfterRepeatedOutsideOrBackDismissCannotWriteAnything() {
        val state = MiuixRecommendationSheetState()
        var writes = 0
        var detached = 0
        state.requestDismiss()
        state.requestDismiss()
        state.performAction { writes++; true }
        state.performAction { writes++; false }
        state.finishDismiss { detached++ }
        state.finishDismiss { detached++ }
        assertFalse(state.show)
        assertEquals(0, writes)
        assertEquals(1, detached)
    }
}
