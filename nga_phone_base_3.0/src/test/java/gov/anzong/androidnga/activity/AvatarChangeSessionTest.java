package gov.anzong.androidnga.activity;

import org.junit.Test;
import static org.junit.Assert.*;

public class AvatarChangeSessionTest {
    @Test public void onlyExplicitConfirmCanStartUploadAndRefreshIsExactlyOnce() {
        AvatarChangeSession session = new AvatarChangeSession();
        assertFalse(session.confirm());
        assertFalse(session.uploadComplete());
        assertFalse(session.succeed());
        assertTrue(session.prepare());
        assertFalse(session.confirm());
        assertTrue(session.previewReady());
        assertTrue(session.confirm());
        assertFalse(session.confirm());
        assertTrue(session.uploadComplete());
        assertFalse(session.uploadComplete());
        assertTrue(session.succeed());
        assertFalse(session.succeed());
        assertFalse(session.cancel());
    }

    @Test public void cancellationAtEveryPhaseDropsAllLateCallbacks() {
        for (int stage = 0; stage < 5; stage++) {
            AvatarChangeSession session = new AvatarChangeSession();
            if (stage >= 1) session.prepare();
            if (stage >= 2) session.previewReady();
            if (stage >= 3) session.confirm();
            if (stage >= 4) session.uploadComplete();
            assertTrue(session.cancel());
            assertFalse(session.cancel());
            assertFalse(session.prepare());
            assertFalse(session.previewReady());
            assertFalse(session.confirm());
            assertFalse(session.uploadComplete());
            assertFalse(session.succeed());
            assertFalse(session.isActive());
        }
    }

    @Test public void accountChangeIsTerminalEvenIfSameAccountReturnsLater() {
        AvatarChangeSession session = new AvatarChangeSession();
        session.prepare(); session.previewReady();
        assertTrue(session.cancel()); // first observer notification invalidates the lease
        assertFalse(session.confirm()); // switching back cannot revive it
        assertFalse(session.succeed());
    }
}
