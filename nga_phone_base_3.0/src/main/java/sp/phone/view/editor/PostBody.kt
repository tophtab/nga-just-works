package sp.phone.view.editor

import java.util.Locale
import java.util.TreeMap
import java.util.regex.Pattern
import kotlin.math.max
import kotlin.math.min

/** Editable UTF-16 text plus ranges. Only matched forum tags are projected out of the text. */
class PostBody {
    private val text = StringBuilder()
    private val marks = ArrayList<Mark>()

    // A collapsed selection affects future input only. Keep an explicit OFF choice too,
    // so the preceding run does not immediately re-apply a style the user just disabled.
    private val typing = ArrayList<Mark>()
    private var typingAt: Int = -1

    class Mark(
        @JvmField val open: String,
        @JvmField val close: String,
        @JvmField var start: Int,
        @JvmField var end: Int,
    ) {
        @JvmField
        val kind: String = close.substring(2, close.length - 1).lowercase(Locale.ROOT)

        // Source order keeps zero-width metadata lossless at shared display boundaries.
        internal var sourceOpen: Int = -1
        internal var sourceClose: Int = -1
        internal var emptySource: Boolean = false
    }

    fun text(): String = text.toString()

    fun marks(): List<Mark> = marks

    fun moveCursor(anchor: Int, focus: Int) {
        if (anchor != typingAt || anchor != focus) clearTyping()
    }

    private fun clearTyping() {
        typing.clear()
        typingAt = -1
    }

    fun replace(start: Int, removed: Int, inserted: String) {
        val end = start + removed
        val added = inserted.length
        val delta = added - removed
        val useTyping = typingAt == start && removed == 0
        val composing = removed > 0 && added > 0 && typingAt == end &&
            typing.all { it.start <= start && it.end >= end }
        val right = ArrayList<Mark>()
        for (m in marks) {
            if (m.emptySource) {
                if (removed > 0 && m.start > start && m.start < end) {
                    m.emptySource = false
                } else if (m.start > start && m.start >= end) {
                    m.start += delta
                    m.end += delta
                }
                continue
            }
            val apply = if (removed == 0) {
                if (useTyping) typing.contains(m) else inherits(m, start)
            } else {
                m.start <= start && m.end >= end
            }
            if (apply) {
                m.end += delta
            } else if (m.start >= end) {
                m.start += delta
                m.end += delta
            } else if (m.end > start) {
                if (m.end > end) right.add(Mark(m.open, m.close, start + added, m.end + delta))
                m.end = start
            }
        }
        marks.removeAll { it.end < it.start || (it.end == it.start && !it.emptySource) }
        marks.addAll(right)
        if (useTyping && added > 0) {
            for (style in typing) {
                if (!marks.contains(style)) {
                    style.start = start
                    style.end = start + added
                    marks.add(style)
                }
            }
            typingAt = start + added
        } else if (composing) {
            typingAt = start + added
        } else {
            clearTyping()
        }
        text.replace(start, end, inserted)
    }

    fun format(anchor: Int, focus: Int, open: String, close: String) {
        val start = min(anchor, focus)
        val end = max(anchor, focus)
        val style = Mark(open, close, start, end)
        moveCursor(anchor, focus)
        if (start == end) {
            if (typingAt != start) {
                for (m in marks) if (inherits(m, start)) typing.add(m)
                typingAt = start
            }
            setStyle(typing, style, cursor = true)
            return
        }
        setStyle(marks, style, cursor = false)
    }

