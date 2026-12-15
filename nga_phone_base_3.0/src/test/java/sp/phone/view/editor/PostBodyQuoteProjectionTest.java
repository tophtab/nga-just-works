package sp.phone.view.editor;

import org.junit.Test;

import static org.junit.Assert.*;

/** Miuix-only projection: empty metadata never becomes visible BBCode or submitted UI text. */
public class PostBodyQuoteProjectionTest {
    @Test public void emptyHeaderAndEmptyTargetAreHiddenButSourceIsByteExact() {
        String source = "[quote][pid=23,99,2]Reply[/pid] [b]Post by [uid=0][/uid] (2026-12-14 10:20):[/b]\n父楼[/quote]\n回帖";
        PostBody body = PostBody.parse(source, true);
        assertEquals("Reply Post by  (2026-12-14 10:20):\n父楼\n回帖", body.text());
        assertEquals(source, body.source());
        assertFalse(body.text().contains("[uid"));
        body.replace(body.text().length(), 0, "🙂");
        assertEquals(source + "🙂", body.source());
    }

    @Test public void emptyBoldAndEmptyQuoteAreLosslessWhileClassicProjectionIsUnchanged() {
        for (String source : new String[]{"[quote][b][/b]父楼[/quote]", "[quote][/quote]回帖",
                "[quote][b][/b][/quote]回帖", "[quote][quote][/quote]父楼[/quote]",
                "[quote][/quote][quote]相邻[/quote]", "[quote]正文[b][/b][/quote]",
                "[b][/b][QUOTE][B][/B]正文[/QUOTE]", "[quote][b][/b][quote][/quote]正文[b][/b][/quote]"}) {
            PostBody body = PostBody.parse(source, true);
            assertFalse(body.text(), body.text().contains("[quote"));
            assertFalse(body.text(), body.text().contains("[b]"));
            assertEquals(source, body.source());
            assertEquals(body.text(), PostBody.parse(body.source(), true).text());
            assertEquals(source, PostBody.parse(source).source());
        }
        assertEquals("[quote][/quote]回帖", PostBody.parse("[quote][/quote]回帖").text());
    }

    @Test public void emptyMetadataAtStartDoesNotConsumeInputOrSelection() {
        String source = "[quote][b][/b]正文[/quote]\n回帖";
        PostBody body = PostBody.parse(source, true);
        int cursor = body.text().indexOf("回帖");
        int sourceCursor = body.toSource(cursor, true);
        assertEquals(source.indexOf("回帖"), sourceCursor);
        assertEquals(cursor, body.toDisplay(sourceCursor));
        body.replace(cursor, 2, "自己的正文🙂");
        assertEquals("[quote][b][/b]正文[/quote]\n自己的正文🙂", body.source());
    }

    @Test public void opaqueCodeAndMalformedTargetsRemainLiteral() {
        for (String source : new String[]{"[code][quote][b][/b][/quote][/code]",
                "[quote][pid=,2,3]Reply[/pid] [uid=x][/uid]正文[/quote]", "[quote]未闭合"}) {
            PostBody body = PostBody.parse(source, true);
            assertEquals(source, body.source());
        }
        assertTrue(PostBody.parse("[code][b][/b][/code]", true).text().contains("[b]"));
    }

    @Test public void formattingAroundEmptyMetadataKeepsItsSourceBeforeNewTextFormatting() {
        PostBody body=PostBody.parse("[quote][b][/b]正文[/quote]",true);
        body.format(0,2,"[i]","[/i]");
        assertEquals("[quote][b][/b][i]正文[/i][/quote]",body.source());
    }

    @Test public void nestedHeadersLongReplyAndReversedSelectionRoundTrip() {
        String source = "[quote][pid=23,99,2]Reply[/pid] [b]Post by [uid=1]甲[/uid] (2026-12-14 10:20):[/b]\n"
                + "[quote][pid=22,99,2]Reply[/pid] [b]Post by [uid=2]很长的作者名字🙂[/uid] (2026-12-14 10:19):[/b]\n前文[/quote]"
                + "父楼\n父楼第二段[/quote]\n自己的回复🙂";
        PostBody body = PostBody.parse(source, true);
        int start = body.text().indexOf("自己的回复");
        int end = body.text().length();
        int sourceStart = body.toSource(start, true), sourceEnd = body.toSource(end, false);
        assertEquals("自己的回复🙂", source.substring(sourceStart, sourceEnd));
        assertEquals(start, body.toDisplay(sourceStart));
        assertEquals(end, body.toDisplay(sourceEnd));
        body.format(end, start, "[i]", "[/i]");
        assertEquals(source.substring(0, sourceStart) + "[i]自己的回复🙂[/i]", body.source());
        assertEquals(body.source(), PostBody.parse(body.source(), true).source());
    }
}
