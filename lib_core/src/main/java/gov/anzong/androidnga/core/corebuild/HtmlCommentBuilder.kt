package gov.anzong.androidnga.core.corebuild

import gov.anzong.androidnga.common.util.FileUtils
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import gov.anzong.androidnga.core.decode.MiuixPostMetadata
import java.net.URI
import java.util.regex.Pattern

/**
 * Created by Justwen on 2018/8/28.
 */
open class HtmlCommentBuilder : IHtmlBuild {

    override fun build(htmlData: HtmlData): CharSequence {
        val commentList = htmlData.commentList
        if (commentList.isNullOrEmpty()) {
            return ""
        }
        if (htmlData.isMiuixStyle) return buildMiuixComments(htmlData)
        val ret = StringBuilder()
        for (comment in commentList) {
            val author = comment.author
            var avatarUrl = comment.avatarUrl
            if (avatarUrl.isNullOrEmpty()) {
                avatarUrl = "file:///android_asset/default_avatar.png"
            }
            var content: String? = stripReplyHeader(comment.content)
            val time = "(${comment.postTime})"
            content = ForumDecoder.decode(content, htmlData, null)
            ret.append(
                String.format(
                    "<tr><td width='10%%'> <img class='circle' src='%s' />  <span style='font-weight:bold'>%s %s</span>%s</td></tr>",
                    avatarUrl,
                    author,
                    time,
                    content,
                ),
            )
        }

        val htmlText = getFormattedHtml()
        return String.format(htmlText!!, ret.toString())
    }

    companion object {
        @Volatile
        private var sFormattedHtml: String? = null

        private val REPLY_HEADER: Pattern = Pattern.compile(
            "\\A\\[b\\]Reply to \\[pid=\\d+,\\d+,\\d+\\]Reply\\[/pid\\][\\s\\S]*?\\[/b\\]",
            Pattern.CASE_INSENSITIVE,
        )

        @JvmStatic
        fun stripReplyHeader(content: String?): String {
            if (content == null) return ""
            val header = REPLY_HEADER.matcher(content)
            return if (header.find()) content.substring(header.end()) else content
        }

        private fun stripMiuixReplyHeader(content: String?): String {
            return MiuixPostMetadata.stripLeadingCommentReplyHeader(content)
        }

        private fun getFormattedHtml(): String? {
            if (sFormattedHtml == null) {
                sFormattedHtml = FileUtils.readAssetToString("html/html_comment_template.html")
            }
            return sFormattedHtml
        }

        private fun buildMiuixComments(htmlData: HtmlData): String {
            val html = StringBuilder("<div class='comment-list'><div class='comment-title'>贴条</div>")
            for (comment in htmlData.commentList.orEmpty()) {
                html.append("<div class='comment-card'><div class='comment-meta'><img class='circle comment-avatar' alt='' src='")
                    .append(MiuixPostMetadata.escapeText(safeAvatar(comment.avatarUrl)))
                    .append("'/><span class='post-meta-author'>")
                    .append(MiuixPostMetadata.escapeText(comment.author))
                    .append("</span>")
                val time = comment.postTime
                if (!time.isNullOrEmpty()) {
                    html.append("<span class='post-meta-time'>(")
                        .append(MiuixPostMetadata.escapeText(time))
                        .append(")</span>")
                }
                html.append("</div><div class='comment-content'>")
                    .append(ForumDecoder.decode(stripMiuixReplyHeader(comment.content), htmlData, null))
                    .append("</div></div>")
            }
            return html.append("</div>").toString()
        }

        private fun safeAvatar(source: String?): String {
            if (source != null) {
                try {
                    val uri = URI.create(source)
                    if (("https".equals(uri.scheme, ignoreCase = true) || "http".equals(uri.scheme, ignoreCase = true)) &&
                        uri.host != null && uri.userInfo == null
                    ) {
                        return source
                    }
                } catch (_: IllegalArgumentException) {
                }
            }
            return "file:///android_asset/default_avatar.png"
        }
    }
}
