package gov.anzong.androidnga.ui.miuix;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Pure presentation policy; this does not send, render or rewrite a PostParam. */
public class MiuixPostEditorPresentationTest {
    @Test public void newPostKeepsTitleAndBody() {
        assertTrue(MiuixPostEditorPresentation.showsTitle("new"));
    }

    @Test public void plainReplyAndQuotedReplyOnlyShowBody() {
        assertFalse(MiuixPostEditorPresentation.showsTitle("reply"));
        assertFalse(MiuixPostEditorPresentation.showsTitle("quote"));
    }

    @Test public void modifyingAnExistingPostRetainsItsSubjectEditor() {
        assertTrue(MiuixPostEditorPresentation.showsTitle("modify"));
    }

    @Test public void unknownActionsDoNotEraseTheExistingSubjectEditor() {
        assertTrue(MiuixPostEditorPresentation.showsTitle(null));
        assertTrue(MiuixPostEditorPresentation.showsTitle(""));
        assertTrue(MiuixPostEditorPresentation.showsTitle("other"));
        assertTrue(MiuixPostEditorPresentation.showsTitle("REPLY"));
    }
}
