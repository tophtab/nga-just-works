package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.corebuild.HtmlBuilders
import gov.anzong.androidnga.core.data.HtmlData
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.regex.Matcher
import java.util.regex.Pattern
import kotlin.math.floor
import kotlin.math.roundToLong

object ForumDecoder {
    private const val IGNORE_CASE = "(?i)"
    private const val LESSER_NUKE_STYLE =
        "<div style='border:1px solid #B63F32;margin:10px 10px 10px 10px;padding:10px' > <span style='color:#EE8A9E'>用户因此贴被暂时禁言，此效果不会累加</span><br/>"
    private const val STYLE_QUOTE = "<div class='quote' >"
    private const val END_DIV = "</div>"

    private val RELATIVE_FLASH = Pattern.compile("(?i)\\[flash\\](\\./[^\\[\\]\\r\\n]*)\\[/flash\\]")
    private val EMOTICON = Pattern.compile("\\[s:([^\\[\\]:]*):([^\\[\\]]*)]")
    private val IMG_TAG = Pattern.compile("(?i)<img src='(http\\S+)'>")
    private val IMG_THUMB_STRIP = Regex("(http\\S+)\\.(png|jpg)\\.(thumb_s|medium|thumb|thumb_ss)\\.jpg")
    private val DICE_PATTERN = Pattern.compile("\\[dice].+?\\[/dice]")

    fun decode(rawData: String?, htmlData: HtmlData, urls: MutableList<String>? = null): String {
        var content = decodeBasic(rawData.orEmpty(), htmlData)
        content = decodeVote(content, htmlData)
        content = decodeAlbum(content, htmlData)
        content = decodeEmoticon(content)
        content = decodeImage(content, htmlData, urls)
        content = decodeDice(content, htmlData)
        return content
    }

