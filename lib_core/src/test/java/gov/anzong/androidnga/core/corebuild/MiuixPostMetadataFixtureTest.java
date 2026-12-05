package gov.anzong.androidnga.core.corebuild;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import gov.anzong.androidnga.core.HtmlStyleSheets;
import gov.anzong.androidnga.core.data.AttachmentData;
import gov.anzong.androidnga.core.data.CommentData;
import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;

/** Offline evidence export. Body HTML comes entirely from production decoders/builders, not a hand-built facsimile. */
public class MiuixPostMetadataFixtureTest {
    private static final String SOURCE = "正文中的 Post by / Reply to / [Topic] 保持原样。\n"
            + "[quote][pid=50120,100001,7]Reply[/pid] [b]Post by [uid=42]我自横刀[/uid] (2022-09-24 17:19):[/b]"
            + "这是一段引用正文，元信息与正文分开。\n"
            + "[quote][b]postby [uid=-42]匿名用户[/uid] (2022-09-24 18:00):[/b]嵌套引用仍有层次。[/quote][/quote]\n"
            + "[b]Reply to [tid=100001]Topic[/tid] Post by [名字很长而且带 空格 $1 \\ 的不可点击用户名] (2022-09-28 01:31)[/b]回复正文。\n"
            + "[collapse=折叠正文]内容展示动作不变。\n[collapse=内层折叠]嵌套内容[/collapse][/collapse]";
    private static final String PLAIN = "[b]Reply to [Topic] Post by [我自横刀] (2022-09-24 17:19)[/b]"
            + "无真实目标的主题和名字不会伪造链接。\n"
            + "[quote][b]回复 [主题] 发表者 [中文名字] (2022-09-28 01:31)[/b]已中文元信息兼容。[/quote]";
    private static final String NESTED = "[quote][b]Post by [uid=42]第一层[/uid] (2022-09-24 17:19):[/b]第一层正文\n"
            + "[quote][pid=50121,100001,7]Reply[/pid] [b]Post by [uid=-42]匿名[/uid] (2022-09-24 18:00):[/b]第二层正文\n"
            + "[quote][b]Post by [uid=0]无用户资料的很长很长很长很长很长很长用户名[/uid] (2022-09-24 18:30):[/b]第三层正文[/quote][/quote][/quote]"
            + "[collapse=外层内容]外层正文[collapse=内层内容]内层正文[/collapse]外层尾部[/collapse]";

    private File root() throws Exception {
        File root = new File(".").getCanonicalFile();
        while (root != null && !new File(root, "lib_core/src/main/assets/html").isDirectory()) root = root.getParentFile();
        assertNotNull("Cannot locate repository assets", root);
        return root;
    }

    private String asset(File root, String name) throws Exception {
        return new String(Files.readAllBytes(new File(root, "lib_core/src/main/assets/html/" + name).toPath()), StandardCharsets.UTF_8);
    }

    private HtmlData data(String source, boolean miuix, boolean dark, boolean extras) {
        HtmlData data = HtmlData.create(source, "https://forum.example/");
        data.setMiuixStyle(miuix);
        data.setDarkMode(dark);
        data.setAttachmentsPrefix("https://fixture.invalid/attachments");
        if (extras) {
            CommentData first = new CommentData();
            first.setAuthor("菲律宾家政服务员");
            first.setPostTime("2022-09-28 01:31");
            first.setContent(PLAIN + "\n贴条支持简短正文和嵌套引用。");
            CommentData second = new CommentData();
            second.setAuthor("很长的用户名 $1 \\ & <需要安全转义>");
            second.setPostTime("2026-12-05 12:00");
            second.setContent("第二条贴条\n[collapse]贴条中的折叠内容[/collapse]");
            data.setCommentList(Arrays.asList(first, second));
            AttachmentData attachment = new AttachmentData();
            attachment.setAttachUrl("offline-avatar.png");
            attachment.setThumb("0");
            data.setAttachmentList(Collections.singletonList(attachment));
        }
        return data;
    }

    private String productionBody(File root, HtmlData data) throws Exception {
        Field template = HtmlCommentBuilder.class.getDeclaredField("sFormattedHtml");
        template.setAccessible(true);
        Object previous = template.get(null);
        try {
            // Only replace Android AssetManager access with the real asset file, never its row/header implementation.
            template.set(null, asset(root, "html_comment_template.html"));
            List<String> images = new ArrayList<>();
            return ForumDecoder.decode(data.getRawData(), data, images)
                    + new HtmlCommentBuilder().build(data)
                    + new HtmlAttachmentBuilder().build(data, images);
        } finally {
            template.set(null, previous);
        }
    }

