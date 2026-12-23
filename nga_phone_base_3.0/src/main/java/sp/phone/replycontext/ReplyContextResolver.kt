package sp.phone.replycontext

import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.common.util.suspendRunCatching
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.QuoteHeader
import gov.anzong.androidnga.core.data.HtmlData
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
 * or empty `[quote][b]Reply to ...[/b][/quote]`) and attaches it to the post AST.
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
                                searchPost = if (target.pid > 0) 1 else 0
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

    /** Returns localized source label ("原帖" for topic pid=0, "原回复" for parent reply). */
    fun defaultSourceLabel(target: Target): String = runCatching {
        ContextUtils.getContext().getString(
            if (target.pid == 0) R.string.reply_context_topic_source else R.string.reply_context_parent_source,
        )
    }.getOrElse { if (target.pid == 0) "原帖" else "原回复" }

    /**
     * Injects parent AST blocks into the first empty Quote block (shared by Classic & Miuix).
     * If the empty Quote has no header or no empty Quote exists, attaches [sourceLabel] ("原回复" / "原帖").
     */
    fun attachToAstBlocks(
        blocks: List<PostBlock>,
        parent: ResolvedParent,
        isDark: Boolean,
        showImages: Boolean,
        ngaHost: String,
        imageCollector: MutableList<String>? = null,
        sourceLabel: String = defaultSourceLabel(parent.target),
    ): List<PostBlock> {
        val parentHtmlData = buildParentHtmlData(parent, isDark, showImages, ngaHost)
        val parentBlocks = ForumAstParser.parseBlocks(
            rawContent = parentHtmlData.rawData,
            imageBaseUrl = parent.attachmentsPrefix,
            htmlData = parentHtmlData,
            imageCollector = imageCollector,
        )
        if (parentBlocks.isEmpty()) return blocks
        val fallbackHeader = QuoteHeader(
            author = null,
            uid = null,
            pid = null,
            tid = null,
            timestamp = null,
            rawSummary = sourceLabel.takeIf { it.isNotBlank() },
        )
        val idx = blocks.indexOfFirst { it is PostBlock.Quote && it.children.isEmpty() }
        if (idx >= 0) {
            val quote = blocks[idx] as PostBlock.Quote
            return blocks.toMutableList().apply {
                set(idx, quote.copy(header = quote.header ?: fallbackHeader, children = parentBlocks))
            }
        }
        val insertAt = if (blocks.firstOrNull() is PostBlock.Heading) 1 else 0
        return blocks.toMutableList().apply {
            add(insertAt, PostBlock.Quote(header = fallbackHeader, children = parentBlocks))
        }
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
}