    fun decodeBasic(rawData: String?, htmlData: HtmlData? = null): String {
        if (rawData.isNullOrEmpty()) return ""
        val host = ClassicPostMetadata.safeForumHost(htmlData?.getNGAHost())
        val hostPrefix = host ?: htmlData?.getNGAHost().orEmpty()
        var content = ClassicPostMetadata.normalizeReplyHeader(rawData)
        val metadata = ClassicPostMetadata.prepareClassic(content, host)
        content = metadata.content
        val attachmentsPrefix = htmlData?.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()

        content = content
            .replaceRegex("$IGNORE_CASE\\[l\\]", "<div style='float:left' >")
            .replaceRegex("$IGNORE_CASE\\[/l\\]", END_DIV)
            .replaceRegex("$IGNORE_CASE\\[r\\]", "<div style='float:right' >")
            .replaceRegex("$IGNORE_CASE\\[/r\\]", END_DIV)
            .replaceRegex("$IGNORE_CASE\\[align=right\\]", "<div style='text-align:right' >")
            .replaceRegex("$IGNORE_CASE\\[align=left\\]", "<div style='text-align:left' >")
            .replaceRegex("$IGNORE_CASE\\[align=center\\]", "<div style='text-align:center' >")
            .replaceRegex("$IGNORE_CASE\\[/align\\]", END_DIV)
            .replaceRegex(
                "$IGNORE_CASE\\[b\\]Reply to \\[pid=(\\d{1,50}),(\\d{1,50}),(\\d{1,50})\\]Reply\\[/pid\\] ((?:(?!\\[/?(?:b|quote)\\]).)+?)\\[/b\\]",
                "[quote][b]<a href='${hostPrefix}read.php?searchpost=1&pid=\$1&tid=\$2' style='font-weight: bold;color:#3181f4'>[Reply]</a> \$4[/b][/quote]",
            )

        content = ClassicPostMetadata.preparePostLinks(content, metadata, host)

        content = content
            .replaceRegex("$IGNORE_CASE\\[quote\\]", STYLE_QUOTE)
            .replaceRegex("$IGNORE_CASE\\[/quote\\]", END_DIV)
            .replaceRegex("$IGNORE_CASE\\[code\\]", "${STYLE_QUOTE}Code:")
            .replaceRegex("$IGNORE_CASE\\[code(.+?)\\]", STYLE_QUOTE)
            .replaceRegex("$IGNORE_CASE\\[/code\\]", END_DIV)
            .replaceRegex("$IGNORE_CASE\\[b\\]", "<b>")
            .replaceRegex("$IGNORE_CASE\\[/b\\]", "</b>")
            .replaceRegex("$IGNORE_CASE\\[item\\]", "<b>")
            .replaceRegex("$IGNORE_CASE\\[/item\\]", "</b>")
            .replaceRegex("$IGNORE_CASE\\[u\\]", "<u>")
            .replaceRegex("$IGNORE_CASE\\[/u\\]", "</u>")
            .replaceRegex("$IGNORE_CASE\\[s:(\\d+)\\]", "<img src='file:///android_asset/a\$1.gif'>")
            .replace("$IGNORE_CASE<br/><br/>", "<br/>")
            .replaceRegex(
                "$IGNORE_CASE\\[url\\]/([^\\[|\\]]+)\\[/url\\]",
                "<a href=\"${hostPrefix}\$1\" style='color:#3181f4'>${hostPrefix}\$1</a>",
            )
            .replaceRegex(
                "$IGNORE_CASE\\[url\\]([^\\[|\\]]+)\\[/url\\]",
                "<a href=\"\$1\" style='color:#3181f4'>\$1</a>",
            )
            .replaceRegex(
                "$IGNORE_CASE\\[url=/([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]",
                "<a href=\"${hostPrefix}\$1\" style='color:#3181f4'>\$2</a>",
            )
            .replaceRegex(
                "$IGNORE_CASE\\[url=([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]",
                "<a href=\"\$1\">\$2</a>",
            )
            .replaceRegex("$IGNORE_CASE\\[uid=?(\\d{0,50})\\](.+?)\\[/uid\\]", "\$2")
            .replaceRegex(
                "${IGNORE_CASE}Post by\\s*([^\\[\\s]+)\\s*\\(",
                "Post by <a href='${hostPrefix}nuke.php?func=ucp&username=\$1' style='font-weight: bold;color:#3181f4'>[\$1]</a> (",
            )
            .replaceRegex(
                "$IGNORE_CASE\\[@(.{2,20}?)\\]",
                "<a href='${hostPrefix}nuke.php?func=ucp&username=\$1' style='font-weight: bold;color:#3181f4'>[@\$1]</a>",
            )
            .replaceRegex("$IGNORE_CASE\\[uid=-?(\\d{0,50})\\](.+?)\\[/uid\\]", "\$2")
            .replaceRegex("$IGNORE_CASE\\[hip\\](.+?)\\[/hip\\]", "\$1")
            .replaceRegex(
                "$IGNORE_CASE\\[flash\\](http[^\\[|\\]]+)\\[/flash\\]",
                "<a href=\"\$1\"><img src='file:///android_asset/flash.png' style= 'max-width:100%;' ></a>",
            )
            .replaceRegex("$IGNORE_CASE\\[color=([^\\[|\\]]+)\\]", "<span style='color:\$1' >")
            .replaceRegex("$IGNORE_CASE\\[/color\\]", "</span>")
            .replaceRegex("\\[lessernuke\\]", LESSER_NUKE_STYLE)
            .replaceRegex("\\[/lessernuke\\]", END_DIV)
            .replaceRegex("\\[table](.*?)\\[/table]", "<div><table cellspacing='0px' class='default'><tbody>\$1</tbody></table></div>")
            .replaceRegex("\\[tr](.*?)\\[/tr]", "<tr>\$1</tr>")
            .replaceRegex("$IGNORE_CASE\\[td[ ]*(\\d+)\\]", "<td style='border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\scolspan(\\d+)\\swidth(\\d+)\\]", "<td colspan='\$1' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\swidth(\\d+)\\scolspan(\\d+)\\]", "<td colspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\swidth(\\d+)\\srowspan(\\d+)\\]", "<td rowspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\srowspan(\\d+)\\swidth(\\d+)\\]", "<td rowspan='\$1' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\scolspan(\\d+)\\srowspan(\\d+)\\swidth(\\d+)\\]", "<td colspan='\$1' rowspan='\$2' style='width:\$3%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\scolspan(\\d+)\\swidth(\\d+)\\srowspan(\\d+)\\]", "<td colspan='\$1' rowspan='\$3' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\srowspan(\\d+)\\scolspan(\\d+)\\swidth(\\d+)\\]", "<td rowspan='\$1' colspan='\$2' style='width:\$3%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\srowspan(\\d+)\\swidth(\\d+)\\scolspan(\\d+)\\]", "<td rowspan='\$1' colspan='\$3' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\swidth(\\d+)\\scolspan(\\d+)\\srowspan(\\d+)\\]", "<td rowspan='\$3' colspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\swidth(\\d+)\\srowspan(\\d+)\\scolspan(\\d+)\\]", "<td rowspan='\$2' colspan='\$3'  style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\scolspan=?(\\d+)\\]", "<td colspan='\$1' style='border-left:1px solid #aaa;border-bottom:1px solid #aaa'>")
            .replaceRegex("$IGNORE_CASE\\[td\\srowspan=?(\\d+)\\]", "<td rowspan='\$1' style='border-left:1px solid #aaa;border-bottom:1px solid #aaa;'>")
            .replaceRegex("\\[td\\]", "<td style='border-left:1px solid #aaa;border-bottom:1px solid #aaa;'>")
            .replaceRegex("\\[/td\\]", "</td>")
            .replaceRegex("<([/]?(table|tbody|tr|td))><br/>", "<\$1>")
            .replaceRegex("$IGNORE_CASE\\[i\\]", "<i style=\"font-style:italic\">")
            .replaceRegex("$IGNORE_CASE\\[/i\\]", "</i>")
            .replaceRegex("$IGNORE_CASE\\[del\\]", "<del class=\"gray\">")
            .replaceRegex("$IGNORE_CASE\\[/del\\]", "</del>")
            .replaceRegex("$IGNORE_CASE\\[font=([^\\[|\\]]+)\\]", "<span style=\"font-family:\$1\">")
            .replaceRegex("$IGNORE_CASE\\[/font\\]", "</span>")
            .replaceRegex("$IGNORE_CASE\\[size=(\\d+)%?\\]", "<span style=\"font-size:\$1%;line-height:\$1%\">")
            .replaceRegex("$IGNORE_CASE\\[/size\\]", "</span>")
            .replaceRegex("$IGNORE_CASE\\[list\\](.+?)\\[/list\\]", "<ul>\$1</ul>")
            .replaceRegex("$IGNORE_CASE\\[list\\]", "")
            .replaceRegex("$IGNORE_CASE\\[/list\\]", "")
            .replaceRegex("$IGNORE_CASE\\[\\*\\](.+?)<br/>", "<li>\$1</li>")
            .replaceRegex("$IGNORE_CASE\\[h](.+?)\\[/h]", "<b>\$1</b>")
            .replaceRegex(
                "\\[collapse=(.*?)](.*?)\\[/collapse]",
                "<div><button onclick='toggleCollapse(this,\"\$1\")'>点击显示内容 : \$1</button><div name='collapse' class='collapse' style='display:none'>\$2</div></div>",
            )
            .replaceRegex(
                "\\[collapse](.*?)\\[/collapse]",
                "<div><button onclick='toggleCollapse(this)'>点击显示内容</button><div name='collapse' class='collapse'style='display:none' >\$1</div></div>",
            )
            .replaceRegex("\\[flash=video].(.*?)\\[/flash]", "<video src='${attachmentsPrefix}\$1' controls='controls'></video>")
            .replaceRegex("\\[flash=audio].(.*?)\\[/flash]", "<audio src='${attachmentsPrefix}\$1&filename=nga_audio.mp3' controls='controls'></audio>")

        content = decodeRelativeFlash(content, attachmentsPrefix)
        return metadata.restore(content)
    }

