package com.justwen.androidnga.ui.compose.miuix;

import org.junit.Test;

import static org.junit.Assert.*;

/** Pure decision/lifecycle guard tests; no Android or Compose runtime required. */
public class ConfirmationDecisionTest {
    @Test public void openDialogDoesNotFinishBeforeADecision() {
        ConfirmationDecision decision = new ConfirmationDecision();
        assertFalse(decision.finish());
        assertNull(decision.getAction());
    }

    @Test public void positiveIsSingleUseEvenAgainstOtherButtonsOrBack() {
        ConfirmationDecision decision = new ConfirmationDecision();
        assertTrue(decision.choose(ConfirmationDecision.Action.CONFIRM));
        assertFalse(decision.choose(ConfirmationDecision.Action.CONFIRM));
        assertFalse(decision.choose(ConfirmationDecision.Action.NEGATIVE));
        assertFalse(decision.choose(ConfirmationDecision.Action.CANCEL));
        assertEquals(ConfirmationDecision.Action.CONFIRM, decision.getAction());
    }

    @Test public void negativeAndBackNeverBecomePositive() {
        for (ConfirmationDecision.Action action : new ConfirmationDecision.Action[] {
                ConfirmationDecision.Action.NEGATIVE, ConfirmationDecision.Action.CANCEL }) {
            ConfirmationDecision decision = new ConfirmationDecision();
            assertTrue(decision.choose(action));
            assertFalse(decision.choose(ConfirmationDecision.Action.CONFIRM));
            assertEquals(action, decision.getAction());
        }
    }

    @Test public void exitFinishesOnlyOnce() {
        ConfirmationDecision decision = new ConfirmationDecision();
        assertTrue(decision.choose(ConfirmationDecision.Action.CANCEL));
        assertTrue(decision.finish());
        assertFalse(decision.finish());
    }

    @Test public void ownerDisposalClosesWithoutAUserDecision() {
        ConfirmationDecision decision = new ConfirmationDecision();
        assertTrue(decision.dispose());
        assertEquals(ConfirmationDecision.Action.DISPOSED, decision.getAction());
        assertFalse(decision.choose(ConfirmationDecision.Action.CONFIRM));
        assertFalse(decision.choose(ConfirmationDecision.Action.CANCEL));
        assertFalse(decision.finish());
        assertFalse(decision.dispose());
    }

    @Test public void disposalDuringAnExitSuppressesTheAnimationCompletion() {
        ConfirmationDecision decision = new ConfirmationDecision();
        assertTrue(decision.choose(ConfirmationDecision.Action.CONFIRM));
        assertTrue(decision.dispose());
        assertEquals(ConfirmationDecision.Action.CONFIRM, decision.getAction());
        assertFalse(decision.finish());
        assertFalse(decision.dispose());
    }

    @Test public void explicitCancelAndNegativeEachRunOnlyTheirOwnCallback() {
        for (ConfirmationDecision.Action action : ConfirmationDecision.Action.values()) {
            int[] callbacks = new int[ConfirmationDecision.Action.values().length];
            ConfirmationDecision decision = new ConfirmationDecision();
            if (decision.choose(action)) callbacks[action.ordinal()]++;
            for (ConfirmationDecision.Action next : ConfirmationDecision.Action.values()) {
                if (decision.choose(next)) callbacks[next.ordinal()]++;
            }
            for (ConfirmationDecision.Action expected : ConfirmationDecision.Action.values()) {
                assertEquals(expected == action ? 1 : 0, callbacks[expected.ordinal()]);
            }
        }
    }
}
