package gov.anzong.androidnga.core.decode;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import gov.anzong.androidnga.core.data.HtmlData;

public class ForumBasicDecoderMetadataTest {
    private static final String HOST = "https://forum.example/";
    private static final String DATE = "2022-09-24 17:19";

    private String decode(String source, boolean miuix) {
        return decode(source, miuix, HOST);
    }

    private String decode(String source, boolean miuix, String host) {
        HtmlData data = HtmlData.create(source, host);
        data.setMiuixStyle(miuix);
        String output = new ForumBasicDecoder().decode(source, data);
        assertEquals(source, data.getRawData());
        return output;
    }

    private static String label(String text) {
        return "<span class='post-meta-label'>" + text + "</span>";
    }

    @Test public void quoteHeaderHasSeparateChineseLabelsAndRealReplyAndUidLinks() {
        String source = "[quote][pid=50120,100001,7]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (" + DATE + "):[/b]body[/quote]";
        String html = decode(source, true);
        assertTrue(html, html.contains("class='post-meta'"));
        assertTrue(html, html.contains("class='post-meta-label' href='" + HOST + "read.php?searchpost=1&amp;pid=50120&amp;tid=100001'>回复</a>"));
        assertTrue(html, html.contains(label("发表者")));
        assertTrue(html, html.contains("class='post-meta-author' href='" + HOST + "nuke.php?func=ucp&amp;uid=42'>Alice</a>"));
        assertTrue(html, html.contains("class='post-meta-time'>(" + DATE + ")</span>"));
        assertFalse(html.contains("Post by"));
        assertFalse(html.contains("[Reply]"));
        assertTrue(html.endsWith("body</div>"));
    }

    @Test public void completeReplyHeaderKeepsReplyJumpAndWrapsOnlyMetadata() {
        String source = "[b]Reply to [pid=50120,100001,7]Reply[/pid] Post by [uid=42]Alice[/uid] (" + DATE + ")[/b]正文 Reply to [Topic]";
        String html = decode(source, true);
        assertTrue(html, html.startsWith("<div class='quote post-meta-only' ><div class='post-meta'>"));
        assertFalse(html, html.contains(label("回复")));
        assertEquals(html, 1, html.split(">回复<", -1).length - 1);
        assertTrue(html, html.contains(">回复</a>"));
        assertTrue(html, html.endsWith("</div></div>正文 Reply to [Topic]"));
    }

    @Test public void classicReplyHeaderHasOnlyOneReplyLabelAndKeepsTheTargetAndBody() {
        String source = "[b]Reply to [pid=50120,100001,7]Reply[/pid] Post by [uid=42]Alice[/uid] (" + DATE + ")[/b]首段<br/><br/>后续正文";
        String html = decode(source, false);
        assertFalse(html, html.contains("Reply to"));
        assertEquals(html, 1, html.split("\\[Reply\\]", -1).length - 1);
        assertTrue(html, html.contains("read.php?searchpost=1&pid=50120&tid=100001"));
        assertTrue(html, html.contains("Alice"));
        assertTrue(html, html.contains(DATE));
        assertTrue(html, html.endsWith("首段<br/><br/>后续正文"));
    }

    @Test public void classicNicknameBbcodeNeverCreatesAQuoteOrReplyTarget() {
        String name = "Name[quote][pid=999]Reply[/pid][/quote][b]literal[/b]";
        String source = "[quote][pid=50120,100001,7]Reply[/pid] [b]Post by [uid=42]" + name + "[/uid] (" + DATE + "):[/b]正文[/quote]";
        for (boolean miuix : new boolean[]{false, true}) {
            String html = decode(source, miuix);
            assertEquals(html, 1, html.split("<div class='quote", -1).length - 1);
            assertFalse(html, html.contains("read.php?pid=999"));
            assertFalse(html, html.contains("<b>literal</b>"));
            assertTrue(html, html.contains("Name&#91;quote&#93;&#91;pid=999&#93;Reply&#91;/pid&#93;&#91;/quote&#93;&#91;b&#93;literal&#91;/b&#93;"));
            assertTrue(html, html.endsWith("正文</div>"));
        }
    }

