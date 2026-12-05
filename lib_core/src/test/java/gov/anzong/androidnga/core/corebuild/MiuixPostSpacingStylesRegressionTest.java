package gov.anzong.androidnga.core.corebuild;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Source guards; actual first/last text-line distances must also be measured on final read HTML. */
public class MiuixPostSpacingStylesRegressionTest {
    private String css(boolean dark) throws Exception {
        File assets = new File("src/main/assets/html");
        if (!assets.isDirectory()) assets = new File("lib_core/src/main/assets/html");
        return new String(Files.readAllBytes(new File(assets,
                dark ? "style_miuix_dark.css" : "style_miuix_light.css").toPath()), StandardCharsets.UTF_8);
    }

    private String rule(String css, String selector) {
        Matcher rule = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)}").matcher(css);
        StringBuilder declarations = new StringBuilder();
        while (rule.find()) declarations.append(rule.group(1)).append('\n');
        assertTrue("Missing selector " + selector, declarations.length() > 0);
        return declarations.toString();
    }

    private String property(String rule, String name) {
        Matcher property = Pattern.compile("(?:^|;)\\s*" + Pattern.quote(name) + "\\s*:\\s*([^;]+)").matcher(rule);
        String value = null;
        while (property.find()) value = property.group(1).trim();
        assertNotNull("Missing explicit " + name + " in " + rule, value);
        return value;
    }

    private double luminance(String color) {
        assertTrue("Use an explicit RGB surface color: " + color, color.matches("#[0-9a-fA-F]{6}"));
        double result = 0;
        double[] weights = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < weights.length; i++) {
            double channel = Integer.parseInt(color.substring(1 + i * 2, 3 + i * 2), 16) / 255.0;
            result += weights[i] * (channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4));
        }
        return result;
    }

    private void assertGrayWhiteCollapse(boolean dark) throws Exception {
        String sheet = css(dark);
        String collapse = rule(sheet, "button.collapse-show");
        assertEquals("Ordinary post content uses the light-gray surface, never a black button",
                "#F0F0F0", property(collapse, "background-color"));
        assertEquals("White/gray surfaces keep a readable dark label", "#333333", property(collapse, "color"));
        assertEquals("Gray quote cards invert to white controls", "#FFFFFF",
                property(rule(sheet, "div.quote button.collapse-show"), "background-color"));
        assertEquals("Comment cards use the same white control surface", "#FFFFFF",
                property(rule(sheet, ".comment-card button.collapse-show"), "background-color"));
        double foreground = luminance(property(collapse, "color"));
        for (String surface : new String[]{"#F0F0F0", "#FFFFFF"}) {
            double background = luminance(surface);
            assertTrue("Gray/white collapse label must retain at least 4.5:1 contrast",
                    (background + 0.05) / (foreground + 0.05) >= 4.5);
        }
    }

    // Retired the dark-fill/light-label assumption: the user means gray/white surface exchange.
    @Test public void lightCollapseExchangesGrayAndWhiteSurfacesWithoutBlackFill() throws Exception {
        assertGrayWhiteCollapse(false);
    }

    @Test public void darkCollapseKeepsGrayWhiteControlSurfacesAndReadableLabels() throws Exception {
        assertGrayWhiteCollapse(true);
    }

    @Test public void inverseCollapseDoesNotRecolorAttachmentButtons() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            String attach = rule(css(dark), "button.attach-show");
            assertEquals(dark ? "#3A3A3A" : "#FFFFFF", property(attach, "background-color"));
            assertEquals(dark ? "#277AF7" : "#3482FF", property(attach, "color"));
        }
    }

    @Test public void onlyRendererMarkedMetadataQuotesLoseTheirProseMargin() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            String sheet = css(dark);
            assertEquals("0 0 8px", property(rule(sheet, ".post-meta"), "margin"));
            assertEquals("0", property(rule(sheet, "div.quote.post-meta-only > .post-meta"), "margin-bottom"));
            assertFalse("Element-only-child still matches metadata followed by bare prose", sheet.contains(".post-meta:only-child"));
            assertEquals("6px", property(rule(sheet, ".comment-meta"), "margin-bottom"));
        }
    }

    @Test public void authorTimeGapAndMetadataLeadingAreCompactWithoutNegativeMargins() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            String header = rule(css(dark), ".comment-meta");
            String rowGap = property(header, "gap").split("\\s+")[0];
            assertTrue(rowGap, rowGap.endsWith("px"));
            assertTrue("Author/time grid gap must be at most 2px: " + rowGap,
                    Double.parseDouble(rowGap.substring(0, rowGap.length() - 2)) <= 2);
            assertTrue("Metadata line-height must not add 50% leading to both author and time rows",
                    Double.parseDouble(property(header, "line-height")) <= 1.3);
            assertFalse("Do not cover structural line boxes with negative margins", header.contains("margin: -"));
        }
    }
}