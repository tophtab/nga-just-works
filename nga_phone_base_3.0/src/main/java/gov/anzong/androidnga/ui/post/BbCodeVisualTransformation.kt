package gov.anzong.androidnga.ui.post

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import gov.anzong.androidnga.ui.reader.body.PostColorResolver
import java.util.Locale

/**
 * Lossless BBCode syntax highlighter and live inline preview for Compose text fields.
 *
 * Uses [OffsetMapping.Identity] so cursor offsets, selections, and IME composition stay 1:1
 * with the raw BBCode buffer.
 */
class BbCodeVisualTransformation(
    private val tagColor: Color,
    private val quoteColor: Color,
    private val isDark: Boolean,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty() || !raw.contains('[')) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val tagRanges = ArrayList<IntRange>()
        val contentStyles = ArrayList<StyledRange>()
        val openStacks = HashMap<String, ArrayDeque<OpenTag>>()

        var searchFrom = 0
        while (searchFrom < raw.length) {
            val match = BBCODE_TAG_REGEX.find(raw, searchFrom) ?: break
            val matchStart = match.range.first
            val matchEnd = match.range.last + 1
            searchFrom = matchEnd

            val slashGroup = match.groupValues[1]
            val nameGroup = match.groupValues[2]
            val argGroup = match.groupValues[3]
            val isClosing = slashGroup == "/"
            val tagName = nameGroup.lowercase(Locale.ROOT)

            // Reject malformed closing tags that carry an argument (e.g. [/color=red]).
            if (isClosing && argGroup.isNotEmpty()) {
                continue
            }

            // Treat [code]...[/code] body as literal text when closed so nested brackets aren't styled.
            if (!isClosing && tagName == "code") {
                tagRanges.add(matchStart until matchEnd)
                val closeMatch = CODE_CLOSE_REGEX.find(raw, matchEnd)
                if (closeMatch != null) {
                    tagRanges.add(closeMatch.range.first until (closeMatch.range.last + 1))
                    searchFrom = closeMatch.range.last + 1
                }
                continue
            }

            tagRanges.add(matchStart until matchEnd)

            if (tagName.isEmpty() || tagName !in STYLED_TAGS) {
                continue
            }

            if (!isClosing) {
                val arg = if (argGroup.startsWith("=")) argGroup.substring(1) else null
                openStacks.getOrPut(tagName) { ArrayDeque() }
                    .addLast(OpenTag(contentStart = matchEnd, arg = arg))
            } else {
                val stack = openStacks[tagName]
                if (stack != null && stack.isNotEmpty()) {
                    val opened = stack.removeLast()
                    if (opened.contentStart < matchStart) {
                        styleForTag(tagName, opened.arg)?.let { style ->
                            contentStyles.add(StyledRange(style, opened.contentStart, matchStart))
                        }
                    }
                }
            }
        }

        // Apply outer spans first so inner spans (e.g. [color=red] inside [quote]) win on overlap.
        contentStyles.sortWith(compareBy<StyledRange>({ it.start }, { -it.end }))

        val annotated = buildAnnotatedString {
            append(raw)
            for (item in contentStyles) {
                addStyle(item.style, item.start, item.end)
            }
            val tagStyle = SpanStyle(color = tagColor)
            for (range in tagRanges) {
                addStyle(tagStyle, range.first, range.last + 1)
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }

    private fun styleForTag(tagName: String, arg: String?): SpanStyle? = when (tagName) {
        "b", "h" -> SpanStyle(fontWeight = FontWeight.Bold)
        "i" -> SpanStyle(fontStyle = FontStyle.Italic)
        "u" -> SpanStyle(textDecoration = TextDecoration.Underline)
        "del" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        "color" -> PostColorResolver.resolveNgaColor(arg, isDark)?.let { SpanStyle(color = it) }
        "quote" -> SpanStyle(color = quoteColor)
        else -> null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BbCodeVisualTransformation) return false
        return tagColor == other.tagColor && quoteColor == other.quoteColor && isDark == other.isDark
    }

    override fun hashCode(): Int {
        var result = tagColor.hashCode()
        result = 31 * result + quoteColor.hashCode()
        result = 31 * result + isDark.hashCode()
        return result
    }

    private class OpenTag(val contentStart: Int, val arg: String?)

    private class StyledRange(val style: SpanStyle, val start: Int, val end: Int)

    companion object {
        private val STYLED_TAGS = setOf("b", "h", "i", "u", "del", "color", "quote")

        private val BBCODE_TAG_REGEX = Regex(
            """\[s:[^:\[\]\s]+:[^\[\]\r\n]+]""" +
                """|\[@[^\[\]\r\n]+]""" +
                """|\[\*]""" +
                """|\[(/?)(b|i|u|del|h|quote|collapse|code|color|size|url|img|align|l|r|dice|roll|list|table|tr|td|uid|pid|tid|font|sup|sub|flash|audio|video|album|hr)(=[^\[\]\r\n]*)?]""",
            RegexOption.IGNORE_CASE,
        )

        private val CODE_CLOSE_REGEX = Regex("""\[/code]""", RegexOption.IGNORE_CASE)
    }
}

