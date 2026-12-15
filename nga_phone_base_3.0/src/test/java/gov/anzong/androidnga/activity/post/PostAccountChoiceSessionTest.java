package gov.anzong.androidnga.activity.post;

import org.junit.Test;
import static org.junit.Assert.*;

public class PostAccountChoiceSessionTest {
    @Test public void choosingTheCurrentItemStillClosesAndCannotChooseTwice() {
        PostAccountChoiceSession session = new PostAccountChoiceSession(2);
        int[] selections = {0};
        assertTrue(session.choose(1, index -> {
            assertEquals(1, index);
            selections[0]++;
            assertFalse(session.choose(0, ignored -> fail("No reentrant account write")));
        }));
        assertFalse(session.choose(0, ignored -> selections[0]++));
        assertEquals(1, selections[0]);
        assertFalse(session.isOpen());
    }

    @Test public void invalidIndexCannotWriteOrClose() {
        PostAccountChoiceSession session = new PostAccountChoiceSession(2);
        assertFalse(session.choose(-1, ignored -> fail("Invalid index")));
        assertFalse(session.choose(2, ignored -> fail("Invalid index")));
        assertTrue(session.isOpen());
    }

    @Test public void cancellationIsNotSelectionAndCleanupIsExactlyOnce() {
        PostAccountChoiceSession session = new PostAccountChoiceSession(2);
        assertTrue(session.requestDismiss());
        assertFalse(session.requestDismiss());
        assertFalse(session.choose(0, ignored -> fail("Cancel must not select")));
        int[] cleanups = {0};
        session.finishDismiss(() -> cleanups[0]++);
        session.finishDismiss(() -> cleanups[0]++);
        assertEquals(1, cleanups[0]);
    }

    @Test public void anOpenChoiceCannotBeCleanedUpByAnUnexpectedAnimationCallback() {
        PostAccountChoiceSession session = new PostAccountChoiceSession(2);
        session.finishDismiss(() -> fail("Open chooser"));
        assertTrue(session.isOpen());
    }

    @Test public void noAccountsOffersNoSelection() {
        PostAccountChoiceSession session = new PostAccountChoiceSession(0);
        assertFalse(session.choose(0, ignored -> fail("No accounts")));
        assertTrue(session.requestDismiss());
    }
}
