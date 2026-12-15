package gov.anzong.androidnga.appearance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Host-JVM configuration contract, not a substitute for window/surface measurements.
 *
 * Verified against the published miuix-ui-android:0.9.5-rc01 sources.jar and the
 * official v0.9.5-rc01 commit 542463a0863b393a3d6052237daae6c3da217e70:
 * - BottomSheetContentLayout.kt:853-875,1116-1139,1368: bottom-attached surface,
 *   zero bottom corners, outsideMargin.height is not used, insideMargin is inside the surface.
 * - DialogContentLayout.kt:387-405,473-501,578: bottom/center presentation, all-corner
 *   surface, real 12dp outside gap after IME/nav/caption insets.
 * - WindowDialog.kt:40-94: public largeScreen override and the official window host.
 * - BottomSheetContentLayout.kt:1363 and DialogContentLayout.kt:567: the previous
 *   sheet maximum width is 640dp, while the dialog default would shrink it to 420dp.
 * - DialogContentLayout.kt:285-310,467-495: official back/outside dismissal, not a
 *   sheet drag/nested-scroll dismissal contract. No app gesture adapter is authorized.
 * - MiuixTheme.kt: there is no BottomSheetType/actualBottomSheetType in rc01.
 *
 * The companion instrumented test measures the OUTER painted surface rather than
 * the buttons' content padding, and checks actual Fragment/window ownership.
 */
public class MiuixRecommendationFloatingPresentationContractTest {
    @Test
    public void detachedSurfaceUsesTheSupportedRc01WindowFamily() throws Exception {
        PopupCall popup = popupCall();
        assertEquals("rc01 WindowBottomSheet is bottom-attached, not a floating type; "
                + "use the official WindowDialog detached surface", "WindowDialog", popup.name);
        String ui = ui();
        assertTrue(ui.contains("import top.yukonga.miuix.kmp.window.WindowDialog"));
        assertFalse("rc01 has no such type/configuration API", ui.contains("BottomSheetType"));
        assertFalse("Do not manufacture a custom-window frame to move an ordinary popup",
                ui.contains("LocalWindowComponentFrame") || ui.contains("WindowComponentFrame("));
    }

    @Test
    public void realOuterGapUsesOfficialDefaultsAndKeepsInsetsOwnedByThePopup() throws Exception {
        PopupCall popup = popupCall();
        String outside = popup.args.get("outsideMargin");
        boolean officialOutsideGap = "WindowDialog".equals(popup.name)
                && (outside == null || "DialogDefaults.outsideMargin".equals(outside));
        assertTrue("A 24dp insideMargin, or WindowBottomSheet's ignored outsideMargin.height, "
                + "cannot supply a detached surface gap. rc01 DialogDefaults supplies 12dp outside.",
                officialOutsideGap);
        assertEquals("Keep IME/nav/caption handling in the official window layout", "true",
                popup.args.get("defaultWindowInsetsPadding"));
        String modifier = popup.args.get("modifier");
        assertTrue("Horizontal display-cutout protection is safe; popup defaults still own the outside gap",
                modifier == null || "Modifier".equals(modifier)
                        || "Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))"
                        .equals(modifier));
        assertFalse("The official all-corner radius is derived from the screen; do not square it",
                popup.args.containsKey("cornerRadius"));
    }

    @Test
    public void bottomPresentationDoesNotSilentlyCenterAtTheRc01WideWindowThreshold() throws Exception {
        PopupCall popup = popupCall();
        assertEquals("The previous sheet stayed bottom-aligned. rc01 WindowDialog otherwise "
                + "centers at width >=840dp and height >=480dp.", "false", popup.args.get("largeScreen"));
    }

    @Test
    public void dialogMigrationKeepsThePreviousSheetMaximumWidthAndInsideMargin() throws Exception {
        PopupCall popup = popupCall();
        assertEquals("The component migration must not shrink the previous 640dp maximum to "
                + "the dialog's 420dp default.", "640.dp", popup.args.get("maxWidth"));
        assertEquals("Keep content padding separate from the official 12dp outside gap",
                "DpSize(24.dp,24.dp)", popup.args.get("insideMargin"));
    }

    @Test
    public void officialDialogDoesNotAddAnAppOwnedDragOrWindowGeometryAdapter() throws Exception {
        String ui = (ui() + "\n" + Files.readString(module().resolve(
                "src/main/java/gov/anzong/androidnga/appearance/MiuixRecommendationDialog.java")))
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//[^\\n]*", "");
        for (String forbidden : new String[]{"androidx.compose.foundation.gestures",
                "androidx.compose.ui.input.pointer", "androidx.compose.ui.input.nestedscroll",
                ".pointerInput(", ".draggable(", ".anchoredDraggable(", ".nestedScroll(",
                "detectDragGestures", "detectVerticalDragGestures", "setOnTouchListener(",
                "onTouchEvent(", "GestureDetector", ".offset(", "offsetTopAndBottom(",
                "LocalWindowComponentFrame", "WindowComponentFrame("}) {
            assertFalse("Use official back/outside dismissal without adding a drag or geometry adapter: "
                    + forbidden, ui.contains(forbidden));
        }
        assertFalse("A negative padding cannot substitute for the official outside surface gap",
                Pattern.compile("\\.padding\\s*\\([^)]*-\\s*\\d", Pattern.DOTALL).matcher(ui).find());
    }