/**
 * Pure BBCode insertion and selection-wrapping helpers for Compose [TextFieldValue].
 */
object BbCodeFormatInserter {

    fun wrapSelection(
        value: TextFieldValue,
        openTag: String,
        closeTag: String,
    ): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(0, text.length)
        return if (start == end) {
            val newText = text.substring(0, start) + openTag + closeTag + text.substring(end)
            val cursor = start + openTag.length
            value.copy(text = newText, selection = TextRange(cursor), composition = null)
        } else {
            val selected = text.substring(start, end)
            val newText = text.substring(0, start) + openTag + selected + closeTag + text.substring(end)
            val innerStart = start + openTag.length
            val innerEnd = innerStart + selected.length
            value.copy(text = newText, selection = TextRange(innerStart, innerEnd), composition = null)
        }
    }

    fun insertAtCursor(
        value: TextFieldValue,
        snippet: String,
    ): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(0, text.length)
        val newText = text.substring(0, start) + snippet + text.substring(end)
        val cursor = start + snippet.length
        return value.copy(text = newText, selection = TextRange(cursor), composition = null)
    }

    fun bold(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[b]", "[/b]")

    fun italic(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[i]", "[/i]")

    fun underline(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[u]", "[/u]")

    fun delete(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[del]", "[/del]")

    fun quote(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[quote]", "[/quote]")

    fun collapse(value: TextFieldValue, title: String? = null): TextFieldValue {
        val cleanTitle = title?.trim()
        val openTag = if (cleanTitle.isNullOrEmpty()) "[collapse]" else "[collapse=$cleanTitle]"
        return wrapSelection(value, openTag, "[/collapse]")
    }

    fun code(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[code]", "[/code]")

    fun color(value: TextFieldValue, colorName: String): TextFieldValue =
        wrapSelection(value, "[color=${colorName.trim()}]", "[/color]")

    fun size(value: TextFieldValue, percent: Int): TextFieldValue =
        wrapSelection(value, "[size=${percent}%]", "[/size]")

    fun url(value: TextFieldValue, href: String, label: String? = null): TextFieldValue {
        val cleanHref = href.trim()
        val cleanLabel = label?.trim()
        return when {
            !cleanLabel.isNullOrEmpty() && cleanHref.isNotEmpty() ->
                insertAtCursor(value, "[url=$cleanHref]$cleanLabel[/url]")
            !cleanLabel.isNullOrEmpty() ->
                insertAtCursor(value, "[url]$cleanLabel[/url]")
            cleanHref.isNotEmpty() && !value.selection.collapsed ->
                wrapSelection(value, "[url=$cleanHref]", "[/url]")
            cleanHref.isNotEmpty() ->
                insertAtCursor(value, "[url]$cleanHref[/url]")
            else ->
                wrapSelection(value, "[url]", "[/url]")
        }
    }

    fun image(value: TextFieldValue, url: String): TextFieldValue {
        val cleanUrl = url.trim()
        return if (cleanUrl.isEmpty()) {
            wrapSelection(value, "[img]", "[/img]")
        } else {
            insertAtCursor(value, "[img]$cleanUrl[/img]")
        }
    }

    fun emoticon(value: TextFieldValue, code: String): TextFieldValue =
        insertAtCursor(value, code)

    fun roll(value: TextFieldValue, expression: String): TextFieldValue {
        val cleanExpression = expression.trim()
        return if (cleanExpression.isEmpty()) {
            wrapSelection(value, "[dice]", "[/dice]")
        } else {
            insertAtCursor(value, "[dice]$cleanExpression[/dice]")
        }
    }

    fun heading(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[h]", "[/h]")

    fun align(value: TextFieldValue, mode: String): TextFieldValue =
        wrapSelection(value, "[align=${mode.trim()}]", "[/align]")
}
