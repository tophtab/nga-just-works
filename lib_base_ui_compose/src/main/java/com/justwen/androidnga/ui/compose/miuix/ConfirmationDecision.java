package com.justwen.androidnga.ui.compose.miuix;

/** Single-use decision and completion gate. It does not own callbacks or an Android lifecycle. */
final class ConfirmationDecision {
    enum Action { CONFIRM, NEGATIVE, CANCEL, DISPOSED }

    private Action action;
    private boolean finished;

    Action getAction() {
        return action;
    }

    boolean choose(Action next) {
        if (action != null || finished) return false;
        action = next;
        return true;
    }

    boolean finish() {
        if (action == null || finished) return false;
        finished = true;
        return true;
    }

    /** Owner teardown is not a user confirmation or cancellation. */
    boolean dispose() {
        if (finished) return false;
        if (action == null) action = Action.DISPOSED;
        finished = true;
        return true;
    }
}