    @Test public void bareHtmlReplyHeaderUsesOneRealTargetAndPreservesSubsequentParagraphs() {
        String source = "<B>Reply to [pid=50120,100001,7]Reply[/pid] Post by [uid=42]Alice[/uid] (" + DATE + ")</B>首段<br/><br/>后续正文";
        for (boolean miuix : new boolean[]{false, true}) {
            String html = decode(source, miuix);
            assertFalse(html, html.contains("Reply to"));
            assertEquals(html, 1, html.split(miuix ? ">回复<" : "\\[Reply\\]", -1).length - 1);
            assertTrue(html, html.contains(miuix ? "pid=50120&amp;tid=100001" : "pid=50120&tid=100001"));
            assertTrue(html, html.endsWith("首段<br/><br/>后续正文"));
        }
        String ordinary = "<b>普通加粗内容</b>正文 Reply to [Topic]";
        assertEquals(ordinary, decode(ordinary, true));
        assertEquals(ordinary, decode(ordinary, false));
    }

    @Test public void htmlReplyLikeTextInsideUidNicknameStaysLiteral() {
        String name = "<b>Reply to [pid=999,100001,1]Reply[/pid] Post by Bob (" + DATE + ")</b>";
        for (boolean miuix : new boolean[]{false, true}) {
            String source = "[quote][b]Post by [uid=42]" + name + "[/uid] (" + DATE + "):[/b]正文[/quote]";
            String html = decode(source, miuix);
            assertTrue(html, html.contains("&lt;b&gt;Reply to &#91;pid=999,100001,1&#93;Reply&#91;/pid&#93; Post by Bob (" + DATE + ")&lt;/b&gt;"));
            assertFalse(html, html.contains("read.php?searchpost=1&pid=999") || html.contains("read.php?searchpost=1&amp;pid=999"));
            assertTrue(html, html.endsWith("正文</div>"));
        }
    }

    @Test public void pidOnlyTargetHasOneReplyLabelWhileTopicStillKeepsItsReplyVerb() {
        String pid = decode("[b]Reply to [pid=50120]Reply[/pid] Post by [uid=42]Alice[/uid] (" + DATE + ")[/b]正文", true);
        assertEquals(pid, 1, pid.split(">回复<", -1).length - 1);
        assertTrue(pid, pid.contains("read.php?pid=50120'>回复</a>"));
        assertFalse(pid, pid.contains("searchpost=") || pid.contains("tid="));
        String topic = decode("[b]Reply to [tid=100001]Topic[/tid] Post by [uid=42]Alice[/uid] (" + DATE + ")[/b]正文", true);
        assertTrue(topic, topic.contains(label("回复")));
        assertTrue(topic, topic.contains("read.php?tid=100001'>主题</a>"));
        String plain = decode("[b]回复 [回复] 发表者 [Alice] (" + DATE + ")[/b]正文", true);
        assertEquals(plain, 1, plain.split(">回复<", -1).length - 1);
        assertFalse(plain, plain.contains("href="));
    }

    @Test public void incompleteHeaderCannotConsumeBodyOrTheNextCompleteHeader() {
        String incomplete = "[b]Reply to [pid=11,100001,1]Reply[/pid] Post by 未完成[/b]";
        String complete = "[b]Reply to [pid=22,100001,1]Reply[/pid] Post by [uid=42]Alice[/uid] (" + DATE + ")[/b]";
        for (boolean miuix : new boolean[]{false, true}) {
            String source = incomplete + "不能吞的中段正文" + complete + "后续正文";
            String html = decode(source, miuix);
            assertTrue(html, html.contains("</div>不能吞的中段正文"));
            assertTrue(html, html.endsWith("后续正文"));
            if (miuix) assertEquals(html, 1, html.split("class='post-meta'", -1).length - 1);
        }
    }

    @Test public void topicTargetsAreLocalizedWithoutInventingLinksForPlainTopicOrBracketedName() {
        String linked = decode("[b]Reply to [tid=100001]Topic[/tid] Post by [我自横刀] (" + DATE + ")[/b]正文", true);
        assertTrue(linked, linked.contains("class='post-meta-label' href='" + HOST + "read.php?tid=100001'>主题</a>"));
        assertTrue(linked, linked.contains("<span class='post-meta-author'>我自横刀</span>"));
        assertFalse(linked.contains("username="));
        String plain = decode("[b]Reply to [Topic] Post by [我自横刀] (" + DATE + ")[/b]正文", true);
        assertTrue(plain, plain.contains(label("主题")));
        assertFalse(plain.contains("href="));
    }

