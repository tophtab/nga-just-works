package gov.anzong.androidnga.ui.post

import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.TreeMap
import java.util.regex.Pattern

/**
 * Editable UTF-16 text plus matched BBCode mark ranges.
 * Only matched forum tags are projected out of displayed text so source round-tripping stays lossless.
 */
class PostBody {
    private val text = StringBuilder()
    private val marks = ArrayList<Mark>()
    private val typing = ArrayList<Mark>()
    private var typingAt = -1

    class Mark(
        val open: String,
        val close: String,
        var start: Int,
        var end: Int,
    ) {
        val kind: String = close.substring(2, close.length - 1).lowercase(Locale.ROOT)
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
                if (useTyping) m in typing else inherits(m, start)
            } else {
                m.start <= start && m.end >= end
            }
            when {
                apply -> m.end += delta
                m.start >= end -> {
                    m.start += delta
                    m.end += delta
                }
                m.end > start -> {
                    if (m.end > end) right.add(Mark(m.open, m.close, start + added, m.end + delta))
                    m.end = start
                }
            }
        }
        marks.removeAll { it.end < it.start || (it.end == it.start && !it.emptySource) }
        marks.addAll(right)
        if (useTyping && added > 0) {
            for (style in typing) {
                if (style !in marks) {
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
        val start = minOf(anchor, focus)
        val end = maxOf(anchor, focus)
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
            result = maxOf(tag[0], result - tag[1])
        }
        return result
    }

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
        for ((pos, newMarks) in events) {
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
            newMarks.sortByDescending { it.end }
            for (m in newMarks) {
                if (m.start == m.end) {
                    emptyTags.add(Tag(m.open, m.sourceOpen))
                    emptyTags.add(Tag(m.close, m.sourceClose))
                } else {
                    tags.add(Tag(m.open, m.sourceOpen))
                    active.add(m)
                }
            }
            emptyTags.sortBy { it.order }
            var empty = 0
            for (tag in tags) {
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

    companion object {
        private val TOKEN = Pattern.compile(
            "\\[(/?)(b|i|u|del|quote|url|collapse|color|size|code|img|uid|pid|tid)(=[^\\[\\]\\r\\n]*)?]",
            Pattern.CASE_INSENSITIVE,
        )
        private val ATTRIBUTION = Pattern.compile(
            "\\s*(?:Post\\s+by|发表者|发布者|作者)\\s+[^\\r\\n]*?\\(\\d{4}-\\d{2}-\\d{2}[^)]*\\)\\s*[:：]?\\s*\\[/b]",
            Pattern.CASE_INSENSITIVE,
        )
        private val ID_ARG = Regex("=-?[0-9]{1,50}(?:,[0-9]{1,50},[0-9]{1,50})?")
        private val SIZE_ARG = Regex("=[1-9][0-9]{0,2}%?")
        private val COLOR_ARG = Regex("=(?:[a-zA-Z]+|#[0-9a-fA-F]{6})")
        private val REPLY_PREFIX = Regex("(?i)(?:回复|回应|Reply\\s+to)\\s*")
        private val REPLY_CAPTION = Regex("(?i)回复|Reply")
        private val NON_INHERITED_KINDS = setOf("quote", "collapse", "url", "pid", "tid", "uid")

        /** Hide matched empty metadata only for Miuix projection; retain its source atoms losslessly. */
        fun parse(source: String, hideEmptyMetadata: Boolean = false): PostBody {
            val body = PostBody()
            val matcher = TOKEN.matcher(source)
            val stack = ArrayList<Mark>()
            val pairs = TreeMap<Int, Mark>()
            while (matcher.find()) {
                val kind = matcher.group(2)?.lowercase(Locale.ROOT) ?: continue
                val closing = !matcher.group(1).isNullOrEmpty()
                val arg = matcher.group(3)
                if (!closing) {
                    if (kind == "img" || kind == "code" || kind == "uid" || kind == "pid" || kind == "tid") {
                        var start = matcher.start()
                        val inside = matcher.end()
                        val endTag = "[/$kind]"
                        while (matcher.find()) {
                            if (!matcher.group().equals(endTag, ignoreCase = true)) continue
                            if (kind == "img" || kind == "code" || arg == null || !ID_ARG.matches(arg) ||
                                (matcher.start() == inside && !hideEmptyMetadata)
                            ) {
                                break
                            }
                            if (kind == "pid" && stack.isNotEmpty()) {
                                val bold = stack.last()
                                if (bold.kind == "b" && start - bold.end <= 20 &&
                                    REPLY_PREFIX.matches(source.substring(bold.end, start)) &&
                                    REPLY_CAPTION.matches(source.substring(inside, matcher.start())) &&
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
                    when (kind) {
                        "size" -> if (arg == null || !SIZE_ARG.matches(arg)) continue
                        "color" -> if (arg == null || !COLOR_ARG.matches(arg)) continue
                        else -> if (arg != null && kind != "url" && kind != "collapse") continue
                    }
                    stack.add(Mark(matcher.group(), "[/$kind]", matcher.start(), matcher.end()))
                } else if (arg == null && stack.isNotEmpty()) {
                    val top = stack.last()
                    if (top.kind != kind) {
                        stack.clear()
                        continue
                    }
                    stack.removeAt(stack.lastIndex)
                    if (top.end == matcher.start() && !hideEmptyMetadata) continue
                    val pair = Mark(top.open, matcher.group(), top.start, matcher.start())
                    pairs[pair.start] = pair
                    pairs[pair.end] = pair
                }
            }
            var cursor = 0
            for ((position, pair) in pairs) {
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

        private fun inherits(m: Mark, at: Int): Boolean =
            m.start < at && (m.end > at || (m.end == at && m.kind !in NON_INHERITED_KINDS))

        private fun setStyle(ranges: MutableList<Mark>, style: Mark, cursor: Boolean) {
            var remove = false
            val outside = ArrayList<Mark>()
            for (i in ranges.lastIndex downTo 0) {
                val old = ranges[i]
                if (old.emptySource || old.kind != style.kind) continue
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

data class InlineMediaToken(
    val start: Int,
    val end: Int,
    val source: String,
    val resource: String,
    val isImage: Boolean,
    val isLocalPreview: Boolean = false,
    val emoticonAssetPath: String? = null,
)

object InlineMediaSource {
    private val TOKEN = Pattern.compile(
        "\\[s:([^:\\[\\]\\s]+):([^\\[\\]\\r\\n]+)]|\\[img]([^\\[\\]]+)\\[/img]",
        Pattern.CASE_INSENSITIVE,
    )

    fun parse(
        source: String,
        attachmentsPrefix: String = NgaImageHost.attachmentsPrefix(),
        localPreviews: Map<String, String> = emptyMap(),
    ): List<InlineMediaToken> {
        val result = ArrayList<InlineMediaToken>()
        val matcher = TOKEN.matcher(source)
        while (matcher.find()) {
            val isImage = matcher.group(3) != null
            if (isImage) {
                val rawImg = matcher.group(3)?.trim().orEmpty()
                val local = lookupLocalPreview(rawImg, attachmentsPrefix, localPreviews)
                val resource = local ?: resolveImageUrl(rawImg, attachmentsPrefix)
                if (resource != null) {
                    result.add(
                        InlineMediaToken(
                            start = matcher.start(),
                            end = matcher.end(),
                            source = matcher.group(),
                            resource = resource,
                            isImage = true,
                            isLocalPreview = local != null,
                        ),
                    )
                }
            } else {
                val asset = EmoticonUtils.resolveAssetPath(matcher.group(1), matcher.group(2))
                if (asset != null) {
                    result.add(
                        InlineMediaToken(
                            start = matcher.start(),
                            end = matcher.end(),
                            source = matcher.group(),
                            resource = "file:///android_asset/$asset",
                            isImage = false,
                            emoticonAssetPath = asset,
                        ),
                    )
                }
            }
        }
        return result
    }

    fun expandSelection(start: Int, end: Int, displayedRanges: List<IntRange>): IntArray {
        var low = minOf(start, end)
        var high = maxOf(start, end)
        for (range in displayedRanges) {
            if (low < range.last && high > range.first) {
                low = minOf(low, range.first)
                high = maxOf(high, range.last)
            }
        }
        return if (start <= end) intArrayOf(low, high) else intArrayOf(high, low)
    }

    private fun lookupLocalPreview(raw: String, prefix: String, localPreviews: Map<String, String>): String? {
        if (localPreviews.isEmpty() || raw.isEmpty()) return null
        localPreviews[raw]?.let { return it }
        val normalized = resolveImageUrl(raw, prefix)
        if (normalized != null) localPreviews[normalized]?.let { return it }
        val withoutDot = raw.removePrefix("./")
        return localPreviews[withoutDot] ?: localPreviews["./$withoutDot"]
    }

    private fun resolveImageUrl(raw: String, prefix: String): String? {
        var value = if (raw.startsWith("./")) prefix + raw.substring(1) else raw
        value = NgaImageHost.normalizeLegacyHosts(value, prefix).orEmpty()
        if (value.isEmpty() || '|' in value) return null
        return try {
            val uri = URI(value)
            val validScheme = uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)
            if (!validScheme || uri.host == null || uri.rawUserInfo != null || uri.rawFragment != null) null else value
        } catch (_: URISyntaxException) {
            null
        }
    }
}
