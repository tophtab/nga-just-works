package gov.anzong.androidnga.update;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Real resource DOM and source wiring guards, not Android rendering or device evidence. */
public class GithubClassicUpdateStyleContractTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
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

    private String item(Element style, String name) {
        NodeList items = style.getElementsByTagName("item");
        for (int i = 0; i < items.getLength(); i++) {
            Element element = (Element) items.item(i);
            if (name.equals(element.getAttribute("name"))) return element.getTextContent().trim();
        }
        throw new AssertionError("Missing style item " + name);
    }

    private Element view(Document doc, String id) {
        NodeList nodes = doc.getElementsByTagName("*");
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (("@+id/" + id).equals(element.getAttributeNS(ANDROID, "id"))) return element;
        }
        throw new AssertionError("Missing view " + id);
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

    @Test public void materialOwnsTheSurfaceWithSixteenDpTopCornersAndFourDpButtons() throws Exception {
        Document styles = xml("res/values/github_updater_styles.xml");
        Element theme = named(styles, "style", "Theme.GithubUpdater.BottomSheet");
        assertEquals("Theme.MaterialComponents.DayNight.BottomSheetDialog", theme.getAttribute("parent"));
        Element sheet = named(styles, "style", "Widget.GithubUpdater.BottomSheet");
        assertEquals("@color/github_updater_surface", item(sheet, "backgroundTint"));
        assertEquals("@style/ShapeAppearanceOverlay.GithubUpdater.BottomSheet", item(sheet, "shapeAppearanceOverlay"));
        Element shape = named(styles, "style", "ShapeAppearanceOverlay.GithubUpdater.BottomSheet");
        assertEquals("16dp", item(shape, "cornerSizeTopLeft"));
        assertEquals("16dp", item(shape, "cornerSizeTopRight"));
        assertEquals("0dp", item(shape, "cornerSizeBottomLeft"));
        assertEquals("0dp", item(shape, "cornerSizeBottomRight"));
        for (String button : new String[]{"PrimaryButton", "SecondaryButton"}) {
            assertEquals("4dp", item(named(styles, "style", "Widget.GithubUpdater." + button), "cornerRadius"));
        }
        assertFalse(Files.readString(main.resolve("res/values/github_updater_styles.xml")).contains("github_updater_primary"));
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        assertFalse(host.contains("sheet.setBackgroundResource"));
        assertTrue(host.contains("setShouldRemoveExpandedCorners(false)"));
    }

    @Test public void titleStartsAtTheContentGutterWithoutASymmetricEmptySlot() throws Exception {
        Document layout = xml("res/layout/dialog_github_update.xml");
        Element title = view(layout, "updater_title");
        assertEquals("start|center_vertical", title.getAttributeNS(ANDROID, "gravity"));
        assertEquals("20sp", title.getAttributeNS(ANDROID, "textSize"));
        assertEquals("true", title.getAttributeNS(ANDROID, "accessibilityHeading"));
        assertEquals(0, ((Element) title.getParentNode()).getElementsByTagName("Space").getLength());
    }

    @Test public void classicAccentUsesTheRenderedActivityAndIsAppliedAfterTheNotesRenderer() throws Exception {
        String dialog = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        String created = dialog.substring(dialog.indexOf("override fun onViewCreated"), dialog.indexOf("private fun showMoreActions"));
        int applied = created.indexOf("GithubClassicUpdateStyle.apply(requireActivity(), view)");
        assertTrue("Classic wiring must explicitly use the Activity, not the standalone dialog theme", applied >= 0);
        int miuixReturn = created.indexOf("if (presentation.usesMiuix) return");
        int renderer = created.indexOf(".setGithubReleaseNotes(");
        assertTrue("Miuix must return before any classic styling", miuixReturn >= 0 && miuixReturn < applied);
        assertTrue("Keep renderer semantics and apply link tint afterwards", renderer >= 0 && renderer < applied);
        String style = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubClassicUpdateStyle.kt"));
        assertTrue(style.contains("host: Activity"));
        assertTrue(style.contains("host.theme.resolveAttribute(androidx.appcompat.R.attr.colorAccent, value, true)"));
        assertTrue(style.contains("ContextCompat.getColor(host, value.resourceId)"));
        assertFalse(style.contains("view.context.theme"));
        assertTrue(style.contains("update.backgroundTintList = enabledColor("));
        assertTrue(style.contains("cancel.setTextColor(enabledColor("));
        assertTrue(style.contains("R.id.updater_notes).setLinkTextColor(accent)"));
        assertTrue(style.contains("R.id.updater_version).setTextColor(accent)"));
        assertTrue("Don't assume white is readable on the green host accent", style.contains("ColorUtils.calculateContrast(Color.WHITE, accent)"));
        assertTrue(style.contains("ColorUtils.calculateContrast(Color.BLACK, accent)"));
        assertTrue(style.contains("update.setTextColor(enabledColor("));
        assertTrue(style.contains("update.rippleColor"));
        assertTrue(style.contains("cancel.rippleColor"));
        assertTrue("Retain disabled color states rather than flattening every state", style.contains("-android.R.attr.state_enabled"));
        assertFalse(style.contains("#"));
    }

    @Test public void overflowUsesTheHostThemeAndKeepsBothOriginalActions() throws Exception {
        String host = Files.readString(main.resolve("java/gov/anzong/androidnga/update/GithubUpdateDialog.kt"));
        assertTrue("Standalone Material popup must not silently get its default blue palette",
                host.contains("PopupMenu(requireActivity(), requireView().findViewById(R.id.updater_more))"));
        assertTrue(host.contains("MENU_RELEASE -> open(current.releasePageUrl)"));
        assertTrue(host.contains("controller.skip(current.version.tag)"));
        assertTrue(host.contains("setOnMenuItemClickListener(null)"));
        assertTrue(host.contains("if (!openExternal(url)) return false"));
        assertTrue(host.contains("isAllowedGithubUpdateUrl(it, url)"));
        assertTrue(host.contains("outState.putBoolean(STATE_MIUIX, presentation.usesMiuix)"));
        assertTrue(host.contains("removeOnLayoutChangeListener(sheetLayoutListener)"));
    }

    @Test public void overflowTintDoesNotDependOnTheActivityInflaterReplacingAPlatformWidget() throws Exception {
        Element overflow = view(xml("res/layout/dialog_github_update.xml"), "updater_more");
        assertEquals("Use the compat widget explicitly, including in a plain FragmentActivity host",
                "androidx.appcompat.widget.AppCompatImageButton", overflow.getTagName());
        assertEquals("@color/github_updater_on_surface", overflow.getAttributeNS("http://schemas.android.com/apk/res-auto", "tint"));
    }

    @Test public void actionsKeepTheirIdsLabelsAndFortyEightDpTargetsOutsideTheNotesScroller() throws Exception {
        Document layout = xml("res/layout/dialog_github_update.xml");
        Element notes = view(layout, "updater_notes");
        assertEquals("ScrollView", notes.getParentNode().getNodeName());
        for (String name : new String[]{"cancel", "update", "more"}) {
            Element action = view(layout, "updater_" + name);
            assertEquals("48dp", action.getAttributeNS(ANDROID, "layout_height"));
            assertFalse(action.getAttributeNS(ANDROID, "contentDescription").isBlank());
            for (Node parent = action.getParentNode(); parent instanceof Element; parent = parent.getParentNode()) {
                assertNotEquals("Footer and overflow cannot scroll away", "ScrollView", parent.getNodeName());
            }
        }
        assertEquals("48dp", view(layout, "updater_more").getAttributeNS(ANDROID, "layout_width"));
        for (String name : new String[]{"title", "version", "date", "details", "notes_scroll"}) view(layout, "updater_" + name);
    }
}
