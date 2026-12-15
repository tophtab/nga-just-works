package gov.anzong.androidnga.ui.miuix;

/** JDK-only behavior checks: use no Android stubs or synthetic UI results. */
public final class SettingsDialogSessionProbe {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int[] cancelled = {0};
        int[] confirmed = {0};
        SettingsDialogSession draft = new SettingsDialogSession("saved", 1,
                (text, selected) -> {
                    confirmed[0]++;
                    return !text.trim().isEmpty() && selected == 2;
                }, () -> cancelled[0]++);
        draft.setText("  \n");
        draft.setSelectedOption(2);
        check(!draft.confirm(), "Invalid input must keep the session open");
        check(draft.isOpen(), "Validation failure cannot close the editor");
        String longText = "  first\r\n\t第二行 😀\n".repeat(300);
        draft.setText(longText);
        check(longText.equals(draft.getText()), "Editing must preserve exact long input");
        check(draft.confirm(), "Valid confirmation must close");
        check(!draft.isOpen(), "Confirmed session is closed");
        check(draft.getText().isEmpty(), "Closed session must release its draft");
        check(!draft.confirm(), "Double tap cannot confirm twice");
        check(!draft.cancel(), "Back after confirm cannot cancel");
        check(confirmed[0] == 2 && cancelled[0] == 0, "Only validation attempts invoke confirm");

        SettingsDialogSession secret = new SettingsDialogSession("", 0,
                (text, selected) -> { throw new AssertionError("Cancel cannot save"); },
                () -> cancelled[0]++);
        secret.setText("local-test-secret");
        secret.setSelectedOption(3);
        check(secret.cancel(), "First dismissal must cancel");
        check(!secret.cancel(), "Outside/back/lifecycle callbacks cannot cancel twice");
        check(secret.getText().isEmpty(), "Cancellation must release secret draft");
        secret.setText("late input");
        secret.setSelectedOption(7);
        check(secret.getText().isEmpty() && secret.getSelectedOption() == 3,
                "Late callbacks cannot change a closed session");
        check(cancelled[0] == 1, "Cancel callback runs once");
        check(draft.getId() != secret.getId(), "Editors have stable distinct identities");
        System.out.println("SettingsDialogSessionProbe: all behavior checks passed");
    }
}
