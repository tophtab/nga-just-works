package sp.phone.param

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import gov.anzong.androidnga.common.util.NLog
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

open class HttpPostClient @JvmOverloads constructor(
    private val urlString: String?,
    var cookie: String? = null,
) {

    open fun post_body(body: String?): HttpURLConnection? {
        var conn: HttpURLConnection?
        try {
            val url = URL(urlString)
            conn = url.openConnection() as HttpURLConnection
            cookie?.let { conn.setRequestProperty("Cookie", it) }
            conn.instanceFollowRedirects = false

            conn.setRequestProperty("User-Agent", RetrofitHelper.getInstance().userAgent)
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("Content-Length", body!!.length.toString())
            conn.setRequestProperty("Accept-Charset", "GBK")
            conn.requestMethod = "POST"
            conn.doOutput = true

            conn.connect()

            OutputStreamWriter(conn.outputStream).use { out ->
                out.write(body)
                out.flush()
            }

            NLog.i(LOG_TAG, conn.responseMessage)
        } catch (e: Exception) {
            conn = null
            NLog.e(LOG_TAG, NLog.getStackTraceString(e))
        }
        return conn
    }

    companion object {
        private val LOG_TAG = HttpPostClient::class.java.simpleName
    }
}
