package gov.anzong.androidnga.core.ast

/**
 * Normalizes server-rendered HTML emitted by NGA's `app_api.php` (e.g. `<del class='gray'>`,
 * `<b>`, `<ul><li>`, `<span class="...">`, `<h4 class='subtitle'>`, `<div class="foldBox no">`,
 * `<table>`) into equivalent BBCode before AST parsing.
 *
 * Must run before HTML entity decoding so user-written `&lt;del&gt;` remains literal text.
 * Literal `[code]...[/code]` blocks are passed through untouched.
 */
object NgaHtmlNormalizer {

    private val EMPTY_INT_ARRAY = IntArray(0)

    private const val TAG_A = 0
    private const val TAG_DIV = 1
    private const val TAG_SPAN = 2
    private const val TAG_VIDEO = 3
    private const val TAG_AUDIO = 4
    private const val TAG_H1 = 5
    private const val TAG_H2 = 6
    private const val TAG_H3 = 7
    private const val TAG_H4 = 8
    private const val TAG_H5 = 9
    private const val TAG_H6 = 10
    private const val TAG_PRE = 11
    private const val BALANCED_TAG_COUNT = 12

    private class IntList(initialCapacity: Int = 8) {
        private var data = IntArray(initialCapacity)
        var size: Int = 0
            private set

        fun add(value: Int) {
            if (size == data.size) {
                data = data.copyOf(data.size * 2)
            }
            data[size++] = value
        }

        fun pop(): Int = data[--size]

        operator fun set(index: Int, value: Int) {
            data[index] = value
        }

        fun toIntArray(): IntArray = if (size == 0) EMPTY_INT_ARRAY else data.copyOf(size)
    }

    private class PreScanIndex(
        private val openStarts: IntArray,
        private val closeBodyEnds: IntArray,
        private val closeAfterEnds: IntArray,
        private val codeClosePositions: IntArray,
        private val uidClosePositions: IntArray,
    ) {
        fun balancedClose(openStart: Int, end: Int): Long {
            val idx = binarySearchExact(openStarts, openStart)
            if (idx >= 0) {
                val bodyEnd = closeBodyEnds[idx]
                val afterClose = closeAfterEnds[idx]
                if (bodyEnd in 0 until end && afterClose <= end) {
                    return packBounds(bodyEnd, afterClose)
                }
            }
            return packBounds(end, end)
        }

        fun findNextCodeClose(minPos: Int): Int = findNextOffset(codeClosePositions, minPos)

        fun findNextUidClose(minPos: Int): Int = findNextOffset(uidClosePositions, minPos)
    }

    private class HtmlTag(
        val name: String,
        val attrs: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val endPos: Int,
    ) {
        private var parsedAttrs: Map<String, String>? = null

        fun attr(name: String): String? {
            if (attrs.isEmpty()) return null
            val map = parsedAttrs ?: parseAttrs(attrs).also { parsedAttrs = it }
            return map[name]
        }

        fun classTokens(): List<String> =
            attr("class")?.lowercase()?.split(' ', '\t').orEmpty()
    }

    private data class HtmlFrame(
        val htmlTag: String,
        val closeBbCodes: List<String>,
        val suffix: String = "",
    )

    private data class UnclosedAnchor(
        val savedStackBase: Int,
        val stackLevel: Int,
        val prefixStart: Int,
        val contentStart: Int,
        val href: String?,
    )

    private val SIMPLE_INLINE_TAGS = mapOf(
        "del" to "del", "s" to "del", "strike" to "del",
        "b" to "b", "strong" to "b",
        "i" to "i", "em" to "i",
        "u" to "u", "sup" to "sup", "sub" to "sub",
    )

    private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    private val KNOWN_HTML_TAGS = SIMPLE_INLINE_TAGS.keys + HEADING_TAGS + setOf(
        "a", "audio", "blockquote", "br", "code", "div", "font", "hr", "img",
        "li", "ol", "p", "pre", "span", "table", "tbody", "td", "tfoot",
        "th", "thead", "tr", "ul", "video",
    )

    private val NAMED_COLORS = setOf(
        "skyblue", "royalblue", "blue", "darkblue", "orange", "orangered", "crimson",
        "red", "firebrick", "darkred", "green", "limegreen", "seagreen", "teal",
        "deeppink", "tomato", "coral", "purple", "indigo", "burlywood", "sandybrown",
        "sienna", "chocolate", "silver", "gray", "grey", "black", "white", "yellow",
        "gold", "cyan", "magenta", "pink", "brown",
    )

