package com.justwent.androidnga.bu.login;

/** Keeps exit-animation text, but releases the JavaScript callbacks as soon as a request settles. */
public final class LoginConfirmationSession {
    private final String message;
    private Runnable onConfirm;
    private Runnable onCancel;
    private boolean open = true;

    public LoginConfirmationSession(String message, Runnable onConfirm, Runnable onCancel) {
        this.message = message;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    public String getMessage() { return message; }

    public boolean confirm() { return complete(true); }
    public boolean cancel() { return complete(false); }

    private boolean complete(boolean confirmed) {
        if (!open) return false;
        open = false;
        Runnable callback = confirmed ? onConfirm : onCancel;
        onConfirm = null;
        onCancel = null;
        callback.run();
        return true;
    }
}
