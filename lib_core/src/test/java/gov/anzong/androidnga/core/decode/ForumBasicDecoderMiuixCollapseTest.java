package gov.anzong.androidnga.core.decode;

import static org.junit.Assert.*;

import org.junit.Test;

import gov.anzong.androidnga.core.data.HtmlData;

public class ForumBasicDecoderMiuixCollapseTest {
    private String decode(String source, boolean miuix) {
        HtmlData data = HtmlData.create(source, "https://forum.example/");
        data.setMiuixStyle(miuix);
        return new ForumBasicDecoder().decode(source, data);
    }

    @Test public void collapsedContentReusesAttachmentChipButKeepsToggleContentAction() {
        String html = decode("[collapse]隐藏正文[/collapse]", true);
        assertTrue(html, html.contains("<button type='button' class='attach-show collapse-show' onclick='toggleCollapse(this)'>点击显示内容</button>"));
        assertTrue(html, html.contains("name='collapse' class='collapse' style='display:none'>隐藏正文</div>"));
        assertFalse(html.contains("displayImg"));
        assertFalse(html.contains("点击显示附件"));
    }

    @Test public void titleIsEscapedAndNeverInterpolatedIntoJavascript() {
        String title = "引号 ' \" <img onerror='boom'> &amp; $1 \\";
        String html = decode("[collapse=" + title + "]正文[/collapse]", true);
        assertTrue(html, html.contains("onclick='toggleCollapse(this)'"));
        assertTrue(html, html.contains("点击显示内容 : 引号 &#39; &quot; &lt;img onerror=&#39;boom&#39;&gt; &amp; $1 \\"));
        assertFalse(html.contains("toggleCollapse(this,\""));
        assertFalse(html.contains("<img"));
        assertFalse(html.contains("&amp;amp;"));
    }

    @Test public void nestedCollapseAndQuoteKeepIndependentButtonsAndCompleteContainers() {
        String source = "[collapse=外层]line\n[quote][b]Post by [uid=42]作者[/uid] (2022-09-24 17:19):[/b]引用[/quote]"
                + "[collapse=内层]inner[/collapse]tail[/collapse]";
        String html = decode(source, true);
        assertEquals(2, html.split("class='attach-show collapse-show'", -1).length - 1);
        assertEquals(2, html.split("name='collapse' class='collapse' style='display:none'", -1).length - 1);
        assertTrue(html, html.contains("发表者"));
        assertTrue(html, html.endsWith("inner</div></div>tail</div></div>"));
        assertFalse(html.contains("[collapse"));
        assertFalse(html.contains("[/collapse"));
        assertFalse(html.contains("\uE000"));
    }

    @Test public void uppercaseCollapseIsSupportedOnlyOnMiuixPathAndUnpairedTagsStayUnmodified() {
        assertTrue(decode("[COLLAPSE=标题]内容[/COLLAPSE]", true).contains("attach-show collapse-show"));
        String unmatched = decode("[collapse=未完成]body", true);
        assertTrue(unmatched, unmatched.contains("[collapse=未完成]body"));
        assertFalse(unmatched.contains("collapse-show"));
    }

    @Test public void classicUnnamedAndNamedCollapseHtmlRemainExactlyAsBefore() {
        assertEquals("<div><button onclick='toggleCollapse(this)'>点击显示内容</button><div name='collapse' class='collapse'style='display:none' >正文</div></div>",
                decode("[collapse]正文[/collapse]", false));
        assertEquals("<div><button onclick='toggleCollapse(this,\"标题\")'>点击显示内容 : 标题</button><div name='collapse' class='collapse' style='display:none'>正文</div></div>",
                decode("[collapse=标题]正文[/collapse]", false));
    }
}
