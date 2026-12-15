package gov.anzong.androidnga.ui.miuix;

import static org.junit.Assert.*;
import org.junit.Test;

public class SettingsDialogSessionTest {
    @Test public void invalidConfirmationKeepsExactDraftAndDoesNotCancel() {
        int[] attempts = {0};
        SettingsDialogSession draft = new SettingsDialogSession("saved", 2,
                (text, selected) -> { attempts[0]++; return false; },
                () -> fail("Validation cannot cancel"));
        String text = "  第一行\r\n\tsecond line 😀  ".repeat(300);
        draft.setText(text);
        assertFalse(draft.confirm());
        assertTrue(draft.isOpen());
        assertEquals(text, draft.getText());
        assertEquals(2, draft.getSelectedOption());
        assertEquals(1, attempts[0]);
    }

    @Test public void confirmationRunsOnceAndReleasesTheDraft() {
        int[] calls = {0};
        SettingsDialogSession draft = new SettingsDialogSession("", 0,
                (text, selected) -> { calls[0]++; assertEquals("replacement", text); return true; },
                () -> fail("Confirmed edit cannot cancel"));
        draft.setText("replacement");
        assertTrue(draft.confirm());
        assertFalse(draft.confirm());
        assertFalse(draft.cancel());
        assertEquals(1, calls[0]);
        assertFalse(draft.isOpen());
        assertEquals("", draft.getText());
    }

    @Test public void outsideBackAndLifecycleCancelOnlyOnceWithoutCommitting() {
        int[] cancelled = {0};
        SettingsDialogSession draft = new SettingsDialogSession("", 3,
                (text, selected) -> { fail("Cancel cannot commit"); return false; },
                () -> cancelled[0]++);
        draft.setText("local-test-secret");
        assertTrue(draft.cancel());
        assertFalse(draft.cancel());
        draft.setText("late response");
        draft.setSelectedOption(1);
        assertEquals(1, cancelled[0]);
        assertEquals("", draft.getText());
        assertEquals(3, draft.getSelectedOption());
    }

    @Test public void emptyConfirmationIsAvailableForKeepExistingKeyBehavior() {
        SettingsDialogSession draft = new SettingsDialogSession("", -1,
                (text, selected) -> { assertEquals("", text); return true; },
                () -> fail("No cancellation"));
        assertTrue(draft.confirm());
    }
}
