package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import gov.anzong.androidnga.common.util.NLog
import sp.phone.mvp.model.entity.NotificationInfo
import sp.phone.mvp.model.entity.RecentReplyInfo
import java.math.BigDecimal

object ForumNotificationFactory {

    private const val SCRIPT_PREFIX = "window.script_muti_get_var_store="
    private val DIGITS_REGEX = Regex("[0-9]+")

    @JvmStatic
    fun buildRecentReplyList(content: String?): MutableList<RecentReplyInfo> {
        val payload = content?.removePrefix(SCRIPT_PREFIX) ?: return ArrayList()
        val infoList = ArrayList<RecentReplyInfo>()

        try {
            val obj = decodeNotificationData(payload)!!
            val array = obj.getJSONArray("0")
            val unread = obj.getInteger("unread")!!
            if (array != null) {
                for (i in 0 until array.size) {
                    val info = buildRecentReplyInfo(array.getJSONObject(i))
                    info.isUnread = unread > 0
                    infoList.add(info)
                }
            }
        } catch (e: Exception) {
            NLog.e("buildRecentReplyList error${e.message}")
        }
        return infoList
    }

    @JvmStatic
    fun decodeNotificationData(payload: String?): JSONObject? {
        // Legacy JS responses use unquoted numeric keys; keep string-key lookups working.
        return JSON.parseObject(payload, JSONReader.Feature.AllowUnQuotedFieldNames)!!
            .getJSONObject("data")!!
            .getJSONObject("0")
    }

    private fun buildRecentReplyInfo(obj: JSONObject): RecentReplyInfo {
        val userName = obj["2"]!!.toString()
        val title = obj["5"]!!.toString()
        val tidStr = obj["6"]!!.toString()
        val pidStr = if (obj.containsKey("7")) {
            obj["7"]!!.toString()
        } else {
            obj["8"]!!.toString()
        }
        val timeStamp = obj["9"]!!.toString()
        val uid = obj["1"]!!.toString()
        val type = obj["0"]!!.toString().toInt()
        val info = RecentReplyInfo(type, userName, title, pidStr, tidStr)
        info.timeStamp = timeStamp
        info.userId = uid
        return info
    }

    /** Owned badge reads need a strict success boundary; the legacy caller remains unchanged. */
    @JvmStatic
    fun buildOwnedNotificationList(content: String?): MutableList<NotificationInfo> {
        if (content == null) throw IllegalArgumentException("Missing notification response")
        val payload = content.removePrefix(SCRIPT_PREFIX)
        val root = JSON.parseObject(payload, JSONReader.Feature.AllowUnQuotedFieldNames)
        if (root == null || root["error"] != null || root["data"] !is JSONObject) {
            throw IllegalArgumentException("Notification query was not successful")
        }
        val rawData = (root["data"] as JSONObject)["0"]
        if (rawData !is JSONObject) throw IllegalArgumentException("Missing notification data")
        val data = rawData
        val unread = ownedNonnegativeInt(data["unread"])
        val result = ArrayList<NotificationInfo>()
        for (key in arrayOf("0", "1")) {
            val value = data[key] ?: continue
            if (value !is JSONArray) throw IllegalArgumentException("Invalid notification list")
            for (item in value) {
                if (item !is JSONObject) throw IllegalArgumentException("Invalid notification entry")
                ownedNonnegativeInt(item["0"])
                if (item["2"] !is String) throw IllegalArgumentException("Invalid notification author")
                val info = if (key == "0") {
                    if (item["5"] !is String) throw IllegalArgumentException("Invalid notification title")
                    ownedIdentifier(item["1"])
                    ownedIdentifier(item["6"])
                    ownedIdentifier(item[if (item.containsKey("7")) "7" else "8"])
                    ownedIdentifier(item["9"])
                    buildRecentReplyInfo(item)
                } else {
                    buildMessageInfo(item)
                }
                info.isUnread = unread > 0
                result.add(info)
            }
        }
        if (unread > 0 && result.isEmpty()) throw IllegalArgumentException("Unread snapshot has no entries")
        return result
    }

    private fun ownedNonnegativeInt(value: Any?): Int {
        if (value !is Number && value !is String) {
            throw IllegalArgumentException("Missing notification count or type")
        }
        return try {
            val number = BigDecimal(value.toString()).intValueExact()
            if (number < 0) throw IllegalArgumentException("Negative notification count or type")
            number
        } catch (invalid: ArithmeticException) {
            throw IllegalArgumentException("Invalid notification count or type", invalid)
        } catch (invalid: NumberFormatException) {
            throw IllegalArgumentException("Invalid notification count or type", invalid)
        }
    }

    private fun ownedIdentifier(value: Any?) {
        if (value !is Number && value !is String) {
            throw IllegalArgumentException("Missing notification identifier")
        }
        if (!DIGITS_REGEX.matches(value.toString())) {
            throw IllegalArgumentException("Invalid notification identifier")
        }
    }

    @JvmStatic
    fun buildNotificationList(content: String?): MutableList<NotificationInfo> {
        val payload = content?.removePrefix(SCRIPT_PREFIX) ?: return ArrayList()
        val infoList = ArrayList<NotificationInfo>()

        try {
            val obj = decodeNotificationData(payload)
            if (obj != null) {
                val unread = obj.getInteger("unread")!!
                var array = obj.getJSONArray("0")
                if (array != null) {
                    for (i in 0 until array.size) {
                        val info = buildRecentReplyInfo(array.getJSONObject(i))
                        info.isUnread = unread > 0
                        infoList.add(info)
                    }
                }

                array = obj.getJSONArray("1")
                if (array != null) {
                    for (i in 0 until array.size) {
                        val info = buildMessageInfo(array.getJSONObject(i))
                        info.isUnread = unread > 0
                        infoList.add(info)
                    }
                }
            }
        } catch (e: Exception) {
            NLog.e("buildNotificationList error ${e.message}")
        }
        return infoList
    }

    private fun buildMessageInfo(obj: JSONObject): NotificationInfo {
        val userName = obj["2"]!!.toString()
        val type = obj["0"]!!.toString().toInt()
        return NotificationInfo(type, userName)
    }
}
