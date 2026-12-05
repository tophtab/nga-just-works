package gov.anzong.androidnga.core.corebuild;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import gov.anzong.androidnga.core.data.CommentData;
import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;

/**
 * Production-path spacing regressions. A complete recognized attribution is already a block:
 * its contiguous bare-BR prefix before the first body token is presentation-only, including a
 * leading metadata-only quote's closing boundary. Once prose or body markup starts, paragraph
 * breaks are content and must survive unchanged. Nested quotes inside prose are not leading
 * attributions. The editable source and classic renderer remain unchanged.
 * Pixel/line-box upper bounds are checked against the exported fixtures in an offline browser.
 */
public class MiuixPostSpacingRegressionTest {
    private static final String HOST = "https://forum.example/";
    private static final String AUTHOR = "Post by [uid=42]我自横刀[/uid] (2022-09-24 17:19)";
    private static final String QUOTE_HEADER = "[quote][b]" + AUTHOR + ":[/b]";
    private static final String TOPIC_HEADER = "[b]Reply to [tid=100001]Topic[/tid] " + AUTHOR + "[/b]";
    private static final String PID_HEADER = "[b]Reply to [pid=50120,100001,7]Reply[/pid] " + AUTHOR + "[/b]";
    private static final String BODY = "正文第一段<br/><br/>正文第二段<br/><br/><br/>正文第四行";
    private static final String[] STRUCTURAL_BREAK_RUNS = {
            "<br/><br/>", "<br/><br/><br/>", "<BR /><br><br />"
    };

    private String decode(String source, boolean miuix) {
        HtmlData data = HtmlData.create(source, HOST);
        data.setMiuixStyle(miuix);
        data.setAttachmentsPrefix("https://fixture.invalid/attachments");
        String output = ForumDecoder.decode(source, data);
        assertEquals("Rendering must not modify the editable source", source, data.getRawData());
        return output;
    }

    private String comment(String source, boolean miuix) throws Exception {
        CommentData comment = new CommentData();
        comment.setAuthor("菲律宾家政服务员");
        comment.setPostTime("2022-09-28 01:31");
        comment.setContent(source);
        HtmlData data = HtmlData.create("parent", HOST);
        data.setMiuixStyle(miuix);
        data.setAttachmentsPrefix("https://fixture.invalid/attachments");
        data.setCommentList(Collections.singletonList(comment));
        File root = new File(".").getCanonicalFile();
        while (root != null && !new File(root, "lib_core/src/main/assets/html").isDirectory()) root = root.getParentFile();
        assertNotNull("Cannot locate production comment template", root);
        Field template = HtmlCommentBuilder.class.getDeclaredField("sFormattedHtml");
        template.setAccessible(true);
        Object previous = template.get(null);
        try {
            // Replace only Android's asset lookup, never the production row/header implementation.
            template.set(null, new String(Files.readAllBytes(new File(root,
                    "lib_core/src/main/assets/html/html_comment_template.html").toPath()), StandardCharsets.UTF_8));
            String output = new HtmlCommentBuilder().build(data).toString();
            assertEquals(source, comment.getContent());
            assertEquals("parent", data.getRawData());
            return output;
        } finally {
            template.set(null, previous);
        }
    }

    @Test public void quotedMetadataConsumesOneStructuralHeaderBreakNotAnotherBodyLine() {
        String compact = decode(QUOTE_HEADER + BODY + "[/quote]", true);
        for (String separator : new String[]{"<br/>", "<br>", "<BR />"}) {
            assertEquals("Structural separator " + separator, compact,
                    decode(QUOTE_HEADER + separator + BODY + "[/quote]", true));
        }
    }

    @Test public void metadataOnlyReplyQuoteConsumesOneStructuralHeaderBreak() {
        String compact = decode(TOPIC_HEADER + BODY, true);
        assertTrue(compact, compact.contains("</span></div></div>正文第一段"));
        for (String separator : new String[]{"<br/>", "<br>", "<BR />"}) {
            assertEquals("Reply header separator " + separator, compact,
                    decode(TOPIC_HEADER + separator + BODY, true));
        }
    }

