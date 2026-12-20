package gov.anzong.androidnga.activity

import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import sp.phone.param.HttpPostClient
import java.io.IOException
import java.net.CookieHandler
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.function.BooleanSupplier

/** Avatar-only extension of the existing form client: pinned Cookie, bounded I/O, no redirects. */
class AvatarPostClient(
    private val endpoint: String?,
    cookie: String?,
    private val allowed: BooleanSupplier,
    private val connections: ConnectionFactory,
) : HttpPostClient(endpoint, cookie) {

    fun interface ConnectionFactory {
        @Throws(IOException::class)
        fun open(url: URL): HttpURLConnection

        fun userAgent(): String? = "NGA-Just-Works-Android"
    }

    @Volatile
    private var connection: HttpURLConnection? = null

    constructor(endpoint: String?, cookie: String?, allowed: BooleanSupplier) : this(
        endpoint,
        cookie,
        allowed,
        object : ConnectionFactory {
            @Throws(IOException::class)
            override fun open(url: URL): HttpURLConnection = url.openConnection() as HttpURLConnection

            override fun userAgent(): String? = RetrofitHelper.getInstance().userAgent
        },
    )

    override fun post_body(body: String?): HttpURLConnection? {
        return try {
            if (body == null || !allowed.asBoolean || !AvatarImagePolicy.isSafeUploadedUrl(endpoint)) return null
            // A global handler could silently append a different account's cookie. Never mutate it.
            if (CookieHandler.getDefault() != null) return null
            val url = URL(endpoint)
            if ("https" != url.protocol) return null
            val data = body.toByteArray(Charset.forName("GBK"))
            val conn = connections.open(url)
            connection = conn
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.setRequestProperty("Cookie", cookie)
            conn.setRequestProperty("User-Agent", connections.userAgent())
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("Accept-Charset", "GBK")
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(data.size)
            if (!allowed.asBoolean || CookieHandler.getDefault() != null) {
                disconnect()
                return null
            }
            conn.outputStream.use { out ->
                if (!allowed.asBoolean || CookieHandler.getDefault() != null) {
                    disconnect()
                    return null
                }
                out.write(data)
            }
            conn
        } catch (_: IOException) {
            disconnect()
            null
        } catch (_: RuntimeException) {
            disconnect()
            null
        }
    }

    fun disconnect() {
        val current = connection
        connection = null
        current?.disconnect()
    }
}
