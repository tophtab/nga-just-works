package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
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
        if (js.isNullOrBlank()) {
            return null
        }
        val payload = stripScriptWrapper(js)
        return try {
            val topicListBean = decodeNormalizedTopicList(payload)
            val data = topicListBean?.data ?: return null
            val topicMap = data.__T ?: return null

            val listInfo = TopicListInfo()
            convertSubBoard(listInfo, topicListBean)
            convertTopic(listInfo, topicListBean, page)
            listInfo.curTime = topicListBean.time
            listInfo.name = data.__F?.name
            listInfo.setHasNextPage(computeHasNextPage(data, page, topicMap.size))
            sort(listInfo)
            filter(listInfo)
            listInfo
        } catch (_: RuntimeException) {
            NLog.e(TAG, "can not parse :\n$payload")
            null
        }
    }

    protected open fun filter(data: TopicListInfo) {
        FilterManager.filterTopic(data.threadPageList)
    }

    protected open fun sort(listInfo: TopicListInfo) {
        val list = listInfo.threadPageList
        if (PhoneConfiguration.getInstance().needSortByPostOrder()) {
            list.sortWith(compareByDescending { it.postDate })
        }

        val subBoards = listInfo.subBoardList
        if (subBoards.isNotEmpty()) {
            subBoards.sortWith(compareByDescending { it.fid })
        }
    }

    protected open fun shouldFilterSubBoard(): Boolean =
        PhoneConfiguration.getInstance().needFilterSubBoard()

    private fun convertSubBoard(listInfo: TopicListInfo, topicListBean: TopicListBean) {
        try {
            val subForumsStr = topicListBean.data?.__F?.sub_forums
            if (subForumsStr.isNullOrEmpty()) {
                return
            }
            val subBoardMap: Map<*, *> = JSON.parseObject(subForumsStr, Map::class.java) ?: return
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
                board.parentFidStr = topicListBean.data?.__F?.fid?.toString()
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
        val map = topicListBean.data?.__T ?: return
        val sortedKeys = map.keys
            .mapNotNull { key -> key.toIntOrNull()?.let { it to key } }
            .sortedBy { it.first }
        for ((_, key) in sortedKeys) {
            val tBean = map[key]
            if (tBean == null || filterTopic(topicListBean, tBean)) {
                continue
            }
            var tid = tBean.tid
            val tpcUrl = tBean.tpcurl
            if (tpcUrl != null && tpcUrl.contains("tid")) {
                tid = StringUtils.getUrlParameter(tpcUrl, "tid")
            }
            if (tid == 0 && tBean.subject.isNullOrEmpty()) {
                continue
            }
            val pageInfo = ThreadPageInfo()
            val author = tBean.author
            val authorId = tBean.authorid
            if (author != null && author.startsWith("#anony_")) {
                pageInfo.isAnonymity = true
                pageInfo.author = getAnonymityName(author)
            } else if (!authorId.isNullOrEmpty() && authorId.startsWith("#anony_")) {
                pageInfo.isAnonymity = true
                pageInfo.author = getAnonymityName(authorId)
            } else {
                pageInfo.authorId = authorId?.trim()?.toIntOrNull() ?: 0
                pageInfo.author = tBean.author
            }
            pageInfo.lastPoster = tBean.lastposter
            pageInfo.subject = tBean.subject
            pageInfo.replies = tBean.replies
            pageInfo.type = tBean.type
            pageInfo.topicMisc = tBean.topic_misc
            pageInfo.titleFont = tBean.titlefont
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
            if (!parent.isNullOrEmpty()) {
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
                val parsedFid = topicMiscVar["3"]?.toString()?.toIntOrNull()
                if (parsedFid != null) {
                    pageInfo.fid = parsedFid
                }
            }

            listInfo.addThreadPage(pageInfo)
        }
    }

    private fun filterTopic(
        topicListBean: TopicListBean,
        tBean: TopicListBean.DataBean.TBean,
    ): Boolean {
        val fBean = topicListBean.data?.__F
        return if (fBean != null &&
            shouldFilterSubBoard() &&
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
        if (author.length < 18) {
            return author
        }
        val prefix = "甲乙丙丁戊己庚辛壬癸子丑寅卯辰巳午未申酉戌亥"
        val suffix =
            "王李张刘陈杨黄吴赵周徐孙马朱胡林郭何高罗郑梁谢宋唐许邓冯韩曹曾彭萧蔡潘田董袁于余叶蒋杜苏魏程吕丁沈任姚卢傅钟姜崔谭廖范汪陆金石戴贾韦夏邱方侯邹熊孟秦白江阎薛尹段雷黎史龙陶贺顾毛郝龚邵万钱严赖覃洪武莫孔汤向常温康施文牛樊葛邢安齐易乔伍庞颜倪庄聂章鲁岳翟殷詹申欧耿关兰焦俞左柳甘祝包宁尚符舒阮柯纪梅童凌毕单季裴霍涂成苗谷盛曲翁冉骆蓝路游辛靳管柴蒙鲍华喻祁蒲房滕屈饶解牟艾尤阳时穆农司卓古吉缪简车项连芦麦褚娄窦戚岑景党宫费卜冷晏席卫米柏宗瞿桂全佟应臧闵苟邬边卞姬师和仇栾隋商刁沙荣巫寇桑郎甄丛仲虞敖巩明佘池查麻苑迟邝"

        return try {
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
            sb.toString()
        } catch (_: NumberFormatException) {
            author
        }
    }

    companion object {
        private val TAG = TopicConvertFactory::class.java.simpleName
        private const val SCRIPT_PREFIX = "window.script_muti_get_var_store="

        internal fun stripScriptWrapper(js: String): String {
            var payload = js.trim()
            if (payload.startsWith(SCRIPT_PREFIX)) {
                payload = payload.substring(SCRIPT_PREFIX.length).trim()
            }
            if (payload.endsWith(";")) {
                payload = payload.substring(0, payload.length - 1).trim()
            }
            return payload
        }

        internal fun computeHasNextPage(
            data: TopicListBean.DataBean,
            page: Int,
            topicCount: Int,
        ): Boolean {
            if (topicCount <= 0) {
                return false
            }
            if (page <= 0) {
                return true
            }
            val totalRows = data.__ROWS?.trim()?.toIntOrNull()
            val rowsPerPage = data.__T__ROWS_PAGE
            if (totalRows != null && totalRows > 0 && rowsPerPage > 0) {
                return page.toLong() * rowsPerPage.toLong() < totalRows.toLong()
            }
            return true
        }

        internal fun decodeFavoritePage(payload: String): TopicListBean.DataBean {
            val root = JSON.parseObject(payload, JSONReader.Feature.DisableReferenceDetect) ?: error("收藏列表为空")
            val data = checkNotNull(root.getJSONObject("data"))
            check(listOf("error", "__error", "__MESSAGE").none { root.containsKey(it) || data.containsKey(it) })
            normalizePhpEmptyArrays(root)
            check(data.getJSONObject("__T")?.values?.all { it is JSONObject } == true)
            return data.toJavaObject(TopicListBean.DataBean::class.java, JSONReader.Feature.SupportSmartMatch)
        }

        private fun decodeNormalizedTopicList(payload: String): TopicListBean? {
            val tree = JSON.parseObject(payload, JSONReader.Feature.DisableReferenceDetect) ?: return null
            normalizePhpEmptyArrays(tree)
            return tree.toJavaObject(
                TopicListBean::class.java,
                JSONReader.Feature.SupportSmartMatch,
            )
        }

        private fun normalizePhpEmptyArrays(root: JSONObject) {
            val data = root.getJSONObject("data") ?: return
            if (data["__CU"] is JSONArray) {
                data.remove("__CU")
            }
            if (data["__F"] is JSONArray) {
                data.remove("__F")
            }
            val rawTopics = data["__T"]
            val normalizedTopics: JSONObject? = when (rawTopics) {
                is JSONObject -> rawTopics
                is JSONArray -> JSONObject().also { obj ->
                    for (i in 0 until rawTopics.size) {
                        obj[i.toString()] = rawTopics[i]
                    }
                    data["__T"] = obj
                }
                else -> null
            }
            if (normalizedTopics != null) {
                for (value in normalizedTopics.values) {
                    val row = value as? JSONObject ?: continue
                    if (row["topic_misc_var"] is JSONArray) {
                        row.remove("topic_misc_var")
                    }
                    if (row["__P"] is JSONArray) {
                        row.remove("__P")
                    }
                }
            }
        }

        /** Decode only; wrapper handling and display/filter policy remain with the caller. */
        fun decodeTopicList(payload: String?): TopicListBean? {
            val tree = JSON.parseObject(payload, JSONReader.Feature.DisableReferenceDetect)
            return tree?.toJavaObject(
                TopicListBean::class.java,
                JSONReader.Feature.SupportSmartMatch,
            )
        }
    }
}
