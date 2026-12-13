package gov.anzong.androidnga.ui.miuix

import sp.phone.common.PhoneConfiguration
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.param.TopicTitleHelper
import sp.phone.util.StringUtils

/**
 * Builds Miuix topic rows from the same ThreadPageInfo list and title formatting the classic
 * TopicListAdapter / ReplyListAdapter bind, so both appearances show identical data.
 */
object MiuixTopicRows {

    @JvmStatic
    fun topics(list: List<ThreadPageInfo>?): List<MiuixTopicRow> = keyed(list).map { (info, key) -> topic(info, key) }

    /** Reply search results: the reply text with its topic and time, as ReplyListAdapter shows. */
    @JvmStatic
    fun replies(list: List<ThreadPageInfo>?): List<MiuixTopicRow> =
        keyed(list).mapNotNull { (info, key) -> reply(info, key) }

    private fun topic(info: ThreadPageInfo, key: String): MiuixTopicRow {
        val title = TopicTitleHelper.handleTitleFormat(info)
        return MiuixTopicRow(
        source = info,
        key = key,
        // Null for reply rows, even when their content contains bracket pairs.
        // The appended [sub-board] label is part of the displayed title, too.
        subjectLength = if (info.pid == 0) title.length else null,
        title = title,
        author = info.author,
        lastReply = info.lastPoster,
        replies = info.replies.toString(),
    )
    }

    private fun reply(info: ThreadPageInfo, key: String): MiuixTopicRow? {
        val reply = info.replyInfo ?: return null
        return MiuixTopicRow(
            source = info,
            key = key,
            title = readableReply(reply.content.orEmpty()),
            author = null,
            lastReply = null,
            replies = null,
            summary = listOfNotNull(
                reply.subject?.takeIf(String::isNotEmpty),
                StringUtils.timeStamp2Date2(reply.postDate),
            ).joinToString(" · "),
        )
    }

    /** Keeps occurrence keys and built rows across verified tail insertions. */
    internal class RowCache(private val replyResults: Boolean) {
        private val seen = HashMap<String, Int>()
        private var byItem = java.util.IdentityHashMap<ThreadPageInfo, MiuixTopicRow>()

        fun rebuild(items: List<ThreadPageInfo>, reuseRows: Boolean): List<MiuixTopicRow> {
            val previous = byItem
            byItem = java.util.IdentityHashMap(items.size)
            seen.clear()
            return items.mapNotNull { item ->
                val key = nextKey(item, seen)
                val old = if (reuseRows) previous[item]?.takeIf { it.key == key } else null
                (old ?: build(item, key))?.also { byItem[item] = it }
            }
        }

        fun append(items: List<ThreadPageInfo>): List<MiuixTopicRow> = items.mapNotNull { item ->
            build(item, nextKey(item, seen))?.also { byItem[item] = it }
        }

        private fun build(item: ThreadPageInfo, key: String) =
            if (replyResults) reply(item, key) else topic(item, key)
    }

    @JvmStatic
    fun titleSize(): Float = PhoneConfiguration.getInstance().topicTitleSize

    @JvmStatic
    fun info(row: MiuixTopicRow): ThreadPageInfo = row.source as ThreadPageInfo

    /**
     * Pairs each item with a String key derived from what ThreadPageInfo.equals compares
     * (tid, pid, cache entry). Repeats inside one list get an occurrence suffix, so keys stay
     * unique even if the adapter holds equal items.
     */
    internal fun keyed(list: List<ThreadPageInfo>?): List<Pair<ThreadPageInfo, String>> {
        val seen = HashMap<String, Int>()
        return list.orEmpty().map { info -> info to nextKey(info, seen) }
    }

    private fun nextKey(info: ThreadPageInfo, seen: MutableMap<String, Int>): String {
        val base = "${info.tid}:${info.pid}:${info.cacheEntry?.hashCode() ?: 0}"
        val occurrence = seen.merge(base, 1, Int::plus) ?: 1
        return if (occurrence == 1) base else "$base#$occurrence"
    }

    private val QuoteBlock = Regex("""\[quote].*?\[/quote]""", RegexOption.DOT_MATCHES_ALL)
    private val BbCodeTag = Regex("""\[/?(?:b|i|u|del|color|size|font|align|url|pid|tid|uid|img|quote|collapse)(?:=[^\]]*)?]""")
    private val Whitespace = Regex("""\s+""")
    private val LineBreakTag = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

    /**
     * Display text of a reply in Miuix rows: NGA BBCode (quotes of the replied post, pid/uid
     * tags, bold) is dropped so the row shows what the user wrote. The classic adapter keeps
     * the raw text.
     */
    @JvmStatic
    internal fun readableReply(content: String): String {
        val text = content.replace(LineBreakTag, " ").replace(QuoteBlock, " ").replace(BbCodeTag, "")
            .replace(Whitespace, " ").trim()
        return text.ifEmpty { content.replace(BbCodeTag, "").trim() }
    }
}
