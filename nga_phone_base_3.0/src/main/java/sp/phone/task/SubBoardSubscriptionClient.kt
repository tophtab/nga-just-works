package sp.phone.task

import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern

/** BOARD.SUBSCRIPTION.SET only: no shared interceptors, converters, credentials or retries. */
class SubBoardSubscriptionClient(
    /** The operation's sole I/O boundary; injected Calls in tests never open a socket. */
    private val calls: Call.Factory,
) {
    constructor() : this(newClient())

    fun interface Cancellable {
        fun cancel()
    }

    interface Listener {
        fun onSuccess(text: String)
        fun onError(failure: Failure)
    }

    fun interface Submission {
        fun enqueue(listener: Listener): Cancellable
    }

    fun post(request: Request): Submission = Submission { listener ->
        val disposed = AtomicBoolean(false)
        val ownedCall = AtomicReference<Call?>()
        val handle = Cancellable {
            if (disposed.compareAndSet(false, true)) {
                ownedCall.getAndSet(null)?.cancel()
            }
        }
        var possibleSend = false
        try {
            val call = calls.newCall(request)
            ownedCall.set(call)
            if (disposed.get()) {
                call.cancel()
                return@Submission handle
            }
            // Enqueue is the conservative possible-send boundary. Interceptor timeouts cannot
            // prove that a write was not sent; cancellation must not be treated as rejection.
            possibleSend = true
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    emitFailure(disposed, listener, e, true)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { owned ->
                            if (disposed.get()) return
                            classifyHttp(owned.code)
                            val text = decode(owned)
                            if (disposed.compareAndSet(false, true)) {
                                listener.onSuccess(text)
                            }
                        }
                    } catch (error: Exception) {
                        emitFailure(disposed, listener, error, true)
                    }
                }
            })
        } catch (error: Exception) {
            emitFailure(disposed, listener, error, possibleSend)
        }
        handle
    }

    enum class Kind {
        AUTH,
        ACCESS,
        RATE_LIMIT,
        PROTOCOL,
        UNKNOWN,
    }

    /** Safe display/throwable text. Raw request, response and credential-bearing causes stay out. */
    class Failure(@JvmField val kind: Kind) : RuntimeException(message(kind)) {
        companion object {
            private fun message(kind: Kind): String = when (kind) {
                Kind.AUTH -> "登录状态无效，请确认当前账号后重新登录。"
                Kind.ACCESS -> "服务器拒绝访问或要求验证，已停止订阅请求。"
                Kind.RATE_LIMIT -> "服务器限制了请求频率，请稍后核对，不要立即重试。"
                Kind.PROTOCOL -> "请求未发送：订阅参数、账号或 HTTPS 入口无效。"
                else -> UNKNOWN_MESSAGE
            }
        }
    }

    /** Snapshot before scheduling. Strings are immutable; no request-time global account lookup. */
    class Snapshot(
        origin: String?,
        selected: Boolean,
        uid: String?,
        cid: String?,
        userAgent: String?,
    ) {
        private val origin: String = validateOrigin(origin)
        private val cookie: String = cookie(selected, uid, cid)
        private val userAgent: String

        init {
            if (userAgent.isNullOrEmpty() || userAgent.length > 2048) {
                throw Failure(Kind.PROTOCOL)
            }
            for (c in userAgent) {
                if (c.code < 0x20 || c.code > 0x7e) throw Failure(Kind.PROTOCOL)
            }
            this.userAgent = userAgent
        }

        fun request(type: Int, parentFid: String?, child: String?, action: String?): Request {
            if (parentFid.isNullOrEmpty() || child.isNullOrEmpty() ||
                (action != "add" && action != "del")
            ) {
                throw Failure(Kind.PROTOCOL)
            }
            val url = "$origin/nuke.php".toHttpUrl().newBuilder()
                .addQueryParameter("__lib", "user_option")
                .addQueryParameter("__act", "set")
                .addQueryParameter("raw", "3")
                .addQueryParameter("type", type.toString())
                .addQueryParameter("__output", "8")
                .addQueryParameter("fid", parentFid)
                .addQueryParameter(action, child)
                .build()
            return Request.Builder()
                .url(url)
                .header("Cookie", cookie)
                .header("User-Agent", userAgent)
                .header("X-User-Agent", "Nga_Official")
                .post(EMPTY_ONE_SHOT)
                .build()
        }

        override fun toString(): String = "SubBoardSubscriptionSnapshot(redacted)"
    }

    companion object {
        const val MAX_BODY_BYTES = 256 * 1024
        const val UNKNOWN_MESSAGE = "订阅设置结果未知，请刷新核对，不要立即重试。"

        private val HOSTS = setOf(
            "bbs.nga.cn",
            "bbs.ngacn.cc",
            "nga.178.com",
            "nga.donews.com",
            "ngabbs.com",
        )
        private val MIME_TYPES = setOf(
            "application/json",
            "text/plain",
            "text/html",
            "application/javascript",
            "text/javascript",
        )
        private val ALLOWED_CHARSETS = setOf("UTF-8", "UTF8", "GBK", "GB2312", "GB18030")
        private val UID_REGEX = Regex("[1-9][0-9]{0,9}")
        private val PARAMETER = Pattern.compile(
            "([!#$%&'*+.^_`|~0-9A-Za-z-]+)\\s*=\\s*(?:\"([^\"\\r\\n]*)\"|([!#$%&'*+.^_`|~0-9A-Za-z-]+))"
        )

        // OkHttp can follow up a 503 Retry-After: 0 even with retryOnConnectionFailure=false.
        // One-shot body prevents every such internal replay while preserving a zero-byte POST.
        private val EMPTY_ONE_SHOT = object : RequestBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = 0
            override fun isOneShot(): Boolean = true
            override fun writeTo(sink: BufferedSink) {}
        }

        @JvmStatic
        fun newClient(): OkHttpClient {
            // Fresh defaults keep the existing timeout budget, without inheriting any shared hooks.
            return OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .cookieJar(CookieJar.NO_COOKIES)
                .authenticator(Authenticator.NONE)
                .proxyAuthenticator(Authenticator.NONE)
                .build()
        }

        private fun emitFailure(
            disposed: AtomicBoolean,
            listener: Listener,
            error: Throwable,
            possibleSend: Boolean,
        ) {
            if (disposed.compareAndSet(false, true)) {
                listener.onError(failure(error, possibleSend))
            }
        }

        @JvmStatic
        fun failure(error: Throwable?, possibleSend: Boolean): Failure {
            if (error is Failure) {
                if (error.kind != Kind.PROTOCOL || !possibleSend) return error
            }
            return Failure(if (possibleSend) Kind.UNKNOWN else Kind.PROTOCOL)
        }

        private fun classifyHttp(code: Int) {
            if (code == 401) throw Failure(Kind.AUTH)
            if (code == 403) throw Failure(Kind.ACCESS)
            if (code == 429) throw Failure(Kind.RATE_LIMIT)
            // Redirects, proxy/edge errors and other HTTP statuses do not confirm mutation outcome.
            if (code < 200 || code >= 300) throw Failure(Kind.UNKNOWN)
        }

        private fun validateOrigin(origin: String?): String {
            return try {
                val uri = URI(origin!!)
                val host = uri.host
                val rawPath = uri.rawPath
                val rawAuthority = uri.rawAuthority
                if (uri.scheme != "https" || host == null || !HOSTS.contains(host.lowercase(Locale.ROOT)) ||
                    uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443) ||
                    uri.rawQuery != null || uri.rawFragment != null ||
                    rawPath == null || !(rawPath.isEmpty() || rawPath == "/") ||
                    rawAuthority == null ||
                    !(rawAuthority.equals(host, ignoreCase = true) ||
                        rawAuthority.equals("$host:443", ignoreCase = true))
                ) {
                    throw Failure(Kind.PROTOCOL)
                }
                "https://" + host.lowercase(Locale.ROOT)
            } catch (_: Exception) {
                // Do not repair malformed selected tokens (including the quoted nga.178.com preset).
                throw Failure(Kind.PROTOCOL)
            }
        }

        private fun cookie(selected: Boolean, uid: String?, cid: String?): String {
            if (!selected) return ""
            // Match ArticleAccount's existing uid/cid validation without coupling a write to the reader.
            if (uid == null || !UID_REGEX.matches(uid)) throw Failure(Kind.AUTH)
            try {
                if (uid.toLong() > Int.MAX_VALUE) throw Failure(Kind.AUTH)
            } catch (_: NumberFormatException) {
                throw Failure(Kind.AUTH)
            }
            if (cid.isNullOrEmpty() || cid.length > 4096) throw Failure(Kind.AUTH)
            for (c in cid) {
                if (c.code < 0x21 || c.code > 0x7e || c == '"' || c == ',' || c == ';' || c == '\\') {
                    throw Failure(Kind.AUTH)
                }
            }
            return "ngaPassportUid=$uid; ngaPassportCid=$cid"
        }

        @JvmStatic
        @Throws(IOException::class)
        fun decode(response: Response): String {
            val body = response.body
            if (body == null || response.headers("Content-Type").size > 1) {
                throw Failure(Kind.PROTOCOL)
            }
            val charset = charset(response.header("Content-Type"))
            val declared = body.contentLength()
            if (declared < -1 || declared > MAX_BODY_BYTES) throw Failure(Kind.PROTOCOL)
            val bytes = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) throw Failure(Kind.PROTOCOL)
                    if (bytes.size() + count.toLong() > MAX_BODY_BYTES) {
                        throw Failure(Kind.PROTOCOL)
                    }
                    bytes.write(buffer, 0, count)
                }
            }
            if (bytes.size() == 0 || (declared >= 0 && declared != bytes.size().toLong())) {
                throw Failure(Kind.PROTOCOL)
            }
            // Preserve the bounded bytes until this operation chooses a charset; no lossy replacement,
            // body logging, global GBK converter, fallback charset guess or empty-string I/O recovery.
            return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes.toByteArray()))
                .toString()
        }

        private fun charset(contentType: String?): Charset {
            // This operation's pinned scalar response contract is GBK, including an absent charset.
            var name = "GBK"
            if (contentType != null) {
                if (contentType.length > 1024) throw Failure(Kind.PROTOCOL)
                val pieces = contentType.split(";")
                if (!MIME_TYPES.contains(pieces[0].trim().lowercase(Locale.ROOT))) {
                    throw Failure(Kind.PROTOCOL)
                }
                var seen = false
                for (i in 1 until pieces.size) {
                    val parameter = PARAMETER.matcher(pieces[i].trim())
                    if (!parameter.matches()) throw Failure(Kind.PROTOCOL)
                    val key = parameter.group(1)!!
                    if (key.equals("charset", ignoreCase = true)) {
                        if (seen) throw Failure(Kind.PROTOCOL)
                        seen = true
                        name = parameter.group(2) ?: parameter.group(3)!!
                    } else if (key.lowercase(Locale.ROOT).startsWith("charset")) {
                        throw Failure(Kind.PROTOCOL)
                    }
                }
            }
            if (!ALLOWED_CHARSETS.contains(name.uppercase(Locale.ROOT))) {
                throw Failure(Kind.PROTOCOL)
            }
            return Charset.forName(name)
        }
    }
}