    @Test public void nestedHeadersChineseLabelsAnonymousAndLongNamesStayReadable() {
        String longName = "匿名而且名字很长的用户 $1 \\ 路人";
        String source = "[quote][b]postby [uid=-42]" + longName + "[/uid] (" + DATE + "):[/b]外层"
                + "[quote][b]回复 [主题] 发表者 [中文名字] (2022-09-28 01:31)[/b]内层[/quote][/quote]";
        String html = decode(source, true);
        assertTrue(html, html.contains("<span class='post-meta-author'>" + longName + "</span>"));
        assertTrue(html, html.contains(label("主题")));
        assertTrue(html, html.contains("中文名字"));
        assertFalse(html.contains("href="));
        assertEquals(2, html.split("class='post-meta'", -1).length - 1);
        assertTrue(html.endsWith("内层</div></div>"));
    }

    @Test public void metadataIsEscapedAndProtectedFromLaterBbcodeAndReplacementPasses() {
        String name = "<img src=x onerror='boom'> &amp; $1 \\ [b]literal[/b]";
        String source = "[quote][b]Post by [uid=42]" + name + "[/uid] (" + DATE + "):[/b]body[/quote]";
        String html = decode(source, true);
        assertTrue(html, html.contains("&lt;img src=x onerror=&#39;boom&#39;&gt; &amp; $1 \\ &#91;b&#93;literal&#91;/b&#93;"));
        assertFalse(html.contains("<img"));
        assertFalse(html.contains("&amp;amp;"));
        assertFalse(html.contains("<b>literal</b>"));
        String unsafeHost = decode("[quote][pid=2,3,1]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (" + DATE + "):[/b]body[/quote]", true,
                "javascript:alert('bad')/");
        assertFalse(unsafeHost, unsafeHost.contains("href="));
        assertFalse(unsafeHost.contains("javascript:"));
    }

    @Test public void ordinaryWordsAndIncompleteOrUnknownHeadersAreNotGloballyTranslated() {
        for (String source : new String[]{"Post by in prose; Reply to [Topic] is a phrase", "[b]Post by Alice[/b]正文",
                "[quote][b]Post by Alice (not a timestamp)[/b]body[/quote]", "[quote][b]other text[/b]body[/quote]",
                "[quote][b]Post by [uid=42]Alice[/uid] (" + DATE + ")unclosed"}) {
            String html = decode(source, true);
            assertFalse(html, html.contains("class='post-meta'"));
            assertFalse(html, html.contains("发表者"));
        }
    }

    @Test public void plainNamesUseAnEncodedProfileLinkAndZeroUidRemainsNonclickable() {
        String plain = decode("[quote][b]Post by Alice & Bob (" + DATE + "):[/b]body[/quote]", true);
        assertTrue(plain, plain.contains("href='" + HOST + "nuke.php?func=ucp&amp;username=Alice+%26+Bob'>Alice &amp; Bob</a>"));
        String zero = decode("[quote][b]Post by [uid=0]匿名[/uid] (" + DATE + "):[/b]body[/quote]", true);
        assertTrue(zero, zero.contains("<span class='post-meta-author'>匿名</span>"));
        assertFalse(zero.contains("href="));
    }

    @Test public void malformedUidAndPidAreNotRepairedOrPromotedIntoMetadataLinks() {
        for (String author : new String[]{"[uid=not-an-id]Alice[/uid]", "[uid=42x]Alice[/uid]"}) {
            String html = decode("[quote][b]Post by " + author + " (" + DATE + "):[/b]body[/quote]", true);
            assertFalse(html, html.contains("class='post-meta'"));
            assertFalse(html.contains("class='post-meta-author'"));
        }
        String pid = decode("[b]Reply to [pid=bad,100001,7]Reply[/pid] Post by [uid=42]Alice[/uid] (" + DATE + ")[/b]body", true);
        assertFalse(pid, pid.contains("class='post-meta'"));
    }

