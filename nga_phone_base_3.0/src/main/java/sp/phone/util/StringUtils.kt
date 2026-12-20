package sp.phone.util

import android.annotation.SuppressLint
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.common.util.NgaImageHost
import sp.phone.http.bean.StringFindResult
import sp.phone.theme.ThemeManager
import java.io.IOException
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

@SuppressLint("SimpleDateFormat")
object StringUtils {

    const val key: String = "asdfasdf"
    private const val lesserNukeStyle =
        "<div style='border:1px solid #B63F32;margin:10px 10px 10px 10px;padding:10px' > <span style='color:#EE8A9E'>用户因此贴被暂时禁言，此效果不会累加</span><br/>"
    private const val styleAlignRight = "<div style='text-align:right' >"
    private const val styleAlignLeft = "<div style='text-align:left' >"
    private const val styleAlignCenter = "<div style='text-align:center' >"
    private const val styleColor = "<span style='color:\$1' >"
    private const val ignoreCaseTag = "(?i)"
    private const val endDiv = "</div>"

    /**
     * 验证是否是邮箱
     */
    @JvmStatic
    fun isEmail(email: String?): Boolean {
        if (isEmpty(email)) return false
        val pattern1 = "^([a-z0-9A-Z]+[-_|\\.]?)+[a-z0-9A-Z_]@([a-z0-9A-Z]+(-[a-z0-9A-Z]+)?\\.)+[a-zA-Z]{2,}$"
        val pattern = Pattern.compile(pattern1)
        val mat = pattern.matcher(email!!)
        return mat.find()
    }

    /**
     * 判断是否是 "" 或者 null
     */
    @JvmStatic
    fun isEmpty(str: String?): Boolean = str.isNullOrEmpty()

    /* 给候总客户端乱码加适配 */
    @JvmStatic
    fun unescape(src: String?): String {
        if (src.isNullOrEmpty()) return ""
        val tmp = StringBuffer()
        tmp.ensureCapacity(src.length)
        var lastPos = 0
        var pos: Int
        val patternStr = "[A-Fa-f0-9]{4}"
        while (lastPos < src.length) {
            pos = src.indexOf("%", lastPos)
            if (pos == lastPos) {
                if (pos > src.length - 3) {
                    tmp.append(src.substring(pos, src.length))
                    lastPos = pos + 3
                } else {
                    if (src[pos + 1] == 'u') {
                        try {
                            if (Pattern.matches(patternStr, src.substring(pos + 2, pos + 6))) {
                                val ch = src.substring(pos + 2, pos + 6).toInt(16).toChar()
                                tmp.append(ch)
                                lastPos = pos + 6
                            } else {
                                tmp.append(src.substring(pos, pos + 3))
                                lastPos = pos + 3
                            }
                        } catch (_: Exception) {
                            tmp.append(src.substring(pos, pos + 3))
                            lastPos = pos + 3
                        }
                    } else {
                        try {
                            val ch = src.substring(pos + 1, pos + 3).toInt(16).toChar()
                            tmp.append(ch)
                            lastPos = pos + 3
                        } catch (_: Exception) {
                            tmp.append(src.substring(pos, pos + 3))
                            lastPos = pos + 3
                        }
                    }
                }
            } else {
                if (pos == -1) {
                    tmp.append(src.substring(lastPos))
                    lastPos = src.length
                } else {
                    tmp.append(src.substring(lastPos, pos))
                    lastPos = pos
                }
            }
        }
        return tmp.toString()
    }

    /**
     * yy-M-dd hh:mm
     */
    @JvmStatic
    fun sDateToLong(sDate: String?): Long {
        val df: DateFormat = SimpleDateFormat("yy-M-dd hh:mm")
        var date: Date? = null
        try {
            if (sDate != null) {
                date = df.parse(sDate)
            }
        } catch (e: ParseException) {
            e.printStackTrace()
        }
        return date!!.time
    }

    @JvmStatic
    fun isNumer(str: String?): Boolean {
        if (str == null) return false
        val pattern = Pattern.compile("[0-9]*")
        return pattern.matcher(str).matches()
    }

    @JvmStatic
    fun parseLong(str: String?): Long? {
        if (str == null) return null
        return if (str.isEmpty()) 0L else str.toLong()
    }

