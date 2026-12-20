package gov.anzong.androidnga.core.ast

import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.corebuild.HtmlVoteBuilder
import gov.anzong.androidnga.core.data.AttachmentData
import gov.anzong.androidnga.core.data.CommentData
import gov.anzong.androidnga.core.data.HtmlData
import java.net.URI
import kotlin.math.floor
import kotlin.math.roundToInt

object ForumAstParser {

    private const val MAX_DEPTH = 24
    private const val DEFAULT_NGA_HOST = "https://bbs.nga.cn"

    private val BR_REGEX = Regex("(?i)<br\\s*/?>")
    private val HTML_ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z]+);")
    private val THUMB_SUFFIX_REGEX =
        Regex("(?i)(https?://\\S+)\\.(png|jpe?g|gif|webp)\\.(thumb_s|medium|thumb|thumb_ss)\\.jpg")
    private val DIVIDER_DASH_LINE_REGEX = Regex("^\\s*-{4,}\\s*$")
    private val DIVIDER_EQ_LINE_REGEX = Regex("^\\s*={4,}\\s*$")
    private val HEADING_LINE_REGEX = Regex("^\\s*={3,}(.+?)={3,}\\s*$")
    private val EMOTICON_AT_REGEX = Regex("(?i)\\[s:([^\\[\\]:]+):([^\\[\\]]+)]")
    private val AT_USER_AT_REGEX = Regex("\\[@([^\\[\\]\\n]+)]")
    private val BARE_URL_AT_REGEX = Regex("https?://[^\\s\\[\\]<>\"'\\u4e00-\\u9fff]+")
    private val IMG_TAG_REGEX = Regex("(?is)\\[img]\\s*(.*?)\\s*\\[/img]")
    private val STRIP_BBCODE_REGEX = Regex("\\[[^\\]]+]")

    private val QUOTE_PID_REGEX = Regex("(?i)\\[pid=([^,\\]\\s]+)(?:,([^,\\]\\s]+))?[^\\]]*]")
    private val QUOTE_TID_REGEX = Regex("(?i)\\[tid=([^,\\]\\s]+)")
    private val QUOTE_UID_REGEX = Regex("(?i)\\[uid=([^\\]]+)](.*?)\\[/uid]")
    private val QUOTE_POST_BY_REGEX = Regex("(?i)Post\\s+by\\s+([^(\\[\\n]+?)(?:\\s*\\(|$)")
    private val QUOTE_TIMESTAMP_REGEX = Regex("\\((\\d{4}-\\d{1,2}-\\d{1,2}[^)]*)\\)")
    private val QUOTE_TRAILING_PAREN_REGEX = Regex("\\(([^)]+)\\)\\s*:?\\s*$")

    private val TD_COLSPAN_REGEX = Regex("(?i)colspan\\s*=\\s*[\"']?(\\d+)[\"']?")
    private val TD_ROWSPAN_REGEX = Regex("(?i)rowspan\\s*=\\s*[\"']?(\\d+)[\"']?")
    private val TD_WIDTH_REGEX = Regex("(?i)width\\s*=\\s*[\"']?(\\d+)%?[\"']?")
    private val TD_BARE_WIDTH_REGEX = Regex("^(\\d+)%?$")

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "avif")

    private val BLOCK_TAGS = setOf(
        "quote", "collapse", "code", "list", "table", "align",
        "l", "r", "h", "hr", "album", "dice", "flash", "audio", "video",
    )

    private val INLINE_TAGS = setOf(
        "b", "i", "u", "del", "s", "color", "size", "sup", "sub", "font",
        "url", "tid", "pid", "uid", "img",
    )

    private val ALL_KNOWN_TAGS = BLOCK_TAGS + INLINE_TAGS + setOf("tr", "td")

    private val ATTR_SPACE_TAGS = setOf(
        "td", "tr", "table", "collapse", "code", "align", "color", "size", "font",
        "url", "tid", "pid", "uid", "list", "album", "flash", "audio", "video",
    )

    fun parse(
        rawContent: String?,
        imageBaseUrl: String = NgaImageHost.attachmentsPrefix(),
        htmlData: HtmlData? = null,
    ): PostDocument {
        if (rawContent.isNullOrBlank()) {
            return PostDocument(blocks = emptyList())
        }
        val imageUrls = mutableListOf<String>()
        val blocks = parseBlocks(
            rawContent = rawContent,
            imageBaseUrl = imageBaseUrl,
            htmlData = htmlData,
            imageCollector = imageUrls,
        )
        return PostDocument(
            blocks = blocks,
            imageUrls = imageUrls.distinct(),
        )
    }

    fun parseBlocks(
        rawContent: String?,
        imageBaseUrl: String = NgaImageHost.attachmentsPrefix(),
        htmlData: HtmlData? = null,
        imageCollector: MutableList<String>? = null,
    ): List<PostBlock> {
        if (rawContent.isNullOrBlank()) {
            return emptyList()
        }
        val normalized = normalizeInput(rawContent)
        val effectiveBase = imageBaseUrl.ifBlank { NgaImageHost.attachmentsPrefix() }
        val ctx = ParserContext(
            imageBaseUrl = effectiveBase,
            ngaHost = resolveNgaHost(htmlData),
            diceState = DiceState(htmlData),
            imageCollector = imageCollector,
        )
        return ctx.parseBlocksRange(normalized, 0, normalized.length, depth = 0)
    }

    fun buildFromHtmlData(
        rawContent: String?,
        htmlData: HtmlData?,
        fromClient: String? = null,
    ): PostDocument {
        val content = rawContent ?: htmlData?.rawData
        val imageBaseUrl = htmlData?.attachmentsPrefix?.takeIf { it.isNotBlank() }
            ?: NgaImageHost.attachmentsPrefix()
        val imageUrls = mutableListOf<String>()

        val blocks = parseBlocks(
            rawContent = content,
            imageBaseUrl = imageBaseUrl,
            htmlData = htmlData,
            imageCollector = imageUrls,
        ).toMutableList()

        if (htmlData != null && !htmlData.vote.isNullOrBlank()) {
            parseVote(htmlData)?.let { blocks.add(it) }
        }

        val attachments = htmlData?.attachmentList
            .orEmpty()
            .mapNotNull { buildAttachmentItem(it, imageBaseUrl) }

        val comments = htmlData?.commentList
            .orEmpty()
            .map { buildCommentItem(it, imageBaseUrl, htmlData) }

        val signature = if (!htmlData?.signature.isNullOrBlank()) {
            parseBlocks(
                rawContent = htmlData?.signature,
                imageBaseUrl = imageBaseUrl,
                htmlData = htmlData,
            )
        } else {
            emptyList()
        }

        val clientTail = fromClient?.takeIf { it.isNotBlank() }
            ?: extractFromClientField(htmlData)

        return PostDocument(
            blocks = blocks,
            attachments = attachments,
            comments = comments,
            signature = signature,
            clientTail = clientTail,
            imageUrls = imageUrls.distinct(),
        )
    }

    private fun normalizeInput(raw: String): String {
        val lineNormalized = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .let { BR_REGEX.replace(it, "\n") }
        return decodeHtmlEntities(lineNormalized)
    }

    private fun decodeHtmlEntities(text: String): String {
        if (!text.contains('&')) return text
        return HTML_ENTITY_REGEX.replace(text) { match ->
            val entity = match.groupValues[1]
            when {
                entity.equals("amp", ignoreCase = true) -> "&"
                entity.equals("lt", ignoreCase = true) -> "<"
                entity.equals("gt", ignoreCase = true) -> ">"
                entity.equals("quot", ignoreCase = true) -> "\""
                entity.equals("apos", ignoreCase = true) -> "'"
                entity.equals("nbsp", ignoreCase = true) -> " "
                entity.equals("emsp", ignoreCase = true) -> "\u2003"
                entity.equals("ensp", ignoreCase = true) -> "\u2002"
                entity.equals("mdash", ignoreCase = true) -> "\u2014"
                entity.equals("ndash", ignoreCase = true) -> "\u2013"
                entity.equals("hellip", ignoreCase = true) -> "\u2026"
                entity.startsWith("#x", ignoreCase = true) -> {
                    val codePoint = entity.substring(2).toIntOrNull(16)
                    if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                        String(Character.toChars(codePoint))
                    } else {
                        match.value
                    }
                }
                entity.startsWith("#") -> {
                    val codePoint = entity.substring(1).toIntOrNull(10)
                    if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                        String(Character.toChars(codePoint))
                    } else {
                        match.value
                    }
                }
                else -> match.value
            }
        }
    }

    private fun resolveNgaHost(htmlData: HtmlData?): String {
        val host = htmlData?.getNGAHost()?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_NGA_HOST
        val withScheme = if (host.startsWith("http://", ignoreCase = true) ||
            host.startsWith("https://", ignoreCase = true)
        ) {
            host
        } else {
            "https://$host"
        }
        return withScheme.trimEnd('/')
    }

    private fun resolveMediaUrl(rawUrl: String, imageBaseUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val prefix = imageBaseUrl.trimEnd('/')
        val resolved = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("./") -> "$prefix/${trimmed.substring(2)}"
            trimmed.startsWith("/") -> "$prefix$trimmed"
            else -> "$prefix/$trimmed"
        }
        return NgaImageHost.normalizeLegacyHosts(resolved, prefix) ?: resolved
    }

    private fun stripThumbSuffix(url: String): String {
        return THUMB_SUFFIX_REGEX.replace(url, "$1.$2")
    }

    private fun resolveImagePair(rawUrl: String, imageBaseUrl: String): Pair<String, String> {
        val resolved = resolveMediaUrl(rawUrl, imageBaseUrl)
        val fullUrl = stripThumbSuffix(resolved)
        val displayUrl = if (resolved.contains(".gif.", ignoreCase = true)) fullUrl else resolved
        return displayUrl to fullUrl
    }

    private fun buildAttachmentItem(att: AttachmentData, imageBaseUrl: String): AttachmentItem? {
        val rawAttachUrl = att.attachUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val (_, fullUrl) = resolveImagePair(rawAttachUrl, imageBaseUrl)
        val thumbVal = att.thumb?.trim()
        val displayUrl = when {
            !thumbVal.isNullOrEmpty() && (
                thumbVal.startsWith("http://", ignoreCase = true) ||
                    thumbVal.startsWith("https://", ignoreCase = true) ||
                    thumbVal.startsWith("./") ||
                    thumbVal.startsWith("/")
                ) -> resolveMediaUrl(thumbVal, imageBaseUrl)
            else -> resolveMediaUrl(rawAttachUrl, imageBaseUrl)
        }
        val cleanPath = fullUrl.substringBefore('?').substringBefore('#')
        val name = cleanPath.substringAfterLast('/').ifBlank { rawAttachUrl }
        val ext = name.substringAfterLast('.', "").lowercase()
        val isImage = ext in IMAGE_EXTENSIONS ||
            (!thumbVal.isNullOrEmpty() && thumbVal != "0" && !thumbVal.equals("false", ignoreCase = true))
        return AttachmentItem(
            name = name,
            url = displayUrl,
            fullUrl = fullUrl,
            isImage = isImage,
        )
    }

    private fun buildCommentItem(
        comment: CommentData,
        imageBaseUrl: String,
        htmlData: HtmlData?,
    ): CommentItem {
        return CommentItem(
            author = comment.author.orEmpty(),
            authorId = "",
            avatarUrl = comment.avatarUrl?.trim()?.takeIf { it.isNotEmpty() },
            postTime = comment.postTime.orEmpty(),
            blocks = parseBlocks(comment.content, imageBaseUrl, htmlData),
        )
    }

    private fun parseVote(htmlData: HtmlData): PostBlock.Vote? {
        val rawVote = htmlData.vote?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val voteMap = runCatching { HtmlVoteBuilder.genVoteMap(htmlData) }.getOrNull()
            ?: return PostBlock.Vote(
                voteId = htmlData.pid ?: htmlData.tid ?: "",
                title = null,
                options = emptyList(),
                isMultiSelect = false,
                totalVotes = 0,
                rawData = rawVote,
            )

        val voteType = voteMap["type"]
        val numericKeys = voteMap.keys
            .filter { it.isNotEmpty() && HtmlVoteBuilder.isInteger(it) }
            .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }

        val options = mutableListOf<VoteOption>()
        var totalVotes = 0

        for (key in numericKeys) {
            val rawLabel = voteMap[key].orEmpty()
            when {
                voteType == null || voteType == "1" -> {
                    val countStr = voteMap["_$key"]?.substringBefore(',')?.trim()
                    val count = countStr?.toIntOrNull() ?: 0
                    totalVotes += count
                    options.add(VoteOption(id = key, label = decodeHtmlEntities(rawLabel), count = count))
                }
                voteType == "2" -> {
                    val scoreArr = runCatching { HtmlVoteBuilder.getVoteScore(voteMap, key) }.getOrNull()
                    val scoreText = scoreArr?.getOrNull(0) ?: rawLabel
                    val voters = scoreArr?.getOrNull(1)?.toIntOrNull() ?: 0
                    totalVotes += voters
                    options.add(
                        VoteOption(
                            id = key,
                            label = if (rawLabel.isNotBlank()) "${decodeHtmlEntities(rawLabel)} ($scoreText)" else scoreText,
                            count = voters,
                        ),
                    )
                }
                voteType == "3" -> {
                    options.add(VoteOption(id = key, label = decodeHtmlEntities(rawLabel), count = 0))
                }
            }
        }

        val maxSelect = voteMap["max_select"]?.toIntOrNull() ?: 1
        val voteId = voteMap["id"] ?: htmlData.pid ?: htmlData.tid ?: ""
        val title = (voteMap["title"] ?: voteMap["subject"])?.let { decodeHtmlEntities(it) }?.takeIf { it.isNotBlank() }

        return PostBlock.Vote(
            voteId = voteId,
            title = title,
            options = options,
            isMultiSelect = maxSelect > 1,
            totalVotes = totalVotes,
            rawData = rawVote,
        )
    }

    private fun extractFromClientField(htmlData: HtmlData?): String? {
        if (htmlData == null) return null
        return runCatching {
            val getter = htmlData.javaClass.methods.firstOrNull {
                it.name == "getFromClient" && it.parameterTypes.isEmpty()
            }
            (getter?.invoke(htmlData) as? String)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private data class TagToken(
        val nameLower: String,
        val attr: String?,
        val isClosing: Boolean,
        val endPos: Int,
        val rawTag: String,
    )

    private class DiceState(htmlData: HtmlData?) {
        private val authorId: Int = htmlData?.uid?.toIntOrNull() ?: 0
        private val tid: Int = htmlData?.tid?.toIntOrNull() ?: 0
        private val pid: Int = htmlData?.pid?.toIntOrNull() ?: 0
        private val seedOffset: Int = 0
        private var rndSeed: Double = 0.0
        private var initialized: Boolean = false

        fun nextRandom(): Double {
            if (!initialized) {
                val base = (
                    authorId + tid + pid +
                        (if (tid > 10246184 || pid > 200188932) seedOffset else 0)
                    ).toDouble()
                rndSeed = if (base == 0.0) 2110032.0 else base
                initialized = true
            }
            rndSeed = (rndSeed * 9301.0 + 49297.0) % 233280.0
            return rndSeed / 233280.0
        }
    }

    private class ParserContext(
        private val imageBaseUrl: String,
        private val ngaHost: String,
        private val diceState: DiceState,
        private val imageCollector: MutableList<String>?,
    ) {

        fun parseBlocksRange(
            input: String,
            start: Int,
            end: Int,
            depth: Int,
        ): List<PostBlock> {
            if (start >= end) return emptyList()
            if (depth >= MAX_DEPTH) {
                val raw = input.substring(start, end).trim()
                return if (raw.isEmpty()) emptyList() else listOf(PostBlock.Paragraph(listOf(PostInline.Text(raw))))
            }

            val blocks = mutableListOf<PostBlock>()
            val inlineBuffer = mutableListOf<PostInline>()
            var pos = start

            while (pos < end) {
                val iterStart = pos

                // Check line-level syntax (dividers & ===Heading===) when at line start
                if (pos == start || input[pos - 1] == '\n') {
                    val lineEnd = findLineEnd(input, pos, end)
                    val line = input.substring(pos, lineEnd)
                    if (DIVIDER_DASH_LINE_REGEX.matches(line) || DIVIDER_EQ_LINE_REGEX.matches(line)) {
                        flushInlineBuffer(inlineBuffer, blocks)
                        blocks.add(PostBlock.Divider)
                        pos = if (lineEnd < end && input[lineEnd] == '\n') lineEnd + 1 else lineEnd
                        continue
                    }
                    val headingMatch = HEADING_LINE_REGEX.matchEntire(line)
                    if (headingMatch != null) {
                        val titleRaw = headingMatch.groupValues[1].trim()
                        if (titleRaw.isNotEmpty() && titleRaw.any { it != '=' }) {
                            flushInlineBuffer(inlineBuffer, blocks)
                            val titleInlines = parseInlinesRange(titleRaw, 0, titleRaw.length, depth + 1, emptySet()).first
                            blocks.add(PostBlock.Heading(coalesceInlines(titleInlines)))
                            pos = if (lineEnd < end && input[lineEnd] == '\n') lineEnd + 1 else lineEnd
                            continue
                        }
                    }
                }

                val ch = input[pos]
                if (ch == '\n') {
                    inlineBuffer.add(PostInline.LineBreak)
                    pos++
                    continue
                }

                if (ch == '[') {
                    // 1. Emoticon [s:group:name]
                    val emoticonResult = tryMatchEmoticon(input, pos, end)
                    if (emoticonResult != null) {
                        inlineBuffer.add(emoticonResult.first)
                        pos = emoticonResult.second
                        continue
                    }

                    // 2. @user mention [@username]
                    val atResult = tryMatchAtUser(input, pos, end)
                    if (atResult != null) {
                        inlineBuffer.add(atResult.first)
                        pos = atResult.second
                        continue
                    }

                    // 3. BBCode tag
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        if (tag.isClosing) {
                            if (tag.nameLower in ALL_KNOWN_TAGS) {
                                // Stray closing tag: drop cleanly
                                pos = tag.endPos
                            } else {
                                appendText(inlineBuffer, tag.rawTag)
                                pos = tag.endPos
                            }
                            continue
                        }

                        if (tag.nameLower in BLOCK_TAGS) {
                            flushInlineBuffer(inlineBuffer, blocks)
                            pos = parseBlockTag(input, tag, end, depth, blocks)
                            if (pos < end && input[pos] == '\n') {
                                pos++
                            }
                            continue
                        }

                        if (tag.nameLower in INLINE_TAGS) {
                            val (inlineNode, nextPos) = parseInlineTag(input, tag, end, depth, emptySet())
                            if (inlineNode != null) {
                                inlineBuffer.add(inlineNode)
                            }
                            pos = nextPos
                            continue
                        }
                    }

                    // Unknown '[' literal
                    appendText(inlineBuffer, "[")
                    pos++
                    continue
                }

                // Bare http(s):// URL
                if ((ch == 'h' || ch == 'H') && isUrlBoundary(input, pos, start)) {
                    val urlResult = tryMatchBareUrl(input, pos, end)
                    if (urlResult != null) {
                        inlineBuffer.add(urlResult.first)
                        pos = urlResult.second
                        continue
                    }
                }

                // Plain text scan up to next special boundary
                val textEnd = scanPlainTextEnd(input, pos, end)
                appendText(inlineBuffer, input.substring(pos, textEnd))
                pos = textEnd

                if (pos == iterStart) {
                    pos++
                }
            }

            flushInlineBuffer(inlineBuffer, blocks)
            return blocks
        }

        private fun parseBlockTag(
            input: String,
            openTag: TagToken,
            end: Int,
            depth: Int,
            out: MutableList<PostBlock>,
        ): Int {
            val name = openTag.nameLower
            val bodyStart = openTag.endPos

            if (name == "hr") {
                out.add(PostBlock.Divider)
                // Consume optional immediate [/hr]
                val nextTag = parseTagAt(input, bodyStart, end)
                return if (nextTag != null && nextTag.isClosing && nextTag.nameLower == "hr") {
                    nextTag.endPos
                } else {
                    bodyStart
                }
            }

            if (name == "code") {
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "code")
                val rawCode = trimSingleEdgeNewlines(input.substring(bodyStart, bodyEnd))
                val lang = openTag.attr?.trim()?.takeIf { it.isNotEmpty() }
                out.add(PostBlock.CodeBlock(language = lang, code = rawCode))
                return afterClose
            }

            if (name == "dice") {
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "dice")
                val expr = input.substring(bodyStart, bodyEnd).trim()
                out.add(evaluateDice(expr))
                return afterClose
            }

            if (name == "audio" || (name == "flash" && openTag.attr.equals("audio", ignoreCase = true))) {
                val closeName = if (name == "flash") "flash" else "audio"
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, closeName)
                val rawUrl = input.substring(bodyStart, bodyEnd).trim()
                val resolvedUrl = resolveMediaUrl(rawUrl, imageBaseUrl)
                val title = if (name == "audio") openTag.attr?.trim()?.takeIf { it.isNotEmpty() } else null
                out.add(PostBlock.Audio(url = resolvedUrl, title = title))
                return afterClose
            }

            if (name == "video" || name == "flash") {
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, name)
                val rawUrl = input.substring(bodyStart, bodyEnd).trim()
                val resolvedUrl = resolveMediaUrl(rawUrl, imageBaseUrl)
                val title = if (name == "video") openTag.attr?.trim()?.takeIf { it.isNotEmpty() } else null
                out.add(
                    PostBlock.VideoLink(
                        url = resolvedUrl,
                        title = title,
                        provider = detectVideoProvider(resolvedUrl),
                    ),
                )
                return afterClose
            }

            if (name == "album") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "album")
                val title = openTag.attr?.trim()?.takeIf { it.isNotEmpty() }
                val images = parseAlbumImages(input.substring(bodyStart, bodyEnd))
                out.add(PostBlock.Album(title = title, images = images))
                return afterClose
            }

            if (name == "h") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "h")
                val inlines = parseInlinesRange(input, bodyStart, bodyEnd, depth + 1, emptySet()).first
                out.add(PostBlock.Heading(coalesceInlines(inlines)))
                return afterClose
            }

            if (name == "align" || name == "l" || name == "r") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, name)
                val mode = when (name) {
                    "l" -> TextAlignMode.Left
                    "r" -> TextAlignMode.Right
                    else -> when (openTag.attr?.trim()?.lowercase()) {
                        "center" -> TextAlignMode.Center
                        "right" -> TextAlignMode.Right
                        else -> TextAlignMode.Left
                    }
                }
                val children = parseBlocksRange(input, bodyStart, bodyEnd, depth + 1)
                out.add(PostBlock.Align(alignment = mode, children = children))
                return afterClose
            }

            if (name == "collapse") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "collapse")
                val title = openTag.attr?.trim()?.takeIf { it.isNotEmpty() }
                val children = parseBlocksRange(input, bodyStart, bodyEnd, depth + 1)
                out.add(PostBlock.Collapse(title = title, children = children))
                return afterClose
            }

            if (name == "quote") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "quote")
                val rawBody = input.substring(bodyStart, bodyEnd)
                val (header, remainingBody) = extractQuoteHeader(rawBody)
                val children = parseBlocksRange(remainingBody, 0, remainingBody.length, depth + 1)
                out.add(PostBlock.Quote(header = header, children = children))
                return afterClose
            }

            if (name == "list") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "list")
                val ordered = !openTag.attr.isNullOrBlank()
                val items = parseListItems(input, bodyStart, bodyEnd, depth + 1)
                out.add(PostBlock.ListBlock(ordered = ordered, items = items))
                return afterClose
            }

            if (name == "table") {
                val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "table")
                val rows = parseTableRows(input, bodyStart, bodyEnd, depth + 1)
                out.add(PostBlock.Table(rows = rows))
                return afterClose
            }

            return bodyStart
        }

        private fun parseInlinesRange(
            input: String,
            start: Int,
            end: Int,
            depth: Int,
            stopTags: Set<String>,
        ): Pair<List<PostInline>, Int> {
            if (start >= end) return emptyList<PostInline>() to start
            if (depth >= MAX_DEPTH) {
                return listOf(PostInline.Text(input.substring(start, end))) to end
            }

            val result = mutableListOf<PostInline>()
            var pos = start

            while (pos < end) {
                val iterStart = pos
                val ch = input[pos]

                if (ch == '\n') {
                    result.add(PostInline.LineBreak)
                    pos++
                    continue
                }

                if (ch == '[') {
                    val emoticonResult = tryMatchEmoticon(input, pos, end)
                    if (emoticonResult != null) {
                        result.add(emoticonResult.first)
                        pos = emoticonResult.second
                        continue
                    }

                    val atResult = tryMatchAtUser(input, pos, end)
                    if (atResult != null) {
                        result.add(atResult.first)
                        pos = atResult.second
                        continue
                    }

                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        if (tag.isClosing) {
                            if (tag.nameLower in stopTags) {
                                // Do not consume; let owning tag consume its closing tag
                                return coalesceInlines(result) to pos
                            }
                            if (tag.nameLower in ALL_KNOWN_TAGS) {
                                pos = tag.endPos
                            } else {
                                appendText(result, tag.rawTag)
                                pos = tag.endPos
                            }
                            continue
                        }

                        if (tag.nameLower in INLINE_TAGS) {
                            val (inlineNode, nextPos) = parseInlineTag(input, tag, end, depth, stopTags)
                            if (inlineNode != null) {
                                result.add(inlineNode)
                            }
                            pos = nextPos
                            continue
                        }
                    }

                    appendText(result, "[")
                    pos++
                    continue
                }

                if ((ch == 'h' || ch == 'H') && isUrlBoundary(input, pos, start)) {
                    val urlResult = tryMatchBareUrl(input, pos, end)
                    if (urlResult != null) {
                        result.add(urlResult.first)
                        pos = urlResult.second
                        continue
                    }
                }

                val textEnd = scanPlainTextEnd(input, pos, end)
                appendText(result, input.substring(pos, textEnd))
                pos = textEnd

                if (pos == iterStart) {
                    pos++
                }
            }

            return coalesceInlines(result) to pos
        }

        private fun parseInlineTag(
            input: String,
            openTag: TagToken,
            end: Int,
            depth: Int,
            parentStopTags: Set<String>,
        ): Pair<PostInline?, Int> {
            val name = openTag.nameLower
            val bodyStart = openTag.endPos

            if (name == "img") {
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "img")
                val rawUrl = input.substring(bodyStart, bodyEnd).trim()
                if (rawUrl.isEmpty()) return null to afterClose
                val (displayUrl, fullUrl) = resolveImagePair(rawUrl, imageBaseUrl)
                imageCollector?.add(fullUrl)
                return PostInline.InlineImage(url = displayUrl, fullUrl = fullUrl) to afterClose
            }

            if (name == "url" && openTag.attr.isNullOrBlank()) {
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "url")
                val url = input.substring(bodyStart, bodyEnd).trim()
                if (url.isEmpty()) return null to afterClose
                return PostInline.Link(
                    url = url,
                    label = listOf(PostInline.Text(url)),
                    kind = classifyUrl(url),
                ) to afterClose
            }

            val childStopTags = parentStopTags + name
            val (children, stopPos) = parseInlinesRange(input, bodyStart, end, depth + 1, childStopTags)
            var nextPos = stopPos
            if (nextPos < end) {
                val closeTag = parseTagAt(input, nextPos, end)
                if (closeTag != null && closeTag.isClosing && closeTag.nameLower == name) {
                    nextPos = closeTag.endPos
                }
            }

            val node: PostInline? = when (name) {
                "b" -> PostInline.Styled(InlineStyle(bold = true), children)
                "i" -> PostInline.Styled(InlineStyle(italic = true), children)
                "u" -> PostInline.Styled(InlineStyle(underline = true), children)
                "del" -> PostInline.Styled(InlineStyle(deleted = true), children)
                "s" -> PostInline.Styled(InlineStyle(strike = true), children)
                "sup" -> PostInline.Styled(InlineStyle(superscript = true), children)
                "sub" -> PostInline.Styled(InlineStyle(subscript = true), children)
                "color" -> PostInline.Styled(
                    InlineStyle(color = openTag.attr?.trim()?.takeIf { it.isNotEmpty() }),
                    children,
                )
                "size" -> PostInline.Styled(
                    InlineStyle(sizePercent = parseSizePercent(openTag.attr)),
                    children,
                )
                "font" -> PostInline.Styled(
                    InlineStyle(font = openTag.attr?.trim()?.takeIf { it.isNotEmpty() }),
                    children,
                )
                "url" -> {
                    val href = openTag.attr?.trim().orEmpty()
                    val label = children.ifEmpty { listOf(PostInline.Text(href)) }
                    PostInline.Link(url = href, label = label, kind = classifyUrl(href))
                }
                "tid" -> {
                    val tid = openTag.attr?.trim()?.substringBefore(',')?.takeIf { it.isNotEmpty() } ?: ""
                    val url = "$ngaHost/read.php?tid=$tid"
                    val label = children.ifEmpty { listOf(PostInline.Text("tid:$tid")) }
                    PostInline.Link(url = url, label = label, kind = LinkKind.Topic)
                }
                "pid" -> {
                    val parts = openTag.attr?.trim().orEmpty().split(',')
                    val pid = parts.getOrNull(0)?.trim().orEmpty()
                    val tid = parts.getOrNull(1)?.trim().orEmpty()
                    val url = if (tid.isNotEmpty()) {
                        "$ngaHost/read.php?pid=$pid&tid=$tid"
                    } else {
                        "$ngaHost/read.php?pid=$pid"
                    }
                    val label = children.ifEmpty { listOf(PostInline.Text("pid:$pid")) }
                    PostInline.Link(url = url, label = label, kind = LinkKind.Post)
                }
                "uid" -> {
                    val uid = openTag.attr?.trim().orEmpty()
                    val url = "$ngaHost/nuke.php?func=ucp&uid=$uid"
                    val label = children.ifEmpty { listOf(PostInline.Text("uid:$uid")) }
                    PostInline.Link(url = url, label = label, kind = LinkKind.User)
                }
                else -> null
            }

            return node to nextPos
        }

        private fun extractQuoteHeader(rawBody: String): Pair<QuoteHeader?, String> {
            val trimmedStart = rawBody.trimStart('\n', ' ', '\t')
            if (trimmedStart.isEmpty()) return null to rawBody

            // Case 1: Leading [b]...[/b] header
            if (trimmedStart.startsWith("[b]", ignoreCase = true)) {
                val closeIdx = trimmedStart.indexOf("[/b]", startIndex = 3, ignoreCase = true)
                if (closeIdx > 3) {
                    val candidate = trimmedStart.substring(3, closeIdx)
                    val header = parseQuoteHeaderCandidate(candidate)
                    if (header != null) {
                        val rest = trimmedStart.substring(closeIdx + 4).trimStart('\n', '\r')
                        return header to rest
                    }
                }
            }

            // Case 2: Leading single line without [b]
            val newlineIdx = trimmedStart.indexOf('\n')
            val firstLine = if (newlineIdx >= 0) trimmedStart.substring(0, newlineIdx) else trimmedStart
            val header = parseQuoteHeaderCandidate(firstLine)
            if (header != null) {
                val rest = if (newlineIdx >= 0) trimmedStart.substring(newlineIdx + 1).trimStart('\n') else ""
                return header to rest
            }

            return null to rawBody
        }

        private fun parseQuoteHeaderCandidate(candidate: String): QuoteHeader? {
            val hasReplyTo = candidate.contains("Reply to", ignoreCase = true)
            val hasPostBy = candidate.contains("Post by", ignoreCase = true)
            val pidMatch = QUOTE_PID_REGEX.find(candidate)
            val tidMatch = QUOTE_TID_REGEX.find(candidate)
            val uidMatch = QUOTE_UID_REGEX.find(candidate)
            val tsMatch = QUOTE_TIMESTAMP_REGEX.find(candidate) ?: QUOTE_TRAILING_PAREN_REGEX.find(candidate)

            val looksLikeHeader = (hasReplyTo && (pidMatch != null || tidMatch != null || hasPostBy)) ||
                (hasPostBy && (uidMatch != null || tsMatch != null)) ||
                (pidMatch != null && uidMatch != null)

            if (!looksLikeHeader) return null

            val pid = pidMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val tidFromPid = pidMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
            val tid = tidFromPid ?: tidMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val uid = uidMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val authorFromUid = uidMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
            val authorFromPostBy = QUOTE_POST_BY_REGEX.find(candidate)
                ?.groupValues?.getOrNull(1)
                ?.let { STRIP_BBCODE_REGEX.replace(it, "").trim() }
                ?.takeIf { it.isNotEmpty() }
            val author = authorFromUid ?: authorFromPostBy
            val timestamp = tsMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val rawSummary = STRIP_BBCODE_REGEX.replace(candidate, "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .takeIf { it.isNotEmpty() }

            return QuoteHeader(
                author = author,
                uid = uid,
                pid = pid,
                tid = tid,
                timestamp = timestamp,
                rawSummary = rawSummary,
            )
        }

        private fun parseListItems(
            input: String,
            start: Int,
            end: Int,
            depth: Int,
        ): List<List<PostBlock>> {
            val itemRanges = mutableListOf<Pair<Int, Int>>()
            var pos = start
            var nestedListDepth = 0
            var currentItemStart: Int? = null

            while (pos < end) {
                if (input[pos] == '[') {
                    // Check [*]
                    if (nestedListDepth == 0 && pos + 2 < end && input[pos + 1] == '*' && input[pos + 2] == ']') {
                        if (currentItemStart != null) {
                            itemRanges.add(currentItemStart to pos)
                        }
                        pos += 3
                        currentItemStart = pos
                        continue
                    }
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null && tag.nameLower == "list") {
                        if (tag.isClosing) {
                            if (nestedListDepth > 0) nestedListDepth--
                        } else {
                            nestedListDepth++
                        }
                        pos = tag.endPos
                        continue
                    }
                }
                pos++
            }

            if (currentItemStart != null) {
                itemRanges.add(currentItemStart to end)
            } else if (input.substring(start, end).isNotBlank()) {
                itemRanges.add(start to end)
            }

            return itemRanges.map { (itemStart, itemEnd) ->
                val trimmed = input.substring(itemStart, itemEnd).trim()
                parseBlocksRange(trimmed, 0, trimmed.length, depth)
            }
        }

        private fun parseTableRows(
            input: String,
            start: Int,
            end: Int,
            depth: Int,
        ): List<TableRow> {
            val rows = mutableListOf<TableRow>()
            var pos = start
            var nestedTableDepth = 0
            var foundTr = false

            while (pos < end) {
                if (input[pos] == '[') {
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        when (tag.nameLower) {
                            "table" -> {
                                if (tag.isClosing) {
                                    if (nestedTableDepth > 0) nestedTableDepth--
                                } else {
                                    nestedTableDepth++
                                }
                                pos = tag.endPos
                                continue
                            }
                            "tr" -> if (!tag.isClosing && nestedTableDepth == 0) {
                                foundTr = true
                                val (rowEnd, afterRow) = findTableChildEnd(input, tag.endPos, end, "tr")
                                val cells = parseTableCells(input, tag.endPos, rowEnd, depth)
                                rows.add(TableRow(cells))
                                pos = afterRow
                                continue
                            }
                        }
                    }
                }
                pos++
            }

            if (!foundTr) {
                val orphanCells = parseTableCells(input, start, end, depth)
                if (orphanCells.isNotEmpty()) {
                    rows.add(TableRow(orphanCells))
                }
            }

            return rows
        }

        private fun parseTableCells(
            input: String,
            start: Int,
            end: Int,
            depth: Int,
        ): List<TableCell> {
            val cells = mutableListOf<TableCell>()
            var pos = start
            var nestedTableDepth = 0

            while (pos < end) {
                if (input[pos] == '[') {
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        when (tag.nameLower) {
                            "table" -> {
                                if (tag.isClosing) {
                                    if (nestedTableDepth > 0) nestedTableDepth--
                                } else {
                                    nestedTableDepth++
                                }
                                pos = tag.endPos
                                continue
                            }
                            "td" -> if (!tag.isClosing && nestedTableDepth == 0) {
                                val (cellEnd, afterCell) = findTableChildEnd(input, tag.endPos, end, "td")
                                val (colSpan, rowSpan, widthPercent) = parseTdAttributes(tag.attr)
                                val children = parseBlocksRange(input, tag.endPos, cellEnd, depth)
                                cells.add(
                                    TableCell(
                                        children = children,
                                        colSpan = colSpan,
                                        rowSpan = rowSpan,
                                        widthPercent = widthPercent,
                                    ),
                                )
                                pos = afterCell
                                continue
                            }
                        }
                    }
                }
                pos++
            }

            return cells
        }

        private fun findTableChildEnd(
            input: String,
            bodyStart: Int,
            end: Int,
            tagName: String,
        ): Pair<Int, Int> {
            var pos = bodyStart
            var nestedTableDepth = 0
            while (pos < end) {
                if (input[pos] == '[') {
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        if (tag.nameLower == "table") {
                            if (tag.isClosing) {
                                if (nestedTableDepth > 0) nestedTableDepth--
                            } else {
                                nestedTableDepth++
                            }
                            pos = tag.endPos
                            continue
                        }
                        if (nestedTableDepth == 0 && tag.nameLower == tagName) {
                            return if (tag.isClosing) {
                                pos to tag.endPos
                            } else {
                                // Implicitly close previous unclosed [tr]/[td] before next sibling opens
                                pos to pos
                            }
                        }
                    }
                }
                pos++
            }
            return end to end
        }

        private fun parseTdAttributes(attr: String?): Triple<Int, Int, Int?> {
            if (attr.isNullOrBlank()) return Triple(1, 1, null)
            val trimmed = attr.trim()
            val colSpan = TD_COLSPAN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val rowSpan = TD_ROWSPAN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val explicitWidth = TD_WIDTH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val bareWidth = if (explicitWidth == null) {
                val firstToken = trimmed.split(Regex("\\s+")).firstOrNull().orEmpty()
                TD_BARE_WIDTH_REGEX.matchEntire(firstToken)?.groupValues?.getOrNull(1)?.toIntOrNull()
            } else {
                null
            }
            return Triple(colSpan, rowSpan, explicitWidth ?: bareWidth)
        }

        private fun parseAlbumImages(body: String): List<PostBlock.ImageBlock> {
            val images = mutableListOf<PostBlock.ImageBlock>()
            for (rawLine in body.split('\n')) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                val imgMatches = IMG_TAG_REGEX.findAll(line).toList()
                if (imgMatches.isNotEmpty()) {
                    val captionText = IMG_TAG_REGEX.replace(line, "").trim().takeIf { it.isNotEmpty() }
                    for (match in imgMatches) {
                        val urlRaw = match.groupValues[1].trim()
                        if (urlRaw.isNotEmpty()) {
                            val (displayUrl, fullUrl) = resolveImagePair(urlRaw, imageBaseUrl)
                            imageCollector?.add(fullUrl)
                            images.add(
                                PostBlock.ImageBlock(
                                    url = displayUrl,
                                    fullUrl = fullUrl,
                                    caption = captionText,
                                ),
                            )
                        }
                    }
                } else if (looksLikeImagePath(line)) {
                    val (displayUrl, fullUrl) = resolveImagePair(line, imageBaseUrl)
                    imageCollector?.add(fullUrl)
                    images.add(PostBlock.ImageBlock(url = displayUrl, fullUrl = fullUrl))
                }
            }
            return images
        }

        private fun looksLikeImagePath(line: String): Boolean {
            return line.startsWith("./") ||
                line.startsWith("/mon_") ||
                line.startsWith("http://", ignoreCase = true) ||
                line.startsWith("https://", ignoreCase = true)
        }

        private fun evaluateDice(expression: String): PostBlock.Dice {
            val rolls = mutableListOf<Int>()
            val rawParts = mutableListOf<String>()
            var total = 0
            var outOfLimit = false

            val segments = expression.split('+').filter { it.isNotBlank() }
            for (segment in segments) {
                val trimmed = segment.trim()
                val dIdx = trimmed.indexOfFirst { it == 'd' || it == 'D' }
                if (dIdx >= 0) {
                    val countPart = trimmed.substring(0, dIdx).trim()
                    val sidesPart = trimmed.substring(dIdx + 1).trim()
                    val num = if (countPart.isEmpty()) 1 else countPart.toIntOrNull() ?: 1
                    val sides = sidesPart.toIntOrNull() ?: 0
                    if (num <= 0 || sides <= 0 || num > 10 || sides > 100000) {
                        outOfLimit = true
                        rawParts.add("OUT OF LIMIT")
                    } else {
                        for (i in 0 until num) {
                            val value = (floor(diceState.nextRandom() * sides) + 1.0).toInt().coerceIn(1, sides)
                            rolls.add(value)
                            if (!outOfLimit) {
                                total += value
                            }
                            rawParts.add("d$sides($value)")
                        }
                    }
                } else {
                    val modifier = trimmed.toIntOrNull() ?: 0
                    if (!outOfLimit) {
                        total += modifier
                    }
                    rawParts.add(modifier.toString())
                }
            }

            if (outOfLimit) {
                total = -1
            }
            val rawText = "ROLL:$expression=${rawParts.joinToString("+")}=$total"
            return PostBlock.Dice(
                expression = expression,
                rolls = rolls,
                total = total,
                rawText = rawText,
            )
        }

        private fun flushInlineBuffer(
            inlineBuffer: MutableList<PostInline>,
            blocks: MutableList<PostBlock>,
        ) {
            if (inlineBuffer.isEmpty()) return

            // Split into lines delimited by PostInline.LineBreak
            val lines = mutableListOf<MutableList<PostInline>>()
            var currentLine = mutableListOf<PostInline>()
            for (inline in inlineBuffer) {
                if (inline is PostInline.LineBreak) {
                    lines.add(currentLine)
                    currentLine = mutableListOf()
                } else {
                    currentLine.add(inline)
                }
            }
            lines.add(currentLine)
            inlineBuffer.clear()

            val paragraphLines = mutableListOf<List<PostInline>>()

            fun flushParagraph() {
                if (paragraphLines.isEmpty()) return
                val combined = mutableListOf<PostInline>()
                paragraphLines.forEachIndexed { idx, line ->
                    if (idx > 0) combined.add(PostInline.LineBreak)
                    combined.addAll(line)
                }
                val coalesced = coalesceInlines(combined)
                if (coalesced.isNotEmpty() && !isAllWhitespace(coalesced)) {
                    blocks.add(PostBlock.Paragraph(coalesced))
                }
                paragraphLines.clear()
            }

            for (line in lines) {
                if (line.isEmpty() || isAllWhitespace(line)) {
                    flushParagraph()
                    continue
                }
                val nonWhitespace = line.filterNot { it is PostInline.Text && it.text.isBlank() }
                if (nonWhitespace.isNotEmpty() && nonWhitespace.all { it is PostInline.InlineImage }) {
                    flushParagraph()
                    for (item in nonWhitespace) {
                        val img = item as PostInline.InlineImage
                        blocks.add(PostBlock.ImageBlock(url = img.url, fullUrl = img.fullUrl))
                    }
                } else {
                    paragraphLines.add(line)
                }
            }
            flushParagraph()
        }

        private fun isAllWhitespace(inlines: List<PostInline>): Boolean {
            return inlines.all {
                (it is PostInline.Text && it.text.isBlank()) || it is PostInline.LineBreak
            }
        }

        private fun coalesceInlines(inlines: List<PostInline>): List<PostInline> {
            if (inlines.isEmpty()) return emptyList()
            val out = mutableListOf<PostInline>()
            for (item in inlines) {
                if (item is PostInline.Text) {
                    if (item.text.isEmpty()) continue
                    val last = out.lastOrNull()
                    if (last is PostInline.Text) {
                        out[out.lastIndex] = PostInline.Text(last.text + item.text)
                    } else {
                        out.add(item)
                    }
                } else {
                    out.add(item)
                }
            }
            return out
        }

        private fun appendText(buffer: MutableList<PostInline>, text: String) {
            if (text.isEmpty()) return
            val last = buffer.lastOrNull()
            if (last is PostInline.Text) {
                buffer[buffer.lastIndex] = PostInline.Text(last.text + text)
            } else {
                buffer.add(PostInline.Text(text))
            }
        }

        private fun tryMatchEmoticon(input: String, pos: Int, end: Int): Pair<PostInline, Int>? {
            if (pos + 4 >= end) return null
            if (input[pos] != '[' || (input[pos + 1] != 's' && input[pos + 1] != 'S') || input[pos + 2] != ':') {
                return null
            }
            val match = EMOTICON_AT_REGEX.matchAt(input, pos) ?: return null
            val matchEnd = match.range.last + 1
            if (matchEnd > end) return null
            val group = match.groupValues[1]
            val name = match.groupValues[2]
            val assetPath = EmoticonUtils.resolveAssetPath(group, name)
            val node = if (assetPath != null) {
                PostInline.Emoticon(code = match.value, assetPath = assetPath, group = group)
            } else {
                PostInline.Text(match.value)
            }
            return node to matchEnd
        }

        private fun tryMatchAtUser(input: String, pos: Int, end: Int): Pair<PostInline.AtUser, Int>? {
            if (pos + 2 >= end || input[pos] != '[' || input[pos + 1] != '@') return null
            val match = AT_USER_AT_REGEX.matchAt(input, pos) ?: return null
            val matchEnd = match.range.last + 1
            if (matchEnd > end) return null
            val username = match.groupValues[1].trim()
            if (username.isEmpty()) return null
            return PostInline.AtUser(username = username, uid = null) to matchEnd
        }

        private fun tryMatchBareUrl(input: String, pos: Int, end: Int): Pair<PostInline.Link, Int>? {
            val match = BARE_URL_AT_REGEX.matchAt(input, pos) ?: return null
            var matchEnd = (match.range.last + 1).coerceAtMost(end)
            var url = input.substring(pos, matchEnd)
            // Trim trailing punctuation not belonging to the URL (preserving balanced parentheses)
            while (url.isNotEmpty()) {
                val last = url.last()
                val shouldTrim = when (last) {
                    '.', ',', ';', ':', '!', '?', '。', '，', '！', '？', '、', '》', '」', '】' -> true
                    ')' -> url.count { it == '(' } < url.count { it == ')' }
                    else -> false
                }
                if (shouldTrim) {
                    url = url.dropLast(1)
                    matchEnd--
                } else {
                    break
                }
            }
            if (url.length <= "http://".length) return null
            return PostInline.Link(
                url = url,
                label = listOf(PostInline.Text(url)),
                kind = classifyUrl(url),
            ) to matchEnd
        }

        private fun isUrlBoundary(input: String, pos: Int, start: Int): Boolean {
            if (pos == start) return true
            val prev = input[pos - 1]
            return !prev.isLetterOrDigit()
        }

        private fun scanPlainTextEnd(input: String, start: Int, end: Int): Int {
            var pos = start + 1
            while (pos < end) {
                val ch = input[pos]
                if (ch == '[' || ch == '\n') break
                if ((ch == 'h' || ch == 'H') &&
                    isUrlBoundary(input, pos, start) &&
                    (
                        input.regionMatches(pos, "http://", 0, 7, ignoreCase = true) ||
                            input.regionMatches(pos, "https://", 0, 8, ignoreCase = true)
                        )
                ) {
                    break
                }
                pos++
            }
            return pos
        }

        private fun parseTagAt(input: String, pos: Int, end: Int): TagToken? {
            if (pos >= end || input[pos] != '[') return null
            val closeBracket = input.indexOf(']', pos + 1)
            if (closeBracket < 0 || closeBracket >= end) return null
            // Tags cannot span newlines
            val nl = input.indexOf('\n', pos + 1)
            if (nl in 0 until closeBracket) return null

            val inside = input.substring(pos + 1, closeBracket)
            if (inside.isEmpty()) return null

            val isClosing = inside[0] == '/'
            val body = if (isClosing) inside.substring(1) else inside
            if (body.isEmpty()) return null

            var nameEnd = 0
            while (nameEnd < body.length && body[nameEnd].isLetter()) {
                nameEnd++
            }
            if (nameEnd == 0) return null

            val nameLower = body.substring(0, nameEnd).lowercase()
            if (isClosing) {
                if (nameEnd != body.length) return null
                return TagToken(
                    nameLower = nameLower,
                    attr = null,
                    isClosing = true,
                    endPos = closeBracket + 1,
                    rawTag = input.substring(pos, closeBracket + 1),
                )
            }

            if (nameEnd == body.length) {
                return TagToken(
                    nameLower = nameLower,
                    attr = null,
                    isClosing = false,
                    endPos = closeBracket + 1,
                    rawTag = input.substring(pos, closeBracket + 1),
                )
            }

            val sep = body[nameEnd]
            if (sep == '=') {
                val rawAttr = body.substring(nameEnd + 1).trim()
                val unquoted = rawAttr.removeSurrounding("\"").removeSurrounding("'")
                return TagToken(
                    nameLower = nameLower,
                    attr = unquoted,
                    isClosing = false,
                    endPos = closeBracket + 1,
                    rawTag = input.substring(pos, closeBracket + 1),
                )
            }

            if (sep.isWhitespace() && nameLower in ATTR_SPACE_TAGS) {
                val rawAttr = body.substring(nameEnd + 1).trim()
                return TagToken(
                    nameLower = nameLower,
                    attr = rawAttr,
                    isClosing = false,
                    endPos = closeBracket + 1,
                    rawTag = input.substring(pos, closeBracket + 1),
                )
            }

            return null
        }

        private fun findMatchingCloseTag(
            input: String,
            bodyStart: Int,
            end: Int,
            tagName: String,
        ): Pair<Int, Int> {
            var pos = bodyStart
            var nesting = 1
            while (pos < end) {
                val bracket = input.indexOf('[', pos)
                if (bracket < 0 || bracket >= end) break
                val tag = parseTagAt(input, bracket, end)
                if (tag != null && tag.nameLower == tagName) {
                    if (tag.isClosing) {
                        nesting--
                        if (nesting == 0) {
                            return bracket to tag.endPos
                        }
                    } else {
                        nesting++
                    }
                    pos = tag.endPos
                } else {
                    pos = bracket + 1
                }
            }
            return end to end
        }

        private fun findLiteralCloseTag(
            input: String,
            bodyStart: Int,
            end: Int,
            tagName: String,
        ): Pair<Int, Int> {
            val closePattern = "[/$tagName]"
            val idx = input.indexOf(closePattern, startIndex = bodyStart, ignoreCase = true)
            return if (idx in bodyStart until end && idx + closePattern.length <= end) {
                idx to (idx + closePattern.length)
            } else {
                end to end
            }
        }

        private fun findLineEnd(input: String, start: Int, end: Int): Int {
            val nl = input.indexOf('\n', start)
            return if (nl in start until end) nl else end
        }

        private fun trimSingleEdgeNewlines(text: String): String {
            var result = text
            if (result.startsWith("\n")) result = result.substring(1)
            if (result.endsWith("\n")) result = result.dropLast(1)
            return result
        }

        private fun parseSizePercent(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().removeSuffix("%").trim()
            val asInt = cleaned.toIntOrNull()
            if (asInt != null && asInt > 0) return asInt
            val asDouble = cleaned.toDoubleOrNull()
            if (asDouble != null && asDouble > 0.0) {
                return if (asDouble <= 5.0) (asDouble * 100.0).roundToInt() else asDouble.roundToInt()
            }
            return null
        }

        private fun classifyUrl(url: String): LinkKind {
            val lower = url.lowercase()
            return when {
                lower.contains("nuke.php") && lower.contains("uid=") -> LinkKind.User
                lower.contains("read.php") && lower.contains("pid=") -> LinkKind.Post
                lower.contains("read.php") && lower.contains("tid=") -> LinkKind.Topic
                else -> LinkKind.Web
            }
        }

        private fun detectVideoProvider(url: String): String? {
            val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return null
            return when {
                host.contains("bilibili.com") || host.contains("b23.tv") -> "bilibili"
                host.contains("youtube.com") || host.contains("youtu.be") -> "youtube"
                host.contains("youku.com") -> "youku"
                host.contains("acfun.cn") -> "acfun"
                host.contains("iqiyi.com") -> "iqiyi"
                host.contains("v.qq.com") || host.contains("qq.com") -> "qq"
                host.contains("weibo.com") -> "weibo"
                host.contains("douyin.com") -> "douyin"
                else -> null
            }
        }
    }
}
