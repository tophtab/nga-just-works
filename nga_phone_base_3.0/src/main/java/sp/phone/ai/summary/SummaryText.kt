package sp.phone.ai.summary

import sp.phone.util.StringHelper
import java.util.regex.Pattern

/** Text-only extraction. It never renders HTML, resolves a URL, or reads another floor. */
object SummaryText {

    private const val MAX_SOURCE_CHARS = 64000
    private val HIDDEN_HTML = Pattern.compile(
        "(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>|<!--.*?-->",
    )
    private val MEDIA = Pattern.compile(
        "(?is)\\[(img|flash|audio|video|attach)(?:[=\\s][^\\]]*)?].*?\\[/\\1]",
    )
    private val TAGS = Pattern.compile(
        "(?i)\\[/?(?:b|i|u|s|del|h|h1|h2|size|font|color|align|center|left|right|url|uid|pid|tid|fid|code|collapse|list|li|table|tr|td)(?:[=\\s][^\\]]*)?]",
    )
    private val NUMERIC_ENTITY = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")
    private val LINE_BREAK_HTML = Regex("(?i)<br\\s*/?>|</(?:p|div|li|tr|h[1-6])\\s*>")
    private val OTHER_HTML_TAGS = Regex("(?s)</?[a-zA-Z][^>]*>")
    private val QUOTE_START = Regex("(?i)\\[quote(?:=[^\\]]*)?]")
    private val QUOTE_END = Regex("(?i)\\[/quote]")
    private val SMILEY = Regex("(?i)\\[s:[^\\]]*]")
    private val CONTROL_CHARS = Regex("[\\p{Cntrl}&&[^\\n\\t]]")
    private val HORIZONTAL_WHITESPACE = Regex("[ \\t]+")
    private val NEWLINE_SPACES = Regex(" *\n *")
    private val MULTI_NEWLINES = Regex("\n{3,}")

    @JvmStatic
    fun plain(source: String?, limit: Int): String {
        var text = limit(source, MAX_SOURCE_CHARS)
        text = HIDDEN_HTML.matcher(text).replaceAll("")
        text = LINE_BREAK_HTML.replace(text, "\n")
        text = OTHER_HTML_TAGS.replace(text, "")
        text = MEDIA.matcher(text).replaceAll("[媒体]")
        text = QUOTE_START.replace(text, "\n引用：\n")
        text = QUOTE_END.replace(text, "\n引用结束\n")
        text = SMILEY.replace(text, "[表情]")
        text = TAGS.matcher(text).replaceAll("")
        text = StringHelper.unescapeHTML(decodeNumericEntities(text)).orEmpty()
        text = text.replace('\u00a0', ' ').replace('\u3000', ' ')
        text = CONTROL_CHARS.replace(text, "")
        text = HORIZONTAL_WHITESPACE.replace(text, " ")
        text = NEWLINE_SPACES.replace(text, "\n")
        text = MULTI_NEWLINES.replace(text, "\n\n").trim()
        return limit(text, limit)
    }

    @JvmStatic
    fun limit(value: String?, maximum: Int): String {
        if (value == null) {
            return ""
        }
        if (value.length <= maximum) {
            return value
        }
        var end = maximum
        if (end > 0 && Character.isHighSurrogate(value[end - 1])) {
            end--
        }
        return value.substring(0, end)
    }

    private fun decodeNumericEntities(text: String): String {
        return NUMERIC_ENTITY.replace(text) { match ->
            val digits = match.groupValues[1]
            try {
                val value = if (digits.startsWith("x")) {
                    digits.substring(1).toInt(16)
                } else {
                    digits.toInt(10)
                }
                if (Character.isValidCodePoint(value) &&
                    value !in Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code
                ) {
                    String(Character.toChars(value))
                } else {
                    match.value
                }
            } catch (_: NumberFormatException) {
                // Preserve an invalid entity as text; never include its source in diagnostics.
                match.value
            }
        }
    }
}