    private val CODE_OPEN_REGEX = Regex("(?i)\\[code(?:[=\\s][^\\]\\n]*)?]")
    private val UID_OPEN_REGEX = Regex("(?i)\\[uid=-?\\d{1,50}]")
    private val DEFAULT_COLLAPSE_TITLES = setOf("点击显示内容", "点击显示隐藏的内容", "点击显示隐藏内容")
    private val CSS_COLOR_REGEX = Regex("(?i)(?:^|;)\\s*color\\s*:\\s*([^;]+)")
    private val CSS_FONT_SIZE_REGEX = Regex("(?i)(?:^|;)\\s*font-size\\s*:\\s*([^;]+)")
    private val CSS_FONT_FAMILY_REGEX = Regex("(?i)(?:^|;)\\s*font-family\\s*:\\s*([^;]+)")
    private val CSS_TEXT_ALIGN_REGEX = Regex("(?i)(?:^|;)\\s*text-align\\s*:\\s*(left|center|right)")
    private val CSS_FLOAT_REGEX = Regex("(?i)(?:^|;)\\s*float\\s*:\\s*(left|right)")
    private val CSS_WIDTH_PERCENT_REGEX = Regex("(?i)(?:^|;)\\s*width\\s*:\\s*(\\d+)%")
    private val CSS_TEXT_DECORATION_REGEX = Regex("(?i)(?:^|;)\\s*text-decoration\\s*:\\s*([^;]+)")
    private val CSS_FONT_WEIGHT_REGEX = Regex("(?i)(?:^|;)\\s*font-weight\\s*:\\s*([^;]+)")
    private val CSS_FONT_STYLE_REGEX = Regex("(?i)(?:^|;)\\s*font-style\\s*:\\s*([^;]+)")
    private val MEDIA_SRC_REGEX = Regex("(?i)<(?:video|audio|source)\\b[^>]*\\bsrc\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s>]+))")
    private val STRIP_HTML_TAG_REGEX = Regex("<[^>]+>")
    private val BR_INLINE_REGEX = Regex("(?i)<br\\s*/?>")
    private val UNSAFE_URL_SCHEME_REGEX = Regex("(?i)^(?:javascript|vbscript|data):")

    fun normalize(input: String): String {
        if ('<' !in input) return input
        val index = buildIndex(input)
        val out = StringBuilder(input.length)
        normalizeRange(input, 0, input.length, index, out)
        return out.toString()
    }

