package gov.anzong.androidnga.appearance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import javax.xml.parsers.DocumentBuilderFactory;

/** Host-JVM checks for the non-restorable Android/persistence/resource boundary. */
public class MiuixRecommendationContractTest {

    @Test
    public void mainUsesOneProcessGateAndOnlyResumedUnblockedHostShowsSheet() throws Exception {
        String main = source("activity/MainActivity.kt");
        assertTrue(main.contains("companion object"));
        assertTrue(main.contains("private val MIUIX_RECOMMENDATION_POLICY = MiuixRecommendationPolicy()"));
        assertTrue(main.indexOf("private val MIUIX_RECOMMENDATION_POLICY") > main.indexOf("companion object"));
        assertTrue(main.contains(".onMainCreated("));
        assertTrue(main.contains("savedInstanceState != null"));
        assertTrue(main.contains("Lifecycle.State.RESUMED"));
        assertTrue(main.contains("isStateSaved"));
        assertTrue(main.contains("isFinishing"));
        assertTrue(main.contains("isDestroyed"));
        assertTrue(main.contains("is DialogFragment"));
        assertTrue(main.contains("hasBlockingDialog(fragment.childFragmentManager)"));
        assertTrue(main.contains("registerFragmentLifecycleCallbacks"));
        assertTrue(main.contains("mStartupDialogCallbacks, true"));
        assertTrue(main.contains("unregisterFragmentLifecycleCallbacks"));
        assertTrue(main.contains("MiuixRecommendationPolicy.isEligible("));
        assertTrue(main.contains("NgaUiStyle.appearanceExitInProgress"));
        int showFn = main.indexOf("private fun maybeShowMiuixRecommendation");
        assertTrue(showFn >= 0);
        int clearPending = main.indexOf("mMiuixRecommendationPending = false", showFn);
        int showNow = main.indexOf(".showNow(", showFn);
        assertTrue(clearPending >= 0 && clearPending < showNow);
    }

    @Test
    public void postResumeQueuesRecommendationAfterActivityLifecycleResumes() throws Exception {
        String main = source("activity/MainActivity.kt");
        int start = main.indexOf("override fun onPostResume()");
        int end = main.indexOf("private fun maybeShowMiuixRecommendation", start);
        assertTrue(start >= 0 && end > start);
        String callback = main.substring(start, end);
        assertTrue("API 29+ publishes Activity ON_RESUME after onPostResume returns",
                callback.contains("window.decorView.post(mShowMiuixRecommendation)"));
        assertFalse("A synchronous check still sees STARTED on the cold-launch path",
                callback.contains("maybeShowMiuixRecommendation()"));
        assertTrue(main.contains("removeCallbacks(mShowMiuixRecommendation)"));
    }

    @Test
    public void recommendationNeverRestoresAndOnlyWritesExistingAppearancePreference() throws Exception {
        String dialog = source("appearance/MiuixRecommendationDialog.kt");
        assertTrue(dialog.contains(": DialogFragment()"));
        assertTrue(dialog.contains("savedInstanceState != null"));
        assertTrue(dialog.contains("showsDialog = false"));
        assertTrue(dialog.contains("dismissAllowingStateLoss()"));
        assertTrue(dialog.contains("MiuixRecommendationPolicy.isEligible("));
        assertTrue(dialog.contains("ThemeManager.getInstance().isMiuixStyle()"));
        assertTrue(dialog.contains("PreferenceUtils.getDefaultPreferences()"));
        assertTrue(dialog.contains(".putBoolean(MiuixRecommendationPolicy.KEY_DONT_REMIND, true)"));
        assertTrue(dialog.contains(".putString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_MIUIX)"));
        assertEquals(2, occurrences(dialog, ".commit()"));
        for (String forbidden : new String[]{"AppearanceExitController", "applySavedAppearance(",
                "recreate(", "finish(", "startActivity(", "System.exit(", "killProcess("}) {
            assertFalse("The existing preference listener must own appearance switching: " + forbidden,
                    dialog.contains(forbidden));
        }
    }

