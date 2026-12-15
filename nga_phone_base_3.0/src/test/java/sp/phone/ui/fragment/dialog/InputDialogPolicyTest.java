package sp.phone.ui.fragment.dialog;

import org.junit.Test;
import static org.junit.Assert.*;

/** Shared production policy; no Activity, network, or Android mocks are involved. */
public class InputDialogPolicyTest {
    @Test public void commentKeepsSixToSixHundredFiftyUtf16Units() {
        assertFalse(InputDialogPolicy.isCommentLengthValid(null));
        assertFalse(InputDialogPolicy.isCommentLengthValid(""));
        assertFalse(InputDialogPolicy.isCommentLengthValid("abcde"));
        assertTrue(InputDialogPolicy.isCommentLengthValid("abcdef"));
        assertTrue(InputDialogPolicy.isCommentLengthValid("中".repeat(650)));
        assertFalse(InputDialogPolicy.isCommentLengthValid("中".repeat(651)));
    }

    @Test public void commentDoesNotAcquireAnUnrequestedByteOrWhitespaceRule() {
        assertTrue(InputDialogPolicy.isCommentLengthValid("中文贴条文字"));
        assertTrue(InputDialogPolicy.isCommentLengthValid("      "));
        assertTrue(InputDialogPolicy.isCommentLengthValid("😀😀😀"));
    }

    @Test public void pageAndFloorRespectTheOriginalPickerBounds() {
        assertEquals(Integer.valueOf(1), InputDialogPolicy.parseJump("1", 1, 20));
        assertEquals(Integer.valueOf(20), InputDialogPolicy.parseJump("20", 1, 20));
        assertNull(InputDialogPolicy.parseJump("0", 1, 20));
        assertNull(InputDialogPolicy.parseJump("21", 1, 20));
        assertEquals(Integer.valueOf(0), InputDialogPolicy.parseJump("0", 0, 0));
        assertNull(InputDialogPolicy.parseJump("1", 0, 0));
    }

    @Test public void incompleteAndMalformedNumericDraftsStayEditable() {
        for (String input : new String[]{"", " ", "-", "-1", "+1", "1.0", "1a", "1\n2", "一", "２"}) {
            assertNull(input, InputDialogPolicy.parseJump(input, 0, 20));
        }
        assertNull(InputDialogPolicy.parseJump(null, 0, 20));
        assertNull(InputDialogPolicy.parseJump("0", 2, 1));
    }

    @Test public void numericPasteChecksOverflowAndAllowsLeadingZeroes() {
        assertNull(InputDialogPolicy.parseJump("2147483648", 0, Integer.MAX_VALUE));
        assertNull(InputDialogPolicy.parseJump("99999999999999999999", 0, Integer.MAX_VALUE));
        assertEquals(Integer.valueOf(2), InputDialogPolicy.parseJump(" 002 ", 1, 20));
        assertEquals(Integer.valueOf(Integer.MAX_VALUE),
                InputDialogPolicy.parseJump("2147483647", 0, Integer.MAX_VALUE));
    }
}
