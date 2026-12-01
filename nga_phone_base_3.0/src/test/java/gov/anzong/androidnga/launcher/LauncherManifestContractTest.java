package gov.anzong.androidnga.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

/** Source contracts only: these checks do NOT replace Android's binary manifest parser. */
public class LauncherManifestContractTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    @Test
    public void realMainRemainsEnabledExportedAndStandardWithoutLauncherMetadata() throws Exception {
        Element app = application();
        Element main = namedChild(app, "activity", ".activity.MainActivity");

        assertEquals("true", attr(main, "enabled"));
        assertEquals("true", attr(main, "exported"));
        assertTrue(attr(main, "launchMode").isEmpty()
                || "standard".equals(attr(main, "launchMode")));
        assertEquals(0, main.getElementsByTagName("intent-filter").getLength());
        assertEquals(0, main.getElementsByTagName("meta-data").getLength());
        assertEquals("@mipmap/ic_launcher", attr(app, "icon"));
        assertEquals("@mipmap/ic_launcher_round", attr(app, "roundIcon"));
    }

    @Test
    public void permanentAliasesTargetTheirDeclaredVariantAndNeverDeclareUnsupportedThemes() throws Exception {
        Element app = application();
        NodeList children = app.getChildNodes();
        List<String> declaredActivities = new ArrayList<>();
        int aliases = 0;
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element)) {
                continue;
            }
            Element element = (Element) node;
            if ("activity".equals(element.getTagName())) {
                declaredActivities.add(attr(element, "name"));
            }
            if (!"activity-alias".equals(element.getTagName())) {
                continue;
            }
            aliases++;
            boolean miuix = ".launcher.MiuixLauncher".equals(attr(element, "name"));
            assertEquals(miuix ? ".activity.MiuixMainActivity" : ".activity.MainActivity",
                    attr(element, "targetActivity"));
            assertTrue("alias target must be declared first",
                    declaredActivities.contains(attr(element, "targetActivity")));
            assertTrue("Android ignores theme on activity-alias", attr(element, "theme").isEmpty());
            assertEquals("true", attr(element, "exported"));
            Element metadata = namedChild(element, "meta-data", "android.app.shortcuts");
            assertEquals(miuix ? "@xml/static_shortcuts_miuix" : "@xml/static_shortcuts",
                    attr(metadata, "resource"));
            assertEquals(1, element.getElementsByTagName("intent-filter").getLength());
            assertNotNull(namedDescendant(element, "action", "android.intent.action.MAIN"));
            assertNotNull(namedDescendant(element, "category", "android.intent.category.LAUNCHER"));
        }
        assertEquals(2, aliases);
        Element classic = namedChild(app, "activity-alias", ".launcher.ClassicLauncher");
        assertEquals("true", attr(classic, "enabled"));
        assertEquals("@mipmap/ic_launcher", attr(classic, "icon"));
        Element miuix = namedChild(app, "activity-alias", ".launcher.MiuixLauncher");
        assertEquals("false", attr(miuix, "enabled"));
        assertEquals("@mipmap/ic_miuix_launcher", attr(miuix, "icon"));
    }

    @Test
    public void miuixRealTargetIsPermanentlyEnabledAndKeepsTheClassicActivityContract() throws Exception {
        Element app = application();
        Element main = namedChild(app, "activity", ".activity.MainActivity");
        Element miuix = namedChild(app, "activity", ".activity.MiuixMainActivity");
        assertEquals("@style/AppTheme.Launch", attr(main, "theme"));
        assertEquals("@style/AppTheme.Launch.Miuix", attr(miuix, "theme"));
        assertEquals(attr(main, "configChanges"), attr(miuix, "configChanges"));
        for (String attribute : Arrays.asList("enabled", "exported")) {
            assertEquals("true", attr(miuix, attribute));
        }
        assertTrue(attr(miuix, "launchMode").isEmpty()
                || "standard".equals(attr(miuix, "launchMode")));
        assertEquals(0, miuix.getElementsByTagName("intent-filter").getLength());
        assertEquals(0, miuix.getElementsByTagName("meta-data").getLength());
        String source = Files.readString(modulePath(
                "src/main/java/gov/anzong/androidnga/activity/MiuixMainActivity.java"));
        assertTrue(source.contains("class MiuixMainActivity extends MainActivity"));
    }

    @Test
    public void miuixShortcutsUseTheEnabledMiuixRealTargetWithUnchangedIdsAndTopicData() throws Exception {
        Element classic = parse(modulePath("src/main/res/xml/static_shortcuts.xml")).getDocumentElement();
        Element miuix = parse(modulePath("src/main/res/xml/static_shortcuts_miuix.xml")).getDocumentElement();
        NodeList classicItems = classic.getElementsByTagName("shortcut");
        NodeList miuixItems = miuix.getElementsByTagName("shortcut");
        assertEquals(2, miuixItems.getLength());
        for (int i = 0; i < classicItems.getLength(); i++) {
            Element oldItem = (Element) classicItems.item(i);
            Element newItem = (Element) miuixItems.item(i);
            for (String attribute : Arrays.asList("enabled", "icon", "shortcutId",
                    "shortcutLongLabel", "shortcutShortLabel")) {
                assertEquals(attr(oldItem, attribute), attr(newItem, attribute));
            }
            NodeList intents = newItem.getElementsByTagName("intent");
            assertEquals(2, intents.getLength());
            assertEquals("gov.anzong.androidnga.activity.MiuixMainActivity",
                    attr((Element) intents.item(0), "targetClass"));
            Element topic = (Element) intents.item(1);
            Element oldTopic = (Element) oldItem.getElementsByTagName("intent").item(1);
            assertEquals(attr(oldTopic, "targetClass"), attr(topic, "targetClass"));
            assertEquals(attr(oldTopic, "data"), attr(topic, "data"));
            for (int j = 0; j < intents.getLength(); j++) {
                Element intent = (Element) intents.item(j);
                assertEquals("android.intent.action.MAIN", attr(intent, "action"));
                assertEquals("com.github.tophtab.ngajustworks", attr(intent, "targetPackage"));
                assertFalse(attr(intent, "targetClass").contains("Launcher"));
            }
        }
    }

    @Test
    public void debugShortcutOverlaysResolveInsideTheDebugApplicationRatherThanTheReleasePackage() throws Exception {
        for (String resource : Arrays.asList("static_shortcuts", "static_shortcuts_miuix")) {
            NodeList release = parse(modulePath("src/main/res/xml/" + resource + ".xml"))
                    .getElementsByTagName("intent");
            NodeList debug = parse(modulePath("src/debug/res/xml/" + resource + ".xml"))
                    .getElementsByTagName("intent");
            assertEquals(4, debug.getLength());
            for (int i = 0; i < release.getLength(); i++) {
                assertEquals("com.github.tophtab.ngajustworks.debug",
                        attr((Element) debug.item(i), "targetPackage"));
                for (String attribute : Arrays.asList("action", "targetClass", "data")) {
                    assertEquals(attr((Element) release.item(i), attribute),
                            attr((Element) debug.item(i), attribute));
                }
            }
        }
    }

    @Test
    public void staticShortcutsStillTargetTheRealMainAndTopicListRatherThanAliases() throws Exception {
        Document shortcuts = parse(modulePath("src/main/res/xml/static_shortcuts.xml"));
        NodeList intents = shortcuts.getElementsByTagName("intent");
        List<String> targets = new ArrayList<>();
        for (int i = 0; i < intents.getLength(); i++) {
            Element intent = (Element) intents.item(i);
            targets.add(attr(intent, "targetClass"));
            assertEquals("com.github.tophtab.ngajustworks", attr(intent, "targetPackage"));
            assertFalse(attr(intent, "targetClass").contains("Launcher"));
        }
        List<String> expectedBackStack = Arrays.asList("gov.anzong.androidnga.activity.MainActivity",
                "gov.anzong.androidnga.activity.TopicListActivity");
        assertEquals(4, targets.size());
        assertEquals(expectedBackStack, targets.subList(0, 2));
        assertEquals(expectedBackStack, targets.subList(2, 4));
    }

    @Test
    public void miuixAdaptiveReferencesOnlyItsOwnGeometryAndFixedWhiteBackground() throws Exception {
        Element icon = parse(modulePath("src/main/res/mipmap-anydpi-v26/ic_miuix_launcher.xml"))
                .getDocumentElement();
        assertEquals("adaptive-icon", icon.getTagName());
        assertEquals("@color/ic_miuix_launcher_background",
                attr(firstChild(icon, "background"), "drawable"));
        assertEquals("@drawable/ic_miuix_launcher_foreground",
                attr(firstChild(icon, "foreground"), "drawable"));
        assertEquals("@drawable/ic_miuix_launcher_monochrome",
                attr(firstChild(icon, "monochrome"), "drawable"));
        Element color = namedChild(parse(modulePath("src/main/res/values/ic_miuix_launcher_background.xml"))
                .getDocumentElement(), "color", "ic_miuix_launcher_background", false);
        assertEquals("#FFFFFF", color.getTextContent().trim());
    }

    @Test
    public void monochromeAndColourForegroundHaveIdenticalSevenPartGeometry() throws Exception {
        Element foreground = parse(modulePath("src/main/res/drawable/ic_miuix_launcher_foreground.xml"))
                .getDocumentElement();
        Element monochrome = parse(modulePath("src/main/res/drawable/ic_miuix_launcher_monochrome.xml"))
                .getDocumentElement();
        NodeList colouredPaths = foreground.getElementsByTagName("path");
        NodeList monochromePaths = monochrome.getElementsByTagName("path");
        assertEquals(7, colouredPaths.getLength());
        assertEquals(1, monochromePaths.getLength());
        StringBuilder combined = new StringBuilder();
        for (int i = 0; i < colouredPaths.getLength(); i++) {
            if (i > 0) {
                combined.append(' ');
            }
            combined.append(attr((Element) colouredPaths.item(i), "pathData"));
        }
        assertEquals(combined.toString(), attr((Element) monochromePaths.item(0), "pathData"));
        Element colourGroup = firstChild(foreground, "group");
        Element monoGroup = firstChild(monochrome, "group");
        for (String key : Arrays.asList("pivotX", "pivotY", "scaleX", "scaleY", "translateX", "translateY")) {
            assertEquals(attr(colourGroup, key), attr(monoGroup, key));
        }
        for (String density : Arrays.asList("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")) {
            assertTrue(Files.isRegularFile(modulePath("src/main/res/mipmap-" + density + "/ic_miuix_launcher.png")));
        }
    }

    private static Element application() throws Exception {
        return (Element) parse(modulePath("src/main/AndroidManifest.xml"))
                .getElementsByTagName("application").item(0);
    }

    private static Document parse(Path path) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(path.toFile());
    }

    private static Path modulePath(String relative) {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null) {
            Path module = root.resolve("nga_phone_base_3.0");
            if (Files.isRegularFile(module.resolve("src/main/AndroidManifest.xml"))) {
                return module.resolve(relative);
            }
            root = root.getParent();
        }
        throw new IllegalStateException("Cannot find nga_phone_base_3.0 from the test working directory");
    }

    private static String attr(Element element, String name) {
        return element.getAttributeNS(ANDROID, name);
    }

    private static Element firstChild(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        assertTrue("Missing " + tag, nodes.getLength() > 0);
        return (Element) nodes.item(0);
    }

    private static Element namedChild(Element parent, String tag, String name) {
        return namedChild(parent, tag, name, true);
    }

    private static Element namedChild(Element parent, String tag, String name, boolean androidNamespace) {
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (nodes.item(i) instanceof Element) {
                Element child = (Element) nodes.item(i);
                if (tag.equals(child.getTagName()) && name.equals(androidNamespace
                        ? attr(child, "name") : child.getAttribute("name"))) {
                    return child;
                }
            }
        }
        throw new AssertionError("Missing " + tag + " " + name);
    }

    private static Element namedDescendant(Element parent, String tag, String name) {
        NodeList nodes = parent.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            Element element = (Element) nodes.item(i);
            if (name.equals(attr(element, "name"))) {
                return element;
            }
        }
        throw new AssertionError("Missing " + tag + " " + name);
    }
}
