package gov.anzong.androidnga.update;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Real resource DOM and source wiring guards, not Android rendering or device evidence. */
public class GithubClassicUpdateStyleContractTest {
    private final Path main = findRoot().resolve("nga_phone_base_3.0/src/main");

    private static Path findRoot() {
        Path root = Path.of(System.getProperty("nga.sourceRoot", System.getProperty("user.dir"))).toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) root = root.getParent();
        if (root == null) throw new AssertionError("Repository source root not found");
        return root;
    }

    private Document xml(String relative) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(main.resolve(relative).toFile());
    }

    private Element named(Document doc, String tag, String name) {
        NodeList nodes = doc.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (name.equals(element.getAttribute("name"))) return element;
        }
        throw new AssertionError("Missing " + tag + ": " + name);
    }

    @Test public void surfaceAndTextUseClassicLightAndNightTokensInsteadOfASeparatePalette() throws Exception {
        for (String qualifier : new String[]{"values", "values-night"}) {
            Document colors = xml("res/" + qualifier + "/github_updater_colors.xml");
            assertEquals(qualifier + " surface", "@color/background_color", named(colors, "color", "github_updater_surface").getTextContent().trim());
            assertEquals(qualifier + " text", "@color/text_color", named(colors, "color", "github_updater_on_surface").getTextContent().trim());
            assertEquals(qualifier + " summary", "@color/material_sub_title_color", named(colors, "color", "github_updater_summary").getTextContent().trim());
            assertEquals(qualifier + " divider", "@color/text_color_disabled", named(colors, "color", "github_updater_divider").getTextContent().trim());
            NodeList nodes = colors.getElementsByTagName("color");
            for (int i = 0; i < nodes.getLength(); i++) assertNotEquals("Fixed primary must retire", "github_updater_primary", ((Element) nodes.item(i)).getAttribute("name"));
        }
        assertNotEquals(named(xml("res/values/colors.xml"), "color", "material_sub_title_color").getTextContent(),
                named(xml("res/values-night/colors.xml"), "color", "material_sub_title_color").getTextContent());
    }

    @Test public void classicDialogUsesComposeMaterial3HostAndCardSurface() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        String composeHost = Files.readString(main.resolve("java/sp/phone/ui/fragment/dialog/ClassicComposeDialogHost.kt"));
        assertTrue(host.contains("ClassicComposeDialogHost.createDialog("));
        assertTrue(host.contains("ClassicM3DialogCard("));
        assertFalse("Classic update dialog must not inflate legacy XML layouts", host.contains("inflater.inflate("));
        assertFalse("Classic update dialog must not fall back to AlertDialog.Builder", host.contains("AlertDialog.Builder"));
        assertFalse("Classic update dialog no longer depends on Material BottomSheetBehavior", host.contains("BottomSheetBehavior"));
        assertTrue(composeHost.contains("AppM3Theme"));
        assertTrue(composeHost.contains("AlertDialogDefaults.shape"));
        assertTrue(composeHost.contains("AlertDialogDefaults.containerColor"));
    }

    @Test public void titleStartsAtTheContentGutterWithoutASymmetricEmptySlot() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        String classicUi = host.substring(host.indexOf("private fun ClassicGithubUpdateDialogContent("));
        String header = classicUi.substring(classicUi.indexOf("Row("), classicUi.indexOf("DropdownMenu("));
        assertTrue(header.contains("stringResource(R.string.github_updater_title, release.version.tag)"));
        assertTrue(header.contains("MaterialTheme.typography.headlineSmall"));
        assertTrue(header.contains("maxLines = 2"));
        assertTrue(header.contains("overflow = TextOverflow.Ellipsis"));
        assertTrue(header.contains(".semantics { heading() }"));
        assertFalse("Classic header starts directly at the content gutter without a leading empty slot", header.contains("Spacer("));
    }

    @Test public void classicComposeSurfaceUsesMaterialThemeAndSafeReleaseNotesParser() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        String dialogCreation = host.substring(host.indexOf("override fun onCreateDialog"), host.indexOf("override fun onCreateView"));
        assertTrue("Classic dialog must bind to the host Activity", dialogCreation.contains("val activity = requireActivity()"));
        assertTrue(dialogCreation.contains("ClassicComposeDialogHost.createDialog("));
        assertTrue(dialogCreation.contains("context = activity"));
        assertTrue(dialogCreation.contains("cancelable = true"));
        assertTrue(dialogCreation.contains("onDismiss = { markDismissed() }"));
        String classicUi = host.substring(host.indexOf("private fun ClassicGithubUpdateDialogContent("));
        assertTrue(classicUi.contains("GithubReleaseNotes.parse("));
        assertTrue(classicUi.contains("MaterialTheme.colorScheme.onSurface"));
        assertTrue(classicUi.contains("MaterialTheme.colorScheme.onSurfaceVariant"));
        assertFalse("Classic Compose dialog must rely on M3 theme tokens instead of hardcoded hex colors", classicUi.contains("#"));
    }

    @Test public void overflowUsesM3DropdownAndKeepsBothOriginalActions() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        assertFalse("Legacy platform PopupMenu is replaced by M3 DropdownMenu", host.contains("PopupMenu("));
        assertTrue(host.contains("DropdownMenu("));
        assertTrue(host.contains("DropdownMenuItem("));
        assertTrue(host.contains("stringResource(R.string.github_updater_view_release)"));
        assertTrue(host.contains("stringResource(R.string.github_updater_skip)"));
        assertTrue(host.contains("open(current.releasePageUrl, dismiss)"));
        assertTrue(host.contains(".controller.skip(current.version.tag)"));
        assertTrue(host.contains("if (!openExternal(url)) return false"));
        assertTrue(host.contains("isAllowedGithubUpdateUrl(it, url)"));
        assertTrue(host.contains("outState.putBoolean(STATE_MIUIX, presentation.usesMiuix)"));
    }

    @Test public void overflowIconUsesThemedVectorWithFortyEightDpTarget() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        String classicUi = host.substring(host.indexOf("private fun ClassicGithubUpdateDialogContent("));
        assertTrue(classicUi.contains("IconButton("));
        assertTrue(classicUi.contains("Modifier.size(48.dp)"));
        assertTrue(classicUi.contains("painterResource(R.drawable.ic_github_updater_more)"));
        assertTrue(classicUi.contains("contentDescription = stringResource(R.string.github_updater_more_actions)"));
        assertTrue(classicUi.contains("tint = MaterialTheme.colorScheme.onSurface"));
    }

    @Test public void actionsAndHeaderStayOutsideTheNotesScroller() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        String classicUi = host.substring(host.indexOf("private fun ClassicGithubUpdateDialogContent("));
        assertTrue("ClassicM3DialogCard must keep header and action bar fixed", classicUi.contains("scrollableBody = false"));
        int notesScroll = classicUi.indexOf(".verticalScroll(rememberScrollState())");
        assertTrue("Release notes section must be scrollable", notesScroll > 0);
        assertTrue("Title must stay above the notes scroller", classicUi.indexOf("R.string.github_updater_title") < notesScroll);
        assertTrue("Overflow action must stay above the notes scroller", classicUi.indexOf("R.string.github_updater_more_actions") < notesScroll);
        assertTrue("Date metadata must stay above the notes scroller", classicUi.indexOf("R.string.github_updater_date") < notesScroll);
        assertTrue("Notes heading must stay above the notes scroller", classicUi.indexOf("R.string.github_updater_notes_heading") < notesScroll);
        assertTrue(classicUi.contains("confirmText = stringResource(R.string.github_updater_update)"));
        assertTrue(classicUi.contains("dismissText = stringResource(R.string.github_updater_cancel)"));
        assertTrue(classicUi.contains("R.string.github_updater_empty_notes"));
    }
}