    private fun buildIndex(input: String): PreScanIndex {
        val len = input.length
        val codeClosePositions = findAllLiteralOffsets(input, "[/code]")
        val uidClosePositions = findAllLiteralOffsets(input, "[/uid]")
        val stacks = arrayOfNulls<IntList>(BALANCED_TAG_COUNT)
        val openStarts = IntList()
        val closeBodyEnds = IntList()
        val closeAfterEnds = IntList()

        var pos = 0
        while (pos < len) {
            when (input[pos]) {
                '[' -> {
                    val inPre = (stacks[TAG_PRE]?.size ?: 0) > 0
                    if (inPre) {
                        pos++
                    } else {
                        val codeOpen = CODE_OPEN_REGEX.matchAt(input, pos)
                        if (codeOpen != null) {
                            val closeIdx = findNextOffset(codeClosePositions, codeOpen.range.last + 1)
                            pos = if (closeIdx >= 0) closeIdx + 7 else len
                        } else {
                            val uidOpen = UID_OPEN_REGEX.matchAt(input, pos)
                            if (uidOpen != null) {
                                val uidClose = findNextOffset(uidClosePositions, uidOpen.range.last + 1)
                                pos = if (uidClose >= 0) uidClose + 6 else pos + 1
                            } else {
                                pos++
                            }
                        }
                    }
                }
                '<' -> {
                    if (pos + 2 >= len) {
                        pos++
                        continue
                    }
                    var cursor = pos + 1
                    val isClosing = input[cursor] == '/'
                    if (isClosing) cursor++
                    val nameStart = cursor
                    while (cursor < len && (input[cursor].isLetter() || (cursor > nameStart && input[cursor].isDigit()))) {
                        cursor++
                    }
                    if (cursor == nameStart) {
                        pos++
                        continue
                    }
                    val name = input.substring(nameStart, cursor).lowercase()
                    if (name !in KNOWN_HTML_TAGS) {
                        pos++
                        continue
                    }
                    if (cursor < len && input[cursor] != '>' && input[cursor] != '/' && !input[cursor].isWhitespace()) {
                        pos++
                        continue
                    }
                    var quote = '\u0000'
                    var hasNonWs = false
                    var lastNonWs = '\u0000'
                    var tagEnd = -1
                    while (cursor < len) {
                        val c = input[cursor]
                        if (quote != '\u0000') {
                            if (c == quote) quote = '\u0000'
                            if (!c.isWhitespace()) {
                                hasNonWs = true
                                lastNonWs = c
                            }
                        } else when (c) {
                            '"', '\'' -> {
                                quote = c
                                hasNonWs = true
                                lastNonWs = c
                            }
                            '>' -> {
                                tagEnd = cursor + 1
                                break
                            }
                            '<' -> break
                            else -> if (!c.isWhitespace()) {
                                hasNonWs = true
                                lastNonWs = c
                            }
                        }
                        cursor++
                    }
                    if (tagEnd < 0 || (isClosing && hasNonWs)) {
                        pos++
                        continue
                    }
                    val isSelfClosing = !isClosing && lastNonWs == '/'
                    val tagId = balancedTagId(name)
                    if (tagId >= 0) {
                        if (isClosing) {
                            val st = stacks[tagId]
                            if (st != null && st.size > 0) {
                                val openIdx = st.pop()
                                closeBodyEnds[openIdx] = pos
                                closeAfterEnds[openIdx] = tagEnd
                            }
                        } else if (!isSelfClosing) {
                            val openIdx = openStarts.size
                            openStarts.add(pos)
                            closeBodyEnds.add(-1)
                            closeAfterEnds.add(-1)
                            (stacks[tagId] ?: IntList().also { stacks[tagId] = it }).add(openIdx)
                        }
                    }
                    pos = tagEnd
                }
                else -> pos = findNextSpecial(input, pos + 1, len)
            }
        }

        return PreScanIndex(
            openStarts = openStarts.toIntArray(),
            closeBodyEnds = closeBodyEnds.toIntArray(),
            closeAfterEnds = closeAfterEnds.toIntArray(),
            codeClosePositions = codeClosePositions,
            uidClosePositions = uidClosePositions,
        )
    }

    private fun normalizeRange(
        input: String,
        start: Int,
        end: Int,
        index: PreScanIndex,
        out: StringBuilder,
    ) {
        val stack = ArrayDeque<HtmlFrame>()
        var stackBase = 0
        var unclosedAnchors: ArrayList<UnclosedAnchor>? = null
        var pos = start

        while (pos < end) {
            when (val ch = input[pos]) {
                '[' -> {
                    val codeOpen = CODE_OPEN_REGEX.matchAt(input, pos)
                    if (codeOpen != null && codeOpen.range.last + 1 <= end) {
                        val closeIdx = index.findNextCodeClose(codeOpen.range.last + 1)
                        val blockEnd = if (closeIdx in codeOpen.range.last + 1 until end) {
                            (closeIdx + 7).coerceAtMost(end)
                        } else {
                            end
                        }
                        out.append(input, pos, blockEnd)
                        pos = blockEnd
                    } else {
                        val uidOpen = UID_OPEN_REGEX.matchAt(input, pos)
                        val uidClose = if (uidOpen != null && uidOpen.range.last + 1 <= end) {
                            index.findNextUidClose(uidOpen.range.last + 1)
                        } else {
                            -1
                        }
                        if (uidOpen != null && uidClose in uidOpen.range.last + 1 until end) {
                            val blockEnd = (uidClose + 6).coerceAtMost(end)
                            out.append(input, pos, blockEnd)
                            pos = blockEnd
                        } else {
                            out.append(ch)
                            pos++
                        }
                    }
                }
                '<' -> {
                    val tag = parseHtmlTagAt(input, pos, end)
                    if (tag == null) {
                        out.append('<')
                        pos++
                    } else if (tag.isClosing) {
                        closeFrame(stack, tag.name, stackBase, out)
                        pos = tag.endPos
                    } else if (tag.name == "a") {
                        if (tag.isSelfClosing) {
                            pos = tag.endPos
                        } else {
                            val bounds = index.balancedClose(pos, end)
                            val bodyEnd = unpackBodyEnd(bounds)
                            val afterClose = unpackAfterClose(bounds)
                            val href = tag.attr("href")?.trim()
                                ?.takeIf { it.isNotEmpty() && !UNSAFE_URL_SCHEME_REGEX.containsMatchIn(it) }
                            val prefixStart = out.length
                            if (href != null) out.append("[url=").append(href).append(']')
                            val contentStart = out.length
                            if (bodyEnd == end && afterClose == end) {
                                (unclosedAnchors ?: ArrayList<UnclosedAnchor>().also { unclosedAnchors = it }).add(
                                    UnclosedAnchor(stackBase, stack.size, prefixStart, contentStart, href),
                                )
                                stackBase = stack.size
                                pos = tag.endPos
                            } else {
                                normalizeRange(input, tag.endPos, bodyEnd, index, out)
                                if (href != null) finishAnchor(out, prefixStart, contentStart, href)
                                pos = afterClose
                            }
                        }
                    } else {
                        pos = handleOpenTag(input, pos, tag, end, index, stack, out)
                    }
                }
                else -> {
                    val nextSpecial = findNextSpecial(input, pos + 1, end)
                    out.append(input, pos, nextSpecial)
                    pos = nextSpecial
                }
            }
        }

        unclosedAnchors?.let { anchors ->
            for (i in anchors.lastIndex downTo 0) {
                val anchor = anchors[i]
                while (stack.size > anchor.stackLevel) popFrame(stack, out)
                if (anchor.href != null) {
                    finishAnchor(out, anchor.prefixStart, anchor.contentStart, anchor.href)
                }
                stackBase = anchor.savedStackBase
            }
        }
        while (stack.size > stackBase) popFrame(stack, out)
    }