    @Test
    public void requestAndFinishedCallbacksStillUseTheSameFragmentOwnedState() throws Exception {
        PopupCall popup = popupCall();
        assertEquals("state.show", popup.args.get("show"));
        assertEquals("state::requestDismiss", popup.args.get("onDismissRequest"));
        assertEquals("{state.finishDismiss(onDismissFinished::run)}", popup.args.get("onDismissFinished"));
        String ui = ui().replaceAll("\\s+", "");
        assertTrue(ui.contains("onDismiss={state.performAction(onDontRemind::getAsBoolean)}"));
        assertTrue(ui.contains("onConfirm={state.performAction(onConfirm::getAsBoolean)}"));
        assertTrue(ui.contains("confirmEnabled=state.show"));
        assertTrue("Reusing a closing Fragment state must not reopen another platform window",
                ui.contains("if(!state.show)return@apply"));
    }

    @Test
    public void fragmentOwnersPrecedeTheSingleDecorAttachmentAndOwnOnlyTheirCleanup() throws Exception {
        String host = Files.readString(module().resolve(
                "src/main/java/gov/anzong/androidnga/appearance/MiuixRecommendationDialog.java"));
        assertTrue(host.contains("setShowsDialog(false)"));
        assertFalse(host.contains("onCreateDialog("));
        assertFalse(host.contains("com.google.android.material"));
        String create = methodBody(host, "public View onCreateView");
        assertFalse("Do not attach before Fragment view owners have been installed", create.contains("addView("));
        String start = methodBody(host, "public void onStart()");
        int owners = start.indexOf("initializeViewTreeOwners()");
        int attachment = start.indexOf("addView(");
        assertTrue("Install activity owners before attaching the lifecycle-owned Compose host",
                owners >= 0 && attachment > owners);
        assertTrue(start.contains("getWindow().getDecorView()"));
        String destroy = methodBody(host, "public void onDestroyView()");
        assertTrue(destroy.contains("host.getParent() == mHostParent"));
        assertTrue(destroy.contains("mHostParent.removeView(host)"));
        assertTrue(destroy.contains("mHostParent = null"));
        String ui = ui();
        assertTrue(ui.contains("DisposeOnViewTreeLifecycleDestroyed"));
        assertTrue(ui.contains("setViewTreeNavigationEventDispatcherOwner(activity)"));
    }

    @Test
    public void versionAndPopupOnlyThemeRemainPinnedWithoutAHiddenFloatingTypeDefault() throws Exception {
        String build = Files.readString(module().getParent().resolve("build.gradle"));
        assertTrue("This contract is for the project's actual artifact, not the skill's beta03 API",
                Pattern.compile("miuix_version\\s*=\\s*'0\\.9\\.5-rc01'").matcher(build).find());
        String ui = ui();
        assertTrue(ui.contains("MiuixTheme(controller = controller)"));
        assertFalse("Do not restyle or prepare the underlying classic activity window",
                ui.contains("NgaMiuixTheme"));
    }

    private static PopupCall popupCall() throws Exception {
        String text = ui().replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//[^\\n]*", "");
        Matcher matcher = Pattern.compile("\\b(WindowDialog|WindowBottomSheet)\\s*\\(").matcher(text);
        assertTrue("An official window-level popup call must exist", matcher.find());
        String name = matcher.group(1);
        int open = matcher.end() - 1;
        int close = matching(text, open, '(', ')');
        assertFalse("The recommendation must not create two competing popup windows", matcher.find(close + 1));
        Map<String, String> args = new LinkedHashMap<>();
        int begin = open + 1;
        int round = 0;
        int brace = 0;
        int square = 0;
        for (int i = begin; i <= close; i++) {
            char ch = text.charAt(i);
            if (i == close || (ch == ',' && round == 0 && brace == 0 && square == 0)) {
                String arg = text.substring(begin, i).trim();
                if (!arg.isEmpty()) {
                    int equals = arg.indexOf('=');
                    assertTrue("Popup arguments must be explicitly named: " + arg, equals > 0);
                    args.put(arg.substring(0, equals).trim(), arg.substring(equals + 1).replaceAll("\\s+", ""));
                }
                begin = i + 1;
                continue;
            }
            if (ch == '(') round++;
            if (ch == ')') round--;
            if (ch == '{') brace++;
            if (ch == '}') brace--;
            if (ch == '[') square++;
            if (ch == ']') square--;
        }
        return new PopupCall(name, args);
    }

    private static String methodBody(String text, String signature) {
        int signatureStart = text.indexOf(signature);
        assertTrue("Missing host method " + signature, signatureStart >= 0);
        int open = text.indexOf('{', signatureStart);
        return text.substring(open + 1, matching(text, open, '{', '}'));
    }

    private static int matching(String text, int open, char left, char right) {
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == left) depth++;
            if (ch == right) {
                depth--;
                if (depth == 0) return i;
                if (depth < 0) throw new AssertionError("Invalid delimiter depth");
            }
        }
        throw new AssertionError("Unterminated " + left);
    }

    private static String ui() throws Exception {
        return Files.readString(module().resolve(
                "src/main/java/gov/anzong/androidnga/appearance/MiuixRecommendationSheet.kt"));
    }

    private static Path module() {
        for (Path cursor = Paths.get(System.getProperty("user.dir")).toAbsolutePath(); cursor != null;
             cursor = cursor.getParent()) {
            if (Files.isDirectory(cursor.resolve("src/main/java/gov/anzong/androidnga/appearance"))) return cursor;
            Path module = cursor.resolve("nga_phone_base_3.0");
            if (Files.isDirectory(module.resolve("src/main/java/gov/anzong/androidnga/appearance"))) return module;
        }
        throw new AssertionError("Cannot locate nga_phone_base_3.0 from the test workdir");
    }

    private static final class PopupCall {
        final String name;
        final Map<String, String> args;
        PopupCall(String name, Map<String, String> args) { this.name = name; this.args = args; }
    }
}
