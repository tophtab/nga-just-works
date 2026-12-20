package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.core.data.HtmlData
import java.util.regex.Pattern

/**
 * Created by Justwen on 2018/8/25.
 */
class ForumAlbumDecoder : IForumDecoder {

    override fun decode(content: String?, htmlData: HtmlData?): String {
        if (content == null) return ""
        var result: String = content
        var quoteStyle = "<div style='background:#E8E8E8;padding:5px;border:1px solid #888' >"
        if (htmlData != null && htmlData.isDarkMode) {
            quoteStyle = "<div style='background:#000000;padding:5px;border:1px solid #888' >"
        }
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
            stitle = ALBUM_PATTERN.matcher(salbum).replaceAll("\$1")
            stemp = ALBUM_PATTERN.matcher(salbum).replaceAll("\$2")
            if (stemp.startsWith("<br/>")) {
                stemp = "[img]" + stemp.substring(5) + "[/img]"
            }
            stitle = "相册列表:" + stitle + "<br/>"
            stemp = stemp.replace("<br/>", "[/img]<br/><br/>[img]")
            stemp = "<br/>" + quoteStyle + stitle + "<br/>" + stemp + "</div>"
            result = sup + stemp + sdown
            startpos = result.indexOf("[album=")
            endpos = result.indexOf("[/album]") + 8
        }
        return result
    }

    companion object {
        private val ALBUM_PATTERN = Pattern.compile("(?i)\\[album=(.*?)\\](.*?)\\[/album\\]")
    }
}