    @JvmStatic
    fun sDateToLong(sDate: String?, dateFormat: String): Long {
        val df: DateFormat = SimpleDateFormat(dateFormat)
        var date: Date? = Date()
        try {
            if (sDate != null) {
                date = df.parse(sDate)
            }
        } catch (e: ParseException) {
            e.printStackTrace()
        }
        return date!!.time
    }

    @JvmStatic
    fun encodeUrl(s: String?, charset: String?): String? =
        UriEncoderWithCharset.encode(s, null, charset)

    @JvmStatic
    fun parseHTML(s: String?): String {
        var result = s ?: return ""
        // 转换字体
        if (result.indexOf("[quote]") != -1) {
            result = result.replace("[quote]", "")
            result = result.replace("[/quote]", "</font><font color='#1d2a63' size='10'>")
            result = result.replace("[b]", "<font color='red' size='1'>")
            result = result.replace("[/b]", "</font>")
            result = result.replace("<br/><br/>", "<br/>")
            result = result.replace("<br/><br/>", "<br/>")
            result = result.replace("[/pid]", "<font color='blue' size='2'>")
            result = "$result</font>"
        } else {
            result = "<font color='#1d2a63' size='10'>$result</font>"
        }
        // 转换 表情
        result = result.replace(Regex("(\\[s:\\d\\])"), "<img src='\$1'>")
        return result
    }

    @JvmStatic
    fun decodealbum(s: String, quotediv: String): String {
        var result = s
        var startpos = result.indexOf("[album=")
        var endpos = result.indexOf("[/album]") + 8
        var sup: String
        var sdown = ""
        var salbum: String
        var stemp: String
        var stitle: String
        while (startpos < endpos && startpos >= 0) {
            sup = result.substring(0, startpos)
            if (endpos >= 0) {
                sdown = result.substring(endpos, result.length)
            }
            salbum = result.substring(startpos, endpos)
            stitle = salbum.replace(Regex("(?i)\\[album=(.*?)\\](.*?)\\[/album\\]"), "\$1")
            stemp = salbum.replace(Regex("(?i)\\[album=(.*?)\\](.*?)\\[/album\\]"), "\$2")
            if (stemp.startsWith("<br/>")) {
                stemp = "[img]${stemp.substring(5)}[/img]"
            }
            stitle = "相册列表:$stitle<br/>"
            stemp = stemp.replace(Regex("<br/>"), "[/img]<br/><br/>[img]")
            stemp = "<br/>$quotediv$stitle<br/>$stemp</div>"
            result = sup + stemp + sdown
            startpos = result.indexOf("[album=")
            endpos = result.indexOf("[/album]") + 8
        }
        return result
    }

