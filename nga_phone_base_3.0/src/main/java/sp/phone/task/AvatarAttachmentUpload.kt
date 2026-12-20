package sp.phone.task

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import gov.anzong.androidnga.activity.AvatarImagePolicy
import gov.anzong.androidnga.common.util.NgaImageHost
import java.io.IOException
import java.net.CookieHandler
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.function.BooleanSupplier

/** One confirmed preview. Keep account-bound preflight separate from the attachment upload. */
internal class AvatarAttachmentUpload(
    private val origin: String?,
    private val cookie: String?,
    private val agent: String?,
    private val allowed: BooleanSupplier,
    private val connections: Connections,
) {
    fun interface Connections {
        @Throws(IOException::class)
        fun open(url: URL): HttpURLConnection
    }

    @Volatile
    private var cancelled = false

    @Volatile
    private var connection: HttpURLConnection? = null

    fun cancel() {
        cancelled = true
        connection?.disconnect()
    }

    private fun active(): Boolean =
        !cancelled && allowed.asBoolean && CookieHandler.getDefault() == null

    fun send(png: ByteArray?): String? {
        if (png == null || png.isEmpty() || png.size > AvatarImagePolicy.MAX_BYTES) return null
        return try {
            if (!active() || cookie.isNullOrEmpty() || origin == null || !ORIGIN_REGEX.matches(origin)) {
                return null
            }
            // Same preflight as TopicPostModel.getPostInfo. No post content or publication action.
            val metadata = request(URL("${origin}post.php?fid=$FID&lite=js&action=new"), null, null)
            val data = dataOf(metadata)
            if (data == null || data["auth"] !is String || !active()) return null
            val auth = data.getString("auth")
            if (!AUTH_REGEX.matches(auth)) return null
            val response = request(URL(ATTACHMENT), auth, png)
            if (active()) pictureUrl(response) else null
        } catch (_: RuntimeException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    @Throws(IOException::class)
    private fun request(url: URL, auth: String?, png: ByteArray?): String? {
        if (!active()) return null
        val current = connections.open(url)
        connection = current
        try {
            if (!active()) return null
            current.instanceFollowRedirects = false
            current.useCaches = false
            current.connectTimeout = 15000
            current.readTimeout = 20000
            current.requestMethod = "POST"
            current.setRequestProperty("User-Agent", agent)
            current.setRequestProperty("X-User-Agent", "Nga_Official")
            current.doOutput = true
            if (png == null) {
                current.setRequestProperty("Cookie", cookie)
                current.setFixedLengthStreamingMode(0)
                if (!active()) return null
                current.outputStream.close()
            } else {
                val boundary = UUID.randomUUID().toString()
                val header = header(boundary, auth.orEmpty())
                val tail = "\r\n--$boundary--\r\n".toByteArray(StandardCharsets.US_ASCII)
                try {
                    current.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    current.setFixedLengthStreamingMode(header.size.toLong() + png.size + tail.size)
                    if (!active()) return null
                    current.outputStream.use { out ->
                        if (!active()) return null
                        out.write(header)
                        var offset = 0
                        while (offset < png.size) {
                            if (!active()) return null
                            out.write(png, offset, minOf(8192, png.size - offset))
                            offset += 8192
                        }
                        if (!active()) return null
                        out.write(tail)
                    }
                } finally {
                    header.fill(0)
                }
            }
            val status = current.responseCode
            if (status < 200 || status >= 300 || !active()) return null
            current.inputStream.use { input ->
                val response = AvatarImagePolicy.readBounded(input, 256 * 1024, { active() })
                val type = current.contentType
                val charset = if (type != null && type.lowercase(Locale.ROOT).contains("utf-8")) {
                    StandardCharsets.UTF_8
                } else {
                    Charset.forName("GB18030")
                }
                return String(response, charset)
            }
        } finally {
            connection = null
            current.disconnect()
        }
    }

    companion object {
        private const val ATTACHMENT = "https://img8.nga.cn/attach.php?"
        private const val PREFIX = "window.script_muti_get_var_store="
        private const val FID = "-7"
        private val ORIGIN_REGEX = Regex(
            "https://(?:bbs\\.nga\\.cn|bbs\\.ngacn\\.cc|nga\\.178\\.com|nga\\.donews\\.com|ngabbs\\.com)/"
        )
        private val AUTH_REGEX = Regex("[!-~]{1,2048}")
        private val PATH_REGEX = Regex("[A-Za-z0-9_-][A-Za-z0-9_.~/-]*")

        private fun header(boundary: String, auth: String): ByteArray {
            val body = StringBuilder()
            val fields = arrayOf(
                "v2" to "1",
                "attachment_file1_watermark" to "",
                "attachment_file1_dscp" to "",
                "attachment_file1_url_utf8_name" to "image.png",
                "fid" to FID,
                "auth" to auth,
                "func" to "upload",
                "attachment_file1_auto_size" to "",
                "attachment_file1_img" to "1",
                "origin_domain" to "bbs.ngacn.cc",
                "lite" to "js",
            )
            for ((name, value) in fields) {
                body.append("--").append(boundary)
                    .append("\r\nContent-Disposition: form-data; name=\"")
                    .append(name).append("\"\r\n\r\n").append(value).append("\r\n")
            }
            return body.append("--").append(boundary)
                .append("\r\nContent-Disposition: form-data; name=\"attachment_file1\"; filename=\"image.png\"\r\n")
                .append("Content-Type: image/png\r\n\r\n")
                .toString()
                .toByteArray(StandardCharsets.UTF_8)
        }

        private fun dataOf(raw: String?): JSONObject? {
            if (raw == null) return null
            var body = raw.trim()
            if (body.startsWith(PREFIX)) body = body.substring(PREFIX.length).trim()
            if (body.endsWith(";")) body = body.substring(0, body.length - 1)
            return try {
                val reply = JSON.parseObject(body, JSONReader.Feature.AllowUnQuotedFieldNames)
                if (reply == null || reply.containsKey("error") || reply.containsKey("error_code") ||
                    reply["data"] !is JSONObject
                ) {
                    null
                } else {
                    reply.getJSONObject("data")
                }
            } catch (_: RuntimeException) {
                null
            }
        }

        @JvmStatic
        fun pictureUrl(response: String?): String? {
            val data = dataOf(response)
            if (data == null || data["url"] !is String) return null
            var path = data.getString("url")
            val prefix = NgaImageHost.DEFAULT_ATTACHMENTS_PREFIX + "/"
            if (path.startsWith(prefix)) path = path.substring(prefix.length)
            if (path.startsWith("./")) path = path.substring(2)
            if (path.startsWith("/attachments/")) path = path.substring("/attachments/".length)
            if (path.length > 2048 || !PATH_REGEX.matches(path) || path.contains("..") ||
                path.contains("//") || path.endsWith("/")
            ) {
                return null
            }
            return prefix + path
        }
    }
}
