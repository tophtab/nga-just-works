package sp.phone.replycontext

import java.util.Collections
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Display-only fragment and image-index copy; never assigned to a ThreadRowInfo or its cache. */
class ReplyContextBody(
    target: ReplyHeaderReference.Target?,
    html: String?,
    images: List<String?>?,
    label: String?,
) {
    @JvmField
    val target: ReplyHeaderReference.Target

    private val fragment: String
    private val fallbackLabel: String
    private val images: List<String?>

    init {
        if (target == null || html == null || html.trim { it <= ' ' }.isEmpty()) {
            throw IllegalArgumentException("Missing parent body")
        }
        this.target = target
        this.images = Collections.unmodifiableList(ArrayList(images ?: emptyList()))
        fallbackLabel = escape(label)
        fragment = "<div class='reply-context-body' $MARKER='true'>$html</div>"
    }

    /** Insert inside the decoded reply card. Leave the child prose and its links outside it. */
    fun attachTo(original: String?): String? {
        if (original == null || original.contains(MARKER)) return original
        val body = BODY.matcher(original)
        if (!body.find()) return original
        val end = BODY_END.matcher(original).region(body.end(), original.length)
        if (!end.find()) return original
        val limit = end.start()
        var start = skipSpacing(original, body.end(), limit)
        val tags = DIV.matcher(original).region(start, limit)
        if (tags.lookingAt() && hasClass(tags.group(), "title")) {
            if (!moveToClosingDiv(tags)) return original
            start = skipSpacing(original, tags.end(), limit)
            tags.region(start, limit)
        }
        if (tags.lookingAt() && hasClass(tags.group(), "quote")) {
            // ReplyHeaderReference only admits empty quotes. Both appearances keep the
            // entire attribution here, including a possible link before the author.
            if (!moveToClosingDiv(tags)) return original
            val insertion = tags.start()
            return original.substring(0, insertion) + fragment + original.substring(insertion)
        }
        // Classic renders a direct reply to the topic as a bold byline without an outer div.
        val header: String
        var after = start
        if (original.startsWith("<b>Reply to ", start)) {
            val close = original.indexOf("</b>", start)
            if (close < 0 || close >= limit) return original
            after = close + 4
            header = original.substring(start, after)
        } else {
            header = "<span class='reply-context-source'>$fallbackLabel</span>"
        }
        return original.substring(0, start) + "<div class='quote'>$header$fragment</div>" +
            original.substring(after)
    }

    fun imageUrls(original: List<String?>?): List<String> {
        val values = LinkedHashSet<String>()
        if (original != null) {
            for (url in original) {
                if (url != null) values.add(url)
            }
        }
        for (url in images) {
            if (url != null) values.add(url)
        }
        return Collections.unmodifiableList(ArrayList(values))
    }

    companion object {
        private val BODY: Pattern = Pattern.compile("<body\\b[^>]*>", Pattern.CASE_INSENSITIVE)
        private val BODY_END: Pattern = Pattern.compile("</body\\s*>", Pattern.CASE_INSENSITIVE)
        private val DIV: Pattern = Pattern.compile("</?div\\b[^>]*>", Pattern.CASE_INSENSITIVE)
        private val BREAK: Pattern = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE)
        private val CLASS: Pattern =
            Pattern.compile("\\bclass\\s*=\\s*(['\"])(.*?)\\1", Pattern.CASE_INSENSITIVE)
        private val WHITESPACE_REGEX = Regex("\\s+")
        private const val MARKER = "data-nga-reply-context"

        private fun skipSpacing(html: String, startCursor: Int, end: Int): Int {
            var cursor = startCursor
            val lineBreak = BREAK.matcher(html)
            while (cursor < end) {
                if (Character.isWhitespace(html[cursor])) {
                    cursor++
                } else if (lineBreak.region(cursor, end).lookingAt()) {
                    cursor = lineBreak.end()
                } else {
                    break
                }
            }
            return cursor
        }

        private fun hasClass(tag: String, name: String): Boolean {
            val classes = CLASS.matcher(tag)
            if (classes.find()) {
                val group = classes.group(2) ?: return false
                for (value in group.split(WHITESPACE_REGEX)) {
                    if (value.equals(name, ignoreCase = true)) return true
                }
            }
            return false
        }

        private fun moveToClosingDiv(tags: Matcher): Boolean {
            var depth = 1
            while (tags.find()) {
                if (tags.group().startsWith("</")) depth-- else depth++
                if (depth == 0) return true
            }
            return false
        }

        private fun escape(value: String?): String =
            value?.replace("&", "&amp;")
                ?.replace("<", "&lt;")
                ?.replace(">", "&gt;")
                ?.replace("'", "&#39;")
                ?.replace("\"", "&quot;")
                ?: ""
    }
}