    private fun decodeRelativeFlash(content: String, attachmentsPrefix: String): String {
        val matcher = RELATIVE_FLASH.matcher(content)
        val result = StringBuilder(content.length)
        var cursor = 0
        while (matcher.find()) {
            val relative = matcher.group(1) ?: continue
            if (!isRelativeMediaPath(relative)) continue
            result.append(content, cursor, matcher.start())
            result.append("<video src='")
                .append(ClassicPostMetadata.escapeText(attachmentsPrefix + relative.substring(1)))
                .append("' controls='controls'></video>")
            cursor = matcher.end()
        }
        return result.append(content, cursor, content.length).toString()
    }

    private fun isRelativeMediaPath(relative: String): Boolean {
        var offset = 0
        while (offset < relative.length) {
            val cp = relative.codePointAt(offset)
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.isISOControl(cp)) return false
            offset += Character.charCount(cp)
        }
        return try {
            val uri = URI(relative)
            val path = uri.rawPath ?: return false
            if (uri.scheme != null || uri.rawAuthority != null || !path.startsWith("./")) return false
            path.substring(2).split('/').none { segment ->
                val dots = segment.replace(Regex("(?i)%2e"), ".")
                dots.isEmpty() || dots == "." || dots == ".."
            }
        } catch (_: URISyntaxException) {
            false
        }
    }

    private fun decodeVote(source: String, htmlData: HtmlData): String {
        var content = source
        val attachmentsPrefix = htmlData.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
        if (content.contains("game_")) {
            content = content
                .replace("[randomblock]<br/>[fixsize height 52 width 50 90]", "<div class=\"fixblk\" style=\" clear: both; overflow: hidden; width: 100%;height:700px; box-shadow: rgb(0, 0, 0) 0px 0px 15px -8px inset; background: rgb(245, 232, 203); \"><br/><div style=\"margin: auto; overflow: hidden; position: relative; z-index: 0;height:52em; max-width: 90em; min-width: 28em; transform-origin: left top; transform: scale(0.496402, 0.496402);\">")
                .replace("[/randomblock]", "</div></div>")
                .replace("[randomblock]<br/>[fixsize height 10 width 30 90]", "<div class=\"fixblk\" style=\" clear: both; overflow: hidden; width: 511.667px; height: 171px; box-shadow: rgb(0, 0, 0) 0px 0px 15px -8px inset; background: rgb(245, 232, 203); \"><br/><div style=\"margin: auto; overflow: hidden; position: relative; z-index: 0;height:30em; max-width: 90em; min-width: 28em; transform-origin: left top; transform: scale(0.496402, 0.496402);\">")
                .replace("[style float left margin 1 0 1 1 width 9 height 7 background #b22222 align center border-radius 0.3 font 0 #fff]", "<div style=\"display:inline-block;float:left;margin:1em 0em 1em 1em;width:9em;height:7em;background:#b22222;text-align:center;border-radius:0.3em;color:#fff;\">")
                .replace("[style font 4 line-height 1.3 innerHTML &#36;votedata_voteavgvalue]", "<div style=\"display:inline-block;font-size:4em;line-height:1.3em;\">&#36;votedata_voteavgvalue")
                .replace("[style font 1 line-height 1.2]", "<div style=\"display:inline-block;font-size:1em;line-height:1.2em;\">")
                .replace("[style innerHTML &#36;votedata_usernum]", "<div style=\"display:inline-block;\">&#36;votedata_usernum")
                .replace("[style float left margin 1 0 1 1 color #444]", "<div style=\"display:inline-block;float:left;margin:1em 0em 1em 1em;color:#444;\">")
                .replace("[style align justify-all]", "<div style=\"display:inline-block;text-align:justify;text-align-last:justify;text-justify:inter-word;\">")
                .replace("[style font 3 #444 line-height 1 width 100%]", "<div style=\"display:inline-block;font-size:3em;color:#444;line-height:1em;width:100%;\">")
                .replace("[style width 100% line-height 2.5]", "<div style=\"display:inline-block;width:100%;line-height:2.5em;\">")
                .replace("[style line-height 1.5]", "<div style=\"display:inline-block;line-height:1.5em;\">")
                .replace("[style color #fff padding 0 0.5 background #0c7da8 border-radius 0.2]", "<div style=\"display:inline-block;color:#fff;padding:0em 0.5em;background:#0c7da8;border-radius:0.2em;\">")
                .replace("[style color #444 margin 0 1 1 1 float left clear both]", "<div style=\"display:inline-block;color:#444;margin:0em 1em 1em 1em;float:left;clear:both;\">")
                .replace("[comment game_title_image][style border-radius 0.3 width 50 src .", "<img src=\"$attachmentsPrefix")
                .replace("][/style][/comment game_title_image]", "\" style=\"display:inline-block;border-radius:0.3em;width:50em;\">")
                .replace("[style float left width 20]", "<div style=\"display:inline-block;float:left;width:20em;\">")
                .replace("[style float left]", "<div style=\"display:inline-block;float:left;\">")
                .replace("[style font 2 line-height 1.5]", "<div style=\"display:inline-block;font-size:2em;line-height:1.5em;\">")
                .replace("[style float left clear both]", "<div style=\"display:inline-block;float:left;clear:both;\">")
                .replace("[style font 2 #b22222 line-height 1.5]", "<div style=\"display:inline-block;font-size:2em;color:#b22222;line-height:1.5em;\">")
                .replace("[/style]<br/><br/><br/>", "</div><br/>")
                .replace("[/style]<br/><br/>", "</div><br/>")
                .replace("[/style]", "</div>")
            listOf(
                "[comment oth_title_alias]", "[/comment oth_title_alias]",
                "[comment oth_type_name]", "[/comment oth_type_name]",
                "[comment game_title_cn]", "[/comment game_title_cn]",
                "[comment oth_title_cn]", "[/comment oth_title_cn]",
                "[comment game_title]", "[/comment game_title]",
                "[comment game_release]", "[/comment game_release]",
                "[comment game_website]", "[/comment game_website]",
                "[symbol link]", "[stripbr]",
                "[comment game_type]", "[/comment game_type]",
                "[comment game_publisher]", "[/comment game_publisher]",
                "[comment game_devloper]", "[/comment game_devloper]",
            ).forEach { content = content.replace(it, "") }
        }
        val vote = htmlData.vote
        if (!vote.isNullOrEmpty()) {
            runCatching {
                val voteMap = HtmlBuilders.genVoteMap(vote)
                if (voteMap["type"] == "2") {
                    for (key in voteMap.keys) {
                        if (HtmlBuilders.isInteger(key)) {
                            val info = HtmlBuilders.getVoteScore(voteMap, key)
                            content = content
                                .replace("&#36;votedata_voteavgvalue", info[0])
                                .replace("&#36;votedata_usernum", info[1])
                        }
                    }
                }
            }
        }
        return content
    }

    private fun decodeAlbum(source: String, htmlData: HtmlData): String {
        var content = source
        val quoteStyle = if (htmlData.isDarkMode) {
            "<div style='background:#000000;padding:5px;border:1px solid #888' >"
        } else {
            "<div style='background:#E8E8E8;padding:5px;border:1px solid #888' >"
        }
        var startPos = content.indexOf("[album=")
        var endPos = content.indexOf("[/album]") + 8
        while (startPos in 0 until endPos) {
            val sup = content.substring(0, startPos)
            val sdown = content.substring(endPos)
            val salbum = content.substring(startPos, endPos)
            val title = salbum.replaceRegex("(?i)\\[album=(.*?)\\](.*?)\\[/album\\]", "\$1")
            var body = salbum.replaceRegex("(?i)\\[album=(.*?)\\](.*?)\\[/album\\]", "\$2")
            if (body.startsWith("<br/>")) body = "[img]${body.substring(5)}[/img]"
            body = body.replace("<br/>", "[/img]<br/><br/>[img]")
            content = "$sup<br/>${quoteStyle}相册列表:$title<br/><br/>$body</div>$sdown"
            startPos = content.indexOf("[album=")
            endPos = content.indexOf("[/album]") + 8
        }
        return content
    }

    private fun decodeEmoticon(source: String): String {
        val matcher = EMOTICON.matcher(source)
        val result = StringBuffer()
        while (matcher.find()) {
            val path = EmoticonUtils.resolveAssetPath(matcher.group(1), matcher.group(2)) ?: continue
            val attrs = if (EmoticonUtils.usesConfiguredWidth(path)) " class='emoticon invertFilter'" else ""
            matcher.appendReplacement(result, Matcher.quoteReplacement("<img$attrs src='file:///android_asset/$path'>"))
        }
        matcher.appendTail(result)
        return result.toString()
    }

    private fun decodeImage(source: String, htmlData: HtmlData, urls: MutableList<String>?): String {
        val attachmentsPrefix = htmlData.attachmentsPrefix ?: NgaImageHost.attachmentsPrefix()
        var content = NgaImageHost.normalizeLegacyHosts(source, attachmentsPrefix).orEmpty()
        content = content
            .replaceRegex("$IGNORE_CASE\\[img]\\s*\\.(/[^\\[|\\]]+)\\s*\\[/img]", "<a href='$attachmentsPrefix\$1'><img src='$attachmentsPrefix\$1'></a>")
            .replaceRegex("$IGNORE_CASE\\[img]\\s*(http[^\\[|\\]]+)\\s*\\[/img]", "<a href='\$1'><img src='\$1'></a>")
            .replaceRegex("(http\\S+)\\.gif\\.(thumb_s|medium|thumb|thumb_ss)\\.jpg", "\$1.gif")
            .replaceRegex("<a href='(http\\S+)\\.(png|jpg)\\.(thumb_s|medium|thumb|thumb_ss)\\.jpg'", "<a href='\$1.\$2'")

        val matcher = IMG_TAG.matcher(content)
        val showImage = htmlData.isShowImage
        while (matcher.find()) {
            val fullTag = matcher.group()
            val rawUrl = matcher.group(1) ?: continue
            val emoticonPath = EmoticonUtils.getPathByURI(rawUrl)
            if (emoticonPath != null) {
                content = content
                    .replace(fullTag, "<img class='emoticon' src='file:///android_asset/$emoticonPath' >")
                    .replace("<a href='$rawUrl'>", "")
            } else {
                if (!showImage) {
                    content = content.replace(fullTag, "<img src='file:///android_asset/ic_offline_image.png' >")
                }
                urls?.add(IMG_THUMB_STRIP.replaceFirst(rawUrl, "\$1.\$2"))
            }
        }
        return content
    }

    private fun decodeDice(source: String, htmlData: HtmlData): String {
        val uid = htmlData.uid?.toIntOrNull() ?: return source
        val pid = htmlData.pid?.toIntOrNull() ?: return source
        val tid = htmlData.tid?.toIntOrNull() ?: return source
        var txt = source
        var matcher = DICE_PATTERN.matcher(txt)
        if (!matcher.find()) return source

        var rndSeed = 0.0
        fun nextRnd(): Double {
            if (rndSeed == 0.0) {
                rndSeed = (uid + tid + pid).toDouble()
                if (rndSeed == 0.0) rndSeed = floor(Math.random() * 10000)
            }
            rndSeed = (rndSeed * 9301 + 49297) % 233280
            return rndSeed / 233280.0
        }

        do {
            val group = matcher.group(0).removePrefix("[dice]").removeSuffix("[/dice]")
            val diceStr = StringBuilder()
            val rx = StringBuilder()
            var sum = 0
            for (part in "+$group".split('+')) {
                if (part.isEmpty()) continue
                val tokens = part.split('d')
                if (tokens.size > 1) {
                    val count = if (tokens[0].isNotEmpty()) tokens[0].toIntOrNull() ?: 1 else 1
                    val faces = tokens[1].toIntOrNull() ?: 0
                    if (count > 10 || faces > 100000) {
                        sum = -1
                        diceStr.append("+OUT OF LIMIT")
                    }
                    repeat(count) {
                        val roll = floor(nextRnd() * faces) + 1
                        rx.append("+d").append(faces).append('(').append(roll.roundToLong()).append(')')
                        if (sum != -1) sum += roll.toInt()
                    }
                } else {
                    val bonus = tokens[0].trim().toIntOrNull() ?: 0
                    sum += bonus
                    rx.append('+').append(bonus)
                }
            }
            val expr = if (rx.isNotEmpty()) rx.substring(1) else ""
            diceStr.append("<p><b>ROLL:").append(group).append("</b>=").append(expr).append("=<b>").append(sum).append("</b></p>")
            txt = txt.replaceFirst(DICE_PATTERN.pattern().toRegex(), Regex.escapeReplacement(diceStr.toString()))
            matcher = DICE_PATTERN.matcher(txt)
        } while (matcher.find())
        return txt
    }

    private fun String.replaceRegex(pattern: String, replacement: String): String =
        Pattern.compile(pattern, Pattern.DOTALL).matcher(this).replaceAll(replacement)
}

