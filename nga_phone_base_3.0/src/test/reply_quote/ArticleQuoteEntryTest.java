package sp.phone.mvp.model.thread;

import static org.junit.Assert.*;

import org.junit.Test;

import sp.phone.http.bean.ThreadRowInfo;

/** Offline entry-body test; QuoteEntryProbe compiles the unchanged production method bodies. */
public class ArticleQuoteEntryTest {
    private static ThreadRowInfo parent(String source) {
        ThreadRowInfo row = new ThreadRowInfo();
        row.setTid(100001);
        row.setPid(50173);
        row.setLou(173);
        row.fid = 7;
        row.setAuthorid(42);
        row.setAuthor("Alice");
        row.setPostdate("2022-09-24 17:19");
        row.setContent(source);
        return row;
    }

    @Test public void nestedQuotesStayInsideTheDirectParentWithItsFollowingBody() {
        String source = "[quote]外层[quote]祖父楼[/quote]外层尾段[/quote]\n直接父楼";
        for (String prefix : QuoteEntryProbe.prefixes(parent(source))) {
            assertTrue(prefix, prefix.contains(source));
            assertEquals(prefix, 3, prefix.split("\\[quote\\]", -1).length - 1);
            assertEquals(prefix, 3, prefix.split("\\[/quote\\]", -1).length - 1);
        }
    }

    @Test public void quoteOnlyParentDoesNotBecomeAnEmptyAttribution() {
        String source = "[quote][pid=11,100001,1]Reply[/pid] [b]Post by Bob (2022-09-24 16:00):[/b]已有的引用正文[/quote]";
        for (String prefix : QuoteEntryProbe.prefixes(parent(source))) {
            assertTrue(prefix, prefix.contains(source));
            assertFalse(prefix, prefix.contains("......"));
        }
    }

    @Test public void longFormattedParentIsNotTruncatedToItsOpeningTag() {
        String source = "[b]" + "正常直接父楼内容🙂".repeat(80) + "[/b]\n后续正文";
        for (String prefix : QuoteEntryProbe.prefixes(parent(source))) {
            assertTrue(prefix, prefix.contains(source));
            assertFalse(prefix, prefix.contains("......"));
        }
    }

    @Test public void replyHeaderAndTheActualBodyRemainAvailableForTheNextReply() {
        String header = "[b]Reply to [pid=11,100001,1]Reply[/pid] Post by [uid=9]Bob[/uid] (2022-09-24 16:00)[/b]";
        for (String source : new String[]{header + "\n直接父楼正文\n后续正文",
                header.replace("[b]", "<b>").replace("[/b]", "</b>") + "\n直接父楼正文\n后续正文"}) {
            ThreadRowInfo row = parent(source);
            for (String prefix : QuoteEntryProbe.prefixes(row)) {
                assertTrue(prefix, prefix.contains(header));
                assertTrue(prefix, prefix.contains("直接父楼正文\n后续正文"));
            }
            assertEquals(source, row.getContent());
        }
    }

    @Test public void htmlReplyDialectNormalizesCaseAndPidOnlyTargetsWithoutFlatteningParagraphs() {
        String header = "[b]Reply to [pid=11]Reply[/pid] Post by [uid=9]Bob[/uid] (2022-09-24 16:00)[/b]";
        String source = header.replace("[b]", "<B>").replace("[/b]", "</B>") + "<BR /><br>直接父楼<br/><br/>后续正文";
        for (String prefix : QuoteEntryProbe.prefixes(parent(source))) {
            assertTrue(prefix, prefix.contains(header));
            assertTrue(prefix, prefix.contains("\n\n直接父楼\n\n后续正文"));
            assertFalse(prefix, prefix.contains("<BR") || prefix.contains("<br"));
        }
    }

