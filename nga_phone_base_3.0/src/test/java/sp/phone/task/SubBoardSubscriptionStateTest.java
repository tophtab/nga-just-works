package sp.phone.task;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import sp.phone.mvp.model.entity.SubBoard;

/** Executes the production state owner and real SubBoard beans without Android UI or networking. */
public class SubBoardSubscriptionStateTest {

    @Test
    public void subscribeAndUnsubscribeSelectCorrectEndpointActionForEachBoardType() {
        assertEquals("del", SubBoardSubscriptionAction.forTarget(1, true));
        assertEquals("add", SubBoardSubscriptionAction.forTarget(1, false));
        assertEquals("add", SubBoardSubscriptionAction.forTarget(0, true));
        assertEquals("del", SubBoardSubscriptionAction.forTarget(0, false));
        assertEquals("add", SubBoardSubscriptionAction.forTarget(2, true));
        assertEquals("del", SubBoardSubscriptionAction.forTarget(2, false));
    }

    @Test
    public void unsubscribeCommitsFalseThenNextSubscribeCommitsTrue() {
        SubBoard board = board(true);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change unsubscribe = state.begin(board);
        assertFalse(unsubscribe.isTargetChecked());
        assertTrue("model remains saved until success", board.isChecked());
        assertFalse("pending switch shows the requested value", state.checkedFor(board));
        assertTrue(state.isPending(board));
        assertTrue(state.complete(board, unsubscribe, true));
        assertFalse(board.isChecked());
        assertFalse(state.checkedFor(board));
        assertFalse(state.isPending(board));

        SubBoardSubscriptionState.Change subscribe = state.begin(board);
        assertTrue(subscribe.isTargetChecked());
        assertFalse(board.isChecked());
        assertTrue(state.checkedFor(board));
        assertTrue(state.complete(board, subscribe, true));
        assertTrue(board.isChecked());
        assertTrue(state.checkedFor(board));
        assertFalse(state.isPending(board));
    }

    @Test
    public void subscribeFromUncheckedCommitsTrue() {
        SubBoard board = board(false);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change change = state.begin(board);
        assertTrue(change.isTargetChecked());
        assertTrue(state.complete(board, change, true));
        assertTrue(board.isChecked());
    }

    @Test
    public void unsubscribeFailureRestoresTrueAndAllowsRetry() {
        assertFailureRestoresAndRetries(true);
    }

    @Test
    public void subscribeFailureRestoresFalseAndAllowsRetry() {
        assertFailureRestoresAndRetries(false);
    }

    @Test
    public void pendingRowRejectsRapidDuplicateRequests() {
        SubBoard board = board(true);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change first = state.begin(board);
        assertNull(state.begin(board));
        assertFalse(state.checkedFor(board));
        assertTrue(state.complete(board, first, true));
        assertNotNull(state.begin(board));
    }

    @Test
    public void independentRowsCanSaveConcurrentlyWithoutSharingState() {
        SubBoard first = board(true);
        SubBoard second = board(false);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        assertFalse(state.hasPending());
        SubBoardSubscriptionState.Change firstChange = state.begin(first);
        SubBoardSubscriptionState.Change secondChange = state.begin(second);
        assertTrue(state.hasPending());
        assertTrue(state.isPending(first));
        assertTrue(state.isPending(second));
        assertFalse(state.checkedFor(first));
        assertTrue(state.checkedFor(second));
        assertTrue(state.complete(second, secondChange, false));
        assertFalse(second.isChecked());
        assertTrue(state.isPending(first));
        // Pending remains a single-flight row fact, not a reason to block navigation.
        assertTrue("one completed row must not release another row's single-flight state", state.hasPending());
        assertTrue(state.complete(first, firstChange, true));
        assertFalse(first.isChecked());
        assertFalse(state.hasPending());
    }

    @Test
    public void pendingIsByRowIdentityNotBoardEqualsOrListPosition() {
        // These fresh beans have no BoardKey; Board.equals() cannot safely compare them.
        SubBoard first = board(true);
        SubBoard second = board(true);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change firstChange = state.begin(first);
        assertFalse(state.isPending(second));
        assertTrue(state.checkedFor(second));
        assertNotNull(state.begin(second));
        assertTrue(state.complete(first, firstChange, true));
        assertTrue(state.isPending(second));
        assertTrue(second.isChecked());
    }

    @Test
    public void duplicateCallbackCannotCommitTwiceOrCompleteANewerRequest() {
        SubBoard board = board(true);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change old = state.begin(board);
        assertTrue(state.complete(board, old, true));
        SubBoardSubscriptionState.Change current = state.begin(board);
        assertFalse(state.complete(board, old, false));
        assertFalse(board.isChecked());
        assertTrue(state.isPending(board));
        assertTrue(state.checkedFor(board));
        assertTrue(state.complete(board, current, true));
        assertTrue(board.isChecked());
    }

    @Test
    public void callbackForAnotherRowCannotClearItsPendingState() {
        SubBoard first = board(true);
        SubBoard second = board(true);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change firstChange = state.begin(first);
        SubBoardSubscriptionState.Change secondChange = state.begin(second);
        assertFalse(state.complete(second, firstChange, true));
        assertTrue(state.isPending(second));
        assertTrue(second.isChecked());
        assertTrue(state.complete(second, secondChange, true));
    }

    @Test
    public void explicitResetClearsOnlyThisLocalProjectionAndRejectsItsOldCallback() {
        // Retired: invoking clear at fragment DETACH. Background operation ownership is tested
        // through the actual fragment/task chain in SubBoardSubscriptionFlowTest instead.
        SubBoard board = board(true);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change abandoned = state.begin(board);
        assertTrue(state.hasPending());
        state.clear();
        assertFalse(state.hasPending());
        assertFalse(state.isPending(board));
        assertTrue(state.checkedFor(board));
        assertFalse(state.complete(board, abandoned, true));
        assertTrue(board.isChecked());
        assertNotNull(state.begin(board));
    }

    private static void assertFailureRestoresAndRetries(boolean originalChecked) {
        SubBoard board = board(originalChecked);
        SubBoardSubscriptionState state = new SubBoardSubscriptionState();
        SubBoardSubscriptionState.Change change = state.begin(board);
        assertTrue(change.isTargetChecked() != originalChecked);
        assertTrue(state.checkedFor(board) != originalChecked);
        assertTrue(state.complete(board, change, false));
        assertTrue(board.isChecked() == originalChecked);
        assertTrue(state.checkedFor(board) == originalChecked);
        assertFalse(state.isPending(board));
        SubBoardSubscriptionState.Change retry = state.begin(board);
        assertNotNull(retry);
        assertTrue(retry.isTargetChecked() != originalChecked);
        assertTrue(state.complete(board, retry, true));
        assertTrue(board.isChecked() != originalChecked);
    }

    private static SubBoard board(boolean checked) {
        SubBoard board = new SubBoard();
        board.setChecked(checked);
        return board;
    }
}
