package gov.anzong.androidnga.activity.post;

import java.util.function.IntConsumer;

/** One selection or cancellation per mounted account chooser; never stores credentials. */
public final class PostAccountChoiceSession {
    private enum Phase { OPEN, CLOSING, CLOSED }

    private final int count;
    private Phase phase = Phase.OPEN;

    public PostAccountChoiceSession(int count) {
        if (count < 0) throw new IllegalArgumentException("Negative account count");
        this.count = count;
    }

    public boolean isOpen() { return phase == Phase.OPEN; }

    public boolean choose(int index, IntConsumer apply) {
        if (!isOpen() || index < 0 || index >= count) return false;
        phase = Phase.CLOSING;
        apply.accept(index);
        return true;
    }

    public boolean requestDismiss() {
        if (!isOpen()) return false;
        phase = Phase.CLOSING;
        return true;
    }

    public void finishDismiss(Runnable cleanup) {
        if (phase != Phase.CLOSING) return;
        phase = Phase.CLOSED;
        cleanup.run();
    }
}
