package gov.anzong.androidnga.ui.miuix;

import java.util.concurrent.atomic.AtomicLong;

/** Transient draft for one editor; never Parcelable, persisted, logged or reused after close. */
public final class SettingsDialogSession {
    public interface Confirmation {
        /** False means validation failed: keep the editor and its draft open. */
        boolean confirm(String text, int selectedOption);
    }

    private static final AtomicLong NEXT_ID = new AtomicLong();
    private final long id = NEXT_ID.incrementAndGet();
    private String text;
    private int selectedOption;
    private Confirmation confirmation;
    private Runnable onCancel;
    private boolean open = true;
    private boolean confirming;

    public SettingsDialogSession(String initialText, int selectedOption,
                                 Confirmation confirmation, Runnable onCancel) {
        this.text = initialText;
        this.selectedOption = selectedOption;
        this.confirmation = confirmation;
        this.onCancel = onCancel;
    }

    public long getId() { return id; }
    public String getText() { return text; }
    public int getSelectedOption() { return selectedOption; }
    public boolean isOpen() { return open; }
    public void setText(String value) { if (open) text = value; }
    public void setSelectedOption(int value) { if (open) selectedOption = value; }

    public boolean confirm() {
        if (!open || confirming) return false;
        confirming = true;
        try {
            if (!confirmation.confirm(text, selectedOption)) return false;
            close();
            return true;
        } finally {
            confirming = false;
        }
    }

    public boolean cancel() {
        if (!open || confirming) return false;
        Runnable callback = onCancel;
        close();
        if (callback != null) callback.run();
        return true;
    }

    private void close() {
        open = false;
        text = "";
        confirmation = null;
        onCancel = null;
    }
}
