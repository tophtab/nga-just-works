package gov.anzong.androidnga.appearance;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.*;

/** Production sequence with explicit animation and Activity destruction completion events. */
public class AppearanceExitSequenceTest {
    private static class Port implements AppearanceExitSequence.Port {
        final List<String> events = new ArrayList<>();
        boolean safe = true;
        boolean aliasOk = true;
        public void exitStarted() { events.add("start"); }
        public void animate(Runnable done) { events.add("animate"); animation = done; }
        Runnable animation;
        public void closeOriginTask() { events.add("close-origin"); }
        public void applySavedStyle() { events.add("apply-style"); }
        public boolean canSyncAliases() { return safe; }
        public boolean syncAliases() { events.add("sync"); return aliasOk; }
        public void exitFinished() { events.add("finished"); }
    }

    @Test public void aliasesAreNotChangedUntilAnimationAndEveryCapturedActivityEnds() {
        Port p = new Port(); AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Arrays.asList("main", "settings"));
        assertEquals(Arrays.asList("start", "animate"), p.events);
        p.animation.run();
        assertEquals(Arrays.asList("start", "animate", "close-origin"), p.events);
        s.destroyed("settings");
        assertFalse(p.events.contains("sync"));
        s.destroyed("main");
        assertEquals(Arrays.asList("start", "animate", "close-origin", "apply-style", "sync", "finished"), p.events);
        assertFalse(s.isExiting());
    }
    @Test public void animationCancellationUsesTheSameOneShotCompletion() {
        Port p = new Port(); AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("settings")); p.animation.run(); p.animation.run();
        s.destroyed("settings"); s.destroyed("settings");
        assertEquals(1, Collections.frequency(p.events,"close-origin"));
        assertEquals(1, Collections.frequency(p.events,"sync"));
    }
    @Test public void repeatedRequestDoesNotRetargetOrCloseANewlyOpenedTask() {
        Port p = new Port(); AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("old"));
        s.request(Collections.singletonList("new"));
        p.animation.run(); s.destroyed("old");
        assertEquals(1, Collections.frequency(p.events,"animate"));
        assertFalse(s.isExiting());
    }
    @Test public void otherOldAliasTaskDefersIconSyncWithoutKeepingExitGateSet() {
        Port p = new Port(); p.safe=false; AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("settings")); p.animation.run(); s.destroyed("settings");
        assertTrue(p.events.contains("apply-style")); assertFalse(p.events.contains("sync")); assertFalse(s.isExiting());
        p.safe=true; s.retryAliasesWhenSafe();
        assertEquals(1, Collections.frequency(p.events,"sync"));
        s.retryAliasesWhenSafe(); assertEquals(1, Collections.frequency(p.events,"sync"));
    }
    @Test public void destructionBeforeAnimationCannotRunStaleAnimatorTwice() {
        Port p = new Port(); AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("settings")); s.destroyed("settings"); p.animation.run();
        assertEquals(1, Collections.frequency(p.events,"close-origin"));
        assertEquals(1, Collections.frequency(p.events,"apply-style"));
    }
    @Test public void failedTaskRemovalDoesNotDisableAliasOrKeepBusyForever() {
        Port p = new Port() { @Override public void closeOriginTask() { throw new IllegalStateException("denied"); } };
        AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("settings")); p.animation.run();
        assertFalse(s.isExiting()); assertFalse(p.events.contains("sync"));
    }

    @Test public void noDestructionByDeadlineUnlocksWithoutCommittingOrChangingAliases() {
        Port p = new Port(); AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("stuck")); p.animation.run();
        s.timeout();
        assertFalse(s.isExiting());
        assertFalse(p.events.contains("apply-style")); assertFalse(p.events.contains("sync"));
        assertTrue(p.events.contains("finished"));
        s.destroyed("stuck"); assertFalse(p.events.contains("apply-style"));
    }
    @Test public void aliasFailureRemainsPendingUntilVerified() {
        Port p = new Port(); p.aliasOk=false; AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("settings")); p.animation.run(); s.destroyed("settings");
        assertTrue(s.hasPendingAliases()); assertFalse(s.isExiting());
        p.aliasOk=true; s.retryAliasesWhenSafe();
        assertFalse(s.hasPendingAliases()); assertEquals(2, Collections.frequency(p.events,"sync"));
    }
    @Test public void cleanupFailureNeverEscapesOrKeepsSequenceBusy() {
        Port p = new Port() { @Override public void exitFinished() { throw new IllegalStateException("gone window"); } };
        AppearanceExitSequence s = new AppearanceExitSequence(p);
        s.request(Collections.singletonList("settings")); p.animation.run(); s.destroyed("settings");
        assertFalse(s.isExiting());
    }
}
