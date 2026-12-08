package sp.phone.ui.fragment.dialog;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

/** Presentation wiring guards only; window and touch checks require Android execution. */
public class AiProfileMiuixFloatingContractTest {
    private static final File ROOT = root();
    private static final File BASE = new File(ROOT, "nga_phone_base_3.0/src/main/java/sp/phone/ui/fragment/dialog");
    private static File root() {
        File file = new File(System.getProperty("user.dir"));
        while (file != null && !new File(file, "nga_phone_base_3.0/src/main").isDirectory()) file = file.getParentFile();
        if (file == null) throw new AssertionError("Repository root unavailable");
        return file;
    }
    private static String text(String file) throws Exception {
        File path = new File(BASE, file);
        return path.isFile() ? new String(Files.readAllBytes(path.toPath()), java.nio.charset.StandardCharsets.UTF_8) : "";
    }
    private static String compact(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "").replaceAll("\\s+", "");
    }

    @Test public void miuixProfileUsesOneNewSurfaceAndTheExistingController() throws Exception {
        String dialog = compact(text("AiSummaryDialog.java"));
        assertTrue("Profile-only presentation seam", dialog.contains("miuixProfile?MiuixAiSummarySurface.create("));
        assertTrue(dialog.contains("AiSummarySources.floor(input),currentTarget,false)"));
        assertTrue(dialog.contains("AiSummarySources.profile(uid,userName),currentTarget,true)"));
        assertTrue(dialog.contains("miuixSurface.render(state);return;"));
        assertTrue(dialog.contains("miuixSurface.dismiss()"));
        assertEquals(1, dialog.split("newSummaryController\\(", -1).length - 1);
        assertTrue("The classic renderer stays available", dialog.contains("R.layout.dialog_ai_summary"));
        String surface = text("MiuixAiSummarySurface.kt");
        assertFalse(surface.contains("new AiSummaryClient"));
        assertFalse(surface.contains("AiConfigStore("));
        assertFalse(surface.contains(".summarize("));
    }

    @Test public void resultAndActionsUseTheOfficialBottomFloatingWindow() throws Exception {
        String sheet = compact(text("MiuixAiSummarySheet.kt"));
        assertTrue("Official bottom floating window, not an AlertDialog recolor", sheet.contains("WindowDialog("));
        assertTrue(sheet.contains("outsideMargin=DialogDefaults.outsideMargin"));
        assertTrue(sheet.contains("largeScreen=false"));
        assertTrue(sheet.contains("defaultWindowInsetsPadding=true"));
        assertTrue(sheet.contains("BoxWithConstraints"));
        assertTrue(sheet.contains("Modifier.weight(1f,fill=false)"));
        assertTrue(sheet.contains("testTag(\"ai_summary_actions\")"));
        assertTrue(sheet.contains("SelectionContainer"));
        assertTrue(sheet.contains("state.canRetry"));
        assertTrue(sheet.contains("state.canCopy"));
        assertFalse(sheet.contains("maxLines="));
        assertFalse(sheet.contains("rememberSaveable"));
        assertFalse(sheet.contains("displayMetrics"));
    }

    @Test public void surfaceAttachmentAndDismissalHaveExplicitOwners() throws Exception {
        String surface = compact(text("MiuixAiSummarySurface.kt"));
        assertTrue(surface.contains("isMiuixHost(activity)"));
        assertTrue(surface.contains("activity.initializeViewTreeOwners()"));
        assertTrue(surface.contains("setViewTreeNavigationEventDispatcherOwner(activity)"));
        assertTrue(surface.contains("ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed"));
        assertTrue(surface.contains("disposeComposition()"));
        assertTrue(surface.contains("removeView("));
        assertTrue(surface.contains("onDismissFinished="));
        assertFalse("No second native dialog or scrim", surface.contains("AlertDialog"));
        assertFalse(surface.contains("Bundle"));
    }
}
