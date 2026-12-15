package sp.phone.mvp.model.thread;

import static org.junit.Assert.*;

import org.junit.Test;

import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumDecoder;
import sp.phone.http.bean.ThreadRowInfo;

/** Synthetic format fixtures: no tid 48095149 capture or invented floor data. */
public class ArticleQuoteBodyRoundTripTest {
    private static ThreadRowInfo row(String source) {
        ThreadRowInfo row = new ThreadRowInfo();
        row.setTid(100001);
        row.setPid(50173);
        row.setLou(173);
        row.setAuthorid(42);
        row.setAuthor("Alice");
        row.setPostdate("2022-09-24 17:19");
        row.setContent(source);
        return row;
    }

    private static String decode(String source, boolean miuix) {
        HtmlData data = HtmlData.create(source, "https://forum.example/");
        data.setMiuixStyle(miuix);
        String html = ForumDecoder.decode(source, data);
        assertEquals(source, data.getRawData());
        return html;
    }

    private static void visible(String html, String... bodies) {
        String text = html.replaceAll("<[^>]*>", "");
        for (String body : bodies) assertTrue(html, text.contains(body));
    }

    @Test public void quotedPidOnlyBodyAndItsFollowingTripletKeepVisibleProse() {
        String source = "[pid=11]Reply[/pid]直接父楼正文[pid=12,100001,1]Reply[/pid]引用后正文";
        ThreadRowInfo row = row(source);
        String prefix = ArticleQuote.replyPrefix(row);
        assertTrue(prefix, prefix.contains(source));
        for (boolean miuix : new boolean[]{false, true}) visible(decode(prefix, miuix), "直接父楼正文", "引用后正文");
        assertEquals(source, row.getContent());
    }

    @Test public void headerOnlyParentWithActualFollowingBodyIsNotReducedToAttribution() {
        String header = "[b]Reply to [pid=11]Reply[/pid] Post by [uid=9]Bob[/uid] (2022-09-24 16:00)[/b]";
        for (String source : new String[]{header + "\n直接父楼正文\n后续正文",
                header.replace("[b]", "<B>").replace("[/b]", "</B>") + "<BR/><br/>直接父楼正文<br/><br/>后续正文"}) {
            ThreadRowInfo row = row(source);
            String prefix = ArticleQuote.replyPrefix(row);
            assertTrue(prefix, prefix.contains(header));
            assertTrue(prefix, prefix.contains("直接父楼正文"));
            assertTrue(prefix, prefix.contains("后续正文"));
            for (boolean miuix : new boolean[]{false, true}) visible(decode(prefix, miuix), "直接父楼正文", "后续正文");
            assertEquals(source, row.getContent());
        }
    }

    @Test public void bareReplyToHeadersKeepTheActualBodyForAllNumericTargetDialects() {
        for (String target : new String[]{"[pid=11]Reply[/pid]", "[pid=11,100001,1]Reply[/pid]", "[tid=100001]Topic[/tid]"}) {
            String header = "[b]Reply to " + target + "[/b]";
            for (String source : new String[]{header + "<br/>有效父楼正文<br/><br/>父楼尾段",
                    header.replace("[b]", "<B>").replace("[/b]", "</B>") + "<br/>有效父楼正文<br/><br/>父楼尾段"}) {
                ThreadRowInfo row = row(source);
                String prefix = ArticleQuote.replyPrefix(row);
                assertTrue(prefix, prefix.contains(header));
                assertTrue(prefix, prefix.contains("\n有效父楼正文\n\n父楼尾段"));
                for (boolean miuix : new boolean[]{false, true}) visible(decode(prefix, miuix), "有效父楼正文", "父楼尾段");
                assertEquals(source, row.getContent());
            }
        }
    }

