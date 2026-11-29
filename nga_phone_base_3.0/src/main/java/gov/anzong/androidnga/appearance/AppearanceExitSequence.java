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

    /** A deadline abort is not evidence that any Activity/task has finished. */
    public void timeout() { if (exiting) abort(); }

    public void request(Collection<?> activities) {
        if (exiting) return;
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
        if (!exiting || !awaiting.remove(activity)) return;
        if (awaiting.isEmpty() && !removing) animationFinished(generation);
        else finishIfDestroyed();
    }

    private void finishIfDestroyed() {
        if (!exiting || !removalAccepted || !awaiting.isEmpty()) return;
        try {
            port.applySavedStyle();
            aliasesPending = true;
            retryAliasesWhenSafe();
        } catch (RuntimeException failure) {
            // Do not change a launcher when appearance application itself was not confirmed.
            aliasesPending = false;
        } finally {
            exiting = false;
            ++generation;
            finishPortSafely();
        }
    }

    public void retryAliasesWhenSafe() {
        if (!aliasesPending) return;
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
        awaiting.clear();
        ++generation;
        finishPortSafely();
    }

    private void finishPortSafely() {
        try { port.exitFinished(); }
        catch (RuntimeException ignored) { /* The sequence gate is already released. */ }
    }
}
