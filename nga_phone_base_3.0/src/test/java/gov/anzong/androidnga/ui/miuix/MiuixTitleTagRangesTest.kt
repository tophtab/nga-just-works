package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.assertEquals
import org.junit.Test

class MiuixTitleTagRangesTest {
    @Test
    fun findsEveryCompleteNonNestedPairIncludingItsBrackets() {
        val title = "前😀 [短] 和 [] 再 [长标题] 后"
        val ranges = MiuixTitleTagRanges.parse(title)
        assertEquals(
            listOf("[短]", "[]", "[长标题]"),
            ranges.map { title.substring(it.start, it.end) },
        )
        // Android/Compose offsets are UTF-16: the supplementary emoji occupies two indices.
        assertEquals(title.indexOf("[短]"), ranges.first().start)
    }

    @Test
    fun leavesUnmatchedAndNestedPairsUntouchedAndRecoversAfterThem() {
        val title = "[未闭合 [嵌套]] / 单独] / [后续] / 尾["
        val ranges = MiuixTitleTagRanges.parse(title)
        assertEquals(listOf("[后续]"), ranges.map { title.substring(it.start, it.end) })
    }

    @Test
    fun excludesReplyContentAndTheClassicHelperSuffixes() {
        val subject = "[讨论] 正文"
        val formatted = "$subject + [锁定] [合集]  [板块]"
        assertEquals(
            listOf(MiuixTitleTagRange(0, 4)),
            MiuixTitleTagRanges.subjectRanges(formatted, subject.length),
        )
        assertEquals(emptyList<MiuixTitleTagRange>(), MiuixTitleTagRanges.subjectRanges(formatted, null))
        assertEquals(emptyList<MiuixTitleTagRange>(), MiuixTitleTagRanges.subjectRanges(formatted, 0))
    }

    @Test
    fun mergesOnlyTouchingGlyphBoxesWithinOneTagAndOneLine() {
        val glyphs = listOf(
            MiuixTitleTagBox(8f, 1f, 12f, 18f),
            MiuixTitleTagBox(2f, 0f, 6f, 20f),
            MiuixTitleTagBox(6f, 2f, 8f, 19f),
            MiuixTitleTagBox(20f, 1f, 25f, 18f), // Separate bidi visual run, not plain-text background.
            MiuixTitleTagBox(25f, 1f, 25f, 18f), // Zero-width surrogate / combining component.
        )
        assertEquals(
            listOf(MiuixTitleTagBox(2f, 0f, 12f, 20f), MiuixTitleTagBox(20f, 1f, 25f, 18f)),
            MiuixTitleTagGeometry.mergeGlyphBoxes(glyphs),
        )
    }

    @Test
    fun adjacentEmptyEmojiAndMultilineTagsKeepExactUtf16Boundaries() {
        val title = "[][😀中文][👩‍💻][跨\n行] plain [尾"
        val ranges = MiuixTitleTagRanges.parse(title)
        assertEquals(listOf("[]", "[😀中文]", "[👩‍💻]", "[跨\n行]"), ranges.map { title.substring(it.start, it.end) })
        assertEquals(2, ranges[1].start)
        assertEquals(title.indexOf("[👩‍💻]"), ranges[2].start)
        assertEquals(title.indexOf("] plain") + 1, ranges.last().end)
    }

    @Test
    fun plainAndUnmatchedTextHaveNoBackgroundRanges() {
        listOf("", "普通标题😀", "left[open", "close]right", "[[nested]]", "[a[b]c]", "[[[]]]")
            .forEach { assertEquals("title=$it", emptyList<MiuixTitleTagRange>(), MiuixTitleTagRanges.parse(it)) }
    }

    @Test
    fun hidesOffscreenTagsAndDoesNotExtendVisibleSegmentsPastEllipsis() {
        val visible = listOf(MiuixVisibleTextLine(0, 6), MiuixVisibleTextLine(6, 10))
        assertEquals(emptyList<MiuixTitleTagRange>(), MiuixTitleTagRanges.visibleLineSegments(MiuixTitleTagRange(11, 30), visible))
        assertEquals(
            listOf(MiuixTitleTagRange(7, 10)),
            MiuixTitleTagRanges.visibleLineSegments(MiuixTitleTagRange(7, 30), visible),
        )
    }

    @Test
    fun clipsEachTagToEveryVisibleLineSegment() {
        val range = MiuixTitleTagRange(2, 12)
        val lines = listOf(
            MiuixVisibleTextLine(0, 5),
            MiuixVisibleTextLine(5, 9),
            MiuixVisibleTextLine(9, 11), // 11 is the visible end before ellipsis.
        )
        assertEquals(
            listOf(MiuixTitleTagRange(2, 5), MiuixTitleTagRange(5, 9), MiuixTitleTagRange(9, 11)),
            MiuixTitleTagRanges.visibleLineSegments(range, lines),
        )
    }
}
