package sp.phone.mvp.model.thread;

import static org.junit.Assert.*;

import org.junit.Test;

import gov.anzong.androidnga.core.data.HtmlData;
import gov.anzong.androidnga.core.decode.ForumBasicDecoder;
import sp.phone.http.bean.ThreadRowInfo;

public class ArticleQuoteTest {
    private static ThreadRowInfo row(String content) {
        ThreadRowInfo row = new ThreadRowInfo();
        row.setTid(100001);
        row.setPid(50173);
        row.setLou(173);
        row.setAuthorid(42);
        row.setAuthor("Alice");
        row.setPostdate("2022-09-24 17:19");
        row.setContent(content);
        return row;
    }

    @Test public void anonymousAttributionRetainsTheKnownFloorAndNoProfileIdentity() {
        ThreadRowInfo row = row("正文");
        row.setISANONYMOUS(true);
        row.setAuthor("匿名名称");
        String prefix = ArticleQuote.replyPrefix(row);
        HtmlData data = HtmlData.create(prefix, "https://forum.example/");
        data.setMiuixStyle(true);
        String html = new ForumBasicDecoder().decode(prefix, data);
        assertTrue(html, html.contains("class='post-meta'"));
        assertTrue(html, html.contains("匿名名称"));
        assertTrue(html, html.contains("173楼"));
        assertTrue(html, html.contains("2022-09-24 17:19"));
        assertFalse(html, html.contains("nuke.php"));
    }

    @Test public void completeParentSourceIsQuotedWithoutGreedyRemovalOrLengthCutoff() {
        String source = "[quote]先前引用[quote]更早引用[/quote][/quote]\n父楼正文\n[quote]并列引用[/quote]"
                + "[b]" + "长格式直接父楼内容🙂".repeat(80) + "[/b]\n后续正文";
        ThreadRowInfo row = row(source);
        assertEquals("[quote][pid=50173,100001,9]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (2022-09-24 17:19):[/b]\n"
                + source + "[/quote]\n", ArticleQuote.replyPrefix(row));
        assertEquals(source, row.getContent());
    }

    @Test public void unknownFloorUsesOnlyItsRealPidAndNeverGuessesATidOrPageInTheLink() {
        ThreadRowInfo row = row("正文");
        row.setLou(-1);
        row.setPresentation(new ArticleRowPresentation(ArticleRowKind.POST, false, true, false, true, null));
        String prefix = ArticleQuote.replyPrefix(row);
        assertTrue(prefix, prefix.startsWith("[quote][pid=50173]Reply[/pid]"));
        for (boolean miuix : new boolean[]{false, true}) {
            HtmlData data = HtmlData.create(prefix, "https://forum.example/");
            data.setMiuixStyle(miuix);
            String html = new ForumBasicDecoder().decode(prefix, data);
            assertTrue(html, html.contains("read.php?pid=50173"));
            assertFalse(html, html.contains("searchpost=") || html.contains("tid="));
            assertTrue(html, html.contains("正文"));
        }
    }

    @Test public void absentSourceNeverBecomesADisplayNoticeOrInventedQuoteBody() {
        ThreadRowInfo row = row("已有但不可用的源");
        row.setPresentation(new ArticleRowPresentation(ArticleRowKind.POST, true, true, false, false, null));
        assertEquals("", ArticleQuote.replyPrefix(row));
        row.setPresentation(null);
        row.setContent(null);
        assertEquals("", ArticleQuote.replyPrefix(row));
        row.setContent("");
        String prefix = ArticleQuote.replyPrefix(row);
        assertTrue(prefix, prefix.endsWith("\n[/quote]\n"));
        assertFalse(prefix, prefix.contains("暂无法完整显示") || prefix.contains("......"));
        row.setTid(0);
        assertEquals("", ArticleQuote.replyPrefix(row));
    }

    @Test public void sourceEntitiesAndUnrecognizedMarkupArePreservedInsteadOfReinterpreted() {
        String source = "[unknown=x]内容[/unknown]&lt;br/&gt; &amp; &#91;quote&#93; [quote]引用[/quote]\n尾段";
        ThreadRowInfo row = row(source);
        assertTrue(ArticleQuote.replyPrefix(row).contains(source));
        assertEquals(source, row.getContent());
    }

    @Test public void nicknameCannotCloseTheUidOrBecomeQuoteStructure() {
        ThreadRowInfo row = row("正文");
        String name = "Alice[/uid][quote][b]名字[/b][/quote] $1 \\ <br/> & Bob";
        row.setAuthor(name);
        String author = ArticleQuote.authorMarkup(row);
        assertEquals("[uid=42]Alice&#91;/uid&#93;&#91;quote&#93;&#91;b&#93;名字&#91;/b&#93;&#91;/quote&#93; $1 \\ &lt;br/&gt; &amp; Bob[/uid]", author);
        assertEquals(name, ArticleQuote.mention(row));
        String prefix = ArticleQuote.replyPrefix(row);
        assertEquals(prefix, 1, prefix.split("\\[quote\\]", -1).length - 1);
        assertTrue(prefix, prefix.contains(author));
        assertTrue(prefix, prefix.endsWith("\n正文[/quote]\n"));
        assertEquals(name, row.getAuthor());
    }
}
