package gov.anzong.androidnga.core.decode

import android.text.TextUtils
import gov.anzong.androidnga.base.util.StringUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import gov.anzong.androidnga.core.corebuild.HtmlVoteBuilder
import gov.anzong.androidnga.core.data.HtmlData

class ForumVoteDecoder : IForumDecoder {

    override fun decode(content: String?, htmlData: HtmlData?): String {
        if (content == null) return ""
        var result: String = content
        try {
            val attachmentsPrefix = if (htmlData == null) {
                NgaImageHost.attachmentsPrefix()
            } else {
                htmlData.attachmentsPrefix
            }
            if (result.contains("game_")) {
                // 游戏评分
                // [randomblock]<br/>[fixsize height 52 width 50 90]
                result = StringUtils.replaceAll(
                    result,
                    "\\[randomblock]\\<br/>\\[fixsize height 52 width 50 90]",
                    "<div class=\"fixblk\" style=\" clear: both; overflow: hidden; width: 100%;height:700px; box-shadow: rgb(0, 0, 0) 0px 0px 15px -8px inset; background: rgb(245, 232, 203); \"><br/><div style=\"margin: auto; overflow: hidden; position: relative; z-index: 0;height:52em; max-width: 90em; min-width: 28em; transform-origin: left top; transform: scale(0.496402, 0.496402);\">",
                )
                result = StringUtils.replaceAll(result, "\\[/randomblock]", "</div></div>")

                // 小说评分
                // [randomblock]<br/>[fixsize height 10 width 30 90]
                result = StringUtils.replaceAll(
                    result,
                    "\\[randomblock]\\<br/>\\[fixsize height 10 width 30 90]",
                    "<div class=\"fixblk\" style=\" clear: both; overflow: hidden; width: 511.667px; height: 171px; box-shadow: rgb(0, 0, 0) 0px 0px 15px -8px inset; background: rgb(245, 232, 203); \"><br/><div style=\"margin: auto; overflow: hidden; position: relative; z-index: 0;height:30em; max-width: 90em; min-width: 28em; transform-origin: left top; transform: scale(0.496402, 0.496402);\">",
                )

                result = StringUtils.replaceAll(result, "\\[comment oth_title_alias]", "")
                result = StringUtils.replaceAll(result, "\\[/comment oth_title_alias]", "")

                result = StringUtils.replaceAll(result, "\\[comment oth_type_name]", "")
                result = StringUtils.replaceAll(result, "\\[/comment oth_type_name]", "")

                // [style float left margin 1 0 1 1 width 9 height 7 background #b22222 align center border-radius 0.3 font 0 #fff]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style float left margin 1 0 1 1 width 9 height 7 background #b22222 align center border-radius 0.3 font 0 #fff]",
                    "<div style=\"display:inline-block;float:left;margin:1em 0em 1em 1em;width:9em;height:7em;background:#b22222;text-align:center;border-radius:0.3em;color:#fff;\">",
                )

                // [style font 4 line-height 1.3 innerHTML &#36;votedata_voteavgvalue]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style font 4 line-height 1.3 innerHTML &#36;votedata_voteavgvalue]",
                    "<div style=\"display:inline-block;font-size:4em;line-height:1.3em;\">&#36;votedata_voteavgvalue",
                )
                // [style font 1 line-height 1.2]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style font 1 line-height 1.2]",
                    "<div style=\"display:inline-block;font-size:1em;line-height:1.2em;\">",
                )

