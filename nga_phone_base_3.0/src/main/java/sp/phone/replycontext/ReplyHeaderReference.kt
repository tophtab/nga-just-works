package sp.phone.replycontext

import java.util.Objects
import java.util.regex.Pattern

/** Finds missing-body direct replies only. It never rewrites source or scans a quote tree. */
object ReplyHeaderReference {
    private const val FLAGS = Pattern.CASE_INSENSITIVE
    private const val NUMBER = "(?:0|[1-9][0-9]{0,9})"
    private const val ADDRESS =
        "(?:\\[pid=$NUMBER(?:,$NUMBER,$NUMBER)?\\](?:Reply|回复)\\[/pid\\]|\\[tid=$NUMBER\\](?:Topic|主题)\\[/tid\\])"
    private const val UID = "\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\]"
    private val HEADER: Pattern = Pattern.compile(
        "\\A(?:(?:Reply\\s+to|回复|回应)\\s*($ADDRESS)\\s*)?(?:Post\\s*by|发表者|发布者|作者)\\s+([\\s\\S]+?)\\s+\\(" +
            "\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?\\)\\s*[:：]?\\s*\\z",
        FLAGS,
    )
    private val OPEN_BOLD: Pattern = Pattern.compile("(?:\\[b\\]|<b>)", FLAGS)
    private val UID_CLOSE: Pattern = Pattern.compile("\\[/uid\\]", FLAGS)
    private val HEADER_DELIMITER: Pattern =
        Pattern.compile("(\\[uid=-?\\d{1,50}\\])|\\[/?(?:quote|b)\\]|</?b>", FLAGS)
    private val UID_NAME: Pattern = Pattern.compile(UID, FLAGS)
    private val UNSAFE_AUTHOR: Pattern =
        Pattern.compile("\\[/?(?:quote|b|uid)(?:=|\\])|</?b>", FLAGS)
    private const val MAX_HEADER_CHARS = 8192
    private val TARGET: Pattern = Pattern.compile(ADDRESS, FLAGS)
    private val PID: Pattern =
        Pattern.compile("\\[pid=($NUMBER)(?:,($NUMBER),($NUMBER))?\\].*", FLAGS)
    private val TID: Pattern = Pattern.compile("\\[tid=($NUMBER)\\].*", FLAGS)
    private val BREAK: Pattern = Pattern.compile("<br[\\t\\n\\r\\f ]*/?>", FLAGS)
    private val EXISTING_QUOTE: Pattern = Pattern.compile(
        "\\[/?quote\\]|<blockquote\\b|<div\\b[^>]*\\bclass\\s*=\\s*['\"][^'\"]*\\bquote\\b",
        FLAGS,
    )
    private const val MAX_SOURCE_CHARS = 1024 * 1024

    /** The page hint is cache-ordering evidence only, never a guessed parent floor/page request. */
    class Target(
        @JvmField val tid: Int,
        @JvmField val pid: Int,
        @JvmField val pageHint: Int,
    ) {
        init {
            require(tid > 0 && pid >= 0 && pageHint > 0) { "Invalid reply target" }
        }

        override fun equals(other: Any?): Boolean =
            other is Target && tid == other.tid && pid == other.pid

        override fun hashCode(): Int = Objects.hash(tid, pid)
    }

    @JvmStatic
    fun find(source: String?, childTid: Int, childPid: Int): Target? {
        if (source == null || source.length > MAX_SOURCE_CHARS || childTid <= 0 || childPid < 0) {
            return null
        }
        var start = boundary(source, 0)
        val quoted = token(source, start, "[quote]")
        var outer: String? = null
        if (quoted) {
            start = boundary(source, start + "[quote]".length)
            val address = TARGET.matcher(source).region(start, source.length)
            if (address.lookingAt()) {
                outer = address.group()
                start = boundary(source, address.end())
            }
        }
        val bold = boldAt(source, start) ?: return null
        val header = HEADER.matcher(bold.text)
        if (!header.matches()) return null
        val author = header.group(2) ?: return null
        if (UNSAFE_AUTHOR.matcher(UID_NAME.matcher(author).replaceAll("")).find()) return null
        val inner = address(header.group(1), childTid)
        val target = if (outer == null) inner else address(outer, childTid)
        if (target == null || (inner != null && target != inner) ||
            (target.tid == childTid && target.pid == childPid)
        ) {
            return null
        }
        var end = boundary(source, bold.end)
        if (quoted) {
            // Any token before the matching immediate end is already an actual quote body.
            if (!token(source, end, "[/quote]")) return null
            end += "[/quote]".length
        }
        // Conservative: don't repeat any explicit quote the server already supplied in this reply.
        if (EXISTING_QUOTE.matcher(source).region(end, source.length).find()) return null
        return target
    }

    /** Flat bounded token scan: malformed long metadata cannot consume the Java regex stack. */
    private fun boldAt(source: String, start: Int): BoldHeader? {
        val limit = minOf(source.length, start + MAX_HEADER_CHARS)
        val opening = OPEN_BOLD.matcher(source).region(start, limit)
        if (!opening.lookingAt()) return null
        val textStart = opening.end()
        val close = if (opening.group()[0] == '[') "[/b]" else "</b>"
        val tokens = HEADER_DELIMITER.matcher(source).region(textStart, limit)
        while (tokens.find()) {
            if (tokens.group(1) != null) {
                val uidEnd = UID_CLOSE.matcher(source).region(tokens.end(), limit)
                if (!uidEnd.find()) return null
                tokens.region(uidEnd.end(), limit)
            } else if (tokens.group().equals(close, ignoreCase = true)) {
                return BoldHeader(source.substring(textStart, tokens.start()), tokens.end())
            } else {
                return null
            }
        }
        return null
    }

    private class BoldHeader(val text: String, val end: Int)

    private fun address(value: String?, childTid: Int): Target? {
        if (value == null) return null
        val pid = PID.matcher(value)
        val tid = TID.matcher(value)
        try {
            if (pid.matches()) {
                val id = pid.group(1)!!.toInt()
                val topic = pid.group(2)?.toInt() ?: childTid
                val page = pid.group(3)?.toInt() ?: 1
                return if (topic > 0 && page > 0) Target(topic, id, page) else null
            }
            if (tid.matches()) {
                val topic = tid.group(1)!!.toInt()
                return if (topic > 0) Target(topic, 0, 1) else null
            }
        } catch (_: NumberFormatException) {
            /* Literal invalid values are not repaired. */
        }
        return null
    }

    private fun boundary(source: String, startCursor: Int): Int {
        var cursor = startCursor
        while (cursor < source.length) {
            if (Character.isWhitespace(source[cursor])) {
                cursor++
                continue
            }
            val br = BREAK.matcher(source).region(cursor, source.length)
            if (!br.lookingAt()) break
            cursor = br.end()
        }
        return cursor
    }

    private fun token(source: String, offset: Int, token: String): Boolean =
        source.regionMatches(offset, token, 0, token.length, ignoreCase = true)
}
