package sp.phone.replycontext

import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.convert.ArticleConvertFactory
import sp.phone.mvp.model.thread.ArticleRowPresentation
import sp.phone.mvp.model.thread.ArticleSourceText
import sp.phone.param.ArticleListParam

/**
 * Resolves missing parent post content for bare direct replies (`[b]Reply to [pid=...]...[/b]`
 * or empty `[quote][b]Reply to ...[/b][/quote]`) and attaches it for both Classic HTML and Miuix AST.
 */
object ReplyContextResolver {

    data class Target(val tid: Int, val pid: Int, val pageHint: Int = 1) {
        override fun equals(other: Any?): Boolean = other is Target && tid == other.tid && pid == other.pid
        override fun hashCode(): Int = 31 * tid + pid
    }

    data class ResolvedParent(
        val target: Target,
        val parentRow: ThreadRowInfo,
        val attachmentsPrefix: String,
    )

    private const val NUMBER = "(?:0|[1-9][0-9]{0,9})"
    private const val ADDRESS = "(?:\\[pid=$NUMBER(?:,$NUMBER,$NUMBER)?](?:Reply|回复)\\[/pid]|\\[tid=$NUMBER](?:Topic|主题)\\[/tid])"
    private const val UID = "\\[uid=-?\\d{1,50}][\\s\\S]*?\\[/uid]"
    private val HEADER_REGEX = Regex(
        "^(?:(?:Reply\\s+to|回复|回应)\\s*($ADDRESS)\\s*)?(?:Post\\s*by|发表者|发布者|作者)\\s+([\\s\\S]+?)\\s+\\(\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?\\)\\s*[:：]?\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val OPEN_BOLD_REGEX = Regex("(?:\\[b]|<b>)", RegexOption.IGNORE_CASE)
    private val TARGET_REGEX = Regex(ADDRESS, RegexOption.IGNORE_CASE)
    private val PID_REGEX = Regex("\\[pid=($NUMBER)(?:,($NUMBER),($NUMBER))?].*", RegexOption.IGNORE_CASE)
    private val TID_REGEX = Regex("\\[tid=($NUMBER)].*", RegexOption.IGNORE_CASE)
    private val UID_REGEX = Regex(UID, RegexOption.IGNORE_CASE)
    private val UNSAFE_AUTHOR_REGEX = Regex("\\[/?(?:quote|b|uid)(?:=|])|</?b>", RegexOption.IGNORE_CASE)
    private val BREAK_REGEX = Regex("<br[\\t\\n\\r\\f ]*/?>", RegexOption.IGNORE_CASE)
    private val EXISTING_QUOTE_REGEX = Regex("\\[/?quote]|<blockquote\\b|<div\\b[^>]*\\bclass\\s*=\\s*['\"][^'\"]*\\bquote\\b", RegexOption.IGNORE_CASE)
    private val BODY_OPEN_REGEX = Regex("<body\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val BODY_CLOSE_REGEX = Regex("</body\\s*>", RegexOption.IGNORE_CASE)
    private val DIV_TAG_REGEX = Regex("</?div\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val CLASS_ATTR_REGEX = Regex("\\bclass\\s*=\\s*(['\"])(.*?)\\1", RegexOption.IGNORE_CASE)
    private const val MARKER = "data-nga-reply-context"
    private const val MAX_HEADER_CHARS = 8192
    private const val MAX_SOURCE_CHARS = 1024 * 1024
    private const val MAX_REMOTE_TARGETS_PER_PAGE = 8

    /** Returns the missing parent target if [source] is a bare reply without a quote body. */
    fun findTarget(source: String?, childTid: Int, childPid: Int): Target? {
        if (source == null || source.length > MAX_SOURCE_CHARS || childTid <= 0 || childPid < 0) return null
        var start = skipBoundary(source, 0)
        val quoted = source.regionMatches(start, "[quote]", 0, 7, ignoreCase = true)
        var outer: String? = null
        if (quoted) {
            start = skipBoundary(source, start + 7)
            val addr = TARGET_REGEX.matchAt(source, start)
            if (addr != null) {
                outer = addr.value
                start = skipBoundary(source, addr.range.last + 1)
            }
        }
        val bold = extractBoldAt(source, start) ?: return null
        val header = HEADER_REGEX.matchEntire(bold.first) ?: return null
        val authorSegment = UID_REGEX.replace(header.groupValues[2], "")
        if (UNSAFE_AUTHOR_REGEX.containsMatchIn(authorSegment)) return null

        val innerTarget = parseAddress(header.groupValues[1].takeIf { it.isNotEmpty() }, childTid)
        val target = if (outer != null) parseAddress(outer, childTid) else innerTarget
        if (target == null || (innerTarget != null && target != innerTarget)) return null
        if (target.tid == childTid && target.pid == childPid) return null

        var end = skipBoundary(source, bold.second)
        if (quoted) {
            if (!source.regionMatches(end, "[/quote]", 0, 8, ignoreCase = true)) return null
            end += 8
        }
        if (EXISTING_QUOTE_REGEX.containsMatchIn(source.substring(end))) return null
        return target
    }

    /** Finds exact parent row inside [page] matching [target]. */
    fun findExactParent(page: ThreadData?, target: Target): ThreadRowInfo? {
        if (page == null) return null
        val resolvedTid = page.pagingInfo?.resolvedTid ?: page.threadInfo?.tid ?: 0
        if (resolvedTid > 0 && resolvedTid != target.tid) return null
        val rows = page.rowList.orEmpty()
        var found: ThreadRowInfo? = null
        var matches = 0
        for (row in rows) {
            val rowMatches = (row.tid == target.tid && row.pid == target.pid) ||
                (row.tid == 0 && row.pid == target.pid && (page.pagingInfo != null || page.threadInfo != null))
            if (rowMatches) {
                found = row
                matches++
            }
        }
        if (matches != 1 || found == null || !ArticleRowPresentation.isPost(found)) return null
        if (target.pid == 0 && (!ArticleRowPresentation.hasFloor(found) || found.lou != 0)) return null
        if (!isRenderableParent(found)) return null
        return found
    }

    /**
     * Resolves missing parent posts for all bare replies on [currentPage].
     * Search order: current page -> already loaded pages -> bounded concurrent remote fetch.
     */
    suspend fun resolveForPage(
        currentPage: ThreadData,
        loadedPages: Collection<ThreadData>,
        isCacheMode: Boolean,
        remoteFetch: suspend (ArticleListParam) -> Result<ThreadData>,
        cachedLookup: (suspend (Set<Target>) -> Map<Target, ResolvedParent>)? = null,
    ): Map<Target, ResolvedParent> {
        val rows = currentPage.rowList.orEmpty()
        val fallbackTid = currentPage.pagingInfo?.resolvedTid?.takeIf { it > 0 }
            ?: currentPage.threadInfo?.tid?.takeIf { it > 0 } ?: 0
        val targets = rows.mapNotNull { row ->
            val tid = row.tid.takeIf { it > 0 } ?: fallbackTid
            if (tid <= 0 || row.isInBlackList || !ArticleRowPresentation.isPost(row) || !ArticleRowPresentation.hasSource(row)) {
                return@mapNotNull null
            }
            findTarget(ArticleSourceText.renderBody(row), tid, row.pid)
        }.distinct()
        if (targets.isEmpty()) return emptyMap()

        val resolved = LinkedHashMap<Target, ResolvedParent>()
        val unresolved = LinkedHashSet<Target>()

        for (target in targets) {
            val local = findExactParent(currentPage, target)?.let {
                ResolvedParent(target, it, currentPage.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix())
            } ?: loadedPages.firstNotNullOfOrNull { p ->
                findExactParent(p, target)?.let {
                    ResolvedParent(target, it, p.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix())
                }
            }
            if (local != null) {
                resolved[target] = local
            } else {
                unresolved.add(target)
            }
        }

        if (unresolved.isNotEmpty() && cachedLookup != null) {
            val fromCache = suspendRunCatching { cachedLookup(unresolved) }.getOrDefault(emptyMap())
            for ((target, parent) in fromCache) {
                if (target in unresolved) {
                    resolved[target] = parent
                    unresolved.remove(target)
                }
            }
        }

        val missing = if (isCacheMode) emptyList() else unresolved.take(MAX_REMOTE_TARGETS_PER_PAGE)
        if (missing.isNotEmpty()) {
            val sem = Semaphore(2)
            val fetched = coroutineScope {
                missing.map { target ->
                    async {
                        sem.withPermit {
                            val param = ArticleListParam().apply {
                                tid = target.tid
                                pid = target.pid
                                page = 1
                            }
                            val data = suspendRunCatching { remoteFetch(param).getOrNull() }.getOrNull()
                            findExactParent(data, target)?.let {
                                ResolvedParent(target, it, data?.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix())
                            }
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            for (item in fetched) resolved[item.target] = item
        }

        return resolved
    }

    /** Injects parent HTML inside the decoded Classic reply quote card. */
    fun attachToClassicHtml(
        originalHtml: String,
        parent: ResolvedParent,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
        imageCollector: MutableList<String>? = null,
    ): String {
        if (MARKER in originalHtml) return originalHtml
        val parentHtmlData = buildParentHtmlData(parent, isDark, showImages, ngaHost)
        val parentImages = mutableListOf<String>()
        val decodedParent = ForumDecoder.decode(parentHtmlData.rawData, parentHtmlData, parentImages).trim()
        if (decodedParent.isEmpty()) return originalHtml
        imageCollector?.addAll(parentImages)

        val fragment = "<div class='reply-context-body' $MARKER='true'>$decodedParent</div>"
        val bodyOpen = BODY_OPEN_REGEX.find(originalHtml) ?: return originalHtml
        val bodyClose = BODY_CLOSE_REGEX.find(originalHtml, bodyOpen.range.last + 1) ?: return originalHtml
        val limit = bodyClose.range.first
        var cursor = skipHtmlSpacing(originalHtml, bodyOpen.range.last + 1, limit)

        val firstTag = DIV_TAG_REGEX.matchAt(originalHtml, cursor)
        if (firstTag != null && hasClass(firstTag.value, "title")) {
            val titleClose = findClosingDiv(originalHtml, firstTag.range.last + 1, limit) ?: return originalHtml
            cursor = skipHtmlSpacing(originalHtml, titleClose.range.last + 1, limit)
        }
        val quoteTag = DIV_TAG_REGEX.matchAt(originalHtml, cursor)
        if (quoteTag != null && hasClass(quoteTag.value, "quote")) {
            val quoteClose = findClosingDiv(originalHtml, quoteTag.range.last + 1, limit) ?: return originalHtml
            val insertion = quoteClose.range.first
            return originalHtml.substring(0, insertion) + fragment + originalHtml.substring(insertion)
        }

        val fallbackLabel = if (parent.target.pid == 0) "原帖" else "原回复"
        val (header, after) = if (originalHtml.startsWith("<b>Reply to ", cursor)) {
            val closeIdx = originalHtml.indexOf("</b>", cursor)
            if (closeIdx < 0 || closeIdx >= limit) return originalHtml
            originalHtml.substring(cursor, closeIdx + 4) to (closeIdx + 4)
        } else {
            "<span class='reply-context-source'>$fallbackLabel</span>" to cursor
        }
        return originalHtml.substring(0, cursor) + "<div class='quote'>$header$fragment</div>" + originalHtml.substring(after)
    }

    /** Injects parent AST blocks into the first empty Quote block (Miuix native AST). */
    fun attachToAstBlocks(
        blocks: List<PostBlock>,
        parent: ResolvedParent,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
        imageCollector: MutableList<String>? = null,
    ): List<PostBlock> {
        val parentHtmlData = buildParentHtmlData(parent, isDark, showImages, ngaHost)
        val parentBlocks = ForumAstParser.parseBlocks(
            rawContent = parentHtmlData.rawData,
            imageBaseUrl = parent.attachmentsPrefix,
            htmlData = parentHtmlData,
            imageCollector = imageCollector,
        )
        if (parentBlocks.isEmpty()) return blocks
        val idx = blocks.indexOfFirst { it is PostBlock.Quote && it.children.isEmpty() }
        if (idx >= 0) {
            val quote = blocks[idx] as PostBlock.Quote
            return blocks.toMutableList().apply { set(idx, quote.copy(children = parentBlocks)) }
        }
        return blocks
    }

    private fun buildParentHtmlData(parent: ResolvedParent, isDark: Boolean, showImages: Boolean, ngaHost: String): HtmlData =
        HtmlData(ArticleSourceText.renderBody(parent.parentRow)).apply {
            attachmentsPrefix = parent.attachmentsPrefix
            isDarkMode = isDark
            isShowImage = showImages
            setNGAHost(ngaHost)
            pid = parent.parentRow.pid.toString()
            tid = parent.target.tid.toString()
            uid = parent.parentRow.authorid.toString()
            parent.parentRow.attachs?.let { attachmentList = ArticleConvertFactory.buildAttachmentData(it) }
        }

    private fun isRenderableParent(row: ThreadRowInfo): Boolean {
        if (!ArticleRowPresentation.hasSource(row) || row.content.isNullOrBlank() || row.isInBlackList) return false
        if (row.presentation != null && !row.presentation!!.supplementalContentAvailable) return false
        if (row.authorid > 0 && runCatching { UserManagerImpl.getInstance().checkBlackList(row.authorid.toString()) }.getOrDefault(false)) {
            return false
        }
        return true
    }

    private fun extractBoldAt(source: String, start: Int): Pair<String, Int>? {
        val limit = minOf(source.length, start + MAX_HEADER_CHARS)
        val open = OPEN_BOLD_REGEX.matchAt(source, start) ?: return null
        val closeToken = if (open.value.startsWith("[")) "[/b]" else "</b>"
        val closeIdx = source.indexOf(closeToken, open.range.last + 1, ignoreCase = true)
        if (closeIdx < 0 || closeIdx + closeToken.length > limit) return null
        val inner = source.substring(open.range.last + 1, closeIdx)
        if (inner.contains("[quote", ignoreCase = true) || inner.contains("[/quote]", ignoreCase = true)) return null
        return inner to (closeIdx + closeToken.length)
    }

    private fun parseAddress(value: String?, childTid: Int): Target? {
        if (value == null) return null
        PID_REGEX.matchEntire(value)?.let { m ->
            val id = m.groupValues[1].toIntOrNull() ?: return null
            val topic = m.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: childTid
            val page = m.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 1
            return if (topic > 0 && page > 0) Target(topic, id, page) else null
        }
        TID_REGEX.matchEntire(value)?.let { m ->
            val topic = m.groupValues[1].toIntOrNull() ?: return null
            return if (topic > 0) Target(topic, 0, 1) else null
        }
        return null
    }

    private fun skipBoundary(source: String, start: Int): Int {
        var cursor = start
        while (cursor < source.length) {
            if (source[cursor].isWhitespace()) { cursor++; continue }
            val br = BREAK_REGEX.matchAt(source, cursor) ?: break
            cursor = br.range.last + 1
        }
        return cursor
    }

    private fun skipHtmlSpacing(html: String, start: Int, limit: Int): Int {
        var cursor = start
        while (cursor < limit) {
            if (html[cursor].isWhitespace()) { cursor++; continue }
            val br = BREAK_REGEX.matchAt(html, cursor) ?: break
            if (br.range.last + 1 > limit) break
            cursor = br.range.last + 1
        }
        return cursor
    }

    private fun hasClass(tag: String, name: String): Boolean {
        val m = CLASS_ATTR_REGEX.find(tag) ?: return false
        return m.groupValues[2].split(Regex("\\s+")).any { it.equals(name, ignoreCase = true) }
    }

    private fun findClosingDiv(html: String, start: Int, limit: Int): MatchResult? {
        var depth = 1
        var match = DIV_TAG_REGEX.find(html, start)
        while (match != null && match.range.last < limit) {
            if (match.value.startsWith("</")) depth-- else depth++
            if (depth == 0) return match
            match = match.next()
        }
        return null
    }
}