    @Test
    public void centeredCopyAndActionsUseOfficialMiuixComponents() throws Exception {
        Document strings = resource("values/miuix_recommendation_strings.xml");
        assertEquals("尝试新版miuix风格？", named(strings, "string", "miuix_recommendation_title").getTextContent());
        assertEquals("不再提醒", named(strings, "string", "miuix_recommendation_dont_remind").getTextContent());
        assertEquals("确定", named(strings, "string", "miuix_recommendation_confirm").getTextContent());
        Path sheet = root().resolve("src/main/java/gov/anzong/androidnga/appearance/MiuixRecommendationSheet.kt");
        assertTrue("The prompt must use an official Miuix window, not restyled Material", Files.exists(sheet));
        String ui = Files.readString(sheet);
        // FloatingPresentationContractTest checks the rc01 detached geometry/configuration.
        assertTrue(ui.contains("import top.yukonga.miuix.kmp.window.WindowDialog"));
        assertTrue(ui.contains("WindowDialog("));
        assertFalse(ui.contains("WindowBottomSheet("));
        assertTrue(ui.contains("MiuixTheme(controller = controller)"));
        assertTrue(ui.contains("TextAlign.Center"));
        assertFalse(ui.contains("maxLines ="));
        assertFalse(ui.contains("TextOverflow.Ellipsis"));
        assertTrue(ui.contains("MiuixDialogButtons("));
        assertTrue(ui.contains("dismissText = stringResource(R.string.miuix_recommendation_dont_remind)"));
        assertTrue(ui.contains("confirmText = stringResource(R.string.miuix_recommendation_confirm)"));
        assertTrue(ui.contains("onDismissFinished ="));
        assertTrue(ui.contains("state.finishDismiss"));
        assertFalse("Do not change the underlying classic Activity system bars", ui.contains("NgaMiuixTheme"));
    }

    @Test
    public void singlePopupWindowHasLifecycleOwnedHostAndNoLegacyLayout() throws Exception {
        String dialog = source("appearance/MiuixRecommendationDialog.kt");
        assertFalse(dialog.contains("com.google.android.material"));
        assertFalse(dialog.contains("onCreateDialog("));
        assertFalse(dialog.contains("R.layout.dialog_miuix_recommendation"));
        assertTrue(dialog.contains("showsDialog = false"));
        assertTrue(dialog.contains("onStart()"));
        assertTrue(dialog.contains("initializeViewTreeOwners()"));
        assertTrue(dialog.contains("onDestroyView()"));
        assertTrue(dialog.contains("removeView("));
        assertTrue(dialog.contains("mSheetState.show"));
        assertFalse("Retire the replaced recommendation-only Material layout",
                Files.exists(root().resolve("src/main/res/layout/dialog_miuix_recommendation.xml")));
    }

    private static int occurrences(String text, String token) {
        return (text.length() - text.replace(token, "").length()) / token.length();
    }

    private static String source(String relative) throws Exception {
        return Files.readString(root().resolve("src/main/java/gov/anzong/androidnga/" + relative));
    }

    private static Document resource(String relative) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(root().resolve("src/main/res/" + relative).toFile());
    }

    private static Path root() {
        Path directory = Paths.get("").toAbsolutePath();
        while (directory != null) {
            if (Files.isDirectory(directory.resolve("nga_phone_base_3.0/src/main"))) {
                return directory.resolve("nga_phone_base_3.0");
            }
            if (directory.getFileName() != null && directory.getFileName().toString().equals("nga_phone_base_3.0")) {
                return directory;
            }
            directory = directory.getParent();
        }
        throw new AssertionError("Cannot locate application module");
    }

    private static Element named(Document document, String tag, String name) {
        NodeList elements = document.getElementsByTagName(tag);
        for (int index = 0; index < elements.getLength(); index++) {
            Element element = (Element) elements.item(index);
            if (name.equals(element.getAttribute("name"))) {
                return element;
            }
        }
        throw new AssertionError("Missing " + tag + " " + name);
    }


}
