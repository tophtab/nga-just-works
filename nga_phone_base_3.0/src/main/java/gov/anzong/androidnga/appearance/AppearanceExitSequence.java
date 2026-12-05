package gov.anzong.androidnga.appearance;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** One appearance-exit transaction; Android owns the actual animation and task boundaries. */
public final class AppearanceExitSequence {
    public interface Port {
        void exitStarted();
        void animate(Runnable done);
        void closeOriginTask();
        void applySavedStyle();
        default void styleCommitted() { }
        boolean canSyncAliases();
        boolean syncAliases();
        void exitFinished();
    }
    private final Port port;
    private final Set<Object> awaiting = new HashSet<>();
    private boolean exiting;
    private boolean removing;
    private boolean removalAccepted;
    private boolean aliasesPending;
    private long generation;

    public AppearanceExitSequence(Port port) { this.port = port; }
    public boolean isExiting() { return exiting; }
    public boolean hasPendingAliases() { return aliasesPending; }
    public boolean hasPendingRemoval() { return removalAccepted; }

    /** A deadline releases input, but cannot undo an already accepted task removal. */
    public void timeout() {
        if (!exiting) return;
        if (!removalAccepted) {
            abort();
            return;
        }
        // Android may deliver destruction after the watchdog. Keep the captured barrier:
        // discarding it strands the old rendered style in this still-running process.
        exiting = false;
        ++generation;
        finishPortSafely();
    }

    public void request(Collection<?> activities) {
        // An accepted removal remains the barrier even after timeout releases visuals.
        // Another switch is persisted already and will be picked up by this final commit.
        if (exiting || removalAccepted) return;
        awaiting.clear();
        awaiting.addAll(activities);
        exiting = true;
        removing = false;
        removalAccepted = false;
        final long request = ++generation;
        try {
            port.exitStarted();
            port.animate(() -> animationFinished(request));
        } catch (RuntimeException failure) {
            abort();
        }
    }

    private void animationFinished(long request) {
        if (!exiting || removing || generation != request) return;
        removing = true;
        try {
            port.closeOriginTask();
            removalAccepted = true;
            finishIfDestroyed();
        } catch (RuntimeException failure) {
            // The old alias is the safe fallback. Never disable it after a failed removal.
            abort();
        }
    }

    public void destroyed(Object activity) {
        if ((!exiting && !removalAccepted) || !awaiting.remove(activity)) return;
        if (awaiting.isEmpty() && !removing) animationFinished(generation);
        else finishIfDestroyed();
    }

    private void finishIfDestroyed() {
        if (!removalAccepted || !awaiting.isEmpty()) return;
        boolean finishExit = exiting;
        removalAccepted = false;
        try {
            port.applySavedStyle();
            aliasesPending = true;
        } catch (RuntimeException failure) {
            // Do not change a launcher when appearance application itself was not confirmed.
            aliasesPending = false;
        } finally {
            exiting = false;
            removing = false;
            ++generation;
        }
        retryAliasesWhenSafe();
        if (finishExit) finishPortSafely();
        else try { port.styleCommitted(); }
        catch (RuntimeException ignored) { /* The late task removal is already committed. */ }
    }

    public void retryAliasesWhenSafe() {
        if (!aliasesPending || exiting || removalAccepted) return;
        try {
            if (port.canSyncAliases()) {
                aliasesPending = !port.syncAliases();
            }
        } catch (RuntimeException failure) {
            // Retry on a later Activity boundary; startup also reconciles the saved style.
        }
    }

    private void abort() {
        exiting = false;
        removing = false;
        removalAccepted = false;
        awaiting.clear();
        ++generation;
        finishPortSafely();
    }

    private void finishPortSafely() {
        try { port.exitFinished(); }
        catch (RuntimeException ignored) { /* The sequence gate is already released. */ }
    }
}
