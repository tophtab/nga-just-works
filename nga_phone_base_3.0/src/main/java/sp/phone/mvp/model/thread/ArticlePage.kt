package sp.phone.mvp.model.thread

import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.param.ArticleListParam
import sp.phone.param.TopicListParam
import sp.phone.util.StringUtils

/** Query coordinates are independent of the source's page size and a row's original floor. */
data class ArticleQuery(
    val tid: Int,
    val pid: Int,
    val authorId: Int,
    val searchPost: Int,
) {
    val kind: ArticleQueryKind = when {
        pid != 0 || searchPost != 0 -> ArticleQueryKind.LOOKUP
        authorId != 0 -> ArticleQueryKind.AUTHOR
        else -> ArticleQueryKind.FULL
    }

    fun isValid() = tid >= 0 && pid >= 0 && (tid > 0 || pid > 0)

    fun browserUrl(origin: String, page: Int): String = buildString {
        append(origin.trimEnd('/')).append("/read.php?page=").append(page.coerceAtLeast(1))
        if (tid != 0) append("&tid=").append(tid)
        if (pid != 0) append("&pid=").append(pid)
        if (authorId != 0) append("&authorid=").append(authorId)
        if (searchPost != 0) append("&searchpost=").append(searchPost)
    }

    companion object {
        fun from(param: ArticleListParam) =
            ArticleQuery(param.tid, param.pid, param.authorId, param.searchPost)
    }
}

enum class ArticleQueryKind { FULL, AUTHOR, LOOKUP }
enum class ArticleSource(val format: String) { READ_PHP("read_php"), APP_API("app_api") }
enum class ArticlePageBasis { REQUESTED, REPORTED, LOOKUP_WINDOW, UNKNOWN_WINDOW }

/** No credentials or rendered HTML belong in this response context. */
data class ArticlePagingInfo(
    val query: ArticleQuery,
    val source: ArticleSource,
    val resolvedTid: Int,
    val requestedPage: Int,
    val effectivePage: Int,
    val pageSize: Int?,
    val totalPages: Int?,
    val totalRows: Int?,
    val pageBasis: ArticlePageBasis,
    val canEstimateFloorPage: Boolean,
    val invalidMetadata: Boolean = false,
    val reportedCurrentPage: Int? = null,
    val owner: String? = null,
    val generation: Long = 0,
) {
    fun withRequest(owner: String?, generation: Long) = copy(owner = owner, generation = generation)
    fun candidatePage(floor: Int): Int? {
        if (!canEstimateFloorPage || floor < 0 || pageSize == null) return null
        return ArticleNavigation.pageForFloor(floor, pageSize)?.takeIf { totalPages == null || it <= totalPages }
    }

    fun sameLayout(other: ArticlePagingInfo) = source == other.source && pageSize == other.pageSize

    companion object {
        /**
         * A response-reported page is the page the server actually rendered; a request beyond the
         * thread's last page must land there instead of collapsing the reader into one tab.
         */
        fun normal(query: ArticleQuery, page: Int, data: ThreadData,
                   reportedPage: Int? = data.__PAGE.takeIf { it > 0 }): ArticlePagingInfo {
            val rows = data.rowList.orEmpty()
            val tid = data.threadInfo?.tid?.takeIf { it > 0 }
                ?: rows.firstOrNull { it.tid > 0 }?.tid ?: query.tid
            // The reported row count only applies together with a reported page; without one the
            // historical requested-page plus 20-row window is preserved exactly.
            val size = (if (reportedPage != null) data.__R__ROWS_PAGE.takeIf { it > 0 } else null) ?: 20
            val effective = reportedPage ?: page
            val computed = if (query.kind == ArticleQueryKind.LOOKUP) null else pages(data.__ROWS, size)
            // Without a reported page the previous requested-page window still decides; a reported
            // page is authoritative and only reduces capability when the row count disagrees.
            val badBounds = reportedPage == null && computed != null && page > computed
            val total = when {
                query.kind == ArticleQueryKind.LOOKUP || badBounds -> null
                else -> maxOf(computed ?: 0, reportedPage ?: 0).takeIf { it > 0 }
            }
            return ArticlePagingInfo(query, ArticleSource.READ_PHP, tid, page, effective, size, total,
                data.__ROWS.takeIf { it > 0 },
                when {
                    query.kind == ArticleQueryKind.LOOKUP -> ArticlePageBasis.LOOKUP_WINDOW
                    reportedPage != null -> ArticlePageBasis.REPORTED
                    badBounds -> ArticlePageBasis.UNKNOWN_WINDOW
                    else -> ArticlePageBasis.REQUESTED
                },
                !badBounds && floorWindow(query, effective, size, rows),
                invalidMetadata = badBounds || (reportedPage != null && computed != null && computed < reportedPage),
                reportedCurrentPage = reportedPage)
        }

        internal fun pages(rows: Int?, size: Int?): Int? =
            if (rows == null || rows <= 0 || size == null || size <= 0) null
            else ((rows.toLong() + size - 1) / size).takeIf { it <= Int.MAX_VALUE }?.toInt()

        internal fun floorWindow(query: ArticleQuery, page: Int, size: Int?, rows: List<ThreadRowInfo>): Boolean {
            if (query.kind != ArticleQueryKind.FULL || page <= 0 || size == null || size <= 0) return false
            val start = (page.toLong() - 1) * size
            // A later page can repeat the original post above its own floor window.
            val posts = rows.filterNot { row ->
                row.presentation?.kind == ArticleRowKind.COMMENT ||
                    (page > 1 && row.tid == query.tid && row.pid == 0 && row.lou == 0 && ArticleRowPresentation.hasFloor(row))
            }
            return posts.isNotEmpty() && posts.all {
                ArticleRowPresentation.hasFloor(it) && it.lou.toLong() in start until start + size
            } && posts.map { it.lou }.distinct().size == posts.size
        }
    }
}

