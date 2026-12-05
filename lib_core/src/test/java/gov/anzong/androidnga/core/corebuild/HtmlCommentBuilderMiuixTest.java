package gov.anzong.androidnga.core.corebuild;

import static org.junit.Assert.*;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;

import gov.anzong.androidnga.core.data.CommentData;
import gov.anzong.androidnga.core.data.HtmlData;

public class HtmlCommentBuilderMiuixTest {
    private static CommentData comment(String author, String time, String avatar, String source) {
        CommentData comment = new CommentData();
        comment.setAuthor(author);
        comment.setPostTime(time);
        comment.setAvatarUrl(avatar);
        comment.setContent(source);
        return comment;
    }

    private static String build(boolean miuix, CommentData... comments) throws Exception {
        HtmlData data = HtmlData.create("parent", "https://forum.example/");
        data.setMiuixStyle(miuix);
        data.setCommentList(Arrays.asList(comments));
        // Asset loading is the only replaced seam, as in AppArticleRenderingTest.
        Field field = HtmlCommentBuilder.class.getDeclaredField("sFormattedHtml");
        field.setAccessible(true);
        Object previous = field.get(null);
        try {
            field.set(null, "<table>%s</table>");
            return new HtmlCommentBuilder().build(data).toString();
        } finally {
            field.set(null, previous);
        }
    }

    @Test public void miuixCommentsUseCardsAndIndependentAuthorTimeAndBody() throws Exception {
        String html = build(true,
                comment("菲律宾家政服务员", "2022-09-28 01:31", null, "正文"),
                comment("名字很长而且带 空格 $1 \\ 的用户名", "2026-12-05 12:00", null, "第二条"));
        assertTrue(html, html.contains("<div class='comment-title'>贴条</div>"));
        assertEquals(2, html.split("class='comment-card'", -1).length - 1);
        assertTrue(html, html.contains("<span class='post-meta-author'>菲律宾家政服务员</span>"));
        assertTrue(html, html.contains("<span class='post-meta-time'>(2022-09-28 01:31)</span>"));
        assertTrue(html, html.contains("<div class='comment-content'>正文</div>"));
        assertFalse(html.contains("<table"));
        assertFalse(html.contains("<hr"));
        assertFalse(html.contains("style="));
        assertFalse(html.contains("href="));
    }

    @Test public void miuixCommentMetadataAndAvatarAreEscapedWithoutDecodingAuthorText() throws Exception {
        String html = build(true, comment("<b>用户名</b> &amp; [b]文字[/b]", "<time>&\"'",
                "https://avatar.example/a.png?x=1&y=2", "body"));
        assertTrue(html, html.contains("&lt;b&gt;用户名&lt;/b&gt; &amp; [b]文字[/b]"));
        assertTrue(html, html.contains("(&lt;time&gt;&amp;&quot;&#39;)"));
        assertTrue(html, html.contains("src='https://avatar.example/a.png?x=1&amp;y=2'"));
        assertFalse(html.contains("&amp;amp;"));
        assertFalse(html.contains("<b>用户名</b>"));
    }

    @Test public void nullMetadataAndUnsafeAvatarRemainReadableAndUseLocalFallback() throws Exception {
        String html = build(true, comment(null, null, "javascript:alert('bad')", null));
        assertTrue(html, html.contains("src='file:///android_asset/default_avatar.png'"));
        assertFalse(html.contains("null"));
        assertFalse(html.contains("javascript:"));
        assertFalse(html.contains("post-meta-time"));
        assertTrue(html.contains("<div class='comment-content'></div>"));
    }

    @Test public void commentBodiesKeepProductionHeaderStrippingAndNestedQuoteDecoding() throws Exception {
        String source = "[b]Reply to [pid=50120,100001,7]Reply[/pid] Post by [uid=42]Alice[/uid] (2022-09-24 17:19)[/b]正文"
                + "[quote][b]Post by [uid=-42]匿名[/uid] (2022-09-24 17:19):[/b]引用[/quote]";
        CommentData data = comment("当前作者", "2022-09-28 01:31", null, source);
        String html = build(true, data);
        assertTrue(html, html.contains("<div class='comment-content'>正文<div class='quote' >"));
        assertTrue(html, html.contains("<span class='post-meta-label'>发表者</span>"));
        assertFalse(html.contains("Reply to"));
        assertEquals(source, data.getContent());
    }

    @Test public void classicCommentRowRemainsExactlyTheLegacyTemplate() throws Exception {
        String expected = "<table><tr><td width='10%'> <img class='circle' src='https://avatar.example/a.png' />  "
                + "<span style='font-weight:bold'>Alice (2022-09-28 01:31)</span>正文</td></tr></table>";
        assertEquals(expected, build(false, comment("Alice", "2022-09-28 01:31", "https://avatar.example/a.png", "正文")));
        HtmlData empty = new HtmlData("parent");
        empty.setMiuixStyle(true);
        assertEquals("", new HtmlCommentBuilder().build(empty));
        empty.setCommentList(Collections.emptyList());
        assertEquals("", new HtmlCommentBuilder().build(empty));
    }
}
