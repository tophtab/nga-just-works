package sp.phone.view.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class PostBodyTest {
    @Test public void newPostAndNestedReplyRoundTripThroughSourceDraftAndMedia() {
        String quote = "[quote][pid=32,99,2]Reply[/pid] [b]Post by [uid=23]甲[/uid] (2025-03-30 10:20):[/b]\n"
                + "[quote]上一层[/quote]父楼[/quote]\n";
        for (String prefix : new String[]{"", quote}) {
            PostBody body = PostBody.parse(prefix);
            int start = body.text().length();
            body.replace(start, 0, "中文🙂");
            int end = body.text().length();
            body.format(end, start, "[b]", "[/b]");
            String source = body.source();
            int left = body.toSource(start, true), right = body.toSource(end, false);
            assertEquals("中文🙂", source.substring(left, right));
            PostBody restored = PostBody.parse(source.substring(0, left) + "[i]中文🙂[/i]" + source.substring(right));
            assertEquals(start, restored.toDisplay(left + "[i]".length()));
            assertEquals(end, restored.toDisplay(right + "[i]".length()));
            restored.format(end, end, "[b]", "[/b]");
            restored.format(end, end, "[i]", "[/i]");
            String media = "[img]./mon_test/a.jpg[/img]\n[s:ac:赞]";
            restored.replace(end, 0, media);
            String draft = restored.source();
            assertEquals(prefix + "[b][i]中文🙂[/i][/b]" + media, draft);
            assertEquals(draft, PostBody.parse(draft).source());
        }
    }

    @Test public void visualReplyPreservesAddressesAndDoesNotDuplicateTheReplyLabel() {
        String prefix = "[quote][pid=23,99,2]Reply[/pid] [b]Post by [uid=1]甲[/uid] (2025-03-30 10:20):[/b]\n"
                + "[quote]更早的引用[/quote]父楼正文[/quote]\n"
                + "[b]回复 [pid=22,99,2]回复[/pid] 发表者 [uid=2]乙[/uid] (2025-03-30 10:19)[/b]正文";
        PostBody body = PostBody.parse(prefix);
        assertEquals("Reply Post by 甲 (2025-03-30 10:20):\n更早的引用父楼正文\n回复 发表者 乙 (2025-03-30 10:19)正文", body.text());
        assertEquals(prefix, body.source());
        String tail = "[img]./mon_test/a.jpg[/img]\n[s:ac:赞]";
        body.replace(body.text().length(), 0, tail);
        assertEquals(prefix + tail, body.source());
        assertEquals(body.text(), PostBody.parse(body.source()).text());
    }

    @Test public void metadataDoesNotCaptureProseOrFormattingInsideANickname() {
        String raw = "原句 Reply to [pid=16]Reply[/pid]。 [uid=4]A[b]昵称[/b][/uid]";
        PostBody body = PostBody.parse(raw);
        assertEquals("原句 Reply to Reply。 A[b]昵称[/b]", body.text());
        assertEquals(raw, body.source());
    }

    @Test public void malformedAndUnknownSourceAndOpaqueRegionsAreLossless() {
        for (String value : new String[]{"[quote]未闭合", "[b][i]正文[/b][/i]", "[other]段落[/other]",
                "[img]./a.jpg[/img] [s:ac:哭笑]", "[code][b]literal[/b][/code]", "[size=999999%]大[/size]",
                "[url=https://example.org/?a=1&b=2]链接[/url]", "[collapse=更多][B]折叠[/B][/collapse]"}) {
            assertEquals(value, PostBody.parse(value).source());
        }
    }

    @Test public void anExplicitTypingStyleSurvivesChineseCompositionForBlockActionsToo() {
        PostBody body = PostBody.parse("");
        body.format(0, 0, "[quote]", "[/quote]");
        body.replace(0, 0, "zhong");
        body.replace(0, 5, "中");
        body.replace(1, 0, "文");
        assertEquals("[quote]中文[/quote]", body.source());
        body.format(2, 2, "[quote]", "[/quote]");
        body.replace(2, 0, "正文");
        assertEquals("[quote]中文[/quote]正文", body.source());
    }

    @Test public void typingAndComposingKeepTheChosenStyleUntilToggledOff() {
        PostBody b = PostBody.parse("前");
        b.format(1, 1, "[b]", "[/b]");
        b.replace(1, 0, "n");
        b.replace(1, 1, "ni");
        b.replace(1, 2, "你");
        b.replace(2, 0, "好");
        b.format(3, 3, "[b]", "[/b]");
        b.replace(3, 0, "！");
        assertEquals("前[b]你好[/b]！", b.source());
        b.replace(1, 2, "");
        assertEquals("前！", b.source());
    }

    @Test public void deletingAcrossFormattingBoundariesKeepsBothSides() {
        PostBody b = PostBody.parse("[b]甲乙[/b]丙[i]丁戊[/i]");
        b.replace(1, 3, "");
        assertEquals("[b]甲[/b][i]戊[/i]", b.source());
        b.replace(0, 2, "替换");
        assertEquals("替换", b.source());
    }

    @Test public void continuingOutsideAQuoteDoesNotExtendIt() {
        PostBody b = PostBody.parse("[quote]原文[/quote]");
        b.replace(2, 0, "回复");
        assertEquals("[quote]原文[/quote]回复", b.source());
    }

    @Test public void typingModeNeverSerializesEmptyTags() {
        PostBody b = PostBody.parse("好");
        b.format(1, 1, "[b]", "[/b]");
        assertEquals("好", b.source());
    }

    @Test public void togglingPartOfAWordSplitsTheRange() {
        PostBody b = PostBody.parse("[b]甲乙丙[/b]");
        b.format(1, 2, "[b]", "[/b]");
        assertEquals("[b]甲[/b]乙[b]丙[/b]", b.source());
    }

    @Test public void changingColorReplacesThePreviousValueOnlyInsideSelection() {
        PostBody b = PostBody.parse("[color=blue]蓝红[/color]");
        b.format(1, 2, "[color=red]", "[/color]");
        assertEquals("[color=blue]蓝[/color][color=red]红[/color]", b.source());
    }

    @Test public void nestedFormattingRoundTripsAndMapsOffsets() {
        String original = "前[B]粗[i]斜[/i]体[/B]后";
        PostBody body = PostBody.parse(original);
        assertEquals("前粗斜体后", body.text());
        assertEquals(original, body.source());
        assertEquals(original.indexOf('斜'), body.toSource(2, true));
        assertEquals(3, body.toDisplay(original.indexOf("[/i]")));
        assertEquals(1, body.toDisplay(2));
        for (int i = 0; i <= body.text().length(); i++) {
            assertEquals(i, body.toDisplay(body.toSource(i, true)));
            assertEquals(i, body.toDisplay(body.toSource(i, false)));
        }
    }

    @Test public void crossingSelectionsEmitBalancedMarkup() {
        PostBody body = PostBody.parse("1234");
        body.format(0, 3, "[b]", "[/b]");
        body.format(1, 4, "[i]", "[/i]");
        assertEquals("[b]1[i]23[/i][/b][i]4[/i]", body.source());
        assertEquals("1234", PostBody.parse(body.source()).text());
    }

    @Test public void formattingAReversedSelectionKeepsItsTextAndDirection() {
        PostBody body = PostBody.parse("甲中文🙂乙");
        body.format(5, 1, "[b]", "[/b]");
        assertEquals("甲中文🙂乙", body.text());
        assertEquals("甲[b]中文🙂[/b]乙", body.source());
        assertEquals(8, body.toSource(5, false));
        assertEquals(4, body.toSource(1, true));
        assertEquals(5, body.toDisplay(8));
        assertEquals(1, body.toDisplay(4));
        body.format(1, 5, "[b]", "[/b]");
        assertEquals("甲中文🙂乙", body.source());
    }
}