    @Test public void inheritedNicknameHtmlDoesNotTurnIntoBodyBreaksOrReplyStructure() {
        String header = "[b]Reply to [pid=11,100001,1]Reply[/pid] Post by [uid=9]Bob<br/>"
                + "<b>Reply to [pid=12,100001,1]Reply[/pid] Post by Carl (2022-09-24 15:00)</b>[/uid] (2022-09-24 16:00)[/b]";
        for (String prefix : QuoteEntryProbe.prefixes(parent(header + "<br/><br/>直接父楼<br/>后续正文"))) {
            assertTrue(prefix, prefix.contains(header));
            assertTrue(prefix, prefix.contains("\n\n直接父楼\n后续正文"));
        }
    }

    @Test public void successiveRepliesKeepEveryEarlierBodyAndEachActualParentAddress() {
        ThreadRowInfo row = parent("[quote]起始引用[/quote]\n第一层正文");
        for (int depth = 0; depth < 3; depth++) {
            String source = row.getContent();
            for (String prefix : QuoteEntryProbe.prefixes(row)) {
                assertTrue(prefix, prefix.contains(source));
                assertEquals(prefix, 1, prefix.split("\\[pid=" + row.getPid() + ",100001,9\\]", -1).length - 1);
            }
            String next = QuoteEntryProbe.prefixes(row)[0] + "第" + (depth + 2) + "层正文";
            row.setPid(row.getPid() + 1);
            row.setLou(row.getLou() + 1);
            row.setContent(next);
        }
        for (String prefix : QuoteEntryProbe.prefixes(row)) {
            assertTrue(prefix, prefix.contains("起始引用"));
            assertTrue(prefix, prefix.contains("第一层正文"));
            assertTrue(prefix, prefix.contains("第2层正文") && prefix.contains("第3层正文") && prefix.contains("第4层正文"));
        }
    }

    @Test public void normalTopicRootKeepsItsContentInAllQuoteEntries() {
        ThreadRowInfo row = parent("正常主楼内容");
        row.setPid(0);
        row.setLou(0);
        for (String prefix : QuoteEntryProbe.prefixes(row)) {
            assertTrue(prefix, prefix.startsWith("[quote][pid=0,100001,1]Reply[/pid]"));
            assertTrue(prefix, prefix.contains("正常主楼内容"));
        }
    }

    @Test public void actualEntriesKeepMentionActionAndTargetExtras() {
        ThreadRowInfo row = parent("正文");
        for (android.content.Intent intent : QuoteEntryProbe.intents(row)) {
            assertEquals("100001", intent.getStringExtra("tid"));
            assertEquals("reply", intent.getStringExtra("action"));
            assertEquals("Alice", intent.getStringExtra("mention"));
            assertTrue(intent.getStringExtra("prefix").contains("[pid=50173,100001,9]"));
        }
        QuoteEntryProbe.View comment = QuoteEntryProbe.comment(row);
        assertEquals(Integer.valueOf(50173), comment.bundle.values.get("pid"));
        assertEquals(Integer.valueOf(100001), comment.bundle.values.get("tid"));
        assertEquals(Integer.valueOf(7), comment.bundle.values.get("fid"));
        assertTrue(comment.comment, comment.comment.contains("正文"));
    }

    @Test public void allReplyEntriesKeepBodyBetweenSeparateQuotes() {
        String source = "[quote]第一段引用[/quote]\n直接父楼中段正文\n[quote]第二段引用[/quote]\n父楼尾段";
        ThreadRowInfo row = parent(source);
        for (String prefix : QuoteEntryProbe.prefixes(row)) {
            assertTrue(prefix, prefix.contains("直接父楼中段正文"));
            assertTrue(prefix, prefix.contains("第一段引用"));
            assertTrue(prefix, prefix.contains("第二段引用"));
            assertTrue(prefix, prefix.contains("父楼尾段"));
            assertTrue(prefix, prefix.startsWith("[quote][pid=50173,100001,9]Reply[/pid]"));
        }
        assertEquals(source, row.getContent());
    }
}
