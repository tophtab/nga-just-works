package sp.phone.util

import android.graphics.Bitmap
import android.os.Build
import gov.anzong.androidnga.common.util.AppEnvironment
import gov.anzong.androidnga.common.util.NLog
import org.apache.commons.io.FileUtils
import org.apache.commons.io.IOUtils
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream

object HttpUtil {

    const val Servlet_phone: String = "/servlet/PhoneServlet"
    const val Servlet_timer: String = "/servlet/TimerServlet"

    private val servers = arrayOf("https://nga.178.com", "https://bbs.ngacn.cc")
    private val TAG: String = HttpUtil::class.java.simpleName
    private val host_arr = emptyArray<String>()

    @JvmField
    var PATH: String = "${AppEnvironment.getExternalStoragePictureDirectory()}/nga_cache"

    @JvmField
    var PATH_AVATAR: String = "$PATH/nga_cache"

    @JvmField
    var Server: String = "https://bbs.nga.cn"

    @JvmField
    var NonameServer: String = "http://ngac.sinaapp.com/nganoname"

    @JvmField
    var HOST: String = ""

    @JvmField
    var HOST_PORT: String = ""

    // 软件名/版本 (硬件信息; 操作系统信息)
    // AndroidNga/571 (Xiaomi MI 2S; Android 4.1.1)
    @JvmField
    var MODEL: String = Build.MODEL.uppercase(Locale.US)

    @JvmField
    var MANUFACTURER: String = Build.MANUFACTURER.uppercase(Locale.US)

    @JvmStatic
    fun selectServer2() {
        for (host in host_arr) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(host).openConnection() as HttpURLConnection
                conn.connectTimeout = 6000
                val result = conn.responseCode
                conn.responseMessage
                if (result == HttpURLConnection.HTTP_OK) {
                    HOST = host
                    break
                }
            } catch (e: IOException) {
                e.printStackTrace()
            } finally {
                conn?.disconnect()
            }
        }
    }

    @JvmStatic
    fun switchServer() {
        var i = 0
        while (i < servers.size) {
            if (Server == servers[i]) break
            ++i
        }
        i = (i + 1) % servers.size
        Server = servers[i]
    }

    @JvmStatic
    fun downImage(uri: String?, fileName: String?) {
        if (uri == null || fileName == null) return
        try {
            val url = URL(uri)
            val file = File(fileName)
            FileUtils.copyURLToFile(url, file, 2000, 5000)
        } catch (e: MalformedURLException) {
            e.printStackTrace()
        } catch (e: Exception) {
            NLog.e(TAG, "failed to download img:$uri,${e.message}")
        }
    }

    @JvmStatic
    fun downImage3(bitmap: Bitmap?, fileName: String?) {
        if (bitmap == null || fileName == null) return
        val f = File(fileName)
        if (f.exists()) {
            f.delete()
        }
        try {
            FileOutputStream(f).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
                out.flush()
            }
        } catch (e: MalformedURLException) {
            e.printStackTrace()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    @Suppress("unused")
    private fun writeFile(url: URL, fileName: String) {
        try {
            FileUtils.copyURLToFile(url, File(fileName), 4000, 3000)
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun getHtml(uri: String?, cookie: String?): String? {
        if (uri == null) return null
        var inputStream: InputStream? = null
        var machine = if (MODEL.indexOf(MANUFACTURER) >= 0) {
            Build.MODEL
        } else {
            "${Build.MANUFACTURER} ${Build.MODEL}"
        }
        if (machine.length < 19) {
            machine = "[$machine]"
        }
        val userAgent = "Nga_Official/573($machine;Android${Build.VERSION.RELEASE})"
        try {
            val url = URL(uri)
            val conn = url.openConnection() as HttpURLConnection
            if (!StringUtils.isEmpty(cookie)) {
                conn.setRequestProperty("Cookie", cookie)
            }
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Accept-Charset", "GBK")
            if (Build.VERSION.SDK.toInt() < Build.VERSION_CODES.FROYO) {
                System.setProperty("http.keepAlive", "false")
            } else {
                conn.setRequestProperty("Connection", "close")
            }
            conn.setRequestProperty("Accept-Encoding", "gzip,deflate")
            conn.connectTimeout = 5000
            conn.readTimeout = 10000
            conn.connect()
            inputStream = if (conn.responseCode == 200) {
                conn.inputStream
            } else {
                conn.errorStream
            }
            if ("gzip" == conn.getHeaderField("Content-Encoding") && inputStream != null) {
                inputStream = GZIPInputStream(inputStream)
            }
            val encoding = getCharset(conn, "GBK")
            return IOUtils.toString(inputStream, encoding)
        } catch (e: MalformedURLException) {
            e.printStackTrace()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            IOUtils.closeQuietly(inputStream)
        }
        return null
    }

    @JvmStatic
    fun getCharset(conn: HttpURLConnection?, defaultValue: String?): String? {
        if (conn == null) return defaultValue
        val contentType = conn.getHeaderField("Content-Type")
        if (StringUtils.isEmpty(contentType)) return defaultValue
        val startTag = "charset="
        val endTag = " "
        var start = contentType.indexOf(startTag)
        if (start == -1) return defaultValue
        start += startTag.length
        var end = contentType.indexOf(endTag, start)
        if (end == -1) {
            end = contentType.length
        }
        val charset = contentType.substring(start, end)
        return if (charset == "no") "utf-8" else charset
    }
}
