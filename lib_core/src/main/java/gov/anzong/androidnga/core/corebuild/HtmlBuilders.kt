package gov.anzong.androidnga.core.corebuild

import gov.anzong.androidnga.common.util.FileUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder
import java.util.regex.Pattern
import kotlin.math.roundToInt

object HtmlBuilders {
    private val REPLY_HEADER = Pattern.compile(
        "\\A\\[b\\]Reply to \\[pid=\\d+,\\d+,\\d+\\]Reply\\[/pid\\][\\s\\S]*?\\[/b\\]",
        Pattern.CASE_INSENSITIVE,
    )
    private val INTEGER_REGEX = Regex("^\\d+$")

    private const val FALLBACK_COMMENT_TEMPLATE =
        "<br/><br/>评论<hr/><br/>\n<table border='1'>\n" +
            "    <style scoped>\n" +
            "\t\t    table {border-collapse:collapse;word-break:break-all; border:1px solid #a1a1a1}\n" +
            "\t\t    td {padding:8px}\n" +
            "\t\t\timg.circle { width:32px;height:32px;border-radius:32px;vertical-align:middle}\n" +
            "\t</style>\n" +
            "    %s\n</table>"

    private val commentTemplate: String by lazy {
        runCatching { FileUtils.readAssetToString("html/html_comment_template.html") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_COMMENT_TEMPLATE
    }

    fun build(builder: StringBuilder, htmlData: HtmlData, images: MutableList<String>?) {
        builder.append(buildComments(htmlData))
        builder.append(buildAttachments(htmlData, images))
        builder.append(buildSignature(htmlData))
        builder.append(buildVote(htmlData))
    }

    private fun buildComments(htmlData: HtmlData): String {
        val comments = htmlData.commentList.orEmpty()
        if (comments.isEmpty()) return ""
        val rows = StringBuilder()
        for (comment in comments) {
            val author = comment.author.orEmpty()
            val avatarUrl = comment.avatarUrl?.takeIf { it.isNotEmpty() } ?: "file:///android_asset/default_avatar.png"
            val stripped = stripReplyHeader(comment.content)
            val decoded = ForumDecoder.decode(stripped, htmlData, null)
            val time = "(${comment.postTime.orEmpty()})"
            rows.append("<tr><td width='10%'> <img class='circle' src='$avatarUrl' />  <span style='font-weight:bold'>$author $time</span>$decoded</td></tr>")
        }
        return String.format(commentTemplate, rows.toString())
    }

    private fun stripReplyHeader(content: String?): String {
        if (content == null) return ""
        val matcher = REPLY_HEADER.matcher(content)
        return if (matcher.find()) content.substring(matcher.end()) else content
    }

    private fun buildAttachments(htmlData: HtmlData, images: MutableList<String>?): String {
        val list = htmlData.attachmentList.orEmpty()
        if (list.isEmpty()) return ""
        val ret = StringBuilder()
        ret.append("<br/><br/>附件<hr/><br/>")
        ret.append("<table style='border:1px solid #b9986e;padding:10px;color:#6b2d25;font-size:10'><tbody>")
        val prefix = htmlData.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
        var imageCount = 0
        for (attach in list) {
            val url = attach.attachUrl.orEmpty()
            when {
                url.contains("mp3") -> ret.append("<tr><td><a href='$prefix/$url'>nga_audio.mp3</a></td></tr>")
                url.contains("mp4") -> ret.append("<tr><td><a href='$prefix/$url'>nga_video.mp4</a></td></tr>")
                else -> {
                    imageCount++
                    val fullUrl = "$prefix/$url"
                    val thumbUrl = if (attach.thumb == "1") "$fullUrl.thumb.jpg" else fullUrl
                    ret.append("<tr><td>")
                        .append("<button id='show$imageCount' class='attach-show' type='button' onclick='displayImg($imageCount,\"$thumbUrl\")'>点击显示附件</button>")
                        .append("<a href=$fullUrl><img style='max-width:100%'; id='img$imageCount'/></a>")
                        .append("</td></tr>")
                    if (images != null && fullUrl !in images) images.add(fullUrl)
                }
            }
        }
        if (imageCount > 0) {
            ret.append("<script> function displayImg(a,b){ document.getElementById('img'+a).src=b; document.getElementById('show' + a).style.display='none'; } </script>")
        }
        ret.append("</tbody></table>")
        return ret.toString()
    }

    private fun buildSignature(htmlData: HtmlData): String {
        val signature = htmlData.signature
        if (signature.isNullOrEmpty()) return ""
        return "<br/></br>签名<hr/><br/>${ForumDecoder.decode(signature, htmlData, null)}"
    }

    private fun buildVote(htmlData: HtmlData): String {
        val vote = htmlData.vote
        if (vote.isNullOrEmpty()) return ""
        return runCatching {
            val voteMap = genVoteMap(vote)
            val voteType = voteMap["type"]
            val out = StringBuilder("<br/><hr/>")
            if (voteType == null || voteType == "1") {
                out.append("<div style=color:red;>本楼有投票/投注内容，在菜单中点击投票/投注按钮</div><br/>")
            }
            out.append("<div>")
            for (key in voteMap.keys) {
                if (!isInteger(key)) continue
                when (voteType) {
                    null, "1" -> {
                        val count = voteMap["_$key"]?.split(',')?.firstOrNull().orEmpty()
                        out.append("<div>").append(voteMap[key]).append("&emsp;").append(count).append("人</div>")
                    }
                    "2" -> {
                        val score = getVoteScore(voteMap, key)
                        out.append("总分：").append(score[0]).append("分<br/>共计").append(score[1]).append("人评分</div>")
                    }
                    "3" -> out.append("总分：").append(voteMap[key]).append("</div>")
                }
            }
            out.toString()
        }.getOrElse {
            "<br/><hr/>本楼有投票/投注内容,长按本楼在菜单中点击投票/投注按钮"
        }
    }

    fun genVoteMap(vote: String): Map<String, String> {
        val parts = vote.split('~')
        val map = LinkedHashMap<String, String>()
        var i = 0
        while (i + 1 < parts.size) {
            map[parts[i]] = parts[i + 1]
            i += 2
        }
        return map
    }

    fun getVoteScore(voteMap: Map<String, String>, voteId: String): Array<String> {
        val arr = voteMap["_$voteId"].orEmpty().split(',')
        val max = voteMap["max"]?.toFloatOrNull() ?: 1f
        val voters = arr.getOrNull(0)?.toFloatOrNull() ?: 1f
        val sum = arr.getOrNull(1)?.toFloatOrNull() ?: 0f
        val avg = ((sum * 1000f) / (voters * max)).roundToInt() / 100f
        return arrayOf(avg.toString(), arr.getOrNull(0).orEmpty())
    }

    fun isInteger(str: String): Boolean = INTEGER_REGEX.matches(str)
}
