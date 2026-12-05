package gov.anzong.androidnga.core.corebuild;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MiuixPostMetadataStylesTest {
    private String css(String name) throws Exception {
        File assets = new File("src/main/assets/html");
        if (!assets.isDirectory()) assets = new File("lib_core/src/main/assets/html");
        return new String(Files.readAllBytes(new File(assets, name).toPath()), StandardCharsets.UTF_8);
    }

    private String rule(String css, String selector) {
        Matcher match = Pattern.compile(Pattern.quote(selector) + "\\s*\\{([^}]*)}").matcher(css);
        assertTrue("Missing rule " + selector, match.find());
        return match.group(1);
    }

    @Test public void miuixCardsAndMetadataHaveWrappingCompactHierarchyAndNoTableBorder() throws Exception {
        for (String name : new String[]{"style_miuix_light.css", "style_miuix_dark.css"}) {
            String sheet = css(name);
            assertTrue(name, rule(sheet, ".comment-card").contains("border-radius: 16px"));
            assertTrue(name, rule(sheet, ".comment-card").contains("border: none"));
            assertTrue(name, rule(sheet, ".post-meta").contains("flex-wrap: wrap"));
            assertTrue(name, rule(sheet, ".post-meta").contains("gap:"));
            assertTrue(name, rule(sheet, ".comment-meta").contains("display: grid"));
            assertTrue(name, rule(sheet, ".comment-meta").contains("grid-template-columns: 32px minmax(0, 1fr)"));
            assertTrue(name, rule(sheet, ".comment-meta .post-meta-time").contains("grid-column: 2"));
            assertTrue(name, rule(sheet, ".comment-avatar").contains("grid-row: 1 / span 2"));
            assertTrue(name, rule(sheet, "div.quote + div.quote").contains("margin-top: 8px"));
            assertTrue(name, rule(sheet, ".post-meta-author").contains("overflow-wrap: anywhere"));
            assertTrue(name, rule(sheet, ".post-meta-time").contains("font-weight: normal"));
            assertTrue(name, rule(sheet, ".post-meta-label").contains("border-radius: 6px"));
        }
    }

    @Test public void grayOrWhiteLabelsUseBlackTextAndOnlyActualAnchorsUseBlueInBothThemes() throws Exception {
        for (String name : new String[]{"style_miuix_light.css", "style_miuix_dark.css"}) {
            String sheet = css(name);
            String label = rule(sheet, ".post-meta-label");
            assertTrue(name, label.contains("color: #000000"));
            assertTrue(name, label.contains("background-color: #E3E3E3"));
            assertTrue(name, rule(sheet, "div.quote .post-meta-label").contains("background-color: #FFFFFF"));
            assertTrue(name, rule(sheet, ".comment-card .post-meta-label").contains("background-color: #FFFFFF"));
            assertTrue(name, rule(sheet, "a.post-meta-label").contains("color: #0962D9"));
            assertTrue(name, rule(sheet, "a.post-meta-author").contains(name.contains("dark") ? "color: #86B8FF" : "color: #0962D9"));
        }
    }

    @Test public void collapseContentUsesMiuixSurfaceAndTheSharedAttachmentButtonRule() throws Exception {
        for (String name : new String[]{"style_miuix_light.css", "style_miuix_dark.css"}) {
            String sheet = css(name);
            String content = rule(sheet, "div.collapse");
            assertTrue(name, content.contains("border: none"));
            assertTrue(name, content.contains("border-radius: 12px"));
            assertTrue(name, rule(sheet, "button.collapse-show").contains("max-width: 100%"));
            assertTrue(name, rule(sheet, "button.attach-show").contains("border-radius: 12px"));
            assertTrue(name, rule(sheet, "button.attach-show").contains("padding: 8px 14px 8px 38px"));
        }
    }

    @Test public void newSelectorsStayOutOfClassicStylesheets() throws Exception {
        for (String name : new String[]{"style.css", "style_light.css", "style_dark.css"}) {
            String sheet = css(name);
            assertFalse(name, sheet.contains("post-meta"));
            assertFalse(name, sheet.contains("comment-card"));
        }
    }
}
