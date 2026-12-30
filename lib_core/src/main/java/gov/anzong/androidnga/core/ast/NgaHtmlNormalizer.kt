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

    private data class HtmlTag(
        val name: String,
        val attrs: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val endPos: Int,
    )

    private data class HtmlFrame(
        val htmlTag: String,
        val closeBbCodes: List<String>,
        val suffix: String = "",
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
    private val ATTR_REGEX = Regex("(?i)([a-z][a-z0-9_-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))")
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

    fun normalize(input: String): String =
        if ('<' !in input) input else normalizeRange(input, 0, input.length)

    private fun normalizeRange(input: String, start: Int, end: Int): String {
        val out = StringBuilder(end - start)
        val stack = ArrayDeque<HtmlFrame>()
        var pos = start

        while (pos < end) {
            when (val ch = input[pos]) {
                '[' -> {
                    val codeOpen = CODE_OPEN_REGEX.matchAt(input, pos)
                    if (codeOpen != null && codeOpen.range.last + 1 <= end) {
                        val closeIdx = input.indexOf("[/code]", startIndex = codeOpen.range.last + 1, ignoreCase = true)
                        val blockEnd = if (closeIdx in codeOpen.range.last + 1 until end) (closeIdx + 7).coerceAtMost(end) else end
                        out.append(input, pos, blockEnd)
                        pos = blockEnd
                    } else {
                        val uidOpen = UID_OPEN_REGEX.matchAt(input, pos)
                        val uidClose = if (uidOpen != null && uidOpen.range.last + 1 <= end) {
                            input.indexOf("[/uid]", startIndex = uidOpen.range.last + 1, ignoreCase = true)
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
                        closeFrame(stack, tag.name, out)
                        pos = tag.endPos
                    } else {
                        pos = handleOpenTag(input, tag, end, stack, out)
                    }
                }
                else -> {
                    val nextSpecial = findNextSpecial(input, pos + 1, end)
                    out.append(input, pos, nextSpecial)
                    pos = nextSpecial
                }
            }
        }

        while (stack.isNotEmpty()) popFrame(stack, out)
        return out.toString()
    }

    private fun handleOpenTag(
        input: String,
        tag: HtmlTag,
        end: Int,
        stack: ArrayDeque<HtmlFrame>,
        out: StringBuilder,
    ): Int = when (tag.name) {
        "br" -> { out.append('\n'); tag.endPos }
        "hr" -> { out.append("\n[hr]\n"); tag.endPos }
        "img" -> { emitImg(tag.attrs, out); tag.endPos }
        "a" -> {
            if (tag.isSelfClosing) return tag.endPos
            val (bodyEnd, afterClose) = findBalancedClose(input, tag.endPos, end, "a")
            val inner = normalizeRange(input, tag.endPos, bodyEnd)
            val href = attrValue(tag.attrs, "href")?.trim()
            if (!href.isNullOrEmpty() && !UNSAFE_URL_SCHEME_REGEX.containsMatchIn(href)) {
                if (inner.trim() == href) {
                    out.append("[url]").append(href).append("[/url]")
                } else {
                    out.append("[url=").append(href).append(']').append(inner).append("[/url]")
                }
            } else {
                out.append(inner)
            }
            afterClose
        }
        "div" -> {
            val classes = classTokens(tag.attrs)
            if ("foldbox" in classes) {
                val (bodyEnd, afterClose) = findBalancedClose(input, tag.endPos, end, "div")
                emitCollapseBox(input.substring(tag.endPos, bodyEnd), out, needsTrailingBreak(input, afterClose, end))
                afterClose
            } else {
                handleDivOpen(tag, classes, stack, out)
            }
        }
        "span" -> {
            val classes = classTokens(tag.attrs)
            if ("video" in classes || "audio" in classes) {
                val (bodyEnd, afterClose) = findBalancedClose(input, tag.endPos, end, "span")
                val src = extractMediaSrc(input.substring(tag.endPos, bodyEnd))
                if (src != null) {
                    val bb = if ("video" in classes) "video" else "audio"
                    out.append("\n[$bb]$src[/$bb]\n")
                } else {
                    out.append(normalizeRange(input, tag.endPos, bodyEnd))
                }
                afterClose
            } else {
                handleSpanOpen(tag, classes, stack, out)
            }
        }
        "video", "audio" -> {
            val (bodyEnd, afterClose) = if (tag.isSelfClosing) tag.endPos to tag.endPos
            else findBalancedClose(input, tag.endPos, end, tag.name)
            val src = attrValue(tag.attrs, "src") ?: extractMediaSrc(input.substring(tag.endPos, bodyEnd))
            if (!src.isNullOrBlank()) out.append("\n[${tag.name}]$src[/${tag.name}]\n")
            afterClose
        }
        in HEADING_TAGS -> {
            val (bodyEnd, afterClose) = findBalancedClose(input, tag.endPos, end, tag.name)
            val inner = normalizeRange(input, tag.endPos, bodyEnd).trim()
            if (inner.isEmpty()) out.append("\n[hr]\n") else out.append("\n[h]").append(inner).append("[/h]\n")
            afterClose
        }
        "pre" -> {
            val (bodyEnd, afterClose) = findBalancedClose(input, tag.endPos, end, "pre")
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
        val style = attrValue(tag.attrs, "style").orEmpty()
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
        val style = attrValue(tag.attrs, "style").orEmpty()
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
                out.append("[td").append(buildTdBbCodeAttrs(tag.attrs)).append(']')
                if (tag.name == "th") { out.append("[b]"); HtmlFrame(tag.name, listOf("[/b]", "[/td]")) }
                else HtmlFrame(tag.name, listOf("[/td]"))
            }
            "font" -> {
                val closes = mutableListOf<String>()
                attrValue(tag.attrs, "color")?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append("[color=$it]"); closes += "[/color]" }
                attrValue(tag.attrs, "face")?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append("[font=$it]"); closes += "[/font]" }
                HtmlFrame(tag.name, closes.asReversed())
            }
            "code" -> { out.append("[font=monospace]"); HtmlFrame(tag.name, listOf("[/font]")) }
            "p" -> HtmlFrame(tag.name, emptyList(), "\n")
            else -> HtmlFrame(tag.name, emptyList())
        }
        stack.addLast(frame)
        return tag.endPos
    }

    private fun emitCollapseBox(boxHtml: String, out: StringBuilder, trailingBreak: Boolean) {
        var title: String? = null
        var body: String? = null
        var pos = 0

        while (pos < boxHtml.length) {
            val lt = boxHtml.indexOf('<', pos)
            if (lt < 0) break
            val tag = parseHtmlTagAt(boxHtml, lt, boxHtml.length)
            if (tag == null) { pos = lt + 1; continue }
            if (!tag.isClosing && tag.name == "div" && "collapse_btn" in classTokens(tag.attrs)) {
                val (btnEnd, afterBtn) = findBalancedClose(boxHtml, tag.endPos, boxHtml.length, "div")
                val btnHtml = boxHtml.substring(tag.endPos, btnEnd)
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
            if (!tag.isClosing && (tag.name == "span" || tag.name == "div") && "collapse_content" in classTokens(tag.attrs)) {
                val (contentEnd, afterContent) = findBalancedClose(boxHtml, tag.endPos, boxHtml.length, tag.name)
                body = normalizeRange(boxHtml, tag.endPos, contentEnd)
                pos = afterContent
                continue
            }
            pos = tag.endPos
        }

        val resolvedBody = body ?: normalizeRange(boxHtml, 0, boxHtml.length)
        if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
        out.append("[collapse")
        if (!title.isNullOrEmpty()) out.append('=').append(title.replace("[", "&#91;").replace("]", "&#93;"))
        out.append(']').append(resolvedBody).append("[/collapse]")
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

    private fun emitImg(attrs: String, out: StringBuilder) {
        val alt = attrValue(attrs, "alt")?.trim()
        if ("nga-emotion" in classTokens(attrs) && alt != null && ':' in alt) {
            out.append("[s:$alt]")
            return
        }
        attrValue(attrs, "src")?.trim()?.takeIf { it.isNotEmpty() }?.let { out.append("[img]$it[/img]") }
    }

    private fun buildTdBbCodeAttrs(attrs: String): String = buildString {
        attrValue(attrs, "colspan")?.toIntOrNull()?.takeIf { it > 1 }?.let { append(" colspan=$it") }
        attrValue(attrs, "rowspan")?.toIntOrNull()?.takeIf { it > 1 }?.let { append(" rowspan=$it") }
        val width = attrValue(attrs, "width")?.trim()?.removeSuffix("%")?.toIntOrNull()
            ?: attrValue(attrs, "style")?.let { CSS_WIDTH_PERCENT_REGEX.find(it)?.groupValues?.get(1)?.toIntOrNull() }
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

    private fun extractMediaSrc(html: String): String? =
        MEDIA_SRC_REGEX.find(html)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }

    private fun classTokens(attrs: String): List<String> =
        attrValue(attrs, "class")?.lowercase()?.split(' ', '\t').orEmpty()

    private fun closeFrame(stack: ArrayDeque<HtmlFrame>, tagName: String, out: StringBuilder) {
        val idx = stack.indexOfLast { it.htmlTag == tagName }
        if (idx < 0) return
        while (stack.size > idx) popFrame(stack, out)
    }

    private fun popFrame(stack: ArrayDeque<HtmlFrame>, out: StringBuilder) {
        val frame = stack.removeLast()
        frame.closeBbCodes.forEach(out::append)
        out.append(frame.suffix)
    }

    private fun findBalancedClose(input: String, bodyStart: Int, end: Int, tagName: String): Pair<Int, Int> {
        var pos = bodyStart
        var depth = 1
        while (pos < end) {
            val lt = input.indexOf('<', pos)
            if (lt < 0 || lt >= end) break
            val tag = parseHtmlTagAt(input, lt, end)
            if (tag != null && tag.name == tagName) {
                if (tag.isClosing) {
                    if (--depth == 0) return lt to tag.endPos
                } else if (!tag.isSelfClosing) {
                    depth++
                }
                pos = tag.endPos
            } else {
                pos = lt + 1
            }
        }
        return end to end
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

    private fun attrValue(attrs: String, name: String): String? {
        if (attrs.isEmpty()) return null
        return ATTR_REGEX.findAll(attrs)
            .firstOrNull { it.groupValues[1].equals(name, ignoreCase = true) }
            ?.let { m -> m.groupValues.drop(2).firstOrNull { it.isNotEmpty() } ?: "" }
    }

    private fun findNextSpecial(input: String, start: Int, end: Int): Int {
        var pos = start
        while (pos < end && input[pos] != '<' && input[pos] != '[') pos++
        return pos
    }
}