    @Test public void recognizedHeaderConsumesDoubleAndTripleStructuralBreaksBeforeFirstBodyToken() {
        // Supersedes extraBlankLineAfterRecognizedHeaderIsBodyContent: that old interpretation
        // intentionally retained the exact empty line reported again by the user.
        for (String breaks : STRUCTURAL_BREAK_RUNS) {
            assertEquals("Quote must start its first body line without a structural blank: " + breaks,
                    decode(QUOTE_HEADER + BODY + "[/quote]", true),
                    decode(QUOTE_HEADER + breaks + BODY + "[/quote]", true));
            assertEquals("Reply attribution must not add a body line: " + breaks,
                    decode(TOPIC_HEADER + BODY, true), decode(TOPIC_HEADER + breaks + BODY, true));
        }
    }

    @Test public void quoteOnlyMetadataDoesNotInventAnEmptyBodyOrBreak() {
        String html = decode(QUOTE_HEADER + "[/quote]", true);
        assertTrue(html, html.matches("(?s)<div class='quote(?: [^']+)?'[^>]*><div class='post-meta(?: [^']+)?'[^>]*>.*"));
        assertTrue(html, html.endsWith("</span></div></div>"));
        assertFalse(html, html.contains("<br"));
        Matcher blocks = Pattern.compile("class='post-meta(?: [^']+)?'").matcher(html);
        int count = 0;
        while (blocks.find()) count++;
        assertEquals(html, 1, count);
    }

    @Test public void strippedPidHeaderInMiuixCommentDoesNotLeaveALeadingEmptyLine() throws Exception {
        String compact = comment(BODY, true);
        for (String separator : new String[]{"<br/>", "<br>", "<BR />"}) {
            assertEquals("Stripped comment separator " + separator, compact,
                    comment(PID_HEADER + separator + BODY, true));
        }
    }

    @Test public void structuralSeparatorKeepsSourceWhitespaceAtAllThreeHeaderBoundaries() throws Exception {
        String whitespace = "\n \t\r\n";
        for (String separator : new String[]{"<br/>", "<br>", "<BR />"}) {
            assertEquals(decode(QUOTE_HEADER + whitespace + BODY + "[/quote]", true),
                    decode(QUOTE_HEADER + whitespace + separator + BODY + "[/quote]", true));
            assertEquals(decode(TOPIC_HEADER + whitespace + BODY, true),
                    decode(TOPIC_HEADER + whitespace + separator + BODY, true));
            assertEquals(comment(whitespace + BODY, true),
                    comment(PID_HEADER + whitespace + separator + BODY, true));
        }
    }

    @Test public void strippedPidHeaderConsumesDoubleAndTripleStructuralBreaksBeforeFirstBodyToken() throws Exception {
        // Supersedes strippedPidHeaderPreservesEveryExtraBodyBreak. Leading BRs without a
        // recognized header are still protected by plainBodyAndUnrecognizedQuoteBreaksAreNotGloballyTrimmed.
        for (String breaks : STRUCTURAL_BREAK_RUNS) {
            assertEquals("Avatar/name must not be followed by an empty structural body line: " + breaks,
                    comment(BODY, true), comment(PID_HEADER + breaks + BODY, true));
        }
    }

    @Test public void structuralBreakRunKeepsEveryAsciiWhitespaceCharacter() throws Exception {
        String run = "\n<br/>\t<BR />\r<br>\f ";
        String whitespace = "\n\t\r\f ";
        assertEquals(decode(QUOTE_HEADER + whitespace + BODY + "[/quote]", true),
                decode(QUOTE_HEADER + run + BODY + "[/quote]", true));
        assertEquals(decode(TOPIC_HEADER + whitespace + BODY, true),
                decode(TOPIC_HEADER + run + BODY, true));
        assertEquals(comment(whitespace + BODY, true), comment(PID_HEADER + run + BODY, true));
    }

    @Test public void leadingMetadataOnlyQuoteCloseConsumesStructuralBreakRunBeforeFirstBodyToken() {
        String compact = decode(QUOTE_HEADER + "[/quote]" + BODY, true);
        assertTrue(compact, compact.endsWith("</span></div></div>" + BODY));
        for (String breaks : STRUCTURAL_BREAK_RUNS) {
            assertEquals("Inside and outside a leading attribution-only quote: " + breaks, compact,
                    decode(QUOTE_HEADER + breaks + "[/quote]" + breaks + BODY, true));
            assertEquals("The closing boundary is independent of the header separator: " + breaks, compact,
                    decode(QUOTE_HEADER + "[/quote]" + breaks + BODY, true));
        }
    }

