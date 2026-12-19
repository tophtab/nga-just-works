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

    @Test public void floorAndProfileShareMiuixSurfaceAndExistingController() throws Exception {
        String dialog = compact(text("AiSummaryDialog.kt"));
        assertTrue("Both entry points use the host-aware shared Miuix surface", dialog.contains("MiuixAiSummarySurface.create(context,title,Runnable{retry()},Runnable{copy(context)},Runnable{dismiss()},)"));
        assertTrue(dialog.contains("AiSummarySources.floor(input),currentTarget,)"));
        assertTrue(dialog.contains("AiSummarySources.profile(uid,userName),currentTarget,)"));
        assertFalse("Routing no longer depends on which AI summary entry point opened", dialog.contains("miuixProfile"));
        assertTrue(dialog.contains("miuixSurface.render(state)return"));
        assertTrue(dialog.contains("miuixSurface.dismiss()"));
        assertEquals(1, dialog.split("SummaryController\\(", -1).length - 1);
        assertEquals("One surface selection point is shared by both sources", 1,
                dialog.split("MiuixAiSummarySurface.create\\(", -1).length - 1);
        assertEquals("Both profile and floor keep the original classic fallback", 2,
                dialog.split("=AiSummaryDialog\\(", -1).length - 1);
        assertTrue("The classic Compose M3 renderer stays available", dialog.contains("ClassicComposeDialogHost.createDialog("));
        assertTrue("The classic and Miuix renderers are mutually exclusive", dialog.contains("if(miuixSurface!=null){classicDialog=null;")
                || (dialog.contains("if(miuixSurface!=null){classicDialog=null") && dialog.contains("}else{valstate=MiuixAiSummarySurfaceState()")));
        assertTrue("Repeated back/outside/lifecycle callbacks cancel only once", dialog.contains("if(dismissed)returndismissed=true"));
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
        assertTrue(sheet.contains("verticalScroll(rememberScrollState())"));
        assertFalse("Only the Miuix summary drops its explicit close button", sheet.contains("ai_summary_close"));
        assertTrue(compact(text("AiSummaryDialog.kt")).contains("R.string.ai_summary_close"));
        assertFalse("A short result must leave the surrounding window tappable", sheet.contains("fillMaxSize("));
        assertTrue("Even long answers must leave space to tap outside", sheet.contains("heightIn(max=maxHeight-outsideSpace)"));
        assertTrue(sheet.contains("R.string.ai_summary_retry"));
        assertTrue(sheet.contains("R.string.ai_summary_copy"));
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
        String sheet = compact(text("MiuixAiSummarySheet.kt"));
        assertTrue(surface.contains("isMiuixHost(activity)"));
        assertTrue(surface.contains("activity.initializeViewTreeOwners()"));
        assertTrue(surface.contains("setViewTreeNavigationEventDispatcherOwner(activity)"));
        assertTrue(surface.contains("ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed"));
        assertTrue(surface.contains("disposeComposition()"));
        assertTrue(surface.contains("removeView("));
        assertTrue(surface.contains("onDismissFinished="));
        assertTrue(surface.contains("overridefunonStop(owner:LifecycleOwner)"));
        assertTrue(surface.contains("overridefunonDestroy(owner:LifecycleOwner)"));
        assertTrue(surface.contains("onDismiss={state.notifyDismissOnce(onDismiss)}"));
        assertTrue("WindowDialog must invoke the surface-owned, already one-shot outside/back handler",
                sheet.contains("onDismissRequest=onDismiss"));
        assertFalse("Do not shadow official outside-tap handling with a second scrim gesture", sheet.contains("pointerInput("));
        assertTrue("Back is consumed inside this dialog only", sheet.contains("NavigationBackHandler(")
                && sheet.contains("onBackCompleted={}"));
        assertEquals("Window close plus both lifecycle exits share a one-shot dismiss gate", 3,
                surface.split(java.util.regex.Pattern.quote("state.notifyDismissOnce(onDismiss)"), -1).length - 1);
        assertFalse("No second native dialog or scrim", surface.contains("AlertDialog"));
        assertFalse(surface.contains("Bundle"));
    }
}