    /** A crossing selection closes the inner tag temporarily, then reopens it after the outer one. */
    private fun encode(): Encoded {
        val result = Encoded()
        val events = TreeMap<Int, MutableList<Mark>>()
        for (m in marks) {
            if (m.end < m.start) continue
            events.getOrPut(m.start) { ArrayList() }.add(m)
            events.getOrPut(m.end) { ArrayList() }
        }
        val active = ArrayList<Mark>()
        var cursor = 0
        for (pos in events.keys) {
            result.source.append(text, cursor, pos)
            val before = result.source.length
            val tags = ArrayList<Tag>()
            val emptyTags = ArrayList<Tag>()
            var stop = 0
            while (stop < active.size && active[stop].end > pos) stop++
            for (i in active.size - 1 downTo stop) {
                val mark = active[i]
                tags.add(Tag(mark.close, mark.sourceClose))
            }
            active.removeAll { it.end <= pos }
            for (i in stop until active.size) {
                val mark = active[i]
                tags.add(Tag(mark.open, mark.sourceOpen))
            }
            val newMarks = events.getValue(pos)
            newMarks.sortWith(compareByDescending { it.end })
            for (m in newMarks) {
                if (m.start == m.end) {
                    emptyTags.add(Tag(m.open, m.sourceOpen))
                    emptyTags.add(Tag(m.close, m.sourceClose))
                    continue
                }
                tags.add(Tag(m.open, m.sourceOpen))
                active.add(m)
            }
            // Empty headers may precede a child's open or sit just before a parent's close.
            // They share one display offset, so merge their original source order explicitly.
            emptyTags.sortBy { it.order }
            var empty = 0
            for (tag in tags) {
                // A new format opens at the source-selection's right edge: existing empty
                // metadata precedes it. New closes stay before trailing empty source atoms.
                if (tag.order < 0 && !tag.text.startsWith("[/")) {
                    while (empty < emptyTags.size) result.source.append(emptyTags[empty++].text)
                }
                while (empty < emptyTags.size && tag.order >= 0 && emptyTags[empty].order < tag.order) {
                    result.source.append(emptyTags[empty++].text)
                }
                result.source.append(tag.text)
            }
            while (empty < emptyTags.size) result.source.append(emptyTags[empty++].text)
            result.tags.add(intArrayOf(pos, result.source.length - before))
            cursor = pos
        }
        result.source.append(text, cursor, text.length)
        return result
    }

    private class Encoded {
        val source = StringBuilder()
        val tags = ArrayList<IntArray>()
    }

    private class Tag(val text: String, val order: Int)

    fun source(): String = encode().source.toString()

    fun toSource(offset: Int, right: Boolean): Int {
        var result = offset
        for (tag in encode().tags) {
            if (tag[0] > offset || (tag[0] == offset && !right)) break
            result += tag[1]
        }
        return result
    }

    fun toDisplay(offset: Int): Int {
        var result = offset
        for (tag in encode().tags) {
            if (tag[0] >= result) break
            result = max(tag[0], result - tag[1])
        }
        return result
    }

