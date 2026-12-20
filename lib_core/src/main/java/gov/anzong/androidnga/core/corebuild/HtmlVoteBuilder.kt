package gov.anzong.androidnga.core.corebuild

import android.text.TextUtils
import gov.anzong.androidnga.core.data.HtmlData
import java.util.regex.Pattern

/**
 * Created by Justwen on 2018/8/28.
 */
open class HtmlVoteBuilder : IHtmlBuild {

    override fun build(htmlData: HtmlData): CharSequence {
        if (TextUtils.isEmpty(htmlData.vote)) {
            return ""
        }
        return try {
            val voteMap = genVoteMap(htmlData)
            val voteType = voteMap["type"]
            val resultHtml = StringBuilder("<br/><hr/>")

            if (voteType == null || voteType == "1") {
                resultHtml.append("<div style=color:red;>本楼有投票/投注内容，在菜单中点击投票/投注按钮</div><br/>")
            }
            resultHtml.append("<div>")

            for (entry in voteMap.entries) {
                val key = entry.key

                if (isInteger(key)) {
                    if (voteType == null || voteType == "1") {
                        resultHtml.append("<div>").append(voteMap[key]).append("&emsp;")
                        val voteDataValues = COMMA_PATTERN.split(voteMap["_$key"]!!)
                        resultHtml.append(voteDataValues[0]).append("人</div>")
                    } else if (voteType == "2") {
                        resultHtml.append("总分：").append(getVoteScore(voteMap, key)[0])
                            .append("分<br/>共计").append(getVoteScore(voteMap, key)[1]).append("人评分</div>")
                    } else if (voteType == "3") {
                        resultHtml.append("总分：").append(voteMap[key]).append("</div>")
                    }
                }
            }
            resultHtml.toString()
        } catch (_: Exception) {
            "<br/><hr/>本楼有投票/投注内容,长按本楼在菜单中点击投票/投注按钮"
        }
    }

    companion object {
        private val TILDE_PATTERN: Pattern = Pattern.compile("~")
        private val COMMA_PATTERN: Pattern = Pattern.compile(",")
        private val INTEGER_PATTERN: Pattern = Pattern.compile("^\\d*$")

        @JvmStatic
        fun getVoteScore(voteMap: Map<String, String>, voteId: String?): Array<String> {
            val totalVoteArr = COMMA_PATTERN.split(voteMap["_$voteId"]!!)
            val max = voteMap["max"]!!.toFloat()
            val getScore = totalVoteArr[1].toFloat() * 1000
            val totalScore = totalVoteArr[0].toFloat() * max
            return arrayOf(
                (Math.round(getScore / totalScore) / 100f).toString(),
                totalVoteArr[0],
            )
        }

        @JvmStatic
        fun genVoteMap(htmlData: HtmlData): MutableMap<String, String> {
            val voteData = TILDE_PATTERN.split(htmlData.vote!!)
            val voteMap = HashMap<String, String>()
            var i = 0
            while (i < voteData.size) {
                voteMap[voteData[i]] = voteData[i + 1]
                i += 2
            }
            return voteMap
        }

        @JvmStatic
        fun isInteger(str: String?): Boolean {
            return str != null && INTEGER_PATTERN.matcher(str).matches()
        }
    }
}