data class ArticleRequestKey(
    val query: ArticleQuery,
    val generation: Long,
    val source: ArticleSource,
    val pageSize: Int?,
    val owner: String?,
    val page: Int,
)

data class ArticleAnchor(
    val generation: Long,
    val page: Int,
    val pid: Int?,
    val floor: Int?,
) {
    fun find(rows: List<ThreadRowInfo>): Int = if (pid != null && pid > 0) {
        rows.indexOfFirst { it.pid == pid }
    } else if (floor != null) {
        rows.indexOfFirst { ArticleRowPresentation.hasFloor(it) && it.lou == floor }
    } else -1
}

/** Pure navigation calculations; all candidates still require an actual row match after loading. */
object ArticleNavigation {
    /** A quote outside the current reader addresses one post without carrying list filters. */
    fun fromQuote(tid: Int, pid: Int) = ArticleListParam().apply {
        this.tid = tid.coerceAtLeast(0)
        this.pid = pid.coerceAtLeast(0)
        page = 1
    }

    /** A reply in search or notifications is a scroll target, not a single-post query. */
    fun fullThread(tid: Int, focusPid: Int) = ArticleListParam().apply {
        this.tid = tid.coerceAtLeast(0)
        this.focusPid = focusPid.coerceAtLeast(0)
        page = 1
    }

    fun fromSearchResult(info: ThreadPageInfo, request: TopicListParam): ArticleListParam =
        fullThread(info.tid, if (request.searchPost != 0) info.pid else 0).apply {
            title = StringUtils.unEscapeHtml(info.subject)
            topicInfo = com.alibaba.fastjson2.JSON.toJSONString(info)
        }

    fun pageForFloor(floor: Int, pageSize: Int): Int? {
        if (floor < 0 || pageSize <= 0) return null
        return (floor.toLong() / pageSize + 1).takeIf { it <= Int.MAX_VALUE }?.toInt()
    }

    fun quoteAddress(row: ThreadRowInfo): String = if (ArticleRowPresentation.hasFloor(row)) {
        "${row.pid},${row.tid},${row.lou.toLong() / 20 + 1}"
    } else row.pid.toString()

    fun showAll(param: ArticleListParam, data: ThreadData?): ArticleListParam? {
        val tid = data?.pagingInfo?.resolvedTid ?: data?.threadInfo?.tid ?: param.tid
        if (tid <= 0) return null
        val target = data?.rowList?.firstOrNull { param.pid > 0 && it.pid == param.pid && it.tid == tid }
        if (param.tid > 0 && param.tid != tid || param.tid == 0 && target == null) return null
        return ArticleListParam().apply {
            this.tid = tid
            page = 1
            title = data?.threadInfo?.subject ?: param.title
            // Keep the launch description only after checking its identity. The save path fills gaps.
            topicInfo = param.topicInfo?.takeIf {
                try { com.alibaba.fastjson2.JSON.parseObject(it).getIntValue("tid") == tid }
                catch (_: RuntimeException) { false }
            }
        }
    }

    fun alignmentPage(anchor: ArticleAnchor?, result: ThreadData): Int? {
        val paging = result.pagingInfo ?: return null
        if (anchor == null || anchor.find(result.rowList.orEmpty()) >= 0) return null
        return anchor.floor?.let { paging.candidatePage(it) }?.takeIf { it != paging.effectivePage }
    }

    fun handoffNotice(data: ThreadData, anchor: ArticleAnchor?): String? {
        if (data.pagingInfo?.source != ArticleSource.APP_API) {
            return if (data.isContentComplete) null else "部分内容暂无法完整显示"
        }
        val prefix = if (data.isContentComplete) "已使用兼容模式显示" else "部分内容暂无法完整显示"
        return if (anchor == null || anchor.find(data.rowList.orEmpty()) < 0) "$prefix，阅读位置未能保留" else prefix
    }
}