                // [style innerHTML &#36;votedata_usernum]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style innerHTML &#36;votedata_usernum]",
                    "<div style=\"display:inline-block;\">&#36;votedata_usernum",
                )

                // [style float left margin 1 0 1 1 color #444]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style float left margin 1 0 1 1 color #444]",
                    "<div style=\"display:inline-block;float:left;margin:1em 0em 1em 1em;color:#444;\">",
                )

                // [style align justify-all]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style align justify-all]",
                    "<div style=\"display:inline-block;text-align:justify;text-align-last:justify;text-justify:inter-word;\">",
                )

                // [style font 3 #444 line-height 1 width 100%]
                result = StringUtils.replaceAll(
                    result,
                    "\\[style font 3 #444 line-height 1 width 100%]",
                    "<div style=\"display:inline-block;font-size:3em;color:#444;line-height:1em;width:100%;\">",
                )

                result = StringUtils.replaceAll(
                    result,
                    "\\[style width 100% line-height 2.5]",
                    "<div style=\"display:inline-block;width:100%;line-height:2.5em;\">",
                )

                result = StringUtils.replaceAll(
                    result,
                    "\\[style line-height 1.5]",
                    "<div style=\"display:inline-block;line-height:1.5em;\">",
                )

                result = StringUtils.replaceAll(
                    result,
                    "\\[style color #fff padding 0 0.5 background #0c7da8 border-radius 0.2]",
                    "<div style=\"display:inline-block;color:#fff;padding:0em 0.5em;background:#0c7da8;border-radius:0.2em;\">",
                )

                result = StringUtils.replaceAll(
                    result,
                    "\\[style color #444 margin 0 1 1 1 float left clear both]",
                    "<div style=\"display:inline-block;color:#444;margin:0em 1em 1em 1em;float:left;clear:both;\">",
                )

                result = StringUtils.replaceAll(
                    result,
                    "\\[comment game_title_image]\\[style border-radius 0.3 width 50 src .",
                    "<img src=\"" + attachmentsPrefix,
                )

                result = StringUtils.replaceAll(
                    result,
                    "]\\[/style]\\[/comment game_title_image]",
                    "\" style=\"display:inline-block;border-radius:0.3em;width:50em;\">",
                )

                result = StringUtils.replaceAll(result, "\\[comment game_title_cn]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_title_cn]", "")

                result = StringUtils.replaceAll(result, "\\[comment oth_title_cn]", "")
                result = StringUtils.replaceAll(result, "\\[/comment oth_title_cn]", "")

                result = StringUtils.replaceAll(result, "\\[comment game_title]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_title]", "")

                result = StringUtils.replaceAll(
                    result,
                    "\\[style float left width 20]",
                    "<div style=\"display:inline-block;float:left;width:20em;\">",
                )

                result = StringUtils.replaceAll(
                    result,
                    "\\[style float left]",
                    "<div style=\"display:inline-block;float:left;\">",
                )
                result = StringUtils.replaceAll(
                    result,
                    "\\[style font 2 line-height 1.5]",
                    "<div style=\"display:inline-block;font-size:2em;line-height:1.5em;\">",
                )

                result = StringUtils.replaceAll(result, "\\[comment game_release]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_release]", "")

                result = StringUtils.replaceAll(
                    result,
                    "\\[style float left clear both]",
                    "<div style=\"display:inline-block;float:left;clear:both;\">",
                )

                result = StringUtils.replaceAll(result, "\\[comment game_website]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_website]", "")

                result = StringUtils.replaceAll(
                    result,
                    "\\[style font 2 #b22222 line-height 1.5]",
                    "<div style=\"display:inline-block;font-size:2em;color:#b22222;line-height:1.5em;\">",
                )

                result = StringUtils.replaceAll(result, "\\[symbol link]", "")
                result = StringUtils.replaceAll(result, "\\[stripbr]", "")
                result = StringUtils.replaceAll(result, "\\[comment game_type]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_type]", "")
                result = StringUtils.replaceAll(result, "\\[comment game_publisher]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_publisher]", "")
                result = StringUtils.replaceAll(result, "\\[comment game_devloper]", "")
                result = StringUtils.replaceAll(result, "\\[/comment game_devloper]", "")
                result = StringUtils.replaceAll(result, "\\[/style]\\<br/>\\<br/>\\<br/>", "</div><br/>")
                result = StringUtils.replaceAll(result, "\\[/style]\\<br/>\\<br/>", "</div><br/>")
                // [/style]
                result = StringUtils.replaceAll(result, "\\[/style]", "</div>")
            }

            if (htmlData != null && !TextUtils.isEmpty(htmlData.vote)) {
                val voteMap = HtmlVoteBuilder.genVoteMap(htmlData)
                for (entry in voteMap.entries) {
                    val key = entry.key
                    val voteType = voteMap["type"]
                    if (voteType != null && HtmlVoteBuilder.isInteger(key) && voteType == "2") {
                        val voteInfo = HtmlVoteBuilder.getVoteScore(voteMap, key)
                        result = StringUtils.replaceAll(result, "&#36;votedata_voteavgvalue", voteInfo[0])
                        result = StringUtils.replaceAll(result, "&#36;votedata_usernum", voteInfo[1])
                    }
                }
            }
        } catch (_: Exception) {
            // ignore
        }
        return result
    }
}