    private void export(File root, String name, HtmlData data) throws Exception {
        String source = data.getRawData();
        String body = productionBody(root, data);
        assertEquals(source, data.getRawData());
        if (name.startsWith("miuix-author-token-")) {
            // This regression intentionally contains literal private-use nickname text.
            assertTrue(body.contains("uid=42'>\uE000miuix-metadata:1\uE001 $1 \\\\</a>"));
            assertEquals(2, body.split("class='post-meta'", -1).length - 1);
        } else {
            assertFalse(body.contains("\uE000"));
            assertFalse(body.contains("\uE001"));
        }
        assertTrue(body.contains("点击显示内容"));
        if (data.isMiuixStyle()) {
            assertTrue(body.contains("post-meta-label"));
            assertTrue(body.contains("attach-show collapse-show"));
        } else {
            assertFalse(body.contains("post-meta-label"));
            assertFalse(body.contains("collapse-show"));
        }
        Path evidence = new File(root, ".hermes/evidence/miuix-post-metadata").toPath();
        Files.createDirectories(evidence);
        String theme = HtmlStyleSheets.select(data.isDarkMode(), data.isMiuixStyle());
        // Exact production body, template and style choice remain available for independent comparison.
        Files.write(evidence.resolve(name + ".body.html"), body.getBytes(StandardCharsets.UTF_8));
        String androidHtml = String.format(asset(root, "html_template.html"), theme, body);
        Files.write(evidence.resolve(name + ".android.html"), androidHtml.getBytes(StandardCharsets.UTF_8));
        String offline = androidHtml
                .replace("<meta charset=\"utf-8 \">", "<meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .replace("<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>",
                        "<script type=\"text/javascript\">" + asset(root, "script.js") + "</script>")
                .replace("<link rel='stylesheet' type='text/css' href='file:///android_asset/html/style.css'/>",
                        "<style>" + asset(root, "style.css") + "</style>")
                .replace("<link rel='stylesheet' type='text/css' href='file:///android_asset/html/" + theme + "'/>",
                        "<style>" + asset(root, theme) + "</style>"
                                + "<style>html{background:" + (data.isDarkMode() ? "#1A1A1A" : "#FFFFFF")
                                + ";}body{margin:12px;}</style>")
                .replace(" onload='javascript:modifyEmotionSize()'", "")
                .replace("file:///android_asset/default_avatar.png", "offline-avatar.png")
                .replace("https://fixture.invalid/attachments/offline-avatar.png", "offline-avatar.png");
        // Only host packaging differs: inline actual assets, transparent-WebView backdrop, local avatar, no native-only onload.
        Files.write(evidence.resolve(name + ".html"), offline.getBytes(StandardCharsets.UTF_8));
        assertFalse(offline.contains("file:///android_asset"));
        assertTrue(offline.contains("function toggleCollapse"));
    }

    @Test public void exportProductionLightAndDarkFixturesWithCommentsAttachmentAndCollapse() throws Exception {
        File root = root();
        export(root, "miuix-light", data(SOURCE, true, false, true));
        export(root, "miuix-dark", data(SOURCE, true, true, true));
        Path avatar = new File(root, "nga_phone_base_3.0/src/main/assets/default_avatar.png").toPath();
        assertTrue("Production default avatar is required", Files.isRegularFile(avatar));
        Files.copy(avatar, new File(root, ".hermes/evidence/miuix-post-metadata/offline-avatar.png").toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    @Test public void exportProductionPlainAndNestedFixturesForBothThemes() throws Exception {
        File root = root();
        export(root, "miuix-plain-light", data(PLAIN + "[collapse]普通折叠[/collapse]", true, false, false));
        export(root, "miuix-plain-dark", data(PLAIN + "[collapse]普通折叠[/collapse]", true, true, false));
        export(root, "miuix-nested-light", data(NESTED, true, false, false));
        export(root, "miuix-nested-dark", data(NESTED, true, true, false));
    }

    @Test public void exportReviewedNicknameBoundaryFixtures() throws Exception {
        File root = root();
        String literalName = "[quote][url=javascript:alert(1)]x[/url][s:1][/quote]";
        String literal = "[quote][b]Post by [uid=42]" + literalName
                + "[/uid] (2022-09-24 17:19):[/b]安全正文[/quote][collapse=字面昵称]普通内容[/collapse]";
        StringBuilder entities = new StringBuilder();
        for (String name : Arrays.asList("Alice & Bob", "Alice &amp; Bob", "Alice &#38; Bob", "Alice &amp;amp; Bob")) {
            entities.append("[quote][b]Post by ").append(name)
                    .append(" (2022-09-24 17:19):[/b]实体正文[/quote]");
        }
        entities.append("[collapse=实体昵称]普通内容[/collapse]");
        for (boolean dark : new boolean[]{false, true}) {
            String mode = dark ? "dark" : "light";
            HtmlData opaque = data(literal, true, dark, false);
            String body = productionBody(root, opaque);
            assertFalse(body.contains("<img"));
            assertFalse(body.contains("href='javascript:"));
            assertTrue(body.contains("class='post-meta-author'"));
            export(root, "miuix-author-literal-" + mode, opaque);
            export(root, "miuix-author-entity-" + mode, data(entities.toString(), true, dark, false));
            String tokenSource = "[quote][b]Post by [uid=42]&#xE000;miuix-metadata:1&#xE001; $1 \\\\[/uid] "
                    + "(2022-09-24 17:19):[/b]首正文[/quote]"
                    + "[quote][b]Post by [uid=43]Bob[/uid] (2022-09-24 17:19):[/b]次正文[/quote]"
                    + "[collapse=令牌文本]普通内容[/collapse]";
            export(root, "miuix-author-token-" + mode, data(tokenSource, true, dark, false));
        }
    }

    @Test public void exportClassicReferenceFixturesUsingTheSameProductionSource() throws Exception {
        File root = root();
        export(root, "classic-light", data(SOURCE, false, false, true));
        export(root, "classic-dark", data(SOURCE, false, true, true));
    }
}
