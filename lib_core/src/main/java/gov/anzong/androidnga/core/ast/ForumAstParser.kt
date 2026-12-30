package gov.anzong.androidnga.core.ast

import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.AttachmentData
import gov.anzong.androidnga.core.data.CommentData
import gov.anzong.androidnga.core.data.HtmlData
import java.net.URI
import java.util.IdentityHashMap
import kotlin.math.floor
import kotlin.math.roundToInt

object ForumAstParser {

    private const val MAX_DEPTH = 24
    private const val DEFAULT_NGA_HOST = "https://bbs.nga.cn"

    private val BR_REGEX = Regex("(?i)<br\\s*/?>")
    private val HTML_ENTITY_REGEX =
        Regex("&(?:(?i:amp);(#(?:[xX][0-9a-fA-F]+|\\d+))|(#(?:[xX][0-9a-fA-F]+|\\d+)|[a-zA-Z][a-zA-Z0-9]*));")
    private val THUMB_SUFFIX_REGEX =
        Regex("(?i)(https?://\\S+)\\.(png|jpe?g|gif|webp)\\.(thumb_s|medium|thumb|thumb_ss)\\.jpg")
    private val DIVIDER_LINE_REGEX = Regex("^\\s*(?:-{4,}|={4,})\\s*$")
    private val HEADING_LINE_REGEX = Regex("^\\s*={3,}(.+?)={3,}\\s*$")
    private val EMOTICON_AT_REGEX = Regex("(?i)\\[s:([^\\[\\]:]+):([^\\[\\]]+)]")
    private val LEGACY_EMOTICON_AT_REGEX = Regex("(?i)\\[s:(\\d+)]")
    private val AT_USER_AT_REGEX = Regex("\\[@([^\\[\\]\\n]+)]")
    private val BARE_URL_AT_REGEX = Regex("https?://[^\\s\\[\\]<>\"'\\u4e00-\\u9fff]+")
    private val IMG_TAG_REGEX = Regex("(?is)\\[img]\\s*(.*?)\\s*\\[/img]")
    private val STRIP_BBCODE_REGEX = Regex("\\[[^\\]]+]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val STANDALONE_REPLY_REGEX = Regex(
        "(?i)\\[b](?:Reply\\s+to|回复|回应)\\s*(?:\\[pid=\\d{1,50}(?:,\\d{1,50},\\d{1,50})?][^\\[]*\\[/pid]|\\[tid=\\d{1,50}][^\\[]*\\[/tid])(?:\\s*(?:(?!\\[/?(?:b|quote)]).)*?)\\[/b]",
    )
    private const val COMMENT_REPLY_TARGET =
        "(?:\\[pid=[^]]+][^\\[]*\\[/pid]|\\[tid=[^]]+][^\\[]*\\[/tid]|\\[(?:Reply|Topic|回复|主题)])"
    private val COMMENT_LEADING_REPLY_REGEX = Regex(
        "(?is)^\\s*(?:\\[quote]\\s*)?(?:(?:\\[pid=[^]]+][^\\[]*\\[/pid]|\\[tid=[^]]+][^\\[]*\\[/tid])\\s*)?" +
            "(?:\\[b]|<b>)\\s*(?:Reply\\s+to|回复|回应)\\s*$COMMENT_REPLY_TARGET" +
            "(?:(?>\\[uid=-?\\d{1,50}][\\s\\S]*?\\[/uid])|[^\\[])*?(?:\\[/b]|</b>)\\s*(?:\\[/quote\\]\\s*)?(?:<br\\s*/?>|\\r?\\n)*",
    )
    private val QUOTE_LEADING_TARGET_REGEX = Regex(
        "(?i)^(?:\\[pid=\\d{1,50}(?:,\\d{1,50},\\d{1,50})?][^\\[]*\\[/pid]|\\[tid=\\d{1,50}][^\\[]*\\[/tid])\\s*",
    )
    private val GAME_STYLE_VOTEDATA_REGEX = Regex(
        "(?i)\\[style[^]]*\\binnerHTML\\s+((?:&#36;|\\$)votedata_(?:voteavgvalue|usernum))[^]]*]",
    )
    private val BRACKET_ENTITY_REGEX = Regex("(?i)&(#[xX]5[bBdD]|#9[13]);")
    private val GAME_TITLE_IMAGE_REGEX = Regex(
        "(?is)\\[comment\\s+game_title_image]\\s*\\[style[^]]*\\bsrc\\s+([^\\s\\]]+)[^]]*]\\s*\\[/style]\\s*\\[/comment\\s+game_title_image]",
    )
    private val GAME_WRAPPER_TAG_REGEX = Regex(
        "(?i)\\[/?(?:randomblock|fixsize(?:\\s+[^]]*)?|style(?:\\s+[^]]*)?|comment(?:\\s+[^]]*)?|symbol\\s+link|stripbr)]",
    )

    private val QUOTE_PID_REGEX = Regex("(?i)\\[pid=([^,\\]\\s]+)(?:,([^,\\]\\s]+))?[^\\]]*]")
    private val QUOTE_TID_REGEX = Regex("(?i)\\[tid=([^,\\]\\s]+)")
    private val QUOTE_UID_REGEX = Regex("(?i)\\[uid=([^\\]]+)](.*?)\\[/uid]")
    private val QUOTE_POST_BY_REGEX = Regex("(?i)(?:Post\\s*by|发表者|发布者|作者)\\s+([^(\\[\\n]+?)(?:\\s*\\(|$)")
    private val QUOTE_REPLY_TO_REGEX = Regex("(?i)(?:Reply\\s+to|回复|回应)")
    private val QUOTE_AUTHOR_LABEL_REGEX = Regex("(?i)(?:Post\\s*by|发表者|发布者|作者)")
    private val QUOTE_TIMESTAMP_REGEX = Regex("\\((\\d{4}-\\d{1,2}-\\d{1,2}[^)]*)\\)")
    private val QUOTE_TRAILING_PAREN_REGEX = Regex("\\(([^)]+)\\)\\s*:?\\s*$")

