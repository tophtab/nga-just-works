package gov.anzong.androidnga.core.decode;

import static org.junit.Assert.*;

import org.junit.Test;

import gov.anzong.androidnga.core.data.HtmlData;

/** Format fixtures, not a capture or reconstruction of any inaccessible NGA floor. */
public class ForumBasicDecoderReplyBodyTest {
    private static final String HOST = "https://forum.example/";
    private static final String DATE = "2022-09-24 17:19";

    private static String decode(String source, boolean miuix) {
        HtmlData data = HtmlData.create(source, HOST);
        data.setMiuixStyle(miuix);
        String html = new ForumBasicDecoder().decode(source, data);
        assertEquals(source, data.getRawData());
        return html;
    }

    // A body string found only in href is NOT visible body. This catches the old cross-PID regex.
    private static String visibleText(String html) {
        return html.replaceAll("<[^>]*>", "");
    }

    private static void bodiesAreVisible(String html, String... bodies) {
        String visible = visibleText(html);
        for (String body : bodies) assertTrue(html, visible.contains(body));
    }

    @Test public void pidOnlyAndTripletLinksCannotMoveInterveningBodyIntoHref() {
        for (boolean miuix : new boolean[]{false, true}) {
            String source = "[pid=11]Reply[/pid]父楼正文 $1 \\ "
                    + "[pid=12,100001,1]Reply[/pid]引用后正文";
            String html = decode(source, miuix);
            bodiesAreVisible(html, "父楼正文 $1 \\ ", "引用后正文");
            assertTrue(html, html.contains("read.php?pid=11'"));
            assertTrue(html, html.contains("read.php?searchpost=1&pid=12&tid=100001'"));
            assertFalse(html, html.contains("pid=11]"));
        }
    }

    @Test public void emptyPidLabelAlsoCannotConsumeTheNextReplyAndItsBody() {
        for (boolean miuix : new boolean[]{false, true}) {
            String html = decode("[pid=11][/pid]父楼正文[pid=12,100001,1]Reply[/pid]尾段", miuix);
            bodiesAreVisible(html, "父楼正文", "尾段");
            assertTrue(html, html.contains("read.php?pid=11'"));
        }
    }

    @Test public void incompleteParentReplyHeaderDoesNotAbsorbANestedReplyTarget() {
        for (boolean miuix : new boolean[]{false, true}) {
            String source = "[b]Reply to [pid=11]Reply[/pid] Post by Bob[/b]<br/>父楼有效正文"
                    + "[quote][pid=12,100001,1]Reply[/pid]祖先正文[/quote]引用后正文";
            String html = decode(source, miuix);
            bodiesAreVisible(html, "Post by Bob", "父楼有效正文", "祖先正文", "引用后正文");
            assertTrue(html, html.contains("read.php?pid=11'"));
            assertFalse(html, html.contains("pid=11]Reply[/pid]"));
        }
    }

    @Test public void completeHeadersAndNestedQuotesKeepBothInsideAndFollowingBodies() {
        String pid = "[b]Reply to [pid=11]Reply[/pid] Post by [uid=9]Bob[/uid] (" + DATE + ")[/b]";
        String tid = "[b]Reply to [tid=100001]Topic[/tid] Post by [uid=8]Alice[/uid] (" + DATE + ")[/b]";
        for (boolean miuix : new boolean[]{false, true}) {
            for (String parentHeader : new String[]{pid, tid, pid.replace("[b]", "<b>").replace("[/b]", "</b>"),
                    tid.replace("[b]", "<B>").replace("[/b]", "</B>")}) {
                String source = parentHeader + "<br/>父楼有效正文<br/><br/>父楼后段"
                        + "[quote][pid=12,100001,1]Reply[/pid] [b]Post by [uid=7]Carol[/uid] (" + DATE + "):[/b]"
                        + "祖先正文[quote]更早正文[/quote]祖先尾段[/quote]引用后正文";
                String html = decode(source, miuix);
                bodiesAreVisible(html, "父楼有效正文", "父楼后段", "祖先正文", "更早正文", "祖先尾段", "引用后正文");
                assertTrue(html, html.contains("父楼有效正文<br/><br/>父楼后段"));
            }
        }
    }