    @Test public void recognizedStructuralBreakRunStopsAtAttributedBreakOrFirstBodyMarkup() throws Exception {
        for (String barrier : new String[]{"正文", "&nbsp;", "&#160;", "<span></span>",
                "<!--body-->", "&lt;br/&gt;", "<br class='body-break'/>", "<br data-body='1'>"}) {
            String body = barrier + "<br/><br/>" + BODY;
            assertEquals(decode(TOPIC_HEADER + body, true),
                    decode(TOPIC_HEADER + "<br/><br/><br/>" + body, true));
            assertEquals(decode(QUOTE_HEADER + body + "[/quote]", true),
                    decode(QUOTE_HEADER + "<br/><br/><br/>" + body + "[/quote]", true));
            assertEquals(comment(body, true), comment(PID_HEADER + "<br/><br/><br/>" + body, true));
            assertEquals(decode(QUOTE_HEADER + "[/quote]" + body, true),
                    decode(QUOTE_HEADER + "[/quote]<br/><br/><br/>" + body, true));
        }
    }

    @Test public void numericPidWithoutCompleteMetadataIsNotStrippedInMiuixComments() throws Exception {
        for (String header : new String[]{PID_HEADER.replace("2022-09-24 17:19", "not-a-date"),
                PID_HEADER.replace("Post by", "Not an attribution"), PID_HEADER.replace("[uid=42]", "[uid=bad]")}) {
            String source = header + "<br/><br/><br/>" + BODY;
            String html = comment(source, true);
            assertTrue("A numeric PID alone is not a recognized metadata header: " + html,
                    html.contains("<div class='comment-content'>" + decode(source, true) + "</div>"));
        }
    }

    @Test public void structuralBreakIsNotSearchedThroughProseOrBodyMarkup() {
        for (String barrier : new String[]{"正文", "&nbsp;", "&#160;", "<span></span>",
                "<!--body-->", "&lt;br/&gt;"}) {
            String body = barrier + "<br/>" + BODY;
            assertTrue(body, decode(TOPIC_HEADER + body, true).endsWith("</span></div></div>" + body));
            assertTrue(body, decode(QUOTE_HEADER + body + "[/quote]", true)
                    .endsWith("</span></div>" + body + "</div>"));
        }
        for (String bodyBreak : new String[]{"<br class='body-break'/>", "<br data-body='1'>",
                "<br/ >", "<bravo/>"}) {
            assertTrue(bodyBreak, decode(TOPIC_HEADER + bodyBreak + BODY, true)
                    .endsWith("</span></div></div>" + bodyBreak + BODY));
        }
    }

    @Test public void metadataOnlyMarkerComesFromTheRendererNotElementOnlyChild() {
        String marker = "<div class='quote post-meta-only' >";
        for (String source : new String[]{QUOTE_HEADER + "[/quote]", QUOTE_HEADER + "<br/>[/quote]",
                QUOTE_HEADER + "\n<BR />\t[/quote]", QUOTE_HEADER + "<br/><br/>[/quote]",
                QUOTE_HEADER + "<br/><br/><br/>[/quote]", TOPIC_HEADER + BODY}) {
            assertTrue(source, decode(source, true).startsWith(marker + "<div class='post-meta'>"));
        }
        for (String body : new String[]{BODY, "<br class='body-break'/>", "&nbsp;", "&#160;", "<span></span>", "<!--body-->"}) {
            String html = decode(QUOTE_HEADER + "<br/>" + body + "[/quote]", true);
            assertFalse(html, html.contains(marker));
            assertTrue(html, html.endsWith("</span></div>" + body + "</div>"));
        }
    }

    @Test public void nestedMetadataOnlyQuoteDoesNotCompactOuterProseOrLaterParagraphs() {
        String html = decode("[quote]外层<br/><br/>" + QUOTE_HEADER
                + "<br/>[/quote]<br/><br/>尾段[/quote]", true);
        assertTrue(html, html.startsWith("<div class='quote' >外层<br/><br/><div class='quote post-meta-only' >"));
        assertTrue(html, html.endsWith("</span></div></div><br/><br/>尾段</div>"));
        assertEquals(html, 1, html.split("class='quote post-meta-only'", -1).length - 1);
    }