internal object ClassicPostMetadata {
    private const val FLAGS = Pattern.CASE_INSENSITIVE
    private const val TARGET =
        "(?:\\[pid=\\d{1,50}(?:,\\d{1,50},\\d{1,50})?\\](?:Reply|回复)\\[/pid\\]|\\[tid=\\d{1,50}\\](?:Topic|主题)\\[/tid\\]|\\[(?:Topic|Reply|主题|回复)\\])"
    private const val TIMESTAMP = "\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?"
    private const val HEADER_TEXT =
        "(?:(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])|(?!(?:\\[/?(?:quote|b)\\]|</?b>|\\[uid=-?\\d{1,50}\\]))[\\s\\S])*?\\($TIMESTAMP\\)\\s*[:：]?\\s*"

    private val METADATA_HEADER = Pattern.compile(
        "(?:(\\[quote\\]\\s*)(?:($TARGET)\\s*)?\\[b\\]($HEADER_TEXT)\\[/b\\]|\\[b\\]((?:Reply\\s+to|回复|回应)\\s*$HEADER_TEXT)\\[/b\\])",
        FLAGS,
    )
    private val HTML_REPLY_HEADER = Pattern.compile(
        "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])|<b>((?:Reply\\s+to|回复|回应)\\s*$TARGET\\s*(?:$HEADER_TEXT|[^<]*?))</b>",
        FLAGS,
    )
    private val HEADER = Pattern.compile(
        "\\A(?:(?:Reply\\s+to|回复|回应)\\s*(?<target>$TARGET)\\s*)?(?<by>Post\\s*by|发表者|发布者|作者)\\s+(?<author>[\\s\\S]+?)\\s+\\((?<time>$TIMESTAMP)\\)\\s*[:：]?\\s*\\z",
        FLAGS,
    )
    private val UID = Pattern.compile("\\A\\[uid=(-?\\d{1,50})\\]([\\s\\S]*?)\\[/uid\\]\\z", FLAGS)
    private val AUTHOR_ENTITY = Pattern.compile("&(amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);")
    private val PID = Pattern.compile("\\[pid=(\\d+)(?:,(\\d+),(\\d+))?\\].*", FLAGS)
    private val TID = Pattern.compile("\\[tid=(\\d+)\\].*", FLAGS)
    private val POST_LINK = Pattern.compile(
        "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])|\\[pid=(?<pid>\\d{1,50})(?:,(?<replyTid>\\d{1,50}),(?<page>\\d{1,50}))?\\](?<replyText>[^\\[\\]]*)\\[/pid\\]|\\[tid=(?<tid>\\d{1,50})\\](?<topicText>[^\\[\\]]*)\\[/tid\\]",
        FLAGS,
    )
    private val UNESCAPED_AMP = Regex("&(?!(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)")