    @Test public void pureLinksAreUsableParentBodiesAndDoNotCrossDifferentTargetTags() {
        for (boolean miuix : new boolean[]{false, true}) {
            for (String body : new String[]{"https://example.invalid/path?a=1&amp;b=2",
                    "[url]https://example.invalid/path[/url]", "[url=https://example.invalid/path]链接正文[/url]",
                    "[tid=100001]Topic[/tid]", "[pid=11]Reply[/pid]"}) {
                String html = decode("[quote]先前引用[/quote]" + body + "[pid=12,100001,1]Reply[/pid]尾段", miuix);
                bodiesAreVisible(html, "先前引用", "尾段");
                if (body.startsWith("[pid=")) assertTrue(html, html.contains("read.php?pid=11'"));
                if (body.startsWith("[tid=")) assertTrue(html, html.contains("read.php?tid=100001'"));
                if (body.startsWith("[url=")) bodiesAreVisible(html, "链接正文");
                if (body.startsWith("[url]")) bodiesAreVisible(html, "https://example.invalid/path");
            }
        }
    }

    @Test public void escapedBodyTextKeepsExactlyOneHtmlEntityLayer() {
        String body = "&lt;正文&gt; &amp;lt;字面实体&amp;gt; &amp;amp; &#91;pid=11&#93; $1 \\ ";
        for (boolean miuix : new boolean[]{false, true}) {
            String html = decode("[quote]引用[/quote]" + body + "[pid=12,100001,1]Reply[/pid]尾段", miuix);
            assertTrue(html, html.contains(body));
            bodiesAreVisible(html, "字面实体", "尾段");
        }
    }

    @Test public void malformedTidTargetsAreNotRepairedOrPromotedIntoLinks() {
        for (boolean miuix : new boolean[]{false, true}) {
            for (String target : new String[]{"", "bad", "100001x", "100001,1"}) {
                String token = "[tid=" + target + "]Topic[/tid]";
                String html = decode(token + "父楼正文[tid=100002]Topic[/tid]尾段", miuix);
                bodiesAreVisible(html, token, "父楼正文", "尾段");
                assertTrue(html, html.contains("read.php?tid=100002'"));
            }
            String mismatched = "[tid=100001]Topic[/pid]";
            bodiesAreVisible(decode(mismatched + "父楼正文", miuix), mismatched, "父楼正文");
        }
    }

    @Test public void customLinkLabelsKeepEncodedTextAndCannotBecomeNicknameLinks() {
        for (boolean miuix : new boolean[]{false, true}) {
            String body = "自定义 &amp;lt;字面实体&amp;gt; $1 \\";
            String html = decode("[pid=11,100001,1]" + body + "[/pid]尾段[tid=100002]" + body + "[/tid]", miuix);
            assertTrue(html, html.contains("read.php?searchpost=1&pid=11&tid=100001'"));
            assertTrue(html, html.contains(body));
            bodiesAreVisible(html, "尾段");
            String name = "[uid=42]昵称[pid=11]Reply[/pid][/uid]父楼正文[pid=12,100001,1]Reply[/pid]";
            String nickname = decode(name, miuix);
            assertFalse(nickname, nickname.contains("read.php?pid=11'"));
            bodiesAreVisible(nickname, "昵称[pid=11]Reply[/pid]", "父楼正文");
        }
    }

    @Test public void malformedCoordinatesRemainLiteralAndNeverBorrowALaterValidPid() {
        for (boolean miuix : new boolean[]{false, true}) {
            for (String target : new String[]{"bad", "11,100001", "11x,100001,1", "11,100001,1x"}) {
                String html = decode("[pid=" + target + "]Reply[/pid]父楼正文[pid=12,100001,1]Reply[/pid]尾段", miuix);
                bodiesAreVisible(html, "[pid=" + target + "]Reply[/pid]", "父楼正文", "尾段");
                assertFalse(html, html.contains("read.php?pid=" + target + "'"));
            }
        }
    }
}