    @Test public void failedMetadataAndPidMatchesNeverConsumeTheirBodySeparator() throws Exception {
        for (String source : new String[]{
                "[quote][b]Post by [uid=bad]Alice[/uid] (2022-09-24 17:19):[/b]<br/>" + BODY + "[/quote]",
                "[b]Reply to [pid=bad,100001,7]Reply[/pid] " + AUTHOR + "[/b]<br/>" + BODY,
                "[quote][b]Post by Alice (not-a-date)[/b]<br/>" + BODY + "[/quote]"}) {
            String html = decode(source, true);
            assertEquals(source, decode(source, false), html);
            assertFalse(html, html.contains("class='quote post-meta-only'"));
            assertTrue(html, html.contains("<br/>" + BODY));
        }
        String malformedPid = PID_HEADER.replace("50120", "bad");
        assertTrue(comment(malformedPid + "<br/>" + BODY, true)
                .contains("<br/>" + BODY + "</div></div>"));
    }

    @Test public void topicHeaderInCommentUsesTheSameProductionMetadataBoundary() throws Exception {
        String html = comment(TOPIC_HEADER + "<br/>" + BODY, true);
        assertTrue(html, Pattern.compile("<div class='comment-content'><div class='quote(?: [^']+)?'[^>]*><div class='post-meta(?: [^']+)?'[^>]*>")
                .matcher(html).find());
        assertTrue(html, html.contains("</span></div></div>" + BODY + "</div></div>"));
    }

    @Test public void rawLfIsWhitespaceNotAnHtmlBreakAndWrappedHeaderStillDecodes() {
        String plain = decode(TOPIC_HEADER + BODY, true);
        assertEquals(plain.replace("</div></div>正文", "</div></div>\n正文"),
                decode(TOPIC_HEADER + "\n" + BODY, true));
        String wrapped = "[quote][b]Post by [uid=42]我自横刀[/uid]\n(2022-09-24 17:19):[/b]" + BODY + "[/quote]";
        assertEquals(decode(QUOTE_HEADER + BODY + "[/quote]", true), decode(wrapped, true));
    }

    @Test public void plainBodyAndUnrecognizedQuoteBreaksAreNotGloballyTrimmed() throws Exception {
        for (String source : new String[]{BODY, "<br/>" + BODY, "<br/><br/>" + BODY, "<br/><br/><br/>" + BODY,
                "[quote][b]这不是完整元信息[/b]<br/>" + BODY + "[/quote]",
                "[quote][b]这不是完整元信息[/b]<br/><br/><br/>" + BODY + "[/quote]",
                "[quote][b]Post by Alice (not-a-date)[/b]<br/>" + BODY + "[/quote]",
                "[quote][b]Post by Alice (not-a-date)[/b]<br/><br/><br/>" + BODY + "[/quote]"}) {
            assertEquals(source, decode(source, false), decode(source, true));
        }
        String html = comment("<br/>" + BODY, true);
        assertTrue(html, html.contains("<div class='comment-content'><br/>" + BODY + "</div>"));
        assertTrue(decode(QUOTE_HEADER + BODY + "[/quote]", true).contains(BODY));
    }

    @Test public void classicHeadersAndCommentSeparatorsRemainByteForByteCompatible() throws Exception {
        for (String breaks : new String[]{"<br/>", "<br/><br/>", "<br/><br/><br/>"}) {
            String reply = decode(TOPIC_HEADER + breaks + BODY, false);
            assertTrue(reply, reply.contains(")</b>" + breaks + BODY));
            assertFalse(reply, reply.contains("post-meta"));
            String quoted = decode(QUOTE_HEADER + breaks + BODY + "[/quote]", false);
            assertTrue(quoted, quoted.endsWith("):</b>" + breaks + BODY + "</div>"));
            String row = comment(PID_HEADER + breaks + BODY, false);
            assertTrue(row, row.contains("</span>" + breaks + BODY + "</td>"));
            assertFalse(row, row.contains("comment-card"));
        }
    }
}