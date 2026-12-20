package sp.phone.mvp.model.convert

import android.text.TextUtils
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONReader
import gov.anzong.androidnga.activity.compose.filter.FilterManager
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.NLog
import sp.phone.common.PhoneConfiguration
import sp.phone.http.bean.TopicListBean
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.util.StringUtils
import java.util.Objects

/**
 * Created by Justwen on 2017/11/21.
 */
open class TopicConvertFactory {

    open fun getTopicListInfo(js: String?, page: Int): TopicListInfo? {
        if (js == null) {
            return null
        }
        var payload = js
        if (payload.startsWith("window.script_muti_get_var_store=")) {
            payload = payload.substring("window.script_muti_get_var_store=".length)
        }

        val topicListBean = decodeTopicList(payload)

        return try {
            val listInfo = TopicListInfo()
            convertSubBoard(listInfo, topicListBean!!)
            convertTopic(listInfo, topicListBean, page)
            listInfo.curTime = topicListBean.time
            listInfo.name = topicListBean.data!!.__F!!.name
            sort(listInfo)
            filter(listInfo)
            listInfo
        } catch (_: NullPointerException) {
            NLog.e(TAG, "can not parse :\n$payload")
            null
        }
    }

    private fun filter(data: TopicListInfo) {
        FilterManager.filterTopic(data.threadPageList)
    }

    private fun sort(listInfo: TopicListInfo) {
        val list = listInfo.threadPageList
        if (PhoneConfiguration.getInstance().needSortByPostOrder()) {
            list.sortWith(compareByDescending { it.postDate })
        }

        val subBoards = listInfo.subBoardList
        if (subBoards.isNotEmpty()) {
            subBoards.sortWith(compareByDescending { it.fid })
        }
    }

    private fun convertSubBoard(listInfo: TopicListInfo, topicListBean: TopicListBean) {
        try {
            val subForumsStr = topicListBean.data?.__F?.sub_forums.toString()
            if (TextUtils.isEmpty(subForumsStr)) {
                return
            }
            val subBoardMap = JSON.parseObject(subForumsStr, Map::class.java) as? Map<*, *> ?: return
            for ((rawKey, rawBoardMap) in subBoardMap) {
                val key = rawKey as String
                val boardMap = rawBoardMap as Map<*, *>
                val board = SubBoard()
                var obj = boardMap["0"]
                if (key.startsWith("t")) {
                    board.stid = obj.toString().toInt()
                } else {
                    board.fid = obj.toString().toInt()
                }

                // 有些子版块的fid的key是3，大部分都是1
                if (boardMap.containsKey("3")) {
                    obj = boardMap["3"]
                    board.tidStr = obj.toString()
                    board.type = 1
                } else {
                    board.type = 0
                }
                board.parentFidStr = topicListBean.data!!.__F!!.fid.toString()
                board.name = boardMap["1"] as String?
                board.description = boardMap["2"] as String?
                if (boardMap.containsKey("4")) {
                    obj = boardMap["4"]
                    board.isChecked = ForumUtils.isBoardSubscribed(obj.toString().toInt())
                } else {
                    board.type = -1
                    board.isChecked = true
                }
                listInfo.addSubBoard(board)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun convertTopic(listInfo: TopicListInfo, topicListBean: TopicListBean, page: Int) {
        val map = topicListBean.data!!.__T!!
        var count = 0
        while (count < map.size) {
            val key = count.toString()
            val tBean = map[key]
            if (tBean == null || filterTopic(topicListBean, tBean)) {
                count++
                continue
            }
            val pageInfo = ThreadPageInfo()
            val author = tBean.author
            val authorId = tBean.authorid
            if (author != null && author.startsWith("#anony_")) {
                pageInfo.isAnonymity = true
                pageInfo.author = getAnonymityName(author)
            } else if (!TextUtils.isEmpty(authorId) && authorId!!.startsWith("#anony_")) {
                pageInfo.isAnonymity = true
                pageInfo.author = getAnonymityName(authorId)
            } else {
                pageInfo.authorId = authorId!!.toInt()
                pageInfo.author = tBean.author
            }
            pageInfo.lastPoster = tBean.lastposter
            pageInfo.subject = tBean.subject
            pageInfo.replies = tBean.replies
            pageInfo.type = tBean.type
            pageInfo.topicMisc = tBean.topic_misc
            pageInfo.titleFont = tBean.titlefont
            var tid = tBean.tid
            val tpcUrl = tBean.tpcurl
            if (tpcUrl != null && tpcUrl.contains("tid")) {
                tid = StringUtils.getUrlParameter(tpcUrl, "tid")
            }
            pageInfo.tid = tid
            pageInfo.page = page
            val pBean = tBean.__P
            if (pBean != null) {
                pageInfo.pid = pBean.pid
                val replyInfo = ThreadPageInfo.ReplyInfo()
                replyInfo.authorId = pBean.authorid
                replyInfo.content = pBean.content
                replyInfo.postDate = pBean.postdate.toString()
                replyInfo.pidStr = pBean.pid.toString()
                replyInfo.tidStr = pageInfo.tid.toString()
                replyInfo.subject = pageInfo.subject
                pageInfo.replyInfo = replyInfo
            }

            val parent = tBean.parent
            if (!TextUtils.isEmpty(parent)) {
                try {
                    val obj = JSON.parseObject(parent)
                    pageInfo.board = Objects.requireNonNull(obj["2"]).toString()
                } catch (_: Exception) {
                    // ignore
                }
            }

            pageInfo.postDate = tBean.postdate

            val topicMiscVar: Map<*, *>? = tBean.topic_misc_var
            if (topicMiscVar != null && pageInfo.isMirrorBoard) {
                val obj = topicMiscVar["3"]
                if (obj != null) {
                    pageInfo.fid = obj.toString().toInt()
                }
            }

            listInfo.addThreadPage(pageInfo)
            count++
        }
    }

    private fun filterTopic(
        topicListBean: TopicListBean,
        tBean: TopicListBean.DataBean.TBean,
    ): Boolean {
        val fBean = topicListBean.data?.__F
        return if (fBean != null &&
            PhoneConfiguration.getInstance().needFilterSubBoard() &&
            fBean.fid == -7 &&
            tBean.recommend > 9
        ) {
            NLog.d("屏蔽固定的渣帖子 $tBean")
            true
        } else {
            false
        }
    }

    private fun getAnonymityName(author: String): String {
        val prefix = "甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥"
        val suffix =
            "王李张刘陈杨黄吴赵周徐孙马朱胡林郭何高罗郑梁谢宋唐许邓冯韩曹曾彭萧蔡潘田董袁于余叶蒋杜苏魏程吕丁沈任姚卢傅钟姜崔谭廖范汪陆金石戴贾韦夏邱方侯邹熊孟秦白江阎薛尹段雷黎史龙陶贺顾毛郝龚邵万钱严赖覃洪武莫孔汤向常温康施文牛樊葛邢安齐易乔伍庞颜倪庄聂章鲁岳翟殷詹申欧耿关兰焦俞左柳甘祝包宁尚符舒阮柯纪梅童凌毕单季裴霍涂成苗谷盛曲翁冉骆蓝路游辛靳管柴蒙鲍华喻祁蒲房滕屈饶解牟艾尤阳时穆农司卓古吉缪简车项连芦麦褚娄窦戚岑景党宫费卜冷晏席卫米柏宗瞿桂全佟应臧闵苟邬边卞姬师和仇栾隋商刁沙荣巫寇桑郎甄丛仲虞敖巩明佘池查麻苑迟邝"

        val sb = StringBuilder()
        var i = 6
        for (j in 0 until 6) {
            var pos: Int
            if (j == 0 || j == 3) {
                pos = author.substring(i + 1, i + 2).toInt(16)
                if (pos >= prefix.length) {
                    pos = prefix.length - 1
                } else if (pos < 0) {
                    pos = 0
                }
                sb.append(prefix[pos])
            } else {
                pos = author.substring(i, i + 2).toInt(16)
                if (pos >= suffix.length) {
                    pos = suffix.length - 1
                } else if (pos < 0) {
                    pos = 0
                }
                sb.append(suffix[pos])
            }
            i += 2
        }
        return sb.toString()
    }

    companion object {
        private val TAG = TopicConvertFactory::class.java.simpleName

        /** Decode only; wrapper handling and display/filter policy remain with the caller. */
        @JvmStatic
        fun decodeTopicList(payload: String?): TopicListBean? {
            val tree = JSON.parseObject(payload, JSONReader.Feature.DisableReferenceDetect)
            return tree?.toJavaObject(
                TopicListBean::class.java,
                JSONReader.Feature.SupportSmartMatch,
            )
        }
    }
}
