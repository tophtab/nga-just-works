package gov.anzong.androidnga.ui.post

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import gov.anzong.androidnga.ui.reader.body.PostColorResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BbCodeFormatInserterTest {

    @Test
    fun wrapSelectionCollapsedInsertsPairAndPlacesCursorBetweenTags() {
        val initial = TextFieldValue(text = "Hello world", selection = TextRange(5))
        val updated = BbCodeFormatInserter.wrapSelection(initial, "[b]", "[/b]")

        assertEquals("Hello[b][/b] world", updated.text)
        assertEquals(TextRange(8), updated.selection)
    }

    @Test
    fun wrapSelectionSelectedRangeWrapsTextAndKeepsInnerSelection() {
        val initial = TextFieldValue(text = "Hello world", selection = TextRange(6, 11))
        val updated = BbCodeFormatInserter.wrapSelection(initial, "[b]", "[/b]")

        assertEquals("Hello [b]world[/b]", updated.text)
        assertEquals(TextRange(9, 14), updated.selection)
    }

    @Test
    fun wrapSelectionReversedSelectionWrapsNormalizedRange() {
        val initial = TextFieldValue(text = "甲乙丙", selection = TextRange(2, 1))
        val updated = BbCodeFormatInserter.italic(initial)

        assertEquals("甲[i]乙[/i]丙", updated.text)
        assertEquals(TextRange(4, 5), updated.selection)
    }

    @Test
    fun insertAtCursorInsertsAtCollapsedCursorAndReplacesSelection() {
        val collapsed = TextFieldValue(text = "前 后", selection = TextRange(1))
        val inserted = BbCodeFormatInserter.insertAtCursor(collapsed, "[s:ac:赞同]")
        assertEquals("前[s:ac:赞同] 后", inserted.text)
        assertEquals(TextRange(1 + "[s:ac:赞同]".length), inserted.selection)

        val selected = TextFieldValue(text = "替换这里结束", selection = TextRange(2, 4))
        val replaced = BbCodeFormatInserter.insertAtCursor(selected, "新内容")
        assertEquals("替换新内容结束", replaced.text)
        assertEquals(TextRange(5), replaced.selection)
    }

    @Test
    fun colorHelperWrapsSelectionWithColorTag() {
        val selected = TextFieldValue(text = "警告文字", selection = TextRange(0, 4))
        val updated = BbCodeFormatInserter.color(selected, "red")

        assertEquals("[color=red]警告文字[/color]", updated.text)
        assertEquals(TextRange("[color=red]".length, "[color=red]警告文字".length), updated.selection)

        val collapsed = TextFieldValue(text = "", selection = TextRange(0))
        val emptyColor = BbCodeFormatInserter.color(collapsed, "royalblue")
        assertEquals("[color=royalblue][/color]", emptyColor.text)
        assertEquals(TextRange("[color=royalblue]".length), emptyColor.selection)
    }

    @Test
    fun collapseHelperSupportsOptionalTitle() {
        val plain = BbCodeFormatInserter.collapse(
            TextFieldValue("隐藏内容", TextRange(0, 4)),
            title = null,
        )
        assertEquals("[collapse]隐藏内容[/collapse]", plain.text)

        val titled = BbCodeFormatInserter.collapse(
            TextFieldValue("剧透", TextRange(0, 2)),
            title = "点此展开",
        )
        assertEquals("[collapse=点此展开]剧透[/collapse]", titled.text)

        val collapsedWithTitle = BbCodeFormatInserter.collapse(
            TextFieldValue("", TextRange(0)),
            title = "细节",
        )
        assertEquals("[collapse=细节][/collapse]", collapsedWithTitle.text)
        assertEquals(TextRange("[collapse=细节]".length), collapsedWithTitle.selection)
    }

    @Test
    fun urlHelperHandlesHrefWithLabelWithoutLabelAndWithSelection() {
        val withLabel = BbCodeFormatInserter.url(
            TextFieldValue("访问 ", TextRange(3)),
            href = "https://nga.178.com",
            label = "艾泽拉斯国家地理",
        )
        assertEquals("访问 [url=https://nga.178.com]艾泽拉斯国家地理[/url]", withLabel.text)
        assertEquals(TextRange(withLabel.text.length), withLabel.selection)

        val hrefOnly = BbCodeFormatInserter.url(
            TextFieldValue("", TextRange(0)),
            href = "https://nga.178.com",
            label = null,
        )
        assertEquals("[url]https://nga.178.com[/url]", hrefOnly.text)
        assertEquals(TextRange(hrefOnly.text.length), hrefOnly.selection)

        val wrapSelected = BbCodeFormatInserter.url(
            TextFieldValue("点这里查看", TextRange(0, 3)),
            href = "https://nga.178.com",
            label = null,
        )
        assertEquals("[url=https://nga.178.com]点这里[/url]查看", wrapSelected.text)
    }

    @Test
    fun emoticonAndAdditionalHelpersEmitExpectedNgaBbCode() {
        val emo = BbCodeFormatInserter.emoticon(TextFieldValue("哈哈", TextRange(2)), "[s:ac:赞同]")
        assertEquals("哈哈[s:ac:赞同]", emo.text)
        assertEquals(TextRange(emo.text.length), emo.selection)

        assertEquals(
            "[u]下划线[/u]",
            BbCodeFormatInserter.underline(TextFieldValue("下划线", TextRange(0, 3))).text,
        )
        assertEquals(
            "[del]删除[/del]",
            BbCodeFormatInserter.delete(TextFieldValue("删除", TextRange(0, 2))).text,
        )
        assertEquals(
            "[quote]引用[/quote]",
            BbCodeFormatInserter.quote(TextFieldValue("引用", TextRange(0, 2))).text,
        )
        assertEquals(
            "[code]val x = 1[/code]",
            BbCodeFormatInserter.code(TextFieldValue("val x = 1", TextRange(0, 9))).text,
        )
        assertEquals(
            "[size=130%]大号[/size]",
            BbCodeFormatInserter.size(TextFieldValue("大号", TextRange(0, 2)), 130).text,
        )
        assertEquals(
            "[img]./mon_202609/a.jpg[/img]",
            BbCodeFormatInserter.image(TextFieldValue("", TextRange(0)), "./mon_202609/a.jpg").text,
        )
        assertEquals(
            "[dice]1d100[/dice]",
            BbCodeFormatInserter.roll(TextFieldValue("", TextRange(0)), "1d100").text,
        )
        assertEquals(
            "[h]标题[/h]",
            BbCodeFormatInserter.heading(TextFieldValue("标题", TextRange(0, 2))).text,
        )
        assertEquals(
            "[align=center]居中[/align]",
            BbCodeFormatInserter.align(TextFieldValue("居中", TextRange(0, 2)), "center").text,
        )
    }

    @Test
    fun allNgaSizesAndColorsEmitExpectedBbCodeTemplates() {
        val sizes = listOf(80, 100, 110, 120, 130, 150, 200, 250, 300, 400, 500)
        for (percent in sizes) {
            val collapsed = BbCodeFormatInserter.size(TextFieldValue("", TextRange(0)), percent)
            assertEquals("[size=${percent}%][/size]", collapsed.text)
            assertEquals(TextRange("[size=${percent}%]".length), collapsed.selection)

            val wrapped = BbCodeFormatInserter.size(TextFieldValue("字号", TextRange(0, 2)), percent)
            assertEquals("[size=${percent}%]字号[/size]", wrapped.text)
            assertEquals(
                TextRange("[size=${percent}%]".length, "[size=${percent}%]字号".length),
                wrapped.selection,
            )
        }

        val colors = listOf(
            "skyblue", "royalblue", "blue", "darkblue", "orange", "orangered",
            "crimson", "red", "firebrick", "darkred", "green", "limegreen",
            "seagreen", "teal", "deeppink", "tomato", "coral", "purple",
            "indigo", "burlywood", "sandybrown", "sienna", "chocolate", "silver",
        )
        for (name in colors) {
            val collapsed = BbCodeFormatInserter.color(TextFieldValue("", TextRange(0)), name)
            assertEquals("[color=$name][/color]", collapsed.text)
            assertEquals(TextRange("[color=$name]".length), collapsed.selection)
        }

        val trimmedColor = BbCodeFormatInserter.color(TextFieldValue("", TextRange(0)), " red ")
        assertEquals("[color=red][/color]", trimmedColor.text)
        assertEquals(TextRange("[color=red]".length), trimmedColor.selection)
    }

    @Test
    fun collapsedCursorFormattingHelpersPlaceCursorBetweenTagsAndHandleBlankArguments() {
        val empty = TextFieldValue("", TextRange(0))

        val bold = BbCodeFormatInserter.bold(empty)
        assertEquals("[b][/b]", bold.text)
        assertEquals(TextRange(3), bold.selection)

        val italic = BbCodeFormatInserter.italic(empty)
        assertEquals("[i][/i]", italic.text)
        assertEquals(TextRange(3), italic.selection)

        val underline = BbCodeFormatInserter.underline(empty)
        assertEquals("[u][/u]", underline.text)
        assertEquals(TextRange(3), underline.selection)

        val delete = BbCodeFormatInserter.delete(empty)
        assertEquals("[del][/del]", delete.text)
        assertEquals(TextRange(5), delete.selection)

        val quote = BbCodeFormatInserter.quote(empty)
        assertEquals("[quote][/quote]", quote.text)
        assertEquals(TextRange(7), quote.selection)

        val code = BbCodeFormatInserter.code(empty)
        assertEquals("[code][/code]", code.text)
        assertEquals(TextRange(6), code.selection)

        val heading = BbCodeFormatInserter.heading(empty)
        assertEquals("[h][/h]", heading.text)
        assertEquals(TextRange(3), heading.selection)

        val alignLeft = BbCodeFormatInserter.align(empty, "left")
        assertEquals("[align=left][/align]", alignLeft.text)
        assertEquals(TextRange("[align=left]".length), alignLeft.selection)

        val alignRight = BbCodeFormatInserter.align(empty, " right ")
        assertEquals("[align=right][/align]", alignRight.text)
        assertEquals(TextRange("[align=right]".length), alignRight.selection)

        val blankCollapse = BbCodeFormatInserter.collapse(empty, title = "   ")
        assertEquals("[collapse][/collapse]", blankCollapse.text)
        assertEquals(TextRange("[collapse]".length), blankCollapse.selection)

        val emptyUrl = BbCodeFormatInserter.url(empty, href = "  ", label = "  ")
        assertEquals("[url][/url]", emptyUrl.text)
        assertEquals(TextRange("[url]".length), emptyUrl.selection)

        val labelOnlyUrl = BbCodeFormatInserter.url(empty, href = "", label = "纯标签")
        assertEquals("[url]纯标签[/url]", labelOnlyUrl.text)
        assertEquals(TextRange(labelOnlyUrl.text.length), labelOnlyUrl.selection)

        val emptyImage = BbCodeFormatInserter.image(empty, url = "  ")
        assertEquals("[img][/img]", emptyImage.text)
        assertEquals(TextRange("[img]".length), emptyImage.selection)

        val emptyRoll = BbCodeFormatInserter.roll(empty, expression = "  ")
        assertEquals("[dice][/dice]", emptyRoll.text)
        assertEquals(TextRange("[dice]".length), emptyRoll.selection)

        val trimmedRoll = BbCodeFormatInserter.roll(empty, expression = " 2d6 ")
        assertEquals("[dice]2d6[/dice]", trimmedRoll.text)
        assertEquals(TextRange(trimmedRoll.text.length), trimmedRoll.selection)
    }

    @Test
    fun visualTransformationPreservesExactLengthAndAppliesExpectedSpanStyles() {
        val tagColor = Color(0xFF999999)
        val quoteColor = Color(0xFF607D8B)
        val transformation = BbCodeVisualTransformation(
            tagColor = tagColor,
            quoteColor = quoteColor,
            isDark = false,
        )

        val source = "[b]粗体[/b] [i]斜体[/i] [u]下划线[/u] [del]删除[/del] " +
            "[color=red]红字[/color] [quote]引用[/quote] [s:ac:赞同] [img]./a.png[/img]"
        val transformed = transformation.filter(AnnotatedString(source))

        assertSame(OffsetMapping.Identity, transformed.offsetMapping)
        assertEquals(source, transformed.text.text)
        assertEquals(source.length, transformed.text.length)

        val spans = transformed.text.spanStyles

        fun hasSpan(start: Int, end: Int, predicate: (AnnotatedString.Range<androidx.compose.ui.text.SpanStyle>) -> Boolean): Boolean =
            spans.any { it.start == start && it.end == end && predicate(it) }

        val boldStart = source.indexOf("粗体")
        assertTrue(hasSpan(boldStart, boldStart + 2) { it.item.fontWeight == FontWeight.Bold })

        val italicStart = source.indexOf("斜体")
        assertTrue(hasSpan(italicStart, italicStart + 2) { it.item.fontStyle == FontStyle.Italic })

        val underlineStart = source.indexOf("下划线")
        assertTrue(hasSpan(underlineStart, underlineStart + 3) { it.item.textDecoration == TextDecoration.Underline })

        val delStart = source.indexOf("删除")
        assertTrue(hasSpan(delStart, delStart + 2) { it.item.textDecoration == TextDecoration.LineThrough })

        val redStart = source.indexOf("红字")
        val expectedRed = PostColorResolver.resolveNgaColor("red", isDark = false)
        assertTrue(hasSpan(redStart, redStart + 2) { it.item.color == expectedRed })

        val quoteStart = source.indexOf("引用")
        assertTrue(hasSpan(quoteStart, quoteStart + 2) { it.item.color == quoteColor })

        val openBoldStart = source.indexOf("[b]")
        assertTrue(hasSpan(openBoldStart, openBoldStart + 3) { it.item.color == tagColor })

        val emoticonStart = source.indexOf("[s:ac:赞同]")
        assertTrue(hasSpan(emoticonStart, emoticonStart + "[s:ac:赞同]".length) { it.item.color == tagColor })

        val imgOpenStart = source.indexOf("[img]")
        assertTrue(hasSpan(imgOpenStart, imgOpenStart + 5) { it.item.color == tagColor })
    }

    @Test
    fun visualTransformationKeepsCodeLiteralAndHandlesUnclosedTagsLosslessly() {
        val tagColor = Color(0xFF888888)
        val quoteColor = Color(0xFF556677)
        val transformation = BbCodeVisualTransformation(tagColor, quoteColor, isDark = true)

        val source = "[code][b]literal[/b][/code] [b]unclosed"
        val transformed = transformation.filter(AnnotatedString(source))

        assertEquals(source, transformed.text.text)
        assertEquals(source.length, transformed.text.length)

        // [b]literal[/b] inside [code]...[/code] should not receive a Bold SpanStyle.
        assertTrue(transformed.text.spanStyles.none { it.item.fontWeight == FontWeight.Bold })

        // Both [code] and [/code] and the unclosed [b] still receive tagColor.
        val codeOpen = source.indexOf("[code]")
        val codeClose = source.indexOf("[/code]")
        val unclosedBold = source.lastIndexOf("[b]")
        assertTrue(transformed.text.spanStyles.any { it.start == codeOpen && it.end == codeOpen + 6 && it.item.color == tagColor })
        assertTrue(transformed.text.spanStyles.any { it.start == codeClose && it.end == codeClose + 7 && it.item.color == tagColor })
        assertTrue(transformed.text.spanStyles.any { it.start == unclosedBold && it.end == unclosedBold + 3 && it.item.color == tagColor })
    }
}
