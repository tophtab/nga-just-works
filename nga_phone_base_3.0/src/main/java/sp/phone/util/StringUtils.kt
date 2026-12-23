package sp.phone.util

import android.annotation.SuppressLint
import gov.anzong.androidnga.common.util.NLog
import sp.phone.http.bean.StringFindResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("SimpleDateFormat")
object StringUtils {

    private val HEX4 = Regex("[A-Fa-f0-9]{4}")

    fun isEmpty(str: String?): Boolean = str.isNullOrEmpty()

    /* 给候总客户端乱码加适配 */
    fun unescape(src: String?): String {
        if (src.isNullOrEmpty()) return ""
        val out = StringBuilder(src.length)
        var pos = 0
        while (pos < src.length) {
            val pct = src.indexOf('%', pos)
            if (pct == -1) {
                out.append(src, pos, src.length)
                break
            }
            if (pct > pos) {
                out.append(src, pos, pct)
            }
            if (pct + 2 >= src.length) {
                out.append(src, pct, src.length)
                break
            }
            if (src[pct + 1] == 'u' && pct + 6 <= src.length) {
                val hex = src.substring(pct + 2, pct + 6)
                if (HEX4.matches(hex)) {
                    out.append(hex.toInt(16).toChar())
                    pos = pct + 6
                    continue
                }
            }
            val byteHex = src.substring(pct + 1, pct + 3).toIntOrNull(16)
            if (byteHex != null) {
                out.append(byteHex.toChar())
            } else {
                out.append(src, pct, pct + 3)
            }
            pos = pct + 3
        }
        return out.toString()
    }

    fun encodeUrl(s: String?, charset: String?): String? =
        UriEncoderWithCharset.encode(s, null, charset)

    fun removeBrTag(s: String?): String =
        s?.replace("<br/><br/>", "\n")?.replace("<br/>", "\n") ?: ""

    fun unEscapeHtml(s: String?): String? = StringHelper.unescapeHTML(s)

    fun getStringBetween(
        data: String?,
        begPosition: Int,
        startStr: String?,
        endStr: String?,
    ): StringFindResult {
        val ret = StringFindResult()
        if (data.isNullOrEmpty() || begPosition < 0 || begPosition >= data.length ||
            startStr.isNullOrEmpty() || endStr == null
        ) {
            return ret
        }
        val found = data.indexOf(startStr, begPosition)
        if (found == -1) return ret
        val start = found + startStr.length
        val end = data.indexOf(endStr, start).let { if (it == -1) data.length else it }
        ret.result = data.substring(start, end)
        ret.position = end + endStr.length
        return ret
    }

    fun toBinaryArray(bytes: ByteArray): String = buildString(bytes.size * Byte.SIZE_BITS) {
        for (i in 0 until Byte.SIZE_BITS * bytes.size) {
            val bit = ((bytes[i / Byte.SIZE_BITS].toInt() shl (i % Byte.SIZE_BITS)) and 0x80) == 0
            append(if (bit) '0' else '1')
        }
    }

    fun getUrlParameter(url: String?, paraName: String?): Int {
        if (url.isNullOrEmpty()) return 0
        val pattern = "$paraName="
        val found = url.indexOf(pattern)
        if (found == -1) return 0
        val start = found + pattern.length
        val end = url.indexOf('&', start).let { if (it == -1) url.length else it }
        return url.substring(start, end).toIntOrNull() ?: run {
            NLog.e("getUrlParameter", "invalid url:$url")
            0
        }
    }

    fun timeStamp2Date1(timeStamp: String?): String =
        timeStamp2Date(timeStamp, "yyyy-MM-dd HH:mm:ss")

    fun timeStamp2Date2(timeStamp: String?): String =
        timeStamp2Date(timeStamp, "MM-dd HH:mm")

    fun timeStamp2Date(timeStamp: String?, format: String): String =
        SimpleDateFormat(format, Locale.getDefault()).format(Date((timeStamp ?: "0").toLong() * 1000))
}