    fun normalizeReplyHeader(source: String): String {
        val matcher = HTML_REPLY_HEADER.matcher(source)
        val out = StringBuffer()
        while (matcher.find()) {
            val inner = matcher.group(1) ?: continue
            matcher.appendReplacement(out, Matcher.quoteReplacement("[b]$inner[/b]"))
        }
        matcher.appendTail(out)
        return out.toString()
    }

    fun prepareClassic(source: String, safeHost: String?): Prepared {
        val prepared = Prepared(source)
        val candidate = METADATA_HEADER.matcher(source)
        val out = StringBuffer()
        while (candidate.find()) {
            val quoted = candidate.group(1) != null
            val text = candidate.group(if (quoted) 3 else 4) ?: continue
            val outerTarget = if (quoted) candidate.group(2) else null
            val header = recognizedHeader(text, outerTarget) ?: continue
            val target = outerTarget ?: header.group("target")
            val attribution = "${header.group("by")} ${classicAuthor(header.group("author"), safeHost)}${escapeText(text.substring(header.end("author")))}"
            val reply = if (target == null) "" else "${classicTarget(target, safeHost)} "
            val formatted = "<b>${if (isTopic(target)) "Reply to " else ""}$reply$attribution</b>"
            val html = when {
                quoted -> "${reply}<b>$attribution</b>"
                isTopic(target) -> formatted
                else -> "<div class='quote' >$formatted</div>"
            }
            val replacement = (if (quoted) candidate.group(1) else "") + prepared.protect(html)
            candidate.appendReplacement(out, Matcher.quoteReplacement(replacement))
        }
        candidate.appendTail(out)
        prepared.content = out.toString()
        return prepared
    }

