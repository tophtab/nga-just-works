package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.base.util.StringUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.IForumDecoder.Companion.IGNORE_CASE_TAG
import gov.anzong.androidnga.core.decode.IForumDecoder.Companion.ignoreCaseTag
import java.net.URI
import java.net.URISyntaxException
import java.util.regex.Pattern

/**
 * Created by Justwen on 2018/8/25.
 */
class ForumBasicDecoder : IForumDecoder {

    override fun decode(content: String?, htmlData: HtmlData?): String {
        if (StringUtils.isEmpty(content)) {
            return ""
        }
        var result = MiuixPostMetadata.normalizeReplyHeader(content)
        val ngaHost = htmlData?.getNGAHost()
        val metadata = if (htmlData != null && htmlData.isMiuixStyle) {
            MiuixPostMetadata.prepare(result, ngaHost)
        } else {
            MiuixPostMetadata.prepareClassic(result, ngaHost)
        }
        result = metadata.content
        // 旧的无上下文入口也要得到固定安全前缀；THREAD.PAGE 会在 HtmlData 上设置页面值。
        val attachmentsPrefix = htmlData?.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()

        val quoteStyle = STYLE_QUOTE

        val styleLeft = "<div style='float:left' >"
        val styleRight = "<div style='float:right' >"
        // The HTML parser owns entity decoding. Unescaping &amp; here would
        // decode encoded body text twice (for example &amp;lt; becomes &lt;).
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[l\\]", styleLeft)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/l\\]", endDiv)

        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[r\\]", styleRight)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/r\\]", endDiv)

        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[align=right\\]", styleAlignRight)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[align=left\\]", styleAlignLeft)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[align=center\\]", styleAlignCenter)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/align\\]", endDiv)

        // Keep the legacy incomplete triplet-header layout, but never let
        // coordinate wildcards reach across a PID-only tag or a nested quote.
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag +
                "\\[b\\]Reply to \\[pid=(\\d{1,50}),(\\d{1,50}),(\\d{1,50})\\]Reply\\[/pid\\] " +
                "((?:(?!\\[/?(?:b|quote)\\]).)+?)\\[/b\\]",
            "[quote][b]<a href='" + ngaHost + "read.php?searchpost=1&pid=\$1&tid=\$2' style='font-weight: bold;color:#3181f4'>[Reply]</a> \$4[/b][/quote]",
        )

        result = MiuixPostMetadata.preparePostLinks(result, metadata, ngaHost)

        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[quote\\]", quoteStyle)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/quote\\]", endDiv)

        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[code\\]", quoteStyle + "Code:")
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[code(.+?)\\]", quoteStyle)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/code\\]", endDiv)

        // Bare numeric Topic links are handled with PID links above. Do not
        // repair a mismatched [/pid] or accept an empty TID as a real target.
        // 转换 tag
        // [b]
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[b\\]", "<b>")
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/b\\]", "</b>")

        // item
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[item\\]", "<b>")
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/item\\]", "</b>")

        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[u\\]", "<u>")
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/u\\]", "</u>")

        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[s:(\\d+)\\]",
            "<img src='file:///android_asset/a\$1.gif'>",
        )
        result = result.replace(ignoreCaseTag + "<br/><br/>", "<br/>")
        // [url][/url]
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[url\\]/([^\\[|\\]]+)\\[/url\\]",
            "<a href=\"" + ngaHost + "\$1\" style='color:#3181f4'>" + ngaHost + "\$1</a>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[url\\]([^\\[|\\]]+)\\[/url\\]",
            "<a href=\"\$1\" style='color:#3181f4'>\$1</a>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[url=/([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]",
            "<a href=\"" + ngaHost + "\$1\" style='color:#3181f4'>\$2</a>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[url=([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]",
            "<a href=\"\$1\">\$2</a>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[uid=?(\\d{0,50})\\](.+?)\\[\\/uid\\]",
            "\$2",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "Post by\\s{0,}([^\\[\\s]{1,})\\s{0,}\\(",
            "Post by <a href='" + ngaHost + "nuke.php?func=ucp&username=\$1' style='font-weight: bold;color:#3181f4'>[\$1]</a> (",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[@(.{2,20}?)\\]",
            "<a href='" + ngaHost + "nuke.php?func=ucp&username=\$1' style='font-weight: bold;color:#3181f4'>[@\$1]</a>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[uid=-?(\\d{0,50})\\](.+?)\\[\\/uid\\]",
            "\$2",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[hip\\](.+?)\\[\\/hip\\]",
            "\$1",
        )
        // PID/TID links were validated and protected before legacy BBCode passes.
        // flash
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[flash\\](http[^\\[|\\]]+)\\[/flash\\]",
            "<a href=\"\$1\"><img src='file:///android_asset/flash.png' style= 'max-width:100%;' ></a>",
        )
        // color
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[color=([^\\[|\\]]+)\\]", styleColor)
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/color\\]", "</span>")

        // lessernuke
        result = StringUtils.replaceAll(result, "\\[lessernuke\\]", lesserNukeStyle)
        result = StringUtils.replaceAll(result, "\\[/lessernuke\\]", endDiv)

        // [table][/table]
        result = StringUtils.replaceAll(
            result,
            "\\[table](.*?)\\[/table]",
            "<div><table cellspacing='0px' class='default'><tbody>\$1</tbody></table></div>",
        )

        // [tr][/tr]
        result = StringUtils.replaceAll(result, "\\[tr](.*?)\\[/tr]", "<tr>\$1</tr>")
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td[ ]*(\\d+)\\]",
            "<td style='border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\scolspan(\\d+)\\swidth(\\d+)\\]",
            "<td colspan='\$1' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\swidth(\\d+)\\scolspan(\\d+)\\]",
            "<td colspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )

        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\swidth(\\d+)\\srowspan(\\d+)\\]",
            "<td rowspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\srowspan(\\d+)\\swidth(\\d+)\\]",
            "<td rowspan='\$1' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )

        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\scolspan(\\d+)\\srowspan(\\d+)\\swidth(\\d+)\\]",
            "<td colspan='\$1' rowspan='\$2' style='width:\$3%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\scolspan(\\d+)\\swidth(\\d+)\\srowspan(\\d+)\\]",
            "<td colspan='\$1' rowspan='\$3' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\srowspan(\\d+)\\scolspan(\\d+)\\swidth(\\d+)\\]",
            "<td rowspan='\$1' colspan='\$2' style='width:\$3%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\srowspan(\\d+)\\swidth(\\d+)\\scolspan(\\d+)\\]",
            "<td rowspan='\$1' colspan='\$3' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\swidth(\\d+)\\scolspan(\\d+)\\srowspan(\\d+)\\]",
            "<td rowspan='\$3' colspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\swidth(\\d+)\\srowspan(\\d+)\\scolspan(\\d+)\\]",
            "<td rowspan='\$2' colspan='\$3'  style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )

        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\scolspan=?(\\d+)\\]",
            "<td colspan='\$1' style='border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[td\\srowspan=?(\\d+)\\]",
            "<td rowspan='\$1' style='border-left:1px solid #aaa;border-bottom:1px solid #aaa;'>",
        )
        result = StringUtils.replaceAll(
            result,
            "\\[td\\]",
            "<td style='border-left:1px solid #aaa;border-bottom:1px solid #aaa;'>",
        )
        result = StringUtils.replaceAll(result, "\\[/td\\]", "</td>")
        // 处理表格外面的额外空行
        result = StringUtils.replaceAll(result, "<([/]?(table|tbody|tr|td))><br/>", "<\$1>")
        // [i][/i]
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[i\\]", "<i style=\"font-style:italic\">")
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/i\\]", "</i>")
        // [del][/del]
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[del\\]", "<del class=\"gray\">")
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/del\\]", "</del>")

        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[font=([^\\[|\\]]+)\\]",
            "<span style=\"font-family:\$1\">",
        )
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/font\\]", "</span>")

        // size
        result = StringUtils.replaceAll(
            result,
            ignoreCaseTag + "\\[size=(\\d+)%?\\]",
            "<span style=\"font-size:\$1%;line-height:\$1%\">",
        )
        result = StringUtils.replaceAll(result, ignoreCaseTag + "\\[/size\\]", "</span>")

        // [list][/list]
        // TODO: 2018/9/18  部分页面里和 collapse 标签有冲突 http://bbs.nga.cn/read.php?tid=14949699
        result = StringUtils.replaceAll(result, IGNORE_CASE_TAG + "\\[list\\](.+?)\\[/list\\]", "<ul>\$1</ul>")
        result = StringUtils.replaceAll(result, IGNORE_CASE_TAG + "\\[list\\]", "")
        result = StringUtils.replaceAll(result, IGNORE_CASE_TAG + "\\[/list\\]", "")
        result = StringUtils.replaceAll(result, IGNORE_CASE_TAG + "\\[\\*\\](.+?)<br/>", "<li>\$1</li>")

        // [h][/h]
        result = StringUtils.replaceAll(result, IGNORE_CASE_TAG + "\\[h](.+?)\\[/h]", "<b>\$1</b>")

        // [collapse][/collapse]
        result = StringUtils.replaceAll(
            result,
            "\\[collapse=(.*?)](.*?)\\[/collapse]",
            "<div><button onclick='toggleCollapse(this,\"\$1\")'>点击显示内容 : \$1</button><div name='collapse' class='collapse' style='display:none'>\$2</div></div>",
        )
        result = StringUtils.replaceAll(
            result,
            "\\[collapse](.*?)\\[/collapse]",
            "<div><button onclick='toggleCollapse(this)'>点击显示内容</button><div name='collapse' class='collapse'style='display:none' >\$1</div></div>",
        )

        // [flash=video]/flash]
        result = StringUtils.replaceAll(
            result,
            "\\[flash=video].(.*?)\\[/flash]",
            "<video src='" + attachmentsPrefix + "\$1' controls='controls'></video>",
        )

        // [flash=audio][/flash]"
        result = StringUtils.replaceAll(
            result,
            "\\[flash=audio].(.*?)\\[/flash]",
            "<audio src='" + attachmentsPrefix + "\$1&filename=nga_audio.mp3' controls='controls'></audio>",
        )

        result = decodeRelativeFlash(result, attachmentsPrefix)
        return metadata.restore(result)
    }

    companion object {
        private const val lesserNukeStyle =
            "<div style='border:1px solid #B63F32;margin:10px 10px 10px 10px;padding:10px' > <span style='color:#EE8A9E'>用户因此贴被暂时禁言，此效果不会累加</span><br/>"
        private const val styleAlignRight = "<div style='text-align:right' >"
        private const val styleAlignLeft = "<div style='text-align:left' >"
        private const val styleAlignCenter = "<div style='text-align:center' >"
        private const val styleColor = "<span style='color:\$1' >"
        private const val endDiv = "</div>"

        private const val STYLE_QUOTE = "<div class='quote' >"

        private val RELATIVE_FLASH = Pattern.compile(
            "(?i)\\[flash\\](\\./[^\\[\\]\\r\\n]*)\\[/flash\\]",
        )
        private val PERCENT_2E = Pattern.compile("(?i)%2e")

        private fun decodeRelativeFlash(content: String, attachmentsPrefix: String): String {
            val matcher = RELATIVE_FLASH.matcher(content)
            val result = StringBuilder(content.length)
            var cursor = 0
            while (matcher.find()) {
                val relative = matcher.group(1) ?: continue
                if (!isRelativeMediaPath(relative)) continue
                result.append(content, cursor, matcher.start())
                result.append("<video src='")
                    .append(escapeMediaAttribute(attachmentsPrefix + relative.substring(1)))
                    .append("' controls='controls'></video>")
                cursor = matcher.end()
            }
            return result.append(content, cursor, content.length).toString()
        }

        private fun isRelativeMediaPath(relative: String): Boolean {
            var offset = 0
            while (offset < relative.length) {
                val codePoint = relative.codePointAt(offset)
                if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) ||
                    Character.isISOControl(codePoint)
                ) return false
                offset += Character.charCount(codePoint)
            }
            return try {
                val uri = URI(relative)
                val path = uri.rawPath
                if (uri.scheme != null || uri.rawAuthority != null ||
                    path == null || !path.startsWith("./")
                ) return false
                for (segment in path.substring(2).split("/")) {
                    // Decode dots only for validation; preserve the original URL in output.
                    val dots = PERCENT_2E.matcher(segment).replaceAll(".")
                    if (dots.isEmpty() || dots == "." || dots == "..") return false
                }
                true
            } catch (_: URISyntaxException) {
                // An invalid candidate remains readable without breaking the other spans.
                false
            }
        }

        private fun escapeMediaAttribute(value: String): String {
            // Relative media, like body text, still carries one encoded HTML layer.
            return MiuixPostMetadata.escapeText(value)
        }
    }
}