    private val TD_COLSPAN_REGEX = Regex("(?i)\\bcolspan\\s*=?\\s*[\"']?(\\d+)[\"']?")
    private val TD_ROWSPAN_REGEX = Regex("(?i)\\browspan\\s*=?\\s*[\"']?(\\d+)[\"']?")
    private val TD_WIDTH_REGEX = Regex("(?i)\\bwidth\\s*=?\\s*[\"']?(\\d+)%?[\"']?")
    private val TD_BARE_WIDTH_REGEX = Regex("^(\\d+)%?$")

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "avif")
    private val BLOCK_TAGS = setOf(
        "quote", "collapse", "code", "list", "table", "align",
        "l", "r", "h", "hr", "album", "dice", "flash", "audio", "video", "lessernuke",
    )
    private val INLINE_TAGS = setOf(
        "b", "i", "u", "del", "s", "strike", "color", "size", "sup", "sub", "font",
        "url", "tid", "pid", "uid", "img", "item", "hip",
    )
    private val STYLE_WRAPPER_TAGS = setOf(
        "b", "i", "u", "del", "s", "strike", "color", "size", "sup", "sub", "font", "item", "hip",
    )
    private val INDEXED_CLOSE_TAGS = BLOCK_TAGS + STYLE_WRAPPER_TAGS
    private val ALL_KNOWN_TAGS = BLOCK_TAGS + INLINE_TAGS + setOf("tr", "td")
    private val ATTR_SPACE_TAGS = setOf(
        "td", "tr", "table", "collapse", "code", "align", "color", "size", "font",
        "url", "tid", "pid", "uid", "list", "album", "flash", "audio", "video",
    )
    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "nbsp" to " ", "emsp" to "\u2003", "ensp" to "\u2002",
        "mdash" to "\u2014", "ndash" to "\u2013", "hellip" to "\u2026",
    )
    private val VIDEO_PROVIDERS = listOf(
        "bilibili.com" to "bilibili", "b23.tv" to "bilibili",
        "youtube.com" to "youtube", "youtu.be" to "youtube",
        "youku.com" to "youku", "acfun.cn" to "acfun", "iqiyi.com" to "iqiyi",
        "qq.com" to "qq", "weibo.com" to "weibo", "douyin.com" to "douyin",
    )

    fun parse(
        rawContent: String?,
        imageBaseUrl: String = NgaImageHost.attachmentsPrefix(),
        htmlData: HtmlData? = null,
    ): PostDocument {
        if (rawContent.isNullOrBlank()) return PostDocument(blocks = emptyList())
        val imageUrls = mutableListOf<String>()
        val blocks = parseBlocks(rawContent, imageBaseUrl, htmlData, imageUrls)
        return PostDocument(blocks = blocks, imageUrls = imageUrls.distinct())
    }

    fun parseBlocks(
        rawContent: String?,
        imageBaseUrl: String = NgaImageHost.attachmentsPrefix(),
        htmlData: HtmlData? = null,
        imageCollector: MutableList<String>? = null,
    ): List<PostBlock> {
        if (rawContent.isNullOrBlank()) return emptyList()
        val preprocessed = preprocessGameAndReply(rawContent, htmlData)
        val normalized = decodeHtmlEntities(
            BR_REGEX.replace(preprocessed.replace("\r\n", "\n").replace("\r", "\n"), "\n"),
            preserveBrackets = true,
        )
        val ctx = ParserContext(
            imageBaseUrl = imageBaseUrl.ifBlank { NgaImageHost.attachmentsPrefix() },
            ngaHost = resolveNgaHost(htmlData),
            diceState = DiceState(htmlData),
            imageCollector = imageCollector,
        )
        return ctx.parseBlocksRange(normalized, 0, normalized.length, depth = 0)
    }

    private fun preprocessGameAndReply(rawContent: String, htmlData: HtmlData?): String {
        var content = rawContent
        if (content.contains("game_", ignoreCase = true) ||
            content.contains("[randomblock]", ignoreCase = true) ||
            content.contains("votedata_", ignoreCase = true)
        ) {
            content = GAME_TITLE_IMAGE_REGEX.replace(content) { m -> "[img]${m.groupValues[1]}[/img]" }
            content = GAME_STYLE_VOTEDATA_REGEX.replace(content) { m -> m.groupValues[1] }
            content = GAME_WRAPPER_TAG_REGEX.replace(content, "")
            val vote = htmlData?.vote
            if (!vote.isNullOrBlank()) {
                val voteMap = buildVoteMap(vote)
                if (voteMap["type"] == "2") {
                    for (key in voteMap.keys) {
                        if (key.isNotEmpty() && key.all(Char::isDigit)) {
                            parseVoteScore(voteMap, key)?.let { (avg, users) ->
                                content = content
                                    .replace("&#36;votedata_voteavgvalue", avg)
                                    .replace("\$votedata_voteavgvalue", avg)
                                    .replace("&#36;votedata_usernum", users.toString())
                                    .replace("\$votedata_usernum", users.toString())
                            }
                        }
                    }
                }
            }
        }
        content = NgaHtmlNormalizer.normalize(content)
        var match = STANDALONE_REPLY_REGEX.find(content)
        if (match != null) {
            val out = StringBuilder(content.length + 32)
            var appendPos = 0
            var quoteScanPos = 0
            var quoteBalance = 0
            while (match != null) {
                val matchStart = match.range.first
                val matchEnd = match.range.last + 1
                while (quoteScanPos < matchStart) {
                    if (content[quoteScanPos] == '[') {
                        if (quoteScanPos + 7 <= matchStart &&
                            content.regionMatches(quoteScanPos, "[quote]", 0, 7, ignoreCase = true)
                        ) {
                            quoteBalance++
                            quoteScanPos += 7
                            continue
                        }
                        if (quoteScanPos + 8 <= matchStart &&
                            content.regionMatches(quoteScanPos, "[/quote]", 0, 8, ignoreCase = true)
                        ) {
                            quoteBalance--
                            quoteScanPos += 8
                            continue
                        }
                    }
                    quoteScanPos++
                }
                out.append(content, appendPos, matchStart)
                if (quoteBalance > 0) {
                    out.append(content, matchStart, matchEnd)
                } else {
                    out.append("[quote]").append(content, matchStart, matchEnd).append("[/quote]")
                }
                appendPos = matchEnd
                match = match.next()
            }
            out.append(content, appendPos, content.length)
            content = out.toString()
        }
        return content
    }

    fun buildFromHtmlData(
        rawContent: String?,
        htmlData: HtmlData?,
        fromClient: String? = null,
    ): PostDocument {
        if (htmlData?.isInBackList == true) {
            return PostDocument(
                blocks = listOf(PostBlock.Paragraph(listOf(PostInline.Styled(InlineStyle(bold = true, color = "#D00000"), listOf(PostInline.Text("[屏蔽]")))))),
            )
        }
        val content = rawContent ?: htmlData?.rawData
        val imageBaseUrl = htmlData?.attachmentsPrefix?.takeIf { it.isNotBlank() } ?: NgaImageHost.attachmentsPrefix()
        val imageUrls = mutableListOf<String>()
        val blocks = mutableListOf<PostBlock>()
        htmlData?.subject?.trim()?.takeIf { it.isNotEmpty() }?.let { subjectText ->
            blocks.add(PostBlock.Heading(listOf(PostInline.Text(decodeHtmlEntities(subjectText)))))
        }
        val bodyBlocks = parseBlocks(content, imageBaseUrl, htmlData, imageUrls)
        blocks.addAll(bodyBlocks)
        if (bodyBlocks.isEmpty()) {
            val alertText = htmlData?.alertInfo?.trim()?.takeIf { it.isNotEmpty() }
            if (alertText != null) {
                blocks.addAll(parseBlocks(alertText, imageBaseUrl, htmlData, imageUrls))
            } else if (htmlData?.vote.isNullOrBlank() && htmlData?.attachmentList.isNullOrEmpty()) {
                blocks.add(PostBlock.Paragraph(listOf(PostInline.Styled(InlineStyle(bold = true, color = "#D00000"), listOf(PostInline.Text("[隐藏]"))))))
            }
        }
        if (htmlData != null && !htmlData.vote.isNullOrBlank()) {
            parseVote(htmlData)?.let(blocks::add)
        }
        val attachments = htmlData?.attachmentList.orEmpty().mapNotNull { buildAttachmentItem(it, imageBaseUrl) }
        attachments.filter { it.isImage }.forEach { imageUrls.add(it.fullUrl) }
        val comments = htmlData?.commentList.orEmpty().map { buildCommentItem(it, imageBaseUrl, htmlData, imageUrls) }
        val signature = htmlData?.signature?.takeIf { it.isNotBlank() }
            ?.let { parseBlocks(it, imageBaseUrl, htmlData) }.orEmpty()
        return PostDocument(
            blocks = blocks,
            attachments = attachments,
            comments = comments,
            signature = signature,
            clientTail = fromClient?.takeIf { it.isNotBlank() },
            imageUrls = imageUrls.distinct(),
        )
    }

    fun decodeHtmlEntities(
        text: String,
        preserveBrackets: Boolean = false,
        namedEntityLookup: (String) -> String? = { NAMED_ENTITIES[it.lowercase()] },
    ): String {
        if ('&' !in text) return text
        var match: MatchResult? = HTML_ENTITY_REGEX.find(text) ?: return text
        val out = StringBuilder(text.length)
        var cursor = 0
        while (match != null) {
            out.append(text, cursor, match.range.first)
            val doubleNumeric = match.groupValues[1]
            val isDouble = doubleNumeric.isNotEmpty()
            val entity = if (isDouble) doubleNumeric else match.groupValues[2]
            val codePoint = parseNumericCodePoint(entity)
            val next = match.next()
            if (codePoint != null &&
                codePoint in Character.MIN_HIGH_SURROGATE.code..Character.MAX_HIGH_SURROGATE.code &&
                next != null &&
                next.range.first == match.range.last + 1 &&
                next.groupValues[1].isNotEmpty() == isDouble
            ) {
                val nextEntity = if (isDouble) next.groupValues[1] else next.groupValues[2]
                val low = parseNumericCodePoint(nextEntity)
                if (low != null && low in Character.MIN_LOW_SURROGATE.code..Character.MAX_LOW_SURROGATE.code) {
                    out.append(codePoint.toChar()).append(low.toChar())
                    cursor = next.range.last + 1
                    match = next.next()
                    continue
                }
            }
            val replacement = if (isDouble) {
                decodeCodePoint(codePoint, ngaDoubleEncoded = true) ?: "&$doubleNumeric;"
            } else {
                val decoded = namedEntityLookup(entity) ?: decodeCodePoint(codePoint, ngaDoubleEncoded = false)
                when {
                    decoded == null -> match.value
                    preserveBrackets && (decoded == "[" || decoded == "]") -> match.value
                    else -> decoded
                }
            }
            out.append(replacement)
            cursor = match.range.last + 1
            match = next
        }
        if (cursor < text.length) out.append(text, cursor, text.length)
        return out.toString()
    }

    private fun parseNumericCodePoint(entity: String): Int? = when {
        entity.startsWith("#x", ignoreCase = true) -> entity.substring(2).toIntOrNull(16)
        entity.startsWith("#") -> entity.substring(1).toIntOrNull(10)
        else -> null
    }

    /**
     * Decodes a parsed numeric code point into its Unicode string while rejecting lone surrogates.
     * When [ngaDoubleEncoded] is true (NGA GBK backend turns non-GBK characters submitted as
     * `&#...;` into `&amp;#...;`), mirrors NGA web's `js_bbscode_core.js` range by excluding ASCII
     * (`<= 127`) and GBK CJK (`19968..40869`).
     */
    private fun decodeCodePoint(codePoint: Int?, ngaDoubleEncoded: Boolean): String? {
        if (codePoint == null ||
            !Character.isValidCodePoint(codePoint) ||
            codePoint in Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code
        ) return null
        if (ngaDoubleEncoded && (codePoint <= 127 || codePoint in 19968..40869)) return null
        return String(Character.toChars(codePoint))
    }

    private fun decodeBracketEntities(text: String): String {
        if ('&' !in text) return text
        return BRACKET_ENTITY_REGEX.replace(text) { match ->
            when (match.groupValues[1].lowercase()) {
                "#91", "#x5b" -> "["
                "#93", "#x5d" -> "]"
                else -> match.value
            }
        }
    }

    private fun hasHttpScheme(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private fun normalizeLinkUrl(rawUrl: String, ngaHost: String): String = when {
        rawUrl.startsWith("//") -> "https:$rawUrl"
        rawUrl.startsWith("/") -> "$ngaHost$rawUrl"
        else -> rawUrl
    }

    private fun resolveNgaHost(htmlData: HtmlData?): String {
        val host = htmlData?.getNGAHost()?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_NGA_HOST
        return (if (hasHttpScheme(host)) host else "https://$host").trimEnd('/')
    }

    private fun resolveMediaUrl(rawUrl: String, imageBaseUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val prefix = imageBaseUrl.trimEnd('/')
        val resolved = when {
            hasHttpScheme(trimmed) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("./") -> "$prefix/${trimmed.substring(2)}"
            trimmed.startsWith("/") -> "$prefix$trimmed"
            else -> "$prefix/$trimmed"
        }
        return NgaImageHost.normalizeLegacyHosts(resolved, prefix) ?: resolved
    }

    private fun resolveImagePair(rawUrl: String, imageBaseUrl: String): Pair<String, String> {
        val resolved = resolveMediaUrl(rawUrl, imageBaseUrl)
        val fullUrl = THUMB_SUFFIX_REGEX.replace(resolved, "$1.$2")
        val displayUrl = if (resolved.contains(".gif.", ignoreCase = true)) fullUrl else resolved
        return displayUrl to fullUrl
    }

    private fun buildAttachmentItem(att: AttachmentData, imageBaseUrl: String): AttachmentItem? {
        val rawAttachUrl = att.attachUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val (resolvedDisplay, fullUrl) = resolveImagePair(rawAttachUrl, imageBaseUrl)
        val thumbVal = att.thumb?.trim()
        val name = fullUrl.substringBefore('?').substringBefore('#').substringAfterLast('/').ifBlank { rawAttachUrl }
        val ext = name.substringAfterLast('.', "").lowercase()
        val isImage = ext in IMAGE_EXTENSIONS ||
            (!thumbVal.isNullOrEmpty() && thumbVal != "0" && !thumbVal.equals("false", ignoreCase = true))
        val displayUrl = when {
            !thumbVal.isNullOrEmpty() &&
                (hasHttpScheme(thumbVal) || thumbVal.startsWith("./") || thumbVal.startsWith("/")) ->
                resolveMediaUrl(thumbVal, imageBaseUrl)
            thumbVal == "1" && isImage && ext != "gif" && !THUMB_SUFFIX_REGEX.containsMatchIn(resolvedDisplay) ->
                "$fullUrl.thumb.jpg"
            else -> resolvedDisplay
        }
        return AttachmentItem(name = name, url = displayUrl, fullUrl = fullUrl, isImage = isImage)
    }

    private fun buildCommentItem(
        comment: CommentData,
        imageBaseUrl: String,
        htmlData: HtmlData?,
        imageCollector: MutableList<String>? = null,
    ): CommentItem {
        val cleanedContent = COMMENT_LEADING_REPLY_REGEX.replaceFirst(comment.content.orEmpty(), "")
        return CommentItem(
            author = comment.author.orEmpty(),
            authorId = comment.authorId.orEmpty(),
            avatarUrl = comment.avatarUrl?.trim()?.takeIf { it.isNotEmpty() },
            postTime = comment.postTime.orEmpty(),
            blocks = parseBlocks(cleanedContent, imageBaseUrl, htmlData, imageCollector),
        )
    }

    private fun buildVoteMap(rawVote: String): Map<String, String> {
        val parts = rawVote.split('~')
        return buildMap {
            var i = 0
            while (i + 1 < parts.size) {
                put(parts[i], parts[i + 1])
                i += 2
            }
        }
    }

    private fun parseVoteScore(voteMap: Map<String, String>, voteId: String): Pair<String, Int>? {
        val parts = voteMap["_$voteId"]?.split(',') ?: return null
        val voters = parts.getOrNull(0)?.trim()?.toFloatOrNull() ?: return null
        val scoreSum = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: return null
        val max = voteMap["max"]?.trim()?.toFloatOrNull() ?: return null
        val total = voters * max
        if (total == 0f) return null
        return ((scoreSum * 1000f / total).roundToInt() / 100f).toString() to voters.toInt()
    }

    private fun parseVote(htmlData: HtmlData): PostBlock.Vote? {
        val rawVote = htmlData.vote?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = rawVote.split('~')
        val voteMap = buildMap {
            var i = 0
            while (i + 1 < parts.size) {
                put(parts[i], parts[i + 1])
                i += 2
            }
        }
        if (voteMap.isEmpty()) {
            return PostBlock.Vote(htmlData.pid ?: htmlData.tid ?: "", null, emptyList(), false, 0, rawVote)
        }

        val voteType = voteMap["type"]
        val numericKeys = voteMap.keys
            .filter { it.isNotEmpty() && it.all(Char::isDigit) }
            .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }

        val options = mutableListOf<VoteOption>()
        var totalVotes = 0
        for (key in numericKeys) {
            val rawLabel = voteMap[key].orEmpty()
            when (voteType) {
                null, "1" -> {
                    val count = voteMap["_$key"]?.substringBefore(',')?.trim()?.toIntOrNull() ?: 0
                    totalVotes += count
                    options.add(VoteOption(key, decodeHtmlEntities(rawLabel), count))
                }
                "2" -> {
                    val parsed = parseVoteScore(voteMap, key)
                    val scoreText = parsed?.first ?: rawLabel
                    val voters = parsed?.second ?: 0
                    totalVotes += voters
                    val label = if (rawLabel.isNotBlank()) "${decodeHtmlEntities(rawLabel)} ($scoreText)" else scoreText
                    options.add(VoteOption(key, label, voters))
                }
                "3" -> options.add(VoteOption(key, decodeHtmlEntities(rawLabel), 0))
            }
        }
        val maxSelect = voteMap["max_select"]?.toIntOrNull() ?: 1
        val voteId = voteMap["id"] ?: htmlData.pid ?: htmlData.tid ?: ""
        val title = (voteMap["title"] ?: voteMap["subject"])?.let(::decodeHtmlEntities)?.takeIf { it.isNotBlank() }
        return PostBlock.Vote(voteId, title, options, maxSelect > 1, totalVotes, rawVote)
    }

    private data class TagToken(
        val nameLower: String,
        val attr: String?,
        val isClosing: Boolean,
        val endPos: Int,
        val rawTag: String,
    )

    private class DiceState(htmlData: HtmlData?) {
        private val baseSeed = ((htmlData?.uid?.toIntOrNull() ?: 0) +
            (htmlData?.tid?.toIntOrNull() ?: 0) +
            (htmlData?.pid?.toIntOrNull() ?: 0)).toDouble()
        private var rndSeed = if (baseSeed == 0.0) 2110032.0 else baseSeed

        fun nextRandom(): Double {
            rndSeed = (rndSeed * 9301.0 + 49297.0) % 233280.0
            return rndSeed / 233280.0
        }
    }

    private class TagIndex(
        private val closeMatches: HashMap<Int, Long>,
        private val blockTagStarts: IntArray,
        private val blockTagEnds: IntArray,
    ) {
        fun findCloseTag(bodyStart: Int, end: Int): Pair<Int, Int>? {
            val packed = closeMatches[bodyStart] ?: return null
            val closeEnd = packed.toInt()
            if (closeEnd > end) return null
            return (packed ushr 32).toInt() to closeEnd
        }

        fun containsBlockTag(start: Int, end: Int): Boolean {
            if (blockTagStarts.isEmpty()) return false
            var lo = 0
            var hi = blockTagStarts.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (blockTagStarts[mid] < start) lo = mid + 1 else hi = mid
            }
            return lo < blockTagStarts.size && blockTagEnds[lo] <= end
        }
    }

    private class ParserContext(
        private val imageBaseUrl: String,
        private val ngaHost: String,
        private val diceState: DiceState,
        private val imageCollector: MutableList<String>?,
    ) {
        private val tagIndexCache = IdentityHashMap<String, TagIndex>()

        private fun getTagIndex(input: String): TagIndex =
            tagIndexCache.getOrPut(input) { buildTagIndex(input) }

        private fun buildTagIndex(input: String): TagIndex {
            val len = input.length
            val stacks = HashMap<String, ArrayDeque<Int>>()
            val closeMatches = HashMap<Int, Long>()
            val blockStarts = mutableListOf<Int>()
            val blockEnds = mutableListOf<Int>()
            var pos = 0
            while (pos < len) {
                val bracket = input.indexOf('[', pos)
                if (bracket < 0) break
                val tag = parseTagAt(input, bracket, len)
                if (tag != null) {
                    val name = tag.nameLower
                    if (!tag.isClosing && name in BLOCK_TAGS) {
                        blockStarts.add(bracket)
                        blockEnds.add(tag.endPos)
                    }
                    if (name in INDEXED_CLOSE_TAGS) {
                        if (tag.isClosing) {
                            val stack = stacks[name]
                            if (stack != null && stack.isNotEmpty()) {
                                val openBodyStart = stack.removeLast()
                                closeMatches[openBodyStart] =
                                    (bracket.toLong() shl 32) or (tag.endPos.toLong() and 0xFFFFFFFFL)
                            }
                        } else {
                            stacks.getOrPut(name) { ArrayDeque() }.addLast(tag.endPos)
                        }
                    }
                    pos = tag.endPos
                } else {
                    pos = bracket + 1
                }
            }
            return TagIndex(closeMatches, blockStarts.toIntArray(), blockEnds.toIntArray())
        }

        fun parseBlocksRange(input: String, start: Int, end: Int, depth: Int): List<PostBlock> {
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
                if (pos == start || input[pos - 1] == '\n') {
                    val lineEnd = findLineEnd(input, pos, end)
                    val line = input.substring(pos, lineEnd)
                    if (DIVIDER_LINE_REGEX.matches(line)) {
                        flushInlineBuffer(inlineBuffer, blocks)
                        blocks.add(PostBlock.Divider)
                        pos = if (lineEnd < end && input[lineEnd] == '\n') lineEnd + 1 else lineEnd
                        continue
                    }
                    val headingRaw = HEADING_LINE_REGEX.matchEntire(line)?.groupValues?.get(1)?.trim()
                    if (!headingRaw.isNullOrEmpty() && headingRaw.any { it != '=' }) {
                        flushInlineBuffer(inlineBuffer, blocks)
                        val titleInlines = parseInlinesRange(headingRaw, 0, headingRaw.length, depth + 1, emptySet()).first
                        blocks.add(PostBlock.Heading(coalesceInlines(titleInlines)))
                        pos = if (lineEnd < end && input[lineEnd] == '\n') lineEnd + 1 else lineEnd
                        continue
                    }
                }

                if (input[pos] == '[') {
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null && !tag.isClosing && tag.nameLower in BLOCK_TAGS) {
                        flushInlineBuffer(inlineBuffer, blocks)
                        pos = parseBlockTag(input, tag, end, depth, blocks)
                        if (pos < end && input[pos] == '\n') pos++
                        continue
                    }
                    if (tag != null && !tag.isClosing && tag.nameLower in STYLE_WRAPPER_TAGS) {
                        val closed = findMatchingCloseTagOrNull(input, tag.endPos, end, tag.nameLower)
                        if (closed != null && containsBlockTag(input, tag.endPos, closed.first)) {
                            flushInlineBuffer(inlineBuffer, blocks)
                            val innerBlocks = parseBlocksRange(input, tag.endPos, closed.first, depth + 1)
                            val style = styleForTag(tag)
                            blocks.addAll(if (style != null) applyStyleToBlocks(innerBlocks, style) else innerBlocks)
                            pos = closed.second
                            if (pos < end && input[pos] == '\n') pos++
                            continue
                        }
                    }
                }

                pos = stepInlineToken(input, pos, start, end, depth, emptySet(), inlineBuffer)
                if (pos == iterStart) pos++
            }

            flushInlineBuffer(inlineBuffer, blocks)
            return blocks
        }

        private fun parseInlinesRange(
            input: String,
            start: Int,
            end: Int,
            depth: Int,
            stopTags: Set<String>,
        ): Pair<List<PostInline>, Int> {
            if (start >= end) return emptyList<PostInline>() to start
            if (depth >= MAX_DEPTH) return listOf(PostInline.Text(input.substring(start, end))) to end

            val result = mutableListOf<PostInline>()
            var pos = start
            while (pos < end) {
                val iterStart = pos
                val next = stepInlineToken(input, pos, start, end, depth, stopTags, result)
                if (next < 0) return coalesceInlines(result) to pos
                pos = if (next == iterStart) pos + 1 else next
            }
            return coalesceInlines(result) to pos
        }

        /** Advances one inline token; returns -1 if a closing tag in [stopTags] is encountered without consuming it. */
        private fun stepInlineToken(
            input: String,
            pos: Int,
            start: Int,
            end: Int,
            depth: Int,
            stopTags: Set<String>,
            out: MutableList<PostInline>,
        ): Int {
            val ch = input[pos]
            if (ch == '\n') {
                out.add(PostInline.LineBreak)
                return pos + 1
            }
            if (ch == '[') {
                tryMatchEmoticon(input, pos, end)?.let { (node, next) -> out.add(node); return next }
                tryMatchAtUser(input, pos, end)?.let { (node, next) -> out.add(node); return next }
                val tag = parseTagAt(input, pos, end)
                if (tag != null) {
                    if (tag.isClosing) {
                        if (tag.nameLower in stopTags) return -1
                        if (tag.nameLower !in ALL_KNOWN_TAGS) appendText(out, tag.rawTag)
                        return tag.endPos
                    }
                    if (stopTags.isNotEmpty() && tag.nameLower in BLOCK_TAGS) return -1
                    if (tag.nameLower in INLINE_TAGS) {
                        val (node, nextPos) = parseInlineTag(input, tag, end, depth, stopTags)
                        if (node != null) out.add(node)
                        return nextPos
                    }
                }
                appendText(out, "[")
                return pos + 1
            }
            if ((ch == 'h' || ch == 'H') && isUrlBoundary(input, pos, start)) {
                tryMatchBareUrl(input, pos, end)?.let { (node, next) -> out.add(node); return next }
            }
            val textEnd = scanPlainTextEnd(input, pos, end)
            appendText(out, input.substring(pos, textEnd))
            return textEnd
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
            val attr = openTag.attr?.trim()?.takeIf { it.isNotEmpty() }

            return when {
                name == "hr" -> {
                    out.add(PostBlock.Divider)
                    val nextTag = parseTagAt(input, bodyStart, end)
                    if (nextTag != null && nextTag.isClosing && nextTag.nameLower == "hr") nextTag.endPos else bodyStart
                }
                name == "code" -> {
                    val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "code")
                    out.add(PostBlock.CodeBlock(attr?.let(::decodeBracketEntities), decodeBracketEntities(trimSingleEdgeNewlines(input.substring(bodyStart, bodyEnd)))))
                    afterClose
                }
                name == "dice" -> {
                    val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "dice")
                    out.add(evaluateDice(input.substring(bodyStart, bodyEnd).trim()))
                    afterClose
                }
                name == "audio" || (name == "flash" && openTag.attr.equals("audio", ignoreCase = true)) -> {
                    val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, name)
                    var resolvedUrl = resolveMediaUrl(input.substring(bodyStart, bodyEnd).trim(), imageBaseUrl)
                    if (name == "flash" && '?' in resolvedUrl && !resolvedUrl.contains("filename=", ignoreCase = true)) {
                        resolvedUrl = "$resolvedUrl&filename=nga_audio.mp3"
                    }
                    out.add(PostBlock.Audio(resolvedUrl, if (name == "audio") attr?.let(::decodeBracketEntities) else null))
                    afterClose
                }
                name == "video" || name == "flash" -> {
                    val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, name)
                    val resolvedUrl = resolveMediaUrl(input.substring(bodyStart, bodyEnd).trim(), imageBaseUrl)
                    out.add(PostBlock.VideoLink(resolvedUrl, if (name == "video") attr?.let(::decodeBracketEntities) else null, detectVideoProvider(resolvedUrl)))
                    afterClose
                }
                name == "album" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "album")
                    out.add(PostBlock.Album(attr?.let(::decodeBracketEntities), parseAlbumImages(input.substring(bodyStart, bodyEnd))))
                    afterClose
                }
                name == "h" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "h")
                    val inlines = parseInlinesRange(input, bodyStart, bodyEnd, depth + 1, emptySet()).first
                    out.add(PostBlock.Heading(coalesceInlines(inlines)))
                    afterClose
                }
                name == "align" || name == "l" || name == "r" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, name)
                    val mode = when (name) {
                        "l" -> TextAlignMode.Left
                        "r" -> TextAlignMode.Right
                        else -> when (attr?.lowercase()) {
                            "center" -> TextAlignMode.Center
                            "right" -> TextAlignMode.Right
                            else -> TextAlignMode.Left
                        }
                    }
                    out.add(PostBlock.Align(mode, parseBlocksRange(input, bodyStart, bodyEnd, depth + 1)))
                    afterClose
                }
                name == "collapse" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "collapse")
                    out.add(PostBlock.Collapse(attr?.let(::decodeBracketEntities), parseBlocksRange(input, bodyStart, bodyEnd, depth + 1)))
                    afterClose
                }
                name == "quote" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "quote")
                    val (header, remaining) = extractQuoteHeader(input.substring(bodyStart, bodyEnd))
                    out.add(PostBlock.Quote(header, parseBlocksRange(remaining, 0, remaining.length, depth + 1)))
                    afterClose
                }
                name == "list" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "list")
                    out.add(PostBlock.ListBlock(attr != null, parseListItems(input, bodyStart, bodyEnd, depth + 1)))
                    afterClose
                }
                name == "table" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "table")
                    out.add(PostBlock.Table(parseTableRows(input, bodyStart, bodyEnd, depth + 1)))
                    afterClose
                }
                name == "lessernuke" -> {
                    val (bodyEnd, afterClose) = findMatchingCloseTag(input, bodyStart, end, "lessernuke")
                    out.add(
                        PostBlock.Notice(
                            title = "用户因此贴被暂时禁言，此效果不会累加",
                            children = parseBlocksRange(input, bodyStart, bodyEnd, depth + 1),
                        ),
                    )
                    afterClose
                }
                else -> bodyStart
            }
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
                val emoticonPath = EmoticonUtils.getPathByURI(rawUrl)
                if (!emoticonPath.isNullOrBlank()) {
                    return PostInline.Emoticon(rawUrl, emoticonPath, emoticonPath.substringBefore('/')) to afterClose
                }
                val (displayUrl, fullUrl) = resolveImagePair(rawUrl, imageBaseUrl)
                imageCollector?.add(fullUrl)
                return PostInline.InlineImage(displayUrl, fullUrl) to afterClose
            }

            if (name == "url" && openTag.attr.isNullOrBlank()) {
                val (bodyEnd, afterClose) = findLiteralCloseTag(input, bodyStart, end, "url")
                val rawUrl = input.substring(bodyStart, bodyEnd).trim()
                if (rawUrl.isEmpty()) return null to afterClose
                val url = normalizeLinkUrl(rawUrl, ngaHost)
                return PostInline.Link(url, listOf(PostInline.Text(url)), classifyUrl(url)) to afterClose
            }

            val (children, stopPos) = parseInlinesRange(input, bodyStart, end, depth + 1, parentStopTags + name)
            var nextPos = stopPos
            if (nextPos < end) {
                val closeTag = parseTagAt(input, nextPos, end)
                if (closeTag != null && closeTag.isClosing && closeTag.nameLower == name) nextPos = closeTag.endPos
            }

            val attr = openTag.attr?.trim()
            val node: PostInline? = when (name) {
                "b", "item" -> PostInline.Styled(InlineStyle(bold = true), children)
                "hip" -> PostInline.Styled(InlineStyle(), children)
                "i" -> PostInline.Styled(InlineStyle(italic = true), children)
                "u" -> PostInline.Styled(InlineStyle(underline = true), children)
                "del" -> PostInline.Styled(InlineStyle(deleted = true), children)
                "s", "strike" -> PostInline.Styled(InlineStyle(strike = true), children)
                "sup" -> PostInline.Styled(InlineStyle(superscript = true), children)
                "sub" -> PostInline.Styled(InlineStyle(subscript = true), children)
                "color" -> PostInline.Styled(InlineStyle(color = attr?.takeIf { it.isNotEmpty() }), children)
                "size" -> PostInline.Styled(InlineStyle(sizePercent = parseSizePercent(attr)), children)
                "font" -> PostInline.Styled(InlineStyle(font = attr?.takeIf { it.isNotEmpty() }), children)
                "url" -> {
                    val href = normalizeLinkUrl(attr.orEmpty(), ngaHost)
                    PostInline.Link(href, children.ifEmpty { listOf(PostInline.Text(href)) }, classifyUrl(href))
                }
                "tid" -> {
                    val tid = attr?.substringBefore(',').orEmpty()
                    PostInline.Link("$ngaHost/read.php?tid=$tid", children.ifEmpty { listOf(PostInline.Text("tid:$tid")) }, LinkKind.Topic)
                }
                "pid" -> {
                    val parts = attr.orEmpty().split(',')
                    val pid = parts.getOrNull(0)?.trim().orEmpty()
                    val tid = parts.getOrNull(1)?.trim().orEmpty()
                    val url = if (tid.isNotEmpty()) "$ngaHost/read.php?pid=$pid&tid=$tid" else "$ngaHost/read.php?pid=$pid"
                    PostInline.Link(url, children.ifEmpty { listOf(PostInline.Text("pid:$pid")) }, LinkKind.Post)
                }
                "uid" -> {
                    val uid = attr.orEmpty()
                    if (uid.isEmpty() || uid == "0" || uid.startsWith("-")) {
                        when (children.size) {
                            0 -> null
                            1 -> children[0]
                            else -> PostInline.Styled(InlineStyle(), children)
                        }
                    } else {
                        PostInline.Link("$ngaHost/nuke.php?func=ucp&uid=$uid", children.ifEmpty { listOf(PostInline.Text("uid:$uid")) }, LinkKind.User)
                    }
                }
                else -> null
            }
            return node to nextPos
        }

        private fun extractQuoteHeader(rawBody: String): Pair<QuoteHeader?, String> {
            val trimmedStart = rawBody.trimStart('\n', ' ', '\t')
            if (trimmedStart.isEmpty()) return null to rawBody

            val leadingTarget = QUOTE_LEADING_TARGET_REGEX.matchAt(trimmedStart, 0)
            val boldStart = leadingTarget?.range?.last?.plus(1) ?: 0
            if (trimmedStart.regionMatches(boldStart, "[b]", 0, 3, ignoreCase = true)) {
                val closeIdx = trimmedStart.indexOf("[/b]", startIndex = boldStart + 3, ignoreCase = true)
                if (closeIdx > boldStart + 3) {
                    val candidate = buildString {
                        if (leadingTarget != null) append(leadingTarget.value)
                        append(trimmedStart, boldStart + 3, closeIdx)
                    }
                    parseQuoteHeaderCandidate(candidate)?.let { header ->
                        return header to trimmedStart.substring(closeIdx + 4).trimStart('\n', '\r')
                    }
                }
            }

            val newlineIdx = trimmedStart.indexOf('\n')
            val firstLine = if (newlineIdx >= 0) trimmedStart.substring(0, newlineIdx) else trimmedStart
            parseQuoteHeaderCandidate(firstLine)?.let { header ->
                val rest = if (newlineIdx >= 0) trimmedStart.substring(newlineIdx + 1).trimStart('\n') else ""
                return header to rest
            }
            return null to rawBody
        }

        private fun parseQuoteHeaderCandidate(candidate: String): QuoteHeader? {
            val hasReplyTo = QUOTE_REPLY_TO_REGEX.containsMatchIn(candidate)
            val hasPostBy = QUOTE_AUTHOR_LABEL_REGEX.containsMatchIn(candidate)
            val pidMatch = QUOTE_PID_REGEX.find(candidate)
            val tidMatch = QUOTE_TID_REGEX.find(candidate)
            val uidMatch = QUOTE_UID_REGEX.find(candidate)
            val tsMatch = QUOTE_TIMESTAMP_REGEX.find(candidate) ?: QUOTE_TRAILING_PAREN_REGEX.find(candidate)

            val looksLikeHeader = (hasReplyTo && (pidMatch != null || tidMatch != null || hasPostBy)) ||
                (hasPostBy && (uidMatch != null || tsMatch != null)) ||
                (pidMatch != null && uidMatch != null)
            if (!looksLikeHeader) return null

            val pid = pidMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val tid = pidMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
                ?: tidMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val uid = uidMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val strippedCandidate = STRIP_BBCODE_REGEX.replace(candidate, "")
            val author = uidMatch?.groupValues?.getOrNull(2)?.trim()?.let(::decodeBracketEntities)?.takeIf { it.isNotEmpty() }
                ?: QUOTE_POST_BY_REGEX.find(strippedCandidate)?.groupValues?.getOrNull(1)
                    ?.let { decodeBracketEntities(it.trim()) }?.takeIf { it.isNotEmpty() }
            val timestamp = tsMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val rawSummary = decodeBracketEntities(strippedCandidate.replace(WHITESPACE_REGEX, " ").trim()).takeIf { it.isNotEmpty() }
            return QuoteHeader(author, uid, pid, tid, timestamp, rawSummary)
        }

        private fun parseListItems(input: String, start: Int, end: Int, depth: Int): List<List<PostBlock>> {
            val itemRanges = mutableListOf<Pair<Int, Int>>()
            var pos = start
            var nestedDepth = 0
            var currentItemStart: Int? = null

            while (pos < end) {
                if (input[pos] == '[') {
                    if (nestedDepth == 0 && pos + 2 < end && input[pos + 1] == '*' && input[pos + 2] == ']') {
                        currentItemStart?.let { itemRanges.add(it to pos) }
                        pos += 3
                        currentItemStart = pos
                        continue
                    }
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null && tag.nameLower == "list") {
                        nestedDepth = if (tag.isClosing) (nestedDepth - 1).coerceAtLeast(0) else nestedDepth + 1
                        pos = tag.endPos
                        continue
                    }
                }
                pos++
            }
            if (currentItemStart != null) itemRanges.add(currentItemStart to end)
            else if (input.substring(start, end).isNotBlank()) itemRanges.add(start to end)

            return itemRanges.map { (s, e) ->
                val trimmed = input.substring(s, e).trim()
                parseBlocksRange(trimmed, 0, trimmed.length, depth)
            }
        }

        private fun forEachTopLevelTableChild(
            input: String,
            start: Int,
            end: Int,
            childTag: String,
            onChild: (openTag: TagToken, bodyEnd: Int) -> Unit,
        ) {
            var pos = start
            var nestedTableDepth = 0
            while (pos < end) {
                if (input[pos] == '[') {
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        if (tag.nameLower == "table") {
                            nestedTableDepth = if (tag.isClosing) (nestedTableDepth - 1).coerceAtLeast(0) else nestedTableDepth + 1
                            pos = tag.endPos
                            continue
                        }
                        if (tag.nameLower == childTag && !tag.isClosing && nestedTableDepth == 0) {
                            val (bodyEnd, afterChild) = findTableChildEnd(input, tag.endPos, end, childTag)
                            onChild(tag, bodyEnd)
                            pos = afterChild
                            continue
                        }
                    }
                }
                pos++
            }
        }

        private fun parseTableRows(input: String, start: Int, end: Int, depth: Int): List<TableRow> {
            val rows = mutableListOf<TableRow>()
            forEachTopLevelTableChild(input, start, end, "tr") { tag, rowEnd ->
                rows.add(TableRow(parseTableCells(input, tag.endPos, rowEnd, depth)))
            }
            if (rows.isEmpty()) {
                val orphanCells = parseTableCells(input, start, end, depth)
                if (orphanCells.isNotEmpty()) rows.add(TableRow(orphanCells))
            }
            return rows
        }

        private fun parseTableCells(input: String, start: Int, end: Int, depth: Int): List<TableCell> {
            val cells = mutableListOf<TableCell>()
            forEachTopLevelTableChild(input, start, end, "td") { tag, cellEnd ->
                val (colSpan, rowSpan, widthPercent) = parseTdAttributes(tag.attr)
                cells.add(TableCell(parseBlocksRange(input, tag.endPos, cellEnd, depth), colSpan, rowSpan, widthPercent))
            }
            return cells
        }

        private fun findTableChildEnd(input: String, bodyStart: Int, end: Int, tagName: String): Pair<Int, Int> {
            var pos = bodyStart
            var nestedTableDepth = 0
            while (pos < end) {
                if (input[pos] == '[') {
                    val tag = parseTagAt(input, pos, end)
                    if (tag != null) {
                        if (tag.nameLower == "table") {
                            nestedTableDepth = if (tag.isClosing) (nestedTableDepth - 1).coerceAtLeast(0) else nestedTableDepth + 1
                            pos = tag.endPos
                            continue
                        }
                        if (nestedTableDepth == 0 && tag.nameLower == tagName) {
                            return if (tag.isClosing) pos to tag.endPos else pos to pos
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
            val width = TD_WIDTH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: TD_BARE_WIDTH_REGEX.matchEntire(trimmed.split(WHITESPACE_REGEX).firstOrNull().orEmpty())
                    ?.groupValues?.getOrNull(1)?.toIntOrNull()
            return Triple(colSpan, rowSpan, width)
        }

        private fun parseAlbumImages(body: String): List<PostBlock.ImageBlock> = buildList {
            for (rawLine in body.split('\n')) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                val imgMatches = IMG_TAG_REGEX.findAll(line).toList()
                if (imgMatches.isNotEmpty()) {
                    val caption = IMG_TAG_REGEX.replace(line, "").trim().takeIf { it.isNotEmpty() }
                    for (match in imgMatches) {
                        val urlRaw = match.groupValues[1].trim()
                        if (urlRaw.isNotEmpty()) {
                            val (displayUrl, fullUrl) = resolveImagePair(urlRaw, imageBaseUrl)
                            imageCollector?.add(fullUrl)
                            add(PostBlock.ImageBlock(displayUrl, fullUrl, caption))
                        }
                    }
                } else if (line.startsWith("./") || line.startsWith("/mon_") || hasHttpScheme(line)) {
                    val (displayUrl, fullUrl) = resolveImagePair(line, imageBaseUrl)
                    imageCollector?.add(fullUrl)
                    add(PostBlock.ImageBlock(displayUrl, fullUrl))
                }
            }
        }

        private fun evaluateDice(expression: String): PostBlock.Dice {
            val rolls = mutableListOf<Int>()
            val rawParts = mutableListOf<String>()
            var total = 0
            var outOfLimit = false

            for (segment in expression.split('+').filter { it.isNotBlank() }) {
                val trimmed = segment.trim()
                val dIdx = trimmed.indexOfFirst { it == 'd' || it == 'D' }
                if (dIdx >= 0) {
                    val countPart = trimmed.substring(0, dIdx).trim()
                    val num = if (countPart.isEmpty()) 1 else countPart.toIntOrNull() ?: 1
                    val sides = trimmed.substring(dIdx + 1).trim().toIntOrNull() ?: 0
                    if (num !in 1..10 || sides !in 1..100000) {
                        outOfLimit = true
                        rawParts.add("OUT OF LIMIT")
                    } else {
                        repeat(num) {
                            val value = (floor(diceState.nextRandom() * sides) + 1.0).toInt().coerceIn(1, sides)
                            rolls.add(value)
                            if (!outOfLimit) total += value
                            rawParts.add("d$sides($value)")
                        }
                    }
                } else {
                    val modifier = trimmed.toIntOrNull() ?: 0
                    if (!outOfLimit) total += modifier
                    rawParts.add(modifier.toString())
                }
            }
            if (outOfLimit) total = -1
            return PostBlock.Dice(expression, rolls, total, "ROLL:$expression=${rawParts.joinToString("+")}=$total")
        }

        private fun flushInlineBuffer(inlineBuffer: MutableList<PostInline>, blocks: MutableList<PostBlock>) {
            if (inlineBuffer.isEmpty()) return
            val lines = mutableListOf(mutableListOf<PostInline>())
            for (inline in inlineBuffer) {
                if (inline is PostInline.LineBreak) lines.add(mutableListOf())
                else lines.last().add(inline)
            }
            inlineBuffer.clear()

            val paragraphLines = mutableListOf<List<PostInline>>()
            fun flushParagraph() {
                if (paragraphLines.isEmpty()) return
                val combined = buildList {
                    paragraphLines.forEachIndexed { idx, line ->
                        if (idx > 0) add(PostInline.LineBreak)
                        addAll(line)
                    }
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
                    nonWhitespace.forEach {
                        val img = it as PostInline.InlineImage
                        blocks.add(PostBlock.ImageBlock(img.url, img.fullUrl))
                    }
                } else {
                    paragraphLines.add(line)
                }
            }
            flushParagraph()
        }

        private fun isAllWhitespace(inlines: List<PostInline>): Boolean =
            inlines.all { (it is PostInline.Text && it.text.isBlank()) || it is PostInline.LineBreak }

        private fun coalesceInlines(inlines: List<PostInline>): List<PostInline> {
            if (inlines.isEmpty()) return emptyList()
            val out = mutableListOf<PostInline>()
            for (item in inlines) {
                if (item is PostInline.Text) appendText(out, item.text) else out.add(item)
            }
            return out
        }

        private fun appendText(buffer: MutableList<PostInline>, text: String) {
            if (text.isEmpty()) return
            val decoded = decodeBracketEntities(text)
            val last = buffer.lastOrNull()
            if (last is PostInline.Text) buffer[buffer.lastIndex] = PostInline.Text(last.text + decoded)
            else buffer.add(PostInline.Text(decoded))
        }

        private fun containsBlockTag(input: String, start: Int, end: Int): Boolean =
            getTagIndex(input).containsBlockTag(start, end)

        private fun styleForTag(openTag: TagToken): InlineStyle? {
            val attr = openTag.attr?.trim()
            return when (openTag.nameLower) {
                "b", "item" -> InlineStyle(bold = true)
                "i" -> InlineStyle(italic = true)
                "u" -> InlineStyle(underline = true)
                "del" -> InlineStyle(deleted = true)
                "s", "strike" -> InlineStyle(strike = true)
                "sup" -> InlineStyle(superscript = true)
                "sub" -> InlineStyle(subscript = true)
                "color" -> attr?.takeIf { it.isNotEmpty() }?.let { InlineStyle(color = it) }
                "size" -> parseSizePercent(attr)?.let { InlineStyle(sizePercent = it) }
                "font" -> attr?.takeIf { it.isNotEmpty() }?.let { InlineStyle(font = it) }
                else -> null
            }
        }

        private fun applyStyleToBlocks(blocks: List<PostBlock>, style: InlineStyle): List<PostBlock> =
            blocks.map { block ->
                when (block) {
                    is PostBlock.Paragraph -> block.copy(inlines = listOf(PostInline.Styled(style, block.inlines)))
                    is PostBlock.Heading -> block.copy(title = listOf(PostInline.Styled(style, block.title)))
                    is PostBlock.Align -> block.copy(children = applyStyleToBlocks(block.children, style))
                    is PostBlock.Collapse -> block.copy(children = applyStyleToBlocks(block.children, style))
                    is PostBlock.ListBlock -> block.copy(items = block.items.map { applyStyleToBlocks(it, style) })
                    else -> block
                }
            }

        private fun tryMatchEmoticon(input: String, pos: Int, end: Int): Pair<PostInline, Int>? {
            if (pos + 4 >= end || input[pos] != '[' || (input[pos + 1] != 's' && input[pos + 1] != 'S') || input[pos + 2] != ':') {
                return null
            }
            val match = EMOTICON_AT_REGEX.matchAt(input, pos)
            if (match != null) {
                val matchEnd = match.range.last + 1
                if (matchEnd > end) return null
                val group = match.groupValues[1]
                val assetPath = EmoticonUtils.resolveAssetPath(group, match.groupValues[2])
                val node = if (assetPath != null) {
                    PostInline.Emoticon(match.value, assetPath, assetPath.substringBefore('/'))
                } else {
                    PostInline.Text(match.value)
                }
                return node to matchEnd
            }
            val legacyMatch = LEGACY_EMOTICON_AT_REGEX.matchAt(input, pos) ?: return null
            val legacyEnd = legacyMatch.range.last + 1
            if (legacyEnd > end) return null
            val num = legacyMatch.groupValues[1]
            return PostInline.Emoticon(legacyMatch.value, "a$num.gif", "legacy") to legacyEnd
        }

        private fun tryMatchAtUser(input: String, pos: Int, end: Int): Pair<PostInline.AtUser, Int>? {
            if (pos + 2 >= end || input[pos] != '[' || input[pos + 1] != '@') return null
            val match = AT_USER_AT_REGEX.matchAt(input, pos) ?: return null
            val matchEnd = match.range.last + 1
            if (matchEnd > end) return null
            val username = decodeBracketEntities(match.groupValues[1].trim())
            return if (username.isEmpty()) null else PostInline.AtUser(username, null) to matchEnd
        }

        private fun tryMatchBareUrl(input: String, pos: Int, end: Int): Pair<PostInline.Link, Int>? {
            val match = BARE_URL_AT_REGEX.matchAt(input, pos) ?: return null
            var matchEnd = (match.range.last + 1).coerceAtMost(end)
            var url = input.substring(pos, matchEnd)
            while (url.isNotEmpty()) {
                val shouldTrim = when (url.last()) {
                    '.', ',', ';', ':', '!', '?', '。', '，', '！', '？', '、', '》', '」', '】' -> true
                    ')' -> url.count { it == '(' } < url.count { it == ')' }
                    else -> false
                }
                if (!shouldTrim) break
                url = url.dropLast(1)
                matchEnd--
            }
            if (url.length <= "http://".length) return null
            return PostInline.Link(url, listOf(PostInline.Text(url)), classifyUrl(url)) to matchEnd
        }

        private fun isUrlBoundary(input: String, pos: Int, start: Int): Boolean =
            pos == start || !input[pos - 1].isLetterOrDigit()

        private fun scanPlainTextEnd(input: String, start: Int, end: Int): Int {
            var pos = start + 1
            while (pos < end) {
                val ch = input[pos]
                if (ch == '[' || ch == '\n') break
                if ((ch == 'h' || ch == 'H') && isUrlBoundary(input, pos, start) &&
                    (input.regionMatches(pos, "http://", 0, 7, ignoreCase = true) ||
                        input.regionMatches(pos, "https://", 0, 8, ignoreCase = true))
                ) break
                pos++
            }
            return pos
        }

        private fun parseTagAt(input: String, pos: Int, end: Int): TagToken? {
            if (pos >= end || input[pos] != '[') return null
            val closeBracket = input.indexOf(']', pos + 1)
            if (closeBracket < 0 || closeBracket >= end) return null
            val nl = input.indexOf('\n', pos + 1)
            if (nl in 0 until closeBracket) return null

            val inside = input.substring(pos + 1, closeBracket).trim()
            if (inside.isEmpty()) return null
            val isClosing = inside[0] == '/'
            val body = (if (isClosing) inside.substring(1) else inside).trimStart()
            var nameEnd = 0
            while (nameEnd < body.length && body[nameEnd].isLetter()) nameEnd++
            if (nameEnd == 0) return null

            val nameLower = body.substring(0, nameEnd).lowercase()
            val tail = body.substring(nameEnd)
            val attr: String? = when {
                tail.isBlank() -> null
                isClosing -> return null
                tail[0] == '=' -> tail.substring(1).trim().removeSurrounding("\"").removeSurrounding("'")
                tail[0].isWhitespace() && nameLower in ATTR_SPACE_TAGS -> tail.trim()
                else -> return null
            }
            return TagToken(nameLower, attr, isClosing, closeBracket + 1, input.substring(pos, closeBracket + 1))
        }

        private fun findMatchingCloseTag(input: String, bodyStart: Int, end: Int, tagName: String): Pair<Int, Int> =
            findMatchingCloseTagOrNull(input, bodyStart, end, tagName) ?: (end to end)

        private fun findMatchingCloseTagOrNull(input: String, bodyStart: Int, end: Int, tagName: String): Pair<Int, Int>? =
            getTagIndex(input).findCloseTag(bodyStart, end)

        private fun findLiteralCloseTag(input: String, bodyStart: Int, end: Int, tagName: String): Pair<Int, Int> {
            val closePattern = "[/$tagName]"
            val idx = input.indexOf(closePattern, startIndex = bodyStart, ignoreCase = true)
            return if (idx in bodyStart until end && idx + closePattern.length <= end) {
                idx to (idx + closePattern.length)
            } else end to end
        }

        private fun findLineEnd(input: String, start: Int, end: Int): Int {
            val nl = input.indexOf('\n', start)
            return if (nl in start until end) nl else end
        }

        private fun trimSingleEdgeNewlines(text: String): String = text.removePrefix("\n").removeSuffix("\n")

        private fun parseSizePercent(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().removeSuffix("%").trim()
            cleaned.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
            val asDouble = cleaned.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
            return if (asDouble <= 5.0) (asDouble * 100.0).roundToInt() else asDouble.roundToInt()
        }

        private fun classifyUrl(url: String): LinkKind {
            val lower = url.lowercase()
            return when {
                "nuke.php" in lower && "uid=" in lower -> LinkKind.User
                "read.php" in lower && "pid=" in lower -> LinkKind.Post
                "read.php" in lower && "tid=" in lower -> LinkKind.Topic
                else -> LinkKind.Web
            }
        }

        private fun detectVideoProvider(url: String): String? {
            val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return null
            return VIDEO_PROVIDERS.firstOrNull { (domain, _) -> domain in host }?.second
        }
    }
}