    @JvmStatic
    fun decodeForumTag(
        ret: String?,
        showImage: Boolean,
        imageQuality: Int,
        imageUrls: MutableList<String>?,
    ): String {
        if (ret.isNullOrEmpty()) return ""
        // 这是与 ForumImageDecoder 并行的另一条老解码路径，需独立做一次旧图床归一化，
        // 否则走这条路的历史帖子仍然写死着已死的域名。
        var result = NgaImageHost.normalizeLegacyHosts(ret) ?: ""
        var quoteStyle = "<div style='background:#E8E8E8;padding:5px;border:1px solid #888' >"
        if (ThemeManager.getInstance().isNightMode()) {
            quoteStyle = "<div style='background:#000000;padding:5px;border:1px solid #888' >"
        }

        val styleLeft = "<div style='float:left' >"
        val styleRight = "<div style='float:right' >"
        result = decodealbum(result, quoteStyle)
        result = result.replace(Regex("$ignoreCaseTag&amp;"), "&")
        result = result.replace(Regex("$ignoreCaseTag\\[l\\]"), styleLeft)
        result = result.replace(Regex("$ignoreCaseTag\\[/l\\]"), endDiv)

        result = result.replace(Regex("$ignoreCaseTag\\[r\\]"), styleRight)
        result = result.replace(Regex("$ignoreCaseTag\\[/r\\]"), endDiv)

        result = result.replace(Regex("$ignoreCaseTag\\[align=right\\]"), styleAlignRight)
        result = result.replace(Regex("$ignoreCaseTag\\[align=left\\]"), styleAlignLeft)
        result = result.replace(Regex("$ignoreCaseTag\\[align=center\\]"), styleAlignCenter)
        result = result.replace(Regex("$ignoreCaseTag\\[/align\\]"), endDiv)

        result = result.replace(
            Regex("$ignoreCaseTag\\[b\\]Reply to \\[pid=(.+?),(.+?),(.+?)\\]Reply\\[/pid\\] (.+?)\\[/b\\]"),
            "[quote]Reply to [b]<a href='${Utils.getNGAHost()}read.php?searchpost=1&pid=\$1' style='font-weight: bold;'>[Reply]</a> \$4[/b][/quote]",
        )

        result = result.replace(
            Regex("$ignoreCaseTag\\[pid=(.+?),(.+?),(.+?)\\]Reply\\[/pid\\]"),
            "<a href='${Utils.getNGAHost()}read.php?searchpost=1&pid=\$1' style='font-weight: bold;'>[Reply]</a>",
        )

        result = result.replace(Regex("$ignoreCaseTag\\[quote\\]"), quoteStyle)
        result = result.replace(Regex("$ignoreCaseTag\\[/quote\\]"), endDiv)

        result = result.replace(Regex("$ignoreCaseTag\\[code\\]"), "${quoteStyle}Code:")
        result = result.replace(Regex("$ignoreCaseTag\\[code(.+?)\\]"), quoteStyle)
        result = result.replace(Regex("$ignoreCaseTag\\[/code\\]"), endDiv)

        // topic
        result = result.replace(Regex("$ignoreCaseTag\\[tid=\\d+\\]Topic\\[/pid\\]"), "Topic")
        result = result.replace(
            Regex("$ignoreCaseTag\\[tid=?(\\d{0,50})\\]Topic\\[/tid\\]"),
            "<a href='${Utils.getNGAHost()}read.php?tid=\$1' style='font-weight: bold;'>[Topic]</a>",
        )

        // 转换 tag
        // [b]
        result = result.replace(Regex("$ignoreCaseTag\\[b\\]"), "<b>")
        result = result.replace(Regex("$ignoreCaseTag\\[/b\\]"), "</b>")

        // item
        result = result.replace(Regex("$ignoreCaseTag\\[item\\]"), "<b>")
        result = result.replace(Regex("$ignoreCaseTag\\[/item\\]"), "</b>")

        result = result.replace(Regex("$ignoreCaseTag\\[u\\]"), "<u>")
        result = result.replace(Regex("$ignoreCaseTag\\[/u\\]"), "</u>")

        result = result.replace(
            Regex("$ignoreCaseTag\\[s:(\\d+)\\]"),
            "<img src='file:///android_asset/a\$1.gif'>",
        )
        result = buildEmoticonImage(result)
        result = result.replace("$ignoreCaseTag<br/><br/>", "<br/>")
        // [url][/url]
        result = result.replace(
            Regex("$ignoreCaseTag\\[url\\]/([^\\[|\\]]+)\\[/url\\]"),
            "<a href=\"${Utils.getNGAHost()}\$1\">${Utils.getNGAHost()}\$1</a>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[url\\]([^\\[|\\]]+)\\[/url\\]"),
            "<a href=\"\$1\">\$1</a>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[url=/([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]"),
            "<a href=\"${Utils.getNGAHost()}\$1\">\$2</a>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[url=([^\\[|\\]]+)\\]\\s*(.+?)\\s*\\[/url\\]"),
            "<a href=\"\$1\">\$2</a>",
        )
        result = result.replace(Regex("$ignoreCaseTag\\[uid=?(\\d{0,50})\\](.+?)\\[\\/uid\\]"), "\$2")
        result = result.replace(
            Regex("${ignoreCaseTag}Post by\\s{0,}([^\\[\\s]{1,})\\s{0,}\\("),
            "Post by <a href='${Utils.getNGAHost()}nuke.php?func=ucp&username=\$1' style='font-weight: bold;'>[\$1]</a> (",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[@(.{2,20}?)\\]"),
            "<a href='${Utils.getNGAHost()}nuke.php?func=ucp&username=\$1' style='font-weight: bold;'>[@\$1]</a>",
        )
        result = result.replace(Regex("$ignoreCaseTag\\[uid=-?(\\d{0,50})\\](.+?)\\[\\/uid\\]"), "\$2")
        result = result.replace(Regex("$ignoreCaseTag\\[hip\\](.+?)\\[\\/hip\\]"), "\$1")
        result = result.replace(
            Regex("$ignoreCaseTag\\[tid=?(\\d{0,50})\\](.+?)\\[/tid\\]"),
            "<a href='${Utils.getNGAHost()}read.php?tid=\$1' style='font-weight: bold;'>[\$2]</a>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[pid=(.+?)\\]\\[/pid\\]"),
            "<a href='${Utils.getNGAHost()}read.php?pid=\$1' style='font-weight: bold;'>[Reply]</a>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[pid=(.+?)\\](.+?)\\[/pid\\]"),
            "<a href='${Utils.getNGAHost()}read.php?pid=\$1' style='font-weight: bold;'>[\$2]</a>",
        )
        // flash
        result = result.replace(
            Regex("$ignoreCaseTag\\[flash\\](http[^\\[|\\]]+)\\[/flash\\]"),
            "<a href=\"\$1\"><img src='file:///android_asset/flash.png' style= 'max-width:100%;' ></a>",
        )
        // color
        result = result.replace(Regex("$ignoreCaseTag\\[color=([^\\[|\\]]+)\\]"), styleColor)
        result = result.replace(Regex("$ignoreCaseTag\\[/color\\]"), "</span>")

        // lessernuke
        result = result.replace(Regex("\\[lessernuke\\]"), lesserNukeStyle)
        result = result.replace(Regex("\\[/lessernuke\\]"), endDiv)

        result = result.replace(
            Regex("\\[table\\]"),
            "<div><table cellspacing='0px' style='border:1px solid #aaa;width:99.9%;'><tbody>",
        )
        result = result.replace(Regex("\\[/table\\]"), "</tbody></table></div>")
        result = result.replace(Regex("\\[tr\\]"), "<tr>")
        result = result.replace(Regex("\\[/tr\\]"), "<tr>")
        result = result.replace(
            Regex("$ignoreCaseTag\\[td(\\d+)\\]"),
            "<td style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\scolspan(\\d+)\\swidth(\\d+)\\]"),
            "<td colspan='\$1' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\swidth(\\d+)\\scolspan(\\d+)\\]"),
            "<td colspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )

        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\swidth(\\d+)\\srowspan(\\d+)\\]"),
            "<td rowspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\srowspan(\\d+)\\swidth(\\d+)\\]"),
            "<td rowspan='\$1' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )

        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\scolspan(\\d+)\\srowspan(\\d+)\\swidth(\\d+)\\]"),
            "<td colspan='\$1' rowspan='\$2' style='width:\$3%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\scolspan(\\d+)\\swidth(\\d+)\\srowspan(\\d+)\\]"),
            "<td colspan='\$1' rowspan='\$3' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\srowspan(\\d+)\\scolspan(\\d+)\\swidth(\\d+)\\]"),
            "<td rowspan='\$1' colspan='\$2' style='width:\$3%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\srowspan(\\d+)\\swidth(\\d+)\\scolspan(\\d+)\\]"),
            "<td rowspan='\$1' colspan='\$3' style='width:\$2%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\swidth(\\d+)\\scolspan(\\d+)\\srowspan(\\d+)\\]"),
            "<td rowspan='\$3' colspan='\$2' style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\swidth(\\d+)\\srowspan(\\d+)\\scolspan(\\d+)\\]"),
            "<td rowspan='\$2' colspan='\$3'  style='width:\$1%;border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )

        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\scolspan=(\\d+)\\]"),
            "<td colspan='\$1' style='border-left:1px solid #aaa;border-bottom:1px solid #aaa'>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[td\\srowspan=(\\d+)\\]"),
            "<td rowspan='\$1' style='border-left:1px solid #aaa;border-bottom:1px solid #aaa;'>",
        )
        result = result.replace(
            Regex("\\[td\\]"),
            "<td style='border-left:1px solid #aaa;border-bottom:1px solid #aaa;'>",
        )
        result = result.replace(Regex("\\[/td\\]"), "<td>")
        // [i][/i]
        result = result.replace(Regex("$ignoreCaseTag\\[i\\]"), "<i style=\"font-style:italic\">")
        result = result.replace(Regex("$ignoreCaseTag\\[/i\\]"), "</i>")
        // [del][/del]
        result = result.replace(Regex("$ignoreCaseTag\\[del\\]"), "<del class=\"gray\">")
        result = result.replace(Regex("$ignoreCaseTag\\[/del\\]"), "</del>")

        result = result.replace(
            Regex("$ignoreCaseTag\\[font=([^\\[|\\]]+)\\]"),
            "<span style=\"font-family:\$1\">",
        )
        result = result.replace(Regex("$ignoreCaseTag\\[/font\\]"), "</span>")

        // size
        result = result.replace(
            Regex("$ignoreCaseTag\\[size=(\\d+)%\\]"),
            "<span style=\"font-size:\$1%;line-height:\$1%\">",
        )
        result = result.replace(Regex("$ignoreCaseTag\\[/size\\]"), "</span>")

        // [img]./ddd.jpg[/img]
        result = result.replace(
            Regex("$ignoreCaseTag\\[img\\]\\s*\\.(/[^\\[|\\]]+)\\s*\\[/img\\]"),
            "<a href='${NgaImageHost.attachmentsPrefix()}\$1'><img src='${NgaImageHost.attachmentsPrefix()}\$1' style= 'max-width:100%' ></a>",
        )
        result = result.replace(
            Regex("$ignoreCaseTag\\[img\\]\\s*(http[^\\[|\\]]+)\\s*\\[/img\\]"),
            "<a href='\$1'><img src='\$1' style= 'max-width:100%' ></a>",
        )

        result = result.replace(Regex("$ignoreCaseTag\\[list\\](.+?)\\[/list\\]"), "<ul>\$1</ul>")
        result = result.replace(Regex("$ignoreCaseTag\\[\\*\\](.+?)<br/>"), "<li>\$1</li>")

        try {
            result = buildImage(result, showImage, imageUrls)
            result = buildAudioHtml(result)
            result = buildVideoHtml(result)
            result = convertGifImage(result)
        } catch (_: Exception) {
        }
        return result
    }

    private fun buildImage(
        content: String,
        showImage: Boolean,
        imageUrls: MutableList<String>?,
    ): String {
        var result = content
        val p = Pattern.compile("<img src='(http\\S+)' style= 'max-width:100%' >")
        val m = p.matcher(result)
        while (m.find()) {
            val s0 = m.group()
            val s1 = m.group(1) ?: continue
            var path = EmoticonUtils.getPathByURI(s1)
            if (path != null) {
                val newImgBlock = "<img src='file:///android_asset/$path' style= 'max-width:100%' >"
                result = result.replace(s0, newImgBlock)
            } else if (!showImage) {
                path = "ic_offline_image.png"
                val newImgBlock = "<img src='file:///android_asset/$path' style= 'max-width:100%' >"
                result = result.replace(s0, newImgBlock)
            } else {
                val newImgBlock = "<img src='$s1' style= 'max-width:100%' >"
                result = result.replace(s0, newImgBlock)
                // 判断放宽为「是附件路径」而非「是某个特定主机」：主机名现在随设置变，
                // 钉死任一主机都会让图集在换域名后漏收图。
                if (s1.contains("attachments/") && imageUrls != null) {
                    imageUrls.add(s1)
                }
            }
        }
        return result
    }

    private fun convertGifImage(content: String): String {
        var result = content
        val pattern = Pattern.compile("(http\\S+).gif.(.*?).jpg")
        val matcher = pattern.matcher(result)
        while (matcher.find()) {
            val s = matcher.group(0)
            result = result.replace(Regex(s), s.substring(0, s.indexOf(".gif") + 4))
        }
        return result
    }

    @JvmStatic
    private fun buildEmoticonImage(content: String): String {
        var result = content
        for (c in EmoticonUtils.EMOTICON_LABEL.indices) {
            val category = EmoticonUtils.EMOTICON_LABEL[c][0]
            val size = if ("ng" == category || "pg" == category) " width=60 height=60" else ""
            for (emoticon in EmoticonUtils.EMOTICON_URL[c]) {
                val code = "[s:$category:${emoticon[0]}]"
                val path = EmoticonUtils.resolveAssetPath(category, emoticon[0])
                val html = "<img src='file:///android_asset/$path'$size>"
                result = result.replace(
                    Regex(ignoreCaseTag + Pattern.quote(code)),
                    Matcher.quoteReplacement(html),
                )
            }
        }
        return result
    }

    private fun buildAudioHtml(content: String): String {
        var result = content
        val regex = "\\[flash=audio](.*?)\\[/flash]"
        val pattern = Pattern.compile(regex)
        var matcher = pattern.matcher(result)
        while (matcher.find()) {
            var audioUrl = matcher.group()
            audioUrl = audioUrl.substring(14, audioUrl.indexOf("[/flash]") - 1)
            audioUrl =
                "<audio src=\"${NgaImageHost.attachmentsPrefix()}$audioUrl&filename=nga_audio.mp3\" controls=\"controls\"></audio>"
            result = matcher.replaceFirst(audioUrl)
            matcher = pattern.matcher(result)
        }
        return result
    }

    private fun buildVideoHtml(content: String): String {
        var result = content
        val regex = "\\[flash=video](.*?)\\[/flash]"
        val pattern = Pattern.compile(regex)
        var matcher = pattern.matcher(result)
        while (matcher.find()) {
            var url = matcher.group()
            url = url.substring("[flash=video]".length + 1, url.indexOf("[/flash]"))
            url = "<video src=\"${NgaImageHost.attachmentsPrefix()}$url\" controls=\"controls\"></video>"
            result = matcher.replaceFirst(url)
            matcher = pattern.matcher(result)
        }
        return result
    }

    @JvmStatic
    fun removeBrTag(s: String?): String {
        var result = s ?: return ""
        result = result.replace(Regex("<br/><br/>"), "\n")
        result = result.replace(Regex("<br/>"), "\n")
        return result
    }

    @JvmStatic
    fun unEscapeHtml(s: String?): String? = StringHelper.unescapeHTML(s)

    @JvmStatic
    fun getStringBetween(
        data: String?,
        begPosition: Int,
        startStr: String?,
        endStr: String?,
    ): StringFindResult {
        val ret = StringFindResult()
        do {
            if (data.isNullOrEmpty() || begPosition < 0 ||
                data.length <= begPosition || startStr.isNullOrEmpty() || endStr == null
            ) {
                break
            }
            var start = data.indexOf(startStr, begPosition)
            if (start == -1) break

            start += startStr.length
            var end = data.indexOf(endStr, start)
            if (end == -1) {
                end = data.length
            }
            ret.result = data.substring(start, end)
            ret.position = end + endStr.length
        } while (false)
        return ret
    }

    @JvmStatic
    fun toBinaryArray(bytes: ByteArray): String {
        val builder = StringBuilder(bytes.size * Byte.SIZE_BITS)
        for (i in 0 until Byte.SIZE_BITS * bytes.size) {
            val bit = ((bytes[i / Byte.SIZE_BITS].toInt() shl (i % Byte.SIZE_BITS)) and 0x80) == 0
            builder.append(if (bit) '0' else '1')
        }
        return builder.toString()
    }

    @JvmStatic
    fun getUrlParameter(url: String?, paraName: String?): Int {
        if (url.isNullOrEmpty()) return 0
        val pattern = "$paraName="
        var start = url.indexOf(pattern)
        if (start == -1) return 0
        start += pattern.length
        var end = url.indexOf("&", start)
        if (end == -1) {
            end = url.length
        }
        val value = url.substring(start, end)
        var ret = 0
        try {
            ret = value.toInt()
        } catch (_: Exception) {
            NLog.e("getUrlParameter", "invalid url:$url")
        }
        return ret
    }

    @JvmStatic
    fun timeStamp2Date1(timeStamp: String?): String =
        timeStamp2Date(timeStamp, "yyyy-MM-dd HH:mm:ss")

    @JvmStatic
    fun timeStamp2Date2(timeStamp: String?): String =
        timeStamp2Date(timeStamp, "MM-dd HH:mm")

    @JvmStatic
    fun timeStamp2Date(timeStamp: String?, format: String): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = (timeStamp ?: "0").toLong() * 1000
        return SimpleDateFormat(format, Locale.getDefault()).format(calendar.time)
    }

    @JvmStatic
    fun getStringFromAssets(path: String?): String {
        if (path == null) return ""
        val assetManager = ContextUtils.getContext().assets
        return try {
            assetManager.open(path).use { input ->
                val length = input.available()
                val buffer = ByteArray(length)
                input.read(buffer)
                String(buffer, Charsets.UTF_8)
            }
        } catch (e: IOException) {
            e.printStackTrace()
            ""
        }
    }
}
