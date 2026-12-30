package sp.phone.mvp.model.thread

import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.core.ast.NgaHtmlNormalizer
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.util.StringUtils
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Explicit App/known-comment facts override the legacy sparse-row heuristic. */
enum class ArticleRowKind { POST, COMMENT, UNKNOWN }

data class ArticleRowPresentation(
    @JvmField val kind: ArticleRowKind,
    @JvmField val floorKnown: Boolean,
    @JvmField val userKnown: Boolean,
    @JvmField val scoreKnown: Boolean,
    @JvmField val sourceAvailable: Boolean,
    @JvmField val threadAuthor: Boolean?,
    @field:JSONField(serialize = false, deserialize = false)
    @JvmField val supplementalContentAvailable: Boolean = true,
) {
    companion object {
        fun hasFloor(row: ThreadRowInfo) =
            row.presentation?.let { it.floorKnown && it.kind != ArticleRowKind.COMMENT } ?: (row.lou >= 0)
        fun hasUser(row: ThreadRowInfo) = row.authorid > 0 && !row.isanonymous &&
            (row.presentation?.userKnown != false)
        fun hasSource(row: ThreadRowInfo) = row.presentation?.sourceAvailable != false && row.content != null
        fun canReply(row: ThreadRowInfo) = hasSource(row) && row.tid > 0 &&
            (row.pid > 0 || hasFloor(row) && row.lou == 0)
        fun isPost(row: ThreadRowInfo) = row.presentation?.kind?.let { it == ArticleRowKind.POST } ?: true
        fun isThreadAuthor(row: ThreadRowInfo, oldOwnerName: String?): Boolean {
            if (row.isanonymous || row.authorid <= 0) return false
            row.presentation?.threadAuthor?.let { return it }
            return row.presentation?.userKnown != false && !oldOwnerName.isNullOrBlank() && oldOwnerName != "未知用户" &&
                !row.author.isNullOrBlank() && row.author == oldOwnerName
        }
    }
}

fun interface ArticleRowRenderer { fun render(row: ThreadRowInfo, attachmentsPrefix: String) }
fun interface ArticleBlacklist { fun contains(uid: String): Boolean }

/** Justwen 2becba2a's added reply dialect, normalized without interpreting unrelated HTML. */
object ArticleSourceText {
    private const val TARGET = "(?:\\[pid=\\d{1,50}(?:,\\d{1,50},\\d{1,50})?\\](?:Reply|回复)\\[/pid\\]" +
        "|\\[tid=\\d{1,50}\\](?:Topic|主题)\\[/tid\\]|\\[(?:Topic|Reply|主题|回复)\\])"
    private const val TIMESTAMP = "\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?"
    private const val HEADER_TEXT = "(?:(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])" +
        "|(?!(?:\\[/?(?:quote|b)\\]|</?b>|\\[uid=-?\\d{1,50}\\]))[\\s\\S])*?\\($TIMESTAMP\\)\\s*[:：]?\\s*"
    private val HTML_REPLY_HEADER = Pattern.compile(
        "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])|<b>((?:Reply\\s+to|回复|回应)\\s*$TARGET\\s*(?:$HEADER_TEXT|[^<]*?))</b>",
        Pattern.CASE_INSENSITIVE,
    )
    private val UNESCAPED_AMP = Pattern.compile("&(?!(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)")
    private val PRESERVED_BRACKET_ENTITY = Regex("&#(?:91|93|x5[bBdD]);", RegexOption.IGNORE_CASE)

    fun normalizeReplyHeader(source: String): String {
        val header = HTML_REPLY_HEADER.matcher(source)
        val out = StringBuffer()
        while (header.find()) {
            val group1 = header.group(1) ?: continue
            header.appendReplacement(out, Matcher.quoteReplacement("[b]$group1[/b]"))
        }
        header.appendTail(out)
        return out.toString()
    }

    internal fun escapeHtmlText(text: String): String =
        UNESCAPED_AMP.matcher(text).replaceAll("&amp;")
            .replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;")

    /** Restore editable BBCode from server-rendered app_api HTML while preserving escaped bracket entities. */
    fun editableContent(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val normalized = NgaHtmlNormalizer.normalize(raw)
        if ('&' !in normalized) return normalized
        val out = StringBuilder(normalized.length)
        var pos = 0
        for (match in PRESERVED_BRACKET_ENTITY.findAll(normalized)) {
            if (match.range.first > pos) {
                out.append(StringUtils.unEscapeHtml(normalized.substring(pos, match.range.first)).orEmpty())
            }
            out.append(match.value)
            pos = match.range.last + 1
        }
        if (pos < normalized.length) {
            out.append(StringUtils.unEscapeHtml(normalized.substring(pos)).orEmpty())
        }
        return out.toString()
    }

    /** Display input only: never overwrite the row's editable source with a notice or rendered HTML. */
    fun renderBody(row: ThreadRowInfo): String? {
        val source = row.content?.let(::normalizeReplyHeader)
        return if (row.presentation?.sourceAvailable == false ||
            row.presentation?.supplementalContentAvailable == false) {
            "此条内容暂无法完整显示，可尝试使用内置浏览器打开。<br/>" + source.orEmpty()
        } else source
    }
}

/** Quote attribution keeps readable source without inventing a navigable user identity. */
object ArticleQuote {
    /** Keep the parent's complete source: removing its quotes loses quote-only and interleaved replies. */
    fun replyPrefix(row: ThreadRowInfo): String {
        if (!ArticleRowPresentation.canReply(row)) return ""
        // Do not globally unescape entities: inherited nickname brackets must remain literal.
        val source = NgaHtmlNormalizer.normalize(row.content ?: return "")
        return "[quote][pid=${ArticleNavigation.quoteAddress(row)}]Reply[/pid] [b]Post by " +
            "${authorMarkup(row)} (${row.postdate.orEmpty()}):[/b]\n$source[/quote]\n"
    }

    fun authorMarkup(row: ThreadRowInfo): String {
        val name = ArticleSourceText.escapeHtmlText(
            (row.author?.takeIf { it.isNotBlank() } ?: "未知用户").replace("&", "&amp;"),
        ).replace("[", "&#91;").replace("]", "&#93;")
        val uid = if (row.isanonymous) -1 else row.authorid.takeIf { ArticleRowPresentation.hasUser(row) }
        val attribution = if (row.isanonymous && ArticleRowPresentation.hasFloor(row)) "$name (${row.lou}楼)" else name
        return if (uid == null) attribution else "[uid=$uid]$attribution[/uid]"
    }
    fun mention(row: ThreadRowInfo): String? = row.author?.takeIf {
        it.isNotBlank() && (row.isanonymous || ArticleRowPresentation.hasUser(row))
    }
}