    companion object {
        private val TOKEN: Pattern = Pattern.compile(
            "\\[(/?)(b|i|u|del|quote|url|collapse|color|size|code|img|uid|pid|tid)(=[^\\[\\]\\r\\n]*)?]",
            Pattern.CASE_INSENSITIVE,
        )
        private val ATTRIBUTION: Pattern = Pattern.compile(
            "\\s*(?:Post\\s+by|发表者|发布者|作者)\\s+[^\\r\\n]*?\\(\\d{4}-\\d{2}-\\d{2}[^)]*\\)\\s*[:：]?\\s*\\[/b]",
            Pattern.CASE_INSENSITIVE,
        )
        private val METADATA_ID_REGEX = Regex("=-?[0-9]{1,50}(?:,[0-9]{1,50},[0-9]{1,50})?")
        private val REPLY_INTRO_REGEX = Regex("(?:回复|回应|Reply\\s+to)\\s*", RegexOption.IGNORE_CASE)
        private val REPLY_LABEL_REGEX = Regex("回复|Reply", RegexOption.IGNORE_CASE)
        private val SIZE_ARG_REGEX = Regex("=[1-9][0-9]{0,2}%?")
        private val COLOR_ARG_REGEX = Regex("=(?:[a-zA-Z]+|#[0-9a-fA-F]{6})")

        /** Hide matched empty metadata only for the Miuix projection; retain its source atoms. */
        @JvmStatic
        @JvmOverloads
        fun parse(source: String, hideEmptyMetadata: Boolean = false): PostBody {
            val body = PostBody()
            val matcher = TOKEN.matcher(source)
            val stack = ArrayList<Mark>()
            val pairs = TreeMap<Int, Mark>()
            while (matcher.find()) {
                val kind = matcher.group(2)!!.lowercase(Locale.ROOT)
                val closing = !matcher.group(1).isNullOrEmpty()
                val arg = matcher.group(3)
                if (!closing) {
                    // Opaque payloads may contain literal brackets. Keep image and code source
                    // for the media decorator and never parse a nickname as nested markup.
                    if (kind == "img" || kind == "code" || kind == "uid" ||
                        kind == "pid" || kind == "tid"
                    ) {
                        var start = matcher.start()
                        val inside = matcher.end()
                        val end = "[/$kind]"
                        while (matcher.find()) {
                            if (!matcher.group().equals(end, ignoreCase = true)) continue
                            if (kind == "img" || kind == "code" || arg == null ||
                                !METADATA_ID_REGEX.matches(arg) ||
                                (matcher.start() == inside && !hideEmptyMetadata)
                            ) {
                                break
                            }
                            // Only hide a repeated introduction immediately inside a reply header.
                            if (kind == "pid" && stack.isNotEmpty()) {
                                val bold = stack[stack.size - 1]
                                if (bold.kind == "b" && start - bold.end <= 20 &&
                                    REPLY_INTRO_REGEX.matches(source.substring(bold.end, start)) &&
                                    REPLY_LABEL_REGEX.matches(source.substring(inside, matcher.start())) &&
                                    ATTRIBUTION.matcher(source).region(matcher.end(), source.length).lookingAt()
                                ) {
                                    start = bold.end
                                }
                            }
                            val link = Mark(source.substring(start, inside), matcher.group(), start, matcher.start())
                            pairs[start] = link
                            pairs[link.end] = link
                            break
                        }
                        continue
                    }
                    if (kind == "size") {
                        if (arg == null || !SIZE_ARG_REGEX.matches(arg)) continue
                    } else if (kind == "color") {
                        if (arg == null || !COLOR_ARG_REGEX.matches(arg)) continue
                    } else if (arg != null && kind != "url" && kind != "collapse") {
                        continue
                    }
                    stack.add(Mark(matcher.group(), "[/$kind]", matcher.start(), matcher.end()))
                } else if (arg == null && stack.isNotEmpty()) {
                    val top = stack[stack.size - 1]
                    if (top.kind != kind) {
                        stack.clear() // Keep malformed, crossed tags visible for source correction.
                        continue
                    }
                    stack.removeAt(stack.size - 1)
                    if (top.end == matcher.start() && !hideEmptyMetadata) continue
                    val pair = Mark(top.open, matcher.group(), top.start, matcher.start())
                    pairs[pair.start] = pair
                    pairs[pair.end] = pair
                }
            }
            var cursor = 0
            for (position in pairs.keys) {
                val pair = pairs.getValue(position)
                body.text.append(source, cursor, position)
                if (position == pair.end) {
                    pair.end = body.text.length
                    pair.emptySource = pair.start == pair.end
                    cursor = position + pair.close.length
                } else {
                    pair.sourceOpen = pair.start
                    pair.sourceClose = pair.end
                    pair.start = body.text.length
                    body.marks.add(pair)
                    cursor = position + pair.open.length
                }
            }
            body.text.append(source, cursor, source.length)
            return body
        }

        private fun inherits(m: Mark, at: Int): Boolean {
            return m.start < at && (
                m.end > at || (
                    m.end == at && m.kind != "quote" &&
                        m.kind != "collapse" && m.kind != "url" &&
                        m.kind != "pid" && m.kind != "tid" && m.kind != "uid"
                    )
                )
        }

        private fun setStyle(ranges: MutableList<Mark>, style: Mark, cursor: Boolean) {
            var remove = false
            val outside = ArrayList<Mark>()
            for (i in ranges.size - 1 downTo 0) {
                val old = ranges[i]
                if (old.emptySource) continue
                if (old.kind != style.kind) continue
                if (!cursor && (old.start >= style.end || old.end <= style.start)) continue
                if (old.open.equals(style.open, ignoreCase = true) &&
                    (cursor || (old.start <= style.start && old.end >= style.end))
                ) {
                    remove = true
                }
                ranges.removeAt(i)
                if (!cursor) {
                    if (old.start < style.start) outside.add(Mark(old.open, old.close, old.start, style.start))
                    if (old.end > style.end) outside.add(Mark(old.open, old.close, style.end, old.end))
                }
            }
            ranges.addAll(outside)
            if (!remove) ranges.add(style)
        }
    }
}