    @Test public void veryLongNamesDoNotOverflowTheHeaderMatcher() {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < 4096; i++) name.append('名');
        String html = decode("[quote][b]Post by [uid=42]" + name + "[/uid] (" + DATE + "):[/b]body[/quote]", true);
        assertTrue(html, html.contains("class='post-meta-author'"));
        assertTrue(html.contains(name));
    }

    @Test public void literalBbcodeInAnAuthorNeverBecomesMediaInTheFullProductionDecoderChain() {
        String source = "[quote][b]Post by [uid=42][img]https://fixture.invalid/untrusted.png[/img][/uid] (" + DATE + "):[/b]正文[/quote]";
        HtmlData data = HtmlData.create(source, HOST);
        data.setMiuixStyle(true);
        List<String> images = new ArrayList<>();
        String html = ForumDecoder.decode(source, data, images);
        assertFalse(html, html.contains("<img"));
        assertTrue(html, html.contains("&#91;img&#93;https://fixture.invalid/untrusted.png&#91;/img&#93;"));
        assertTrue(images.toString(), images.isEmpty());
        assertEquals(source, data.getRawData());
    }

    @Test public void uidAuthorQuoteAndTimestampBbcodeStayLiteralInTheFullDecoderChain() {
        for (String name : new String[]{
                "[quote][url=javascript:alert(1)]x[/url][s:1][/quote]",
                "[quote][b]Post by [url=javascript:alert(1)]x[/url] (" + DATE + "):[/b]"
                        + "[img]https://fixture.invalid/untrusted.png[/img][s:1][/quote]",
                "[quote][b]Reply to [Topic] Post by [url=javascript:alert(1)]x[/url] (" + DATE + "):[/b][/quote]",
                "[b]literal (" + DATE + "):[/b]tail"}) {
            for (boolean quoted : new boolean[]{true, false}) {
                String source = (quoted ? "[quote][b]Post by " : "[b]Reply to [Topic] Post by ")
                        + "[uid=42]" + name + "[/uid] (" + DATE + "):[/b]正文" + (quoted ? "[/quote]" : "");
                HtmlData data = HtmlData.create(source, HOST);
                data.setMiuixStyle(true);
                List<String> images = new ArrayList<>();
                String html = ForumDecoder.decode(source, data, images);
                assertFalse(html, html.contains("<img"));
                assertFalse(html, html.contains("href='javascript:") || html.contains("href=\"javascript:"));
                assertTrue(html, html.contains("<a class='post-meta-author' href='" + HOST
                        + "nuke.php?func=ucp&amp;uid=42'>"
                        + name.replace("[", "&#91;").replace("]", "&#93;") + "</a>"));
                assertTrue(html, html.contains("class='post-meta-time'>(" + DATE + ")</span>"));
                assertTrue(html, html.endsWith(quoted ? "正文</div>" : "</div></div>正文"));
                assertTrue(images.toString(), images.isEmpty());
                assertEquals(source, data.getRawData());
            }
        }
    }

    @Test public void authorEntitiesHaveOneSemanticLayerForDisplayAndProfileQueryInTheFullDecoderChain() throws Exception {
        String person = "Alice";
        for (String[] sample : new String[][]{
                {person + " & Bob", person + " & Bob", person + " &amp; Bob"},
                {person + " &amp; Bob", person + " & Bob", person + " &amp; Bob"},
                {person + " &#38; Bob", person + " & Bob", person + " &amp; Bob"},
                {person + " &#x26; Bob", person + " & Bob", person + " &amp; Bob"},
                {person + " &amp;amp; Bob", person + " &amp; Bob", person + " &amp;amp; Bob"},
                {person + " &amp;#38; Bob", person + " &#38; Bob", person + " &amp;#38; Bob"},
                {"&lt;img src=x onerror=&quot;boom&quot;&gt; &#x5b;img&#x5d;",
                        "<img src=x onerror=\"boom\"> [img]", "&lt;img src=x onerror=&quot;boom&quot;&gt; &#91;img&#93;"},
                {"O&apos;Bob &quot;quoted&quot; &#x1F642; % + / ? # &",
                        "O'Bob \"quoted\" 🙂 % + / ? # &", "O&#39;Bob &quot;quoted&quot; 🙂 % + / ? # &amp;"},
                {"&copy; &#0; &#xD800; &#99999999999999999999;",
                        "&copy; &#0; &#xD800; &#99999999999999999999;",
                        "&amp;copy; &amp;#0; &amp;#xD800; &amp;#99999999999999999999;"}}) {
            String source = "[quote][b]Post by " + sample[0] + " (" + DATE + "):[/b]正文[/quote]";
            HtmlData data = HtmlData.create(source, HOST);
            data.setMiuixStyle(true);
            List<String> images = new ArrayList<>();
            String html = ForumDecoder.decode(source, data, images);
            java.util.regex.Matcher author = java.util.regex.Pattern.compile(
                    "<a class='post-meta-author' href='([^']*)'>(.*?)</a>").matcher(html);
            assertTrue(html, author.find());
            assertEquals(sample[0], sample[2], author.group(2));
            String href = author.group(1).replace("&amp;", "&");
            assertTrue(href, href.startsWith(HOST + "nuke.php?func=ucp&username="));
            java.net.URI uri = java.net.URI.create(href);
            assertNull(href, uri.getRawFragment());
            String encodedName = uri.getRawQuery().substring("func=ucp&username=".length());
            assertFalse(encodedName, encodedName.contains("&"));
            assertEquals(sample[0], sample[1], java.net.URLDecoder.decode(encodedName, "UTF-8"));
            assertFalse(html, html.contains("<img"));
            assertTrue(images.toString(), images.isEmpty());
            assertTrue(html, html.endsWith("正文</div>"));
            assertEquals(source, data.getRawData());
        }
    }

    @Test public void encodedProtectionTokensInAnAuthorNeverRestoreAnotherHeader() {
        for (String[] sample : new String[][]{
                {"&#xE000;miuix-metadata:1&#xE001;", "\uE000miuix-metadata:1\uE001"},
                {"&#57344;miuix-metadata:1&#57345;", "\uE000miuix-metadata:1\uE001"},
                {"&#xE000;miuix-metadata:0&#xE001;", "\uE000miuix-metadata:0\uE001"},
                {"&#xE000;miuix-metadata:99999999999999999999&#xE001;", "\uE000miuix-metadata:99999999999999999999\uE001"},
                {"\uE000miuix-metadata:1\uE001", "\uE000miuix-metadata:1\uE001"}}) {
            String source = "[quote][b]Post by [uid=42]" + sample[0] + " $1 \\\\[/uid] ("
                    + DATE + "):[/b]首正文[/quote][quote][b]Post by [uid=43]Bob[/uid] ("
                    + DATE + "):[/b]次正文[/quote]";
            HtmlData data = HtmlData.create(source, HOST);
            data.setMiuixStyle(true);
            List<String> images = new ArrayList<>();
            String html = ForumDecoder.decode(source, data, images);
            assertTrue(sample[0] + " produced " + html, html.contains("<a class='post-meta-author' href='"
                    + HOST + "nuke.php?func=ucp&amp;uid=42'>" + sample[1] + " $1 \\\\</a>"));
            assertTrue(html, html.contains("<a class='post-meta-author' href='" + HOST
                    + "nuke.php?func=ucp&amp;uid=43'>Bob</a>"));
            assertEquals(html, 2, html.split("class='post-meta'", -1).length - 1);
            assertTrue(html, html.contains("首正文</div>"));
            assertTrue(html, html.endsWith("次正文</div>"));
            assertTrue(images.toString(), images.isEmpty());
            assertEquals(source, data.getRawData());
        }
    }

    @Test public void structuralSeparatorAndMetadataOnlyMarkerNeverInterpretNicknameMarkup() {
        String name = "&#xE000;miuix-metadata:1&#xE001; <br/> $1 \\ "
                + "[img]https://fixture.invalid/name.png[/img] <div class='quote post-meta-only'>";
        String source = "[quote][b]Post by [uid=42]" + name + "[/uid] (" + DATE
                + "):[/b]<br/><br/>首正文<br/><br/>尾正文[/quote]"
                + "[quote][b]Post by [uid=43]Bob[/uid] (" + DATE + "):[/b]<br/>[/quote]";
        HtmlData data = HtmlData.create(source, HOST);
        data.setMiuixStyle(true);
        List<String> images = new ArrayList<>();
        String html = ForumDecoder.decode(source, data, images);
        assertTrue(html, html.contains("uid=42'>\uE000miuix-metadata:1\uE001 &lt;br/&gt; $1 \\ "
                + "&#91;img&#93;https://fixture.invalid/name.png&#91;/img&#93; "
                + "&lt;div class=&#39;quote post-meta-only&#39;&gt;</a>"));
        // Retire the old one-BR-only expectation: both immediate BRs are structural, while
        // the internal paragraph pair and every escaped nickname token remain protected.
        assertTrue(html, html.contains("</span></div>首正文<br/><br/>尾正文</div>"));
        assertEquals(html, 1, html.split("<div class='quote post-meta-only' >", -1).length - 1);
        assertFalse(html, html.contains("<img"));
        assertTrue(images.toString(), images.isEmpty());
        assertEquals(source, data.getRawData());
    }

    @Test public void classicQuoteAndReplyMarkupRemainByteForByteCompatible() {
        String source = "[quote][pid=50120,100001,7]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (" + DATE + "):[/b]body[/quote]";
        String expected = "<div class='quote' ><a href='" + HOST + "read.php?searchpost=1&pid=50120&tid=100001' style='font-weight: bold;color:#3181f4'>[Reply]</a> "
                + "<b>Post by <a href='" + HOST + "nuke.php?func=ucp&username=Alice' style='font-weight: bold;color:#3181f4'>[Alice]</a> (" + DATE + "):</b>body</div>";
        assertEquals(expected, decode(source, false));
    }
}