    private fun handleOpenTag(
        input: String,
        tagStart: Int,
        tag: HtmlTag,
        end: Int,
        index: PreScanIndex,
        stack: ArrayDeque<HtmlFrame>,
        out: StringBuilder,
    ): Int = when (tag.name) {
        "br" -> { out.append('\n'); tag.endPos }
        "hr" -> { out.append("\n[hr]\n"); tag.endPos }
        "img" -> { emitImg(tag, out); tag.endPos }
        "div" -> {
            val classes = tag.classTokens()
            if ("foldbox" in classes) {
                val bounds = index.balancedClose(tagStart, end)
                val bodyEnd = unpackBodyEnd(bounds)
                val afterClose = unpackAfterClose(bounds)
                emitCollapseBox(input, tag.endPos, bodyEnd, index, out, needsTrailingBreak(input, afterClose, end))
                afterClose
            } else {
                handleDivOpen(tag, classes, stack, out)
            }
        }
        "span" -> {
            val classes = tag.classTokens()
            if ("video" in classes || "audio" in classes) {
                val bounds = index.balancedClose(tagStart, end)
                val bodyEnd = unpackBodyEnd(bounds)
                val afterClose = unpackAfterClose(bounds)
                val src = extractMediaSrc(input, tag.endPos, bodyEnd)
                if (src != null) {
                    val bb = if ("video" in classes) "video" else "audio"
                    out.append("\n[$bb]$src[/$bb]\n")
                } else {
                    normalizeRange(input, tag.endPos, bodyEnd, index, out)
                }
                afterClose
            } else {
                handleSpanOpen(tag, classes, stack, out)
            }
        }
        "video", "audio" -> {
            val bounds = if (tag.isSelfClosing) packBounds(tag.endPos, tag.endPos)
            else index.balancedClose(tagStart, end)
            val bodyEnd = unpackBodyEnd(bounds)
            val afterClose = unpackAfterClose(bounds)
            val src = tag.attr("src") ?: extractMediaSrc(input, tag.endPos, bodyEnd)
            if (!src.isNullOrBlank()) out.append("\n[${tag.name}]$src[/${tag.name}]\n")
            afterClose
        }
        in HEADING_TAGS -> {
            val bounds = index.balancedClose(tagStart, end)
            val bodyEnd = unpackBodyEnd(bounds)
            val afterClose = unpackAfterClose(bounds)
            val prefixStart = out.length
            out.append("\n[h]")
            val contentStart = out.length
            normalizeRange(input, tag.endPos, bodyEnd, index, out)
            trimBuilderRange(out, contentStart)
            if (out.length == contentStart) {
                out.setLength(prefixStart)
                out.append("\n[hr]\n")
            } else {
                out.append("[/h]\n")
            }
            afterClose
        }
        "pre" -> {
            val bounds = index.balancedClose(tagStart, end)
            val bodyEnd = unpackBodyEnd(bounds)
            val afterClose = unpackAfterClose(bounds)
            var code = BR_INLINE_REGEX.replace(input.substring(tag.endPos, bodyEnd), "\n")
            val trimmed = code.trim()
            if (trimmed.startsWith("<code", ignoreCase = true) && trimmed.endsWith("</code>", ignoreCase = true)) {
                val gt = trimmed.indexOf('>')
                if (gt in 0 until trimmed.length - 7) code = trimmed.substring(gt + 1, trimmed.length - 7)
            }
            out.append("\n[code]").append(code).append("[/code]\n")
            afterClose
        }
        else -> handlePairedOpen(tag, stack, out)
    }

