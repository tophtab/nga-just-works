package gov.anzong.androidnga.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/** XML/geometry contracts, not evidence of device-rendered splash appearance. */
public class MiuixSplashContractTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    @Test
    public void api29And30UseADedicatedOpaqueWhiteStartingWindow() throws Exception {
        Element style = style("values/styles_miuix_splash.xml", "AppTheme.Launch.Miuix");
        assertWhiteStartingWindow(style);
        assertEquals("@style/AppTheme.Launch", style.getAttribute("parent"));
        assertEquals("false", item(style, "android:windowIsTranslucent"));
        assertEquals("@drawable/startup_background_miuix", item(style, "android:windowBackground"));
        Element layers = resource("drawable/startup_background_miuix.xml");
        assertEquals("layer-list", layers.getTagName());
        NodeList items = layers.getElementsByTagName("item");
        assertEquals(2, items.getLength());
        assertEquals("@color/ic_miuix_launcher_background", attr((Element) items.item(0), "drawable"));
        Element icon = (Element) items.item(1);
        assertEquals("center", attr(icon, "gravity"));
        assertEquals("288dp", attr(icon, "width"));
        assertEquals("288dp", attr(icon, "height"));
        assertEquals("@drawable/ic_miuix_splash", attr(icon, "drawable"));
        assertTrue(dp(attr(icon, "width")) > dp(attr(
                (Element) resource("drawable/startup_background.xml").getElementsByTagName("item").item(1),
                "width")));
    }

    @Test
    public void api31SystemSplashUsesTheSameDedicatedIconAndWhiteNotTheLauncherAdaptiveIcon() throws Exception {
        Element style = style("values-v31/styles_miuix_splash.xml", "AppTheme.Launch.Miuix");
        assertWhiteStartingWindow(style);
        assertEquals("@style/AppTheme.Launch", style.getAttribute("parent"));
        assertEquals("false", item(style, "android:windowIsTranslucent"));
        assertEquals("@drawable/startup_background_miuix", item(style, "android:windowBackground"));
        assertEquals("@color/ic_miuix_launcher_background",
                item(style, "android:windowSplashScreenBackground"));
        assertEquals("@drawable/ic_miuix_splash", item(style, "android:windowSplashScreenAnimatedIcon"));
        assertEquals("@android:color/transparent", item(style, "android:windowSplashScreenIconBackgroundColor"));
    }

    @Test
    public void fixedWhiteBrandingHasNoNightOverrideAndClassicLaunchStaysUnchanged() throws Exception {
        Element color = named(resource("values/ic_miuix_launcher_background.xml"),
                "color", "ic_miuix_launcher_background");
        assertEquals("#FFFFFF", color.getTextContent().trim());
        try (var directories = Files.list(module().resolve("src/main/res"))) {
            for (Path directory : directories.filter(p -> p.getFileName().toString().startsWith("values-night"))
                    .toList()) {
                try (var files = Files.list(directory)) {
                    for (Path file : files.filter(p -> p.toString().endsWith(".xml")).toList()) {
                        String xml = Files.readString(file);
                        assertFalse("Night resource must not recolor the white launch brand: " + file,
                                xml.contains("name=\"ic_miuix_launcher_background\"")
                                        || xml.contains("name=\"AppTheme.Launch.Miuix\""));
                    }
                }
            }
        }
        assertEquals("@drawable/startup_background", item(style("values/styles.xml", "AppTheme.Launch"),
                "android:windowBackground"));
        assertEquals("@color/miuix_surface", item(style("values-v31/styles_startup.xml", "AppTheme.Launch"),
                "android:windowSplashScreenBackground"));
        assertEquals("@mipmap/ic_launcher", attr((Element) resource("drawable/startup_background.xml")
                .getElementsByTagName("item").item(1), "drawable"));
    }

    @Test
    public void enlargedSevenPartSplashFootprintFitsAndroids192dpSafeCircleWithinThe288dpIcon() throws Exception {
        Element splash = resource("drawable/ic_miuix_splash.xml");
        Element launcher = resource("drawable/ic_miuix_launcher_foreground.xml");
        assertEquals("vector", splash.getTagName());
        assertEquals("288dp", attr(splash, "width"));
        assertEquals("288dp", attr(splash, "height"));
        assertEquals("1024", attr(splash, "viewportWidth"));
        assertEquals("1024", attr(splash, "viewportHeight"));
        Element group = (Element) splash.getElementsByTagName("group").item(0);
        Element launcherGroup = (Element) launcher.getElementsByTagName("group").item(0);
        double scale = number(group, "scaleX");
        assertEquals(scale, number(group, "scaleY"), 0.001);
        assertTrue(scale > number(launcherGroup, "scaleX"));
        NodeList paths = splash.getElementsByTagName("path");
        NodeList launcherPaths = launcher.getElementsByTagName("path");
        assertEquals(7, paths.getLength());
        double safeRadius = 1024.0 * 192.0 / 288.0 / 2.0;
        Pattern numbers = Pattern.compile("-?\\d+(?:\\.\\d+)?");
        for (int i = 0; i < paths.getLength(); i++) {
            Element path = (Element) paths.item(i);
            Element original = (Element) launcherPaths.item(i);
            assertEquals(attr(original, "fillColor"), attr(path, "fillColor"));
            assertEquals(attr(original, "pathData"), attr(path, "pathData"));
            List<Double> coordinates = new ArrayList<>();
            Matcher matcher = numbers.matcher(attr(path, "pathData"));
            while (matcher.find()) coordinates.add(Double.parseDouble(matcher.group()));
            assertEquals(0, coordinates.size() % 2);
            for (int j = 0; j < coordinates.size(); j += 2) {
                double x = (coordinates.get(j) - number(group, "pivotX")) * scale
                        + number(group, "pivotX") + number(group, "translateX");
                double y = (coordinates.get(j + 1) - number(group, "pivotY")) * scale
                        + number(group, "pivotY") + number(group, "translateY");
                assertTrue("Splash footprint exceeds the system safe circle",
                        Math.hypot(x - 512.0, y - 512.0) <= safeRadius);
            }
        }
    }

    private static void assertWhiteStartingWindow(Element style) {
        assertEquals("false", item(style, "android:forceDarkAllowed"));
        assertEquals("@color/ic_miuix_launcher_background", item(style, "android:statusBarColor"));
        assertEquals("@color/ic_miuix_launcher_background", item(style, "android:navigationBarColor"));
        assertEquals("true", item(style, "android:windowLightStatusBar"));
        assertEquals("true", item(style, "android:windowLightNavigationBar"));
    }

    private static double number(Element element, String attribute) {
        return Double.parseDouble(attr(element, attribute));
    }

    private static double dp(String value) {
        return Double.parseDouble(value.replace("dp", ""));
    }

    private static String attr(Element element, String name) {
        return element.getAttributeNS(ANDROID, name);
    }

    private static String item(Element style, String name) {
        return named(style, "item", name).getTextContent().trim();
    }

    private static Element style(String file, String name) throws Exception {
        return named(resource(file), "style", name);
    }

    private static Element named(Element root, String tag, String name) {
        NodeList elements = root.getElementsByTagName(tag);
        for (int i = 0; i < elements.getLength(); i++) {
            Element element = (Element) elements.item(i);
            if (name.equals(element.getAttribute("name"))) return element;
        }
        throw new AssertionError("Missing " + tag + " " + name);
    }

    private static Element resource(String relative) throws Exception {
        Path path = module().resolve("src/main/res/" + relative);
        assertTrue("Missing splash resource " + relative, Files.isRegularFile(path));
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(path.toFile()).getDocumentElement();
    }

    private static Path module() {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null) {
            Path module = root.resolve("nga_phone_base_3.0");
            if (Files.isRegularFile(module.resolve("src/main/AndroidManifest.xml"))) return module;
            root = root.getParent();
        }
        throw new AssertionError("Cannot locate app module");
    }
}
