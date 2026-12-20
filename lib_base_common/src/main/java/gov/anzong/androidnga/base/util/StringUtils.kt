package gov.anzong.androidnga.base.util

import com.google.common.base.Strings
import okhttp3.RequestBody
import okio.Buffer
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.regex.Pattern

/**
 * @author Justwen
 */
object StringUtils {

    private val sPatternMap: MutableMap<String, Pattern> = HashMap()

    @JvmStatic
    fun replaceAll(content: String, regex: String, replacement: String): String {
        return getPattern(regex).matcher(content).replaceAll(replacement)
    }

    @JvmStatic
    fun getPattern(regex: String): Pattern {
        return sPatternMap.getOrPut(regex) { Pattern.compile(regex) }
    }

    @JvmStatic
    fun requestBody2String(request: RequestBody?): String {
        try {
            val buffer = Buffer()
            if (request != null) {
                request.writeTo(buffer)
                return buffer.readUtf8()
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
        return ""
    }

    @JvmStatic
    fun isEmpty(content: String?): Boolean {
        return Strings.isNullOrEmpty(content)
    }

    @JvmStatic
    fun timeStamp2Date1(timeStamp: String?): String {
        return timeStamp2Date(timeStamp, "yyyy-MM-dd HH:mm:ss")
    }

    @JvmStatic
    fun timeStamp2Date2(timeStamp: String?): String {
        return timeStamp2Date(timeStamp, "MM-dd HH:mm")
    }

    @JvmStatic
    fun timeStamp2Date(timeStamp: String?, format: String): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timeStamp.orEmpty().toLong() * 1000
        return SimpleDateFormat(format, Locale.getDefault()).format(calendar.time)
    }
}