    fun preparePostLinks(source: String, prepared: Prepared, safeHost: String?): String {
        val link = POST_LINK.matcher(source)
        val out = StringBuffer()
        while (link.find()) {
            val pid = link.group("pid")
            val tid = link.group("tid")
            if (pid == null && tid == null) continue
            val rawText = link.group(if (pid == null) "topicText" else "replyText").orEmpty()
            val text = rawText.ifEmpty { if (pid == null) "Topic" else "Reply" }
            val replyTid = link.group("replyTid")
            val path = when {
                pid == null -> "read.php?tid=$tid"
                replyTid == null -> "read.php?pid=$pid"
                else -> "read.php?searchpost=1&pid=$pid&tid=$replyTid"
            }
            val name = authorName(text)
            val html = if (safeHost == null) "[${displayText(name)}]" else classicLink(safeHost + path, name)
            link.appendReplacement(out, Matcher.quoteReplacement(prepared.protect(html)))
        }
        link.appendTail(out)
        return out.toString()
    }

    fun safeForumHost(host: String?): String? {
        if (host.isNullOrBlank()) return null
        return try {
            val uri = URI.create(host)
            val validScheme = uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)
            if (!validScheme || uri.host == null || uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null) {
                null
            } else if (host.endsWith("/")) {
                host
            } else {
                "$host/"
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun escapeText(text: String?): String {
        if (text == null) return ""
        return text
            .replace(UNESCAPED_AMP, "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("'", "&#39;")
            .replace("\"", "&quot;")
    }

    private fun recognizedHeader(source: String, outerTarget: String?): Matcher? {
        val header = HEADER.matcher(source)
        if (!header.matches() || (outerTarget != null && header.group("target") != null)) return null
        val author = header.group("author")
        if (author.startsWith("[uid=", ignoreCase = true) && !UID.matcher(author).matches()) return null
        return header
    }

    private fun classicAuthor(source: String, host: String?): String {
        val uid = UID.matcher(source)
        val hasUid = uid.matches()
        val bracketed = source.startsWith("[") && source.endsWith("]")
        val name = authorName(
            when {
                hasUid -> uid.group(2)
                bracketed -> source.substring(1, source.length - 1)
                else -> source
            },
        )
        val anonymous = hasUid && (uid.group(1).startsWith("-") || uid.group(1).all { it == '0' })
        return if (host == null || anonymous || (bracketed && !hasUid)) {
            displayText(name)
        } else {
            classicLink("${host}nuke.php?func=ucp&username=${URLEncoder.encode(name, StandardCharsets.UTF_8.name())}", name)
        }
    }

    private fun classicTarget(source: String, host: String?): String {
        val pid = PID.matcher(source)
        val tid = TID.matcher(source)
        val path = when {
            pid.matches() -> if (pid.group(2) == null) "read.php?pid=${pid.group(1)}" else "read.php?searchpost=1&pid=${pid.group(1)}&tid=${pid.group(2)}"
            tid.matches() -> "read.php?tid=${tid.group(1)}"
            else -> null
        }
        val label = if (isTopic(source)) "Topic" else "Reply"
        return if (host == null || path == null) "[$label]" else classicLink(host + path, label)
    }

    private fun classicLink(href: String, text: String): String {
        val safeHref = href.replace("'", "&#39;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
        return "<a href='$safeHref' style='font-weight: bold;color:#3181f4'>[${displayText(text)}]</a>"
    }

    private fun isTopic(source: String?): Boolean =
        source != null && (TID.matcher(source).matches() || source.equals("[Topic]", ignoreCase = true) || source == "[主题]")

    private fun displayText(text: String): String =
        escapeText(text.replace("&", "&amp;")).replace("[", "&#91;").replace("]", "&#93;")

    private fun authorName(source: String): String {
        val entities = AUTHOR_ENTITY.matcher(source)
        val out = StringBuffer()
        while (entities.find()) {
            val entity = entities.group(1)
            val decoded = when (entity) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                else -> {
                    val cp = if (entity.startsWith("#x")) entity.substring(2).toIntOrNull(16) else entity.substring(1).toIntOrNull(10)
                    if (cp != null && Character.isValidCodePoint(cp) && cp != 0 && cp !in Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code) {
                        String(Character.toChars(cp))
                    } else {
                        entities.group()
                    }
                }
            }
            entities.appendReplacement(out, Matcher.quoteReplacement(decoded))
        }
        entities.appendTail(out)
        return out.toString()
    }

    class Prepared(source: String) {
        var content: String = source
        private val prefix: String = run {
            var candidate = "\uE000miuix-metadata:"
            while (source.contains(candidate)) candidate += ":"
            candidate
        }
        private val fragments = ArrayList<String>()

        fun protect(html: String): String {
            val token = "$prefix${fragments.size}\uE001"
            fragments.add(html)
            return token
        }

        fun restore(html: String): String {
            val matcher = Pattern.compile("${Pattern.quote(prefix)}([0-9]+)\uE001").matcher(html)
            val restored = StringBuffer()
            while (matcher.find()) {
                val index = matcher.group(1)?.toIntOrNull()
                val replacement = if (index != null && index in fragments.indices) fragments[index] else matcher.group()
                matcher.appendReplacement(restored, Matcher.quoteReplacement(replacement))
            }
            matcher.appendTail(restored)
            return restored.toString()
        }
    }
}