    private fun handleDivOpen(
        tag: HtmlTag,
        classes: List<String>,
        stack: ArrayDeque<HtmlFrame>,
        out: StringBuilder,
    ): Int {
        if (tag.isSelfClosing) return tag.endPos
        val style = tag.attr("style").orEmpty()
        val align = CSS_TEXT_ALIGN_REGEX.find(style)?.groupValues?.get(1)?.lowercase()
        val floatDir = CSS_FLOAT_REGEX.find(style)?.groupValues?.get(1)?.lowercase()
        val frame = when {
            align != null -> { out.append("\n[align=$align]"); HtmlFrame("div", listOf("[/align]"), "\n") }
            floatDir == "left" -> { out.append("\n[l]"); HtmlFrame("div", listOf("[/l]"), "\n") }
            floatDir == "right" -> { out.append("\n[r]"); HtmlFrame("div", listOf("[/r]"), "\n") }
            "quote" in classes -> { out.append("\n[quote]"); HtmlFrame("div", listOf("[/quote]"), "\n") }
            else -> HtmlFrame("div", emptyList())
        }
        stack.addLast(frame)
        return tag.endPos
    }

    private fun handleSpanOpen(
        tag: HtmlTag,
        classes: List<String>,
        stack: ArrayDeque<HtmlFrame>,
        out: StringBuilder,
    ): Int {
        if (tag.isSelfClosing) return tag.endPos
        val closes = mutableListOf<String>()
        val style = tag.attr("style").orEmpty()
        var hasColor = false

        if (style.isNotEmpty()) {
            CSS_COLOR_REGEX.find(style)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
                out.append("[color=$it]"); closes += "[/color]"; hasColor = true
            }
            CSS_FONT_SIZE_REGEX.find(style)?.groupValues?.get(1)?.trim()?.let(::normalizeCssFontSize)?.let {
                out.append("[size=$it]"); closes += "[/size]"
            }
            CSS_FONT_FAMILY_REGEX.find(style)?.groupValues?.get(1)?.trim()?.trim('"', '\'')?.takeIf { it.isNotEmpty() }?.let {
                out.append("[font=$it]"); closes += "[/font]"
            }
            CSS_TEXT_DECORATION_REGEX.find(style)?.groupValues?.get(1)?.lowercase()?.let { dec ->
                if ("line-through" in dec) { out.append("[del]"); closes += "[/del]" }
                if ("underline" in dec) { out.append("[u]"); closes += "[/u]" }
            }
            CSS_FONT_WEIGHT_REGEX.find(style)?.groupValues?.get(1)?.trim()?.lowercase()?.let { w ->
                if (w == "bold" || w == "bolder" || (w.toIntOrNull() ?: 0) >= 600) { out.append("[b]"); closes += "[/b]" }
            }
            CSS_FONT_STYLE_REGEX.find(style)?.groupValues?.get(1)?.trim()?.lowercase()?.let { s ->
                if (s == "italic" || s == "oblique") { out.append("[i]"); closes += "[/i]" }
            }
        }
        if (!hasColor) {
            classes.firstOrNull { it in NAMED_COLORS }?.let { out.append("[color=$it]"); closes += "[/color]" }
        }
        stack.addLast(HtmlFrame("span", closes.asReversed()))
        return tag.endPos
    }

    private fun handlePairedOpen(tag: HtmlTag, stack: ArrayDeque<HtmlFrame>, out: StringBuilder): Int {
        if (tag.isSelfClosing) return tag.endPos
        SIMPLE_INLINE_TAGS[tag.name]?.let { bb ->
            out.append("[$bb]")
            stack.addLast(HtmlFrame(tag.name, listOf("[/$bb]")))
            return tag.endPos
        }
        val frame = when (tag.name) {
            "blockquote" -> { out.append("\n[quote]"); HtmlFrame(tag.name, listOf("[/quote]"), "\n") }
            "ul" -> { out.append("\n[list]\n"); HtmlFrame(tag.name, listOf("\n[/list]"), "\n") }
            "ol" -> { out.append("\n[list=1]\n"); HtmlFrame(tag.name, listOf("\n[/list]"), "\n") }
            "li" -> { out.append("[*]"); HtmlFrame(tag.name, emptyList(), "\n") }
            "table" -> { out.append("\n[table]"); HtmlFrame(tag.name, listOf("[/table]"), "\n") }
            "tr" -> { out.append("[tr]"); HtmlFrame(tag.name, listOf("[/tr]")) }
            "td", "th" -> {
                out.append("[td").append(buildTdBbCodeAttrs(tag)).append(']')
                if (tag.name == "th") { out.append("[b]"); HtmlFrame(tag.name, listOf("[/b]", "[/td]")) }
                else HtmlFrame(tag.name, listOf("[/td]"))
            }
            "font" -> {
                val closes = mutableListOf<String>()
                tag.attr("color")?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append("[color=$it]"); closes += "[/color]" }
                tag.attr("face")?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append("[font=$it]"); closes += "[/font]" }
                HtmlFrame(tag.name, closes.asReversed())
            }
            "code" -> { out.append("[font=monospace]"); HtmlFrame(tag.name, listOf("[/font]")) }
            "p" -> HtmlFrame(tag.name, emptyList(), "\n")
            else -> HtmlFrame(tag.name, emptyList())
        }
        stack.addLast(frame)
        return tag.endPos
    }

    private fun emitCollapseBox(
        input: String,
        start: Int,
        end: Int,
        index: PreScanIndex,
        out: StringBuilder,
        trailingBreak: Boolean,
    ) {
        var title: String? = null
        var contentStart = -1
        var contentEnd = -1
        var pos = start

        while (pos < end) {
            val lt = input.indexOf('<', pos)
            if (lt < 0 || lt >= end) break
            val tag = parseHtmlTagAt(input, lt, end)
            if (tag == null) { pos = lt + 1; continue }
            if (!tag.isClosing && (tag.name == "div" || tag.name == "span")) {
                val classes = tag.classTokens()
                if (tag.name == "div" && "collapse_btn" in classes) {
                    val bounds = index.balancedClose(lt, end)
                    val btnEnd = unpackBodyEnd(bounds)
                    val afterBtn = unpackAfterClose(bounds)
                    val btnHtml = input.substring(tag.endPos, btnEnd)
                    val afterControl = btnHtml.indexOf("</a>", ignoreCase = true)
                        .takeIf { it >= 0 }?.let { btnHtml.substring(it + 4) }
                        ?: btnHtml.indexOf("</button>", ignoreCase = true)
                            .takeIf { it >= 0 }?.let { btnHtml.substring(it + 9) }
                        ?: btnHtml
                    val cleaned = STRIP_HTML_TAG_REGEX.replace(afterControl, "").trim().removeSuffix("...").trim()
                    if (cleaned.isNotEmpty() && cleaned !in DEFAULT_COLLAPSE_TITLES) title = cleaned
                    pos = afterBtn
                    continue
                }
                if ("collapse_content" in classes) {
                    val bounds = index.balancedClose(lt, end)
                    contentStart = tag.endPos
                    contentEnd = unpackBodyEnd(bounds)
                    pos = unpackAfterClose(bounds)
                    continue
                }
            }
            pos = tag.endPos
        }

        if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
        out.append("[collapse")
        if (!title.isNullOrEmpty()) out.append('=').append(title.replace("[", "&#91;").replace("]", "&#93;"))
        out.append(']')
        if (contentStart >= 0) {
            normalizeRange(input, contentStart, contentEnd, index, out)
        } else {
            normalizeRange(input, start, end, index, out)
        }
        out.append("[/collapse]")
        if (trailingBreak) out.append('\n')
    }

    private fun needsTrailingBreak(input: String, pos: Int, end: Int): Boolean {
        if (pos >= end) return false
        val ch = input[pos]
        if (ch == '\n' || ch == '\r') return false
        if (ch == '<') {
            if (pos + 1 < end && input[pos + 1] == '/') return false
            if (input.regionMatches(pos, "<br", 0, 3, ignoreCase = true)) return false
        }
        return true
    }

    private fun emitImg(tag: HtmlTag, out: StringBuilder) {
        val alt = tag.attr("alt")?.trim()
        if ("nga-emotion" in tag.classTokens() && alt != null && ':' in alt) {
            out.append("[s:$alt]")
            return
        }
        tag.attr("src")?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append("[img]$it[/img]") }
    }

    private fun buildTdBbCodeAttrs(tag: HtmlTag): String = buildString {
        tag.attr("colspan")?.toIntOrNull()?.takeIf { it > 1 }?.let { append(" colspan=$it") }
        tag.attr("rowspan")?.toIntOrNull()?.takeIf { it > 1 }?.let { append(" rowspan=$it") }
        val width = tag.attr("width")?.trim()?.removeSuffix("%")?.toIntOrNull()
            ?: tag.attr("style")?.let { CSS_WIDTH_PERCENT_REGEX.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        if (width != null && width > 0) append(" width=$width")
    }

    private fun normalizeCssFontSize(raw: String): String? {
        val lower = raw.lowercase()
        return when {
            lower.endsWith("%") -> lower.removeSuffix("%").trim().toIntOrNull()?.takeIf { it > 0 }?.let { "$it%" }
            lower.endsWith("em") -> lower.removeSuffix("em").trim().toDoubleOrNull()?.takeIf { it > 0.0 }?.toString()
            else -> null
        }
    }

    private fun extractMediaSrc(input: String, start: Int, end: Int): String? {
        if (start >= end) return null
        val match = MEDIA_SRC_REGEX.find(input.substring(start, end)) ?: return null
        return match.groupValues[1].ifEmpty {
            match.groupValues[2].ifEmpty { match.groupValues[3] }
        }.takeIf { it.isNotEmpty() }
    }

    private fun closeFrame(stack: ArrayDeque<HtmlFrame>, tagName: String, stackBase: Int, out: StringBuilder) {
        var idx = -1
        for (i in stack.lastIndex downTo stackBase) {
            if (stack[i].htmlTag == tagName) {
                idx = i
                break
            }
        }
        if (idx < 0) return
        while (stack.size > idx) popFrame(stack, out)
    }

    private fun popFrame(stack: ArrayDeque<HtmlFrame>, out: StringBuilder) {
        val frame = stack.removeLast()
        frame.closeBbCodes.forEach(out::append)
        out.append(frame.suffix)
    }

    private fun finishAnchor(out: StringBuilder, prefixStart: Int, contentStart: Int, href: String) {
        if (trimmedEquals(out, contentStart, out.length, href)) {
            out.setLength(prefixStart)
            out.append("[url]").append(href).append("[/url]")
        } else {
            out.append("[/url]")
        }
    }

    private fun trimmedEquals(sb: StringBuilder, start: Int, end: Int, expected: String): Boolean {
        var lo = start
        var hi = end
        while (lo < hi && sb[lo].isWhitespace()) lo++
        while (hi > lo && sb[hi - 1].isWhitespace()) hi--
        if (hi - lo != expected.length) return false
        for (i in expected.indices) {
            if (sb[lo + i] != expected[i]) return false
        }
        return true
    }

    private fun trimBuilderRange(sb: StringBuilder, start: Int) {
        var end = sb.length
        while (end > start && sb[end - 1].isWhitespace()) end--
        if (end < sb.length) sb.setLength(end)
        var firstNonWs = start
        while (firstNonWs < end && sb[firstNonWs].isWhitespace()) firstNonWs++
        if (firstNonWs > start) sb.delete(start, firstNonWs)
    }

    private fun parseHtmlTagAt(input: String, pos: Int, end: Int): HtmlTag? {
        if (pos + 2 >= end || input[pos] != '<') return null
        var cursor = pos + 1
        val isClosing = input[cursor] == '/'
        if (isClosing) cursor++
        val nameStart = cursor
        while (cursor < end && (input[cursor].isLetter() || (cursor > nameStart && input[cursor].isDigit()))) cursor++
        if (cursor == nameStart) return null
        val name = input.substring(nameStart, cursor).lowercase()
        if (name !in KNOWN_HTML_TAGS) return null
        if (cursor < end && input[cursor] != '>' && input[cursor] != '/' && !input[cursor].isWhitespace()) return null

        val attrsStart = cursor
        var quote = '\u0000'
        while (cursor < end) {
            val c = input[cursor]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else when (c) {
                '"', '\'' -> quote = c
                '>' -> {
                    val rawAttrs = input.substring(attrsStart, cursor).trim()
                    val selfClosing = !isClosing && rawAttrs.endsWith("/")
                    val cleanAttrs = if (selfClosing) rawAttrs.dropLast(1).trimEnd() else rawAttrs
                    if (isClosing && cleanAttrs.isNotEmpty()) return null
                    return HtmlTag(name, cleanAttrs, isClosing, selfClosing, cursor + 1)
                }
                '<' -> return null
            }
            cursor++
        }
        return null
    }

    private fun parseAttrs(attrs: String): Map<String, String> {
        if ('=' !in attrs) return emptyMap()
        val len = attrs.length
        val map = HashMap<String, String>(4)
        var i = 0
        while (i < len) {
            if (!isAsciiLetter(attrs[i])) {
                i++
                continue
            }
            val nameStart = i
            i++
            while (i < len && isAttrNameChar(attrs[i])) i++
            val nameEnd = i
            var j = i
            while (j < len && attrs[j].isWhitespace()) j++
            if (j >= len || attrs[j] != '=') {
                i = j
                continue
            }
            j++
            while (j < len && attrs[j].isWhitespace()) j++
            if (j >= len) break
            val valueStart: Int
            val valueEnd: Int
            val q = attrs[j]
            if (q == '"' || q == '\'') {
                val closeQ = attrs.indexOf(q, j + 1)
                if (closeQ < 0) {
                    i = j
                    continue
                }
                valueStart = j + 1
                valueEnd = closeQ
                i = closeQ + 1
            } else if (isUnquotedAttrValueChar(q)) {
                valueStart = j
                var k = j + 1
                while (k < len && isUnquotedAttrValueChar(attrs[k])) k++
                valueEnd = k
                i = k
            } else {
                i = j
                continue
            }
            val key = attrs.substring(nameStart, nameEnd).lowercase()
            if (key !in map) {
                map[key] = attrs.substring(valueStart, valueEnd)
            }
        }
        return map
    }

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private fun isAttrNameChar(c: Char): Boolean =
        isAsciiLetter(c) || c in '0'..'9' || c == '_' || c == '-'

    private fun isUnquotedAttrValueChar(c: Char): Boolean =
        !c.isWhitespace() && c != '"' && c != '\'' && c != '=' && c != '<' && c != '>' && c != '`'

    private fun balancedTagId(name: String): Int = when (name) {
        "a" -> TAG_A
        "div" -> TAG_DIV
        "span" -> TAG_SPAN
        "video" -> TAG_VIDEO
        "audio" -> TAG_AUDIO
        "h1" -> TAG_H1
        "h2" -> TAG_H2
        "h3" -> TAG_H3
        "h4" -> TAG_H4
        "h5" -> TAG_H5
        "h6" -> TAG_H6
        "pre" -> TAG_PRE
        else -> -1
    }

    private fun findAllLiteralOffsets(input: String, literal: String): IntArray {
        val first = input.indexOf(literal, startIndex = 0, ignoreCase = true)
        if (first < 0) return EMPTY_INT_ARRAY
        val list = IntList()
        var pos = first
        while (pos >= 0) {
            list.add(pos)
            pos = input.indexOf(literal, startIndex = pos + literal.length, ignoreCase = true)
        }
        return list.toIntArray()
    }

    private fun binarySearchExact(sorted: IntArray, target: Int): Int {
        var lo = 0
        var hi = sorted.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val v = sorted[mid]
            when {
                v < target -> lo = mid + 1
                v > target -> hi = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun findNextOffset(sorted: IntArray, minPos: Int): Int {
        if (sorted.isEmpty()) return -1
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < minPos) lo = mid + 1 else hi = mid
        }
        return if (lo < sorted.size) sorted[lo] else -1
    }

    private fun packBounds(bodyEnd: Int, afterClose: Int): Long =
        (bodyEnd.toLong() shl 32) or (afterClose.toLong() and 0xFFFF_FFFFL)

    private fun unpackBodyEnd(bounds: Long): Int = (bounds ushr 32).toInt()

    private fun unpackAfterClose(bounds: Long): Int = bounds.toInt()

    private fun findNextSpecial(input: String, start: Int, end: Int): Int {
        var pos = start
        while (pos < end && input[pos] != '<' && input[pos] != '[') pos++
        return pos
    }
}
