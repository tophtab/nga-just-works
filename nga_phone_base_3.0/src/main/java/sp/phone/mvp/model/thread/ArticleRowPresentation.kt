package sp.phone.mvp.model.thread

import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.core.decode.MiuixPostMetadata
import sp.phone.http.bean.ThreadRowInfo

/** Explicit App/known-comment facts override the legacy sparse-row heuristic. */
enum class ArticleRowKind { POST, COMMENT, UNKNOWN }

data class ArticleRowPresentation @JvmOverloads constructor(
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
        @JvmStatic fun hasFloor(row: ThreadRowInfo) =
            row.presentation?.let { it.floorKnown && it.kind != ArticleRowKind.COMMENT } ?: (row.lou >= 0)
        @JvmStatic fun hasUser(row: ThreadRowInfo) = row.authorid > 0 && !row.isanonymous &&
            (row.presentation?.userKnown != false)
        @JvmStatic fun hasSource(row: ThreadRowInfo) = row.presentation?.sourceAvailable != false && row.content != null
        @JvmStatic fun canReply(row: ThreadRowInfo) = hasSource(row) && row.tid > 0 &&
            (row.pid > 0 || hasFloor(row) && row.lou == 0)
        @JvmStatic fun isPost(row: ThreadRowInfo) = row.presentation?.kind?.let { it == ArticleRowKind.POST } ?: true
        @JvmStatic fun isThreadAuthor(row: ThreadRowInfo, oldOwnerName: String?): Boolean {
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
    @JvmStatic fun normalizeReplyHeader(source: String): String = MiuixPostMetadata.normalizeReplyHeader(source)

    /** Display input only: never overwrite the row's editable source with a notice or rendered HTML. */
    @JvmStatic fun renderBody(row: ThreadRowInfo): String? {
        val source = row.content?.let(::normalizeReplyHeader)
        return if (row.presentation?.sourceAvailable == false ||
            row.presentation?.supplementalContentAvailable == false) {
            "此条内容暂无法完整显示，可尝试使用内置浏览器打开。<br/>" + source.orEmpty()
        } else source
    }
}

/** Quote attribution keeps readable source without inventing a navigable user identity. */
object ArticleQuote {
    private val sourceBreak = Regex(
        "(\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])|<br[\\t\\n\\r\\u000C ]*/?>", RegexOption.IGNORE_CASE,
    )

    /** Keep the parent's complete source: removing its quotes loses quote-only and interleaved replies. */
    @JvmStatic fun replyPrefix(row: ThreadRowInfo): String {
        if (!ArticleRowPresentation.canReply(row)) return ""
        // Do not globally unescape entities: inherited nickname brackets must remain literal.
        val source = sourceBreak.replace(ArticleSourceText.normalizeReplyHeader(row.content ?: return "")) {
            if (it.groups[1] != null) it.value else "\n"
        }
        return "[quote][pid=${ArticleNavigation.quoteAddress(row)}]Reply[/pid] [b]Post by " +
            "${authorMarkup(row)} (${row.postdate.orEmpty()}):[/b]\n$source[/quote]\n"
    }

    @JvmStatic fun authorMarkup(row: ThreadRowInfo): String {
        // Nicknames are text, never structural BBCode or HTML in the generated attribution.
        // row.author is semantic text, not encoded source. Escape its ampersands first:
        // a literal "&amp;" nickname must still be literal after metadata decodes one layer.
        val name = MiuixPostMetadata.escapeText(
            (row.author?.takeIf { it.isNotBlank() } ?: "未知用户").replace("&", "&amp;"),
        ).replace("[", "&#91;").replace("]", "&#93;")
        val uid = if (row.isanonymous) -1 else row.authorid.takeIf { ArticleRowPresentation.hasUser(row) }
        val attribution = if (row.isanonymous && ArticleRowPresentation.hasFloor(row)) "$name (${row.lou}楼)" else name
        return if (uid == null) attribution else "[uid=$uid]$attribution[/uid]"
    }
    @JvmStatic fun mention(row: ThreadRowInfo): String? = row.author?.takeIf {
        it.isNotBlank() && (row.isanonymous || ArticleRowPresentation.hasUser(row))
    }
}
