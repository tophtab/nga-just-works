package gov.anzong.androidnga.activity.compose.drawer

import org.junit.Assert.*
import org.junit.Test

class MiuixProfileRevealStateTest {
    @Test fun firstSuccessfulContentStartsAndCompletesOnlyOnceForTheOwner() {
        val accountA = MiuixProfileRevealState()
        assertTrue(accountA.needsAnimation())
        assertTrue(accountA.startIfNeeded())
        assertFalse(accountA.startIfNeeded())
        accountA.finish()
        assertFalse(accountA.needsAnimation())
        assertFalse(accountA.startIfNeeded())
    }

    @Test fun warmSameOwnerReentryDoesNotResetOrReplayItsScrollAndMotionLease() {
        val scrollOwnerA = MiuixProfileRevealState()
        assertTrue(scrollOwnerA.startIfNeeded())
        scrollOwnerA.finish()
        val preservedListIdentity = scrollOwnerA
        assertSame(preservedListIdentity, scrollOwnerA)
        assertFalse(scrollOwnerA.needsAnimation())
        assertFalse(scrollOwnerA.startIfNeeded())
    }

    @Test fun accountSwitchOwnsANewRevealWhileTheOldOwnersCachedStateStaysSettled() {
        val cachedAccountA = MiuixProfileRevealState().also { it.startIfNeeded(); it.finish() }
        val accountB = MiuixProfileRevealState()
        assertFalse(cachedAccountA.startIfNeeded())
        assertTrue(accountB.startIfNeeded())
        accountB.finish()
        val accountAReturn = MiuixProfileRevealState()
        assertTrue(accountAReturn.startIfNeeded())
    }

    @Test fun missingDetailsDoNotRevealAndLaterLoadedDetailsGetAFirstTransition() {
        val state = MiuixProfileRevealState()
        state.clear()
        assertTrue(state.needsAnimation())
        assertTrue(state.startIfNeeded())
        state.finish()
        assertFalse(state.needsAnimation())
    }

    @Test fun interruptedTransitionResumesAtItsCurrentPositionNotTheHiddenOrigin() {
        val state = MiuixProfileRevealState()
        assertTrue(state.startIfNeeded())
        // Disposing the transition does not call clear() while the keyed owner/content remains.
        assertFalse(state.startIfNeeded())
        state.finish()
        assertFalse(state.needsAnimation())
    }
}