    @Test public void nestedAndInterleavedQuotesRetainEveryParentBody() {
        String source = "[quote]起始引用[quote]更早正文[/quote]起始尾段[/quote]父楼中段"
                + "[quote]并列引用[/quote][b]" + "长格式直接父楼内容🙂".repeat(80) + "[/b]父楼尾段";
        ThreadRowInfo row = row(source);
        for (int depth = 0; depth < 4; depth++) {
            String prefix = ArticleQuote.replyPrefix(row);
            assertTrue(prefix, prefix.contains(row.getContent()));
            for (boolean miuix : new boolean[]{false, true}) {
                visible(decode(prefix, miuix), "起始引用", "更早正文", "起始尾段", "父楼中段", "并列引用",
                        "长格式直接父楼内容🙂".repeat(80), "父楼尾段");
            }
            row.setContent(prefix + "新增直接父楼正文");
            row.setPid(row.getPid() + 1);
            row.setLou(row.getLou() + 1);
        }
    }

    @Test public void linksAndHtmlEntitiesAreRealSourceNotMissingBody() {
        for (String source : new String[]{"https://example.invalid/path", "[url]https://example.invalid/path[/url]",
                "[url=https://example.invalid/path]链接正文[/url]", "[tid=100001]Topic[/tid]", "[pid=11]Reply[/pid]",
                "&lt;正文&gt; &amp;lt;字面实体&amp;gt; &amp;amp; &#91;quote&#93;"}) {
            ThreadRowInfo row = row(source);
            assertTrue(ArticleRowPresentation.canReply(row));
            String prefix = ArticleQuote.replyPrefix(row);
            assertTrue(prefix, prefix.contains(source));
            assertEquals(source, row.getContent());
            for (boolean miuix : new boolean[]{false, true}) {
                String html = decode(prefix, miuix);
                if (source.contains("字面实体")) assertTrue(html, html.contains(source));
                if (source.contains("链接正文")) visible(html, "链接正文");
            }
        }
    }

    @Test public void semanticNicknameEntitiesAreEscapedBeforeGeneratingAttribution() {
        ThreadRowInfo row = row("父楼正文");
        row.setAuthor("字面 &amp; &lt;b&gt; &#91;quote&#93; <tag> [name] $1 \\");
        String prefix = ArticleQuote.replyPrefix(row);
        assertTrue(prefix, prefix.contains("字面 &amp;amp; &amp;lt;b&amp;gt; &amp;#91;quote&amp;#93; &lt;tag&gt; &#91;name&#93; $1 \\"));
        for (boolean miuix : new boolean[]{false, true}) {
            String html = decode(prefix, miuix);
            assertTrue(html, html.contains("字面 &amp;amp; &amp;lt;b&amp;gt; &amp;#91;quote&amp;#93; &lt;tag&gt; &#91;name&#93; $1 \\"));
            visible(html, "父楼正文");
            assertFalse(html, html.contains("<tag>"));
        }
    }

    @Test public void readableCommentsUnknownRowsAndPartialSupplementKeepTheirOwnSource() {
        for (ArticleRowKind kind : ArticleRowKind.values()) {
            ThreadRowInfo row = row("[quote]祖先正文[/quote]可读父楼正文");
            row.setPresentation(new ArticleRowPresentation(kind, true, false, false, true, null, false));
            assertTrue(ArticleRowPresentation.canReply(row));
            String prefix = ArticleQuote.replyPrefix(row);
            assertTrue(prefix, prefix.contains(row.getContent()));
            assertFalse(prefix, prefix.contains("此条内容暂无法完整显示"));
            if (kind == ArticleRowKind.COMMENT) assertTrue(prefix, prefix.contains("[pid=50173]Reply[/pid]"));
            assertEquals("[quote]祖先正文[/quote]可读父楼正文", row.getContent());
        }
    }

    @Test public void absentOrUnavailableSourceCannotGenerateFabricatedQuote() {
        ThreadRowInfo row = row(null);
        assertFalse(ArticleRowPresentation.canReply(row));
        assertEquals("", ArticleQuote.replyPrefix(row));
        row.setContent("已有但不可保证完整的源");
        row.setPresentation(new ArticleRowPresentation(ArticleRowKind.POST, true, true, true, false, null));
        assertFalse(ArticleRowPresentation.canReply(row));
        assertEquals("", ArticleQuote.replyPrefix(row));
        assertEquals("已有但不可保证完整的源", row.getContent());
    }
}
