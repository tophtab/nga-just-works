package sp.phone.ui.fragment.dialog;

import java.util.concurrent.atomic.AtomicBoolean;

/** Single-result / single-release policy shared by the six legacy Miuix routes. No Android state. */
public final class LegacyDialogCompletion {
    private final boolean cancelable;
    private final AtomicBoolean open = new AtomicBoolean(true);
    private final AtomicBoolean finished = new AtomicBoolean(false);

    public LegacyDialogCompletion(boolean cancelable) {
        this.cancelable = cancelable;
    }

    public boolean isOpen() {
        return open.get();
    }

    public boolean confirm(Runnable action) {
        return complete(action);
    }

    public boolean cancel(Runnable action) {
        return cancelable && complete(action);
    }

    /** An absent owner must settle a pending WebView JS result even for a non-cancelable alert. */
    public boolean cancelForHost(Runnable action) {
        return complete(action);
    }

    /** Fragment view recreation is not a user choice and must not remove the restored fragment. */
    public boolean dismissSilently() {
        return complete(null);
    }

    private boolean complete(Runnable action) {
        if (!open.compareAndSet(true, false)) return false;
        if (action != null) action.run();
        return true;
    }

    public boolean finishDismiss(Runnable release) {
        if (isOpen() || !finished.compareAndSet(false, true)) return false;
        if (release != null) release.run();
        return true;
    }

    public static int clampProgress(int progress) {
        return Math.max(0, Math.min(100, progress));
    }
}
