package com.justwent.androidnga.bu.user;

import com.justwent.androidnga.bu.login.LoginConfirmationSession;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real production sessions: no Android, database, network or fabricated provider results. */
public class AccountDialogSessionTest {
    @Test public void deleteResolvesTheCurrentIndexNotTheRenderedIndex() {
        AccountRemovalSession pending = new AccountRemovalSession("b", "b-session", "Account B");
        assertEquals(0, pending.confirm(Collections.singletonList("b"),
                Collections.singletonList("b-session")));
        assertFalse(pending.isOpen());
        assertEquals("Account B", pending.getNickname());
        assertEquals("b", pending.getUserId());
    }

    @Test public void removeAndReorderCannotDeleteTheReplacementRow() {
        AccountRemovalSession pending = new AccountRemovalSession("b", "b-session", "Account B");
        assertEquals(-1, pending.confirm(Arrays.asList("a", "c"), Arrays.asList("a-session", "c-session")));
        assertEquals(-1, pending.confirm(Collections.singletonList("b"), Collections.singletonList("b-session")));
    }

    @Test public void reloginWithTheSameUidCannotConsumeAnOldConfirmation() {
        AccountRemovalSession pending = new AccountRemovalSession("b", "old-session", "Account B");
        assertEquals(-1, pending.confirm(Collections.singletonList("b"), Collections.singletonList("new-session")));
    }

    @Test public void cancelAndStopPreventLateConfirmationAndKeepExitContent() {
        AccountRemovalSession pending = new AccountRemovalSession("b", "session", "Account B");
        assertTrue(pending.cancel());
        assertFalse(pending.cancel());
        assertEquals(-1, pending.confirm(Collections.singletonList("b"), Collections.singletonList("session")));
        assertEquals("Account B", pending.getNickname());
    }

    @Test public void confirmationIsConsumedBeforeTheDeleteCallbackCanReenter() {
        AccountRemovalSession pending = new AccountRemovalSession("b", null, "Account B");
        assertEquals(1, pending.confirm(Arrays.asList("a", "b"), Arrays.asList("a-session", null)));
        assertEquals(-1, pending.confirm(Arrays.asList("a", "b"), Arrays.asList("a-session", null)));
    }

    @Test public void emptyAndMismatchedSnapshotsAreSafeNoOps() {
        AccountRemovalSession empty = new AccountRemovalSession("b", "session", "Account B");
        assertEquals(-1, empty.confirm(Collections.emptyList(), Collections.emptyList()));
        AccountRemovalSession mismatched = new AccountRemovalSession("b", "session", "Account B");
        assertEquals(-1, mismatched.confirm(Collections.singletonList("b"), Collections.emptyList()));
    }

    @Test public void webConfirmationSettlesExactlyOnceAndPreservesTheMessage() {
        int[] confirm = {0}, cancel = {0};
        LoginConfirmationSession pending = new LoginConfirmationSession("第一行\nSecond line",
                () -> confirm[0]++, () -> cancel[0]++);
        assertTrue(pending.confirm());
        assertFalse(pending.confirm());
        assertFalse(pending.cancel());
        assertEquals(1, confirm[0]);
        assertEquals(0, cancel[0]);
        assertEquals("第一行\nSecond line", pending.getMessage());
    }

    @Test public void webOutsideBackReplacementAndStopCancelOnceWithoutConfirming() {
        int[] cancel = {0};
        LoginConfirmationSession pending = new LoginConfirmationSession("Message",
                () -> fail("Cancelled JavaScript request must not confirm"), () -> cancel[0]++);
        assertTrue(pending.cancel());
        assertFalse(pending.cancel());
        assertFalse(pending.confirm());
        assertEquals(1, cancel[0]);
    }

    @Test public void webCallbackReentryCannotSettleAgain() {
        int[] count = {0};
        LoginConfirmationSession[] pending = new LoginConfirmationSession[1];
        pending[0] = new LoginConfirmationSession("Message", () -> {
            count[0]++;
            assertFalse(pending[0].cancel());
        }, () -> fail("Reentry cannot cancel a confirmed result"));
        assertTrue(pending[0].confirm());
        assertEquals(1, count[0]);
    }
}
