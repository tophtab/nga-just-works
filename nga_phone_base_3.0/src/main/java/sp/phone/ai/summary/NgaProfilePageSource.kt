package sp.phone.ai.summary

import com.alibaba.fastjson2.JSONObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import sp.phone.ai.SafeJsonParser
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Narrow TOPIC.LIST adapter for topic metadata and the viewed user's reply text.
 * The legacy shared converter/parser logs bodies, so this path decodes its own bounded response.
 * Cookie and UA are captured once per summary and never exposed to the model input.
 */
class NgaProfilePageSource @JvmOverloads constructor(
    private val domain: String?,
    cookie: String?,
    userAgent: String?,
    private val client: Call.Factory = newClient(),
    private val requests: ProfileRequestQueue = ProfileRequestQueue.shared(),
) : ProfileSummaryLoader.PageSource {

    private val cookie: String = cookie ?: ""
    private val userAgent: String = userAgent ?: ""

    override fun loadFirstPage(
        uid: String?,
        kind: ProfileSummaryLoader.Kind?,
        callback: ProfileSummaryLoader.PageCallback,
    ): SummaryController.Cancelable {
        val load = Load(uid, kind, callback)
        load.request()
        return load
    }

    private inner class Load(
        val uid: String?,
        val kind: ProfileSummaryLoader.Kind?,
        val callback: ProfileSummaryLoader.PageCallback,
    ) : SummaryController.Cancelable {
        var current: Call? = null
        var scheduled: ProfileRequestQueue.Ticket? = null
        var callbackStarted = false
        var stopped = false

        fun request() {
            val request: Request = try {
                buildRequest(domain, cookie, userAgent, uid, kind)
            } catch (_: IllegalArgumentException) {
                finish(null, null, "论坛地址或用户资料无效，请检查后重试")
                return
            }
            val ticket = requests.enqueue { ready -> start(request, ready) }
            val canceled: Boolean
            synchronized(this) {
                canceled = stopped
                if (!canceled) {
                    scheduled = ticket
                }
            }
            if (canceled) {
                ticket.cancel()
            }
        }

        fun start(request: Request, ticket: ProfileRequestQueue.Ticket) {
            val skipped: Boolean
            synchronized(this) {
                scheduled = ticket
                skipped = stopped
            }
            if (skipped) {
                ticket.skip()
                return
            }
            var call: Call? = null
            try {
                call = client.newCall(request)
                val canceled: Boolean
                synchronized(this) {
                    canceled = stopped
                    if (!canceled) {
                        current = call
                    }
                }
                if (canceled) {
                    call.cancel()
                    ticket.skip()
                    return
                }
                // No lock around enqueue: a fake call may read its response synchronously.
                // Cancellation after registration cancels this Call even before enqueue runs.
                call.enqueue(
                    object : Callback {
                        override fun onFailure(call: Call, exception: IOException) {
                            if (claimCallback(call)) {
                                finish(ticket, null, networkError(exception))
                            }
                        }

                        override fun onResponse(call: Call, response: Response) {
                            receive(ticket, call, response)
                        }
                    },
                )
            } catch (_: RuntimeException) {
                call?.cancel()
                if (call == null || claimCallback(call)) {
                    finish(ticket, null, RESPONSE_ERROR)
                }
            }
        }

        fun receive(ticket: ProfileRequestQueue.Ticket, call: Call, response: Response) {
            if (!claimCallback(call)) {
                response.close()
                return
            }
            var page: ProfileSummaryLoader.Page? = null
            var error: String? = null
            // Keep the queue slot through the read and close, but never hold a lifecycle lock.
            try {
                response.use { closedResponse ->
                    if (isActive()) {
                        if (call.isCanceled()) {
                            error = "读取 NGA 内容超时，请稍后重试"
                        } else {
                            error = statusError(closedResponse.code)
                            if (error == null) {
                                val raw = readBody(
                                    closedResponse.body,
                                    closedResponse.header("Content-Type"),
                                )
                                page = parsePage(raw, uid, kind)
                            }
                        }
                    }
                }
            } catch (exception: PageException) {
                error = exception.message
            } catch (exception: IOException) {
                error = networkError(exception)
            } catch (_: RuntimeException) {
                error = RESPONSE_ERROR
            }
            if (error == null && call.isCanceled()) {
                error = "读取 NGA 内容超时，请稍后重试"
            }
            finish(ticket, page, error)
        }

        @Synchronized
        fun claimCallback(call: Call): Boolean {
            if (current !== call || callbackStarted) {
                return false
            }
            callbackStarted = true
            return true
        }

        @Synchronized
        fun isActive(): Boolean = !stopped

        fun finish(
            ticket: ProfileRequestQueue.Ticket?,
            page: ProfileSummaryLoader.Page?,
            error: String?,
        ) {
            val deliver: Boolean
            synchronized(this) {
                deliver = !stopped
                stopped = true
                current = null
                scheduled = null
            }
            // Deliberate cancellation suppresses delivery, but must still release the slot.
            ticket?.complete()
            if (deliver) {
                if (error == null) {
                    callback.onSuccess(page)
                } else {
                    callback.onError(error)
                }
            }
        }

        override fun cancel() {
            val active: Call?
            val pending: ProfileRequestQueue.Ticket?
            synchronized(this) {
                stopped = true
                active = current
                pending = scheduled
            }
            pending?.cancel()
            active?.cancel()
        }
    }

    class PageException(safeMessage: String?) : Exception(safeMessage)

    companion object {
        const val MAX_RESPONSE_BYTES = 512 * 1024
        private val NGA_HOSTS = setOf(
            "bbs.nga.cn",
            "bbs.ngacn.cc",
            "nga.178.com",
            "nga.donews.com",
            "ngabbs.com",
        )
        private const val PREFIX = "window.script_muti_get_var_store="
        const val RESPONSE_ERROR = "NGA 内容格式异常，请稍后重试"
        private const val ACCESS_ERROR = "NGA 暂时无法提供公开内容，请检查登录状态或访问限制"
        private val UID_PATTERN = Regex("[1-9][0-9]{0,18}")
        private val INDEX_KEY_PATTERN = Regex("[0-9]{1,6}")
        private val TIMESTAMP_PATTERN = Regex("[0-9]{1,11}")

        @JvmStatic
        fun newClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .cookieJar(CookieJar.NO_COOKIES)
                .cache(null)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .addNetworkInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    // OkHttp can immediately repeat GET on 503 + Retry-After: 0 even with
                    // connection retries disabled. Keep this failure outside that follow-up
                    // path, preserving the first status/body and all 429 retry metadata.
                    if (response.code == 503) {
                        response.newBuilder().removeHeader("Retry-After").build()
                    } else {
                        response
                    }
                }
                .build()
        }

        private fun networkError(error: IOException): String {
            return if (error is InterruptedIOException) {
                "读取 NGA 内容超时，请稍后重试"
            } else {
                "读取 NGA 内容失败，请检查网络后重试"
            }
        }

        @JvmStatic
        fun buildRequest(
            domain: String?,
            cookie: String?,
            userAgent: String?,
            uid: String?,
            kind: ProfileSummaryLoader.Kind?,
        ): Request {
            if (uid == null || !UID_PATTERN.matches(uid) || kind == null) {
                throw IllegalArgumentException("论坛地址或用户资料无效")
            }
            val url = baseUrl(domain).newBuilder()
                .addPathSegment("thread.php")
                .addQueryParameter("authorid", uid)
            if (kind == ProfileSummaryLoader.Kind.REPLIES) {
                url.addQueryParameter("searchpost", "1")
            }
            url.addQueryParameter("page", "1")
                .addQueryParameter("lite", "js")
                .addQueryParameter("noprefix", null)
            return request(url.build(), cookie, userAgent)
        }

        private fun baseUrl(domain: String?): HttpUrl {
            val base = domain?.toHttpUrlOrNull()
            if (base == null || "https" != base.scheme || base.port != 443 ||
                !NGA_HOSTS.contains(base.host) || !base.username.isEmpty() ||
                !base.password.isEmpty() || "/" != base.encodedPath ||
                base.query != null || base.fragment != null
            ) {
                throw IllegalArgumentException("论坛地址无效")
            }
            return base
        }

        private fun request(url: HttpUrl, cookie: String?, userAgent: String?): Request {
            val request = Request.Builder()
                .url(url)
                .header("X-User-Agent", "Nga_Official")
            if (!cookie.isNullOrEmpty()) {
                request.header("Cookie", cookie)
            }
            if (!userAgent.isNullOrEmpty()) {
                request.header("User-Agent", userAgent)
            }
            return request.get().build()
        }

        private fun statusError(status: Int): String? {
            if (status in 200..299) {
                return null
            }
            if (status == 401) {
                return "NGA 登录状态已失效，请重新登录后重试"
            }
            if (status == 403) {
                return "NGA 拒绝访问，请在论坛中确认访问权限"
            }
            if (status == 429) {
                return "NGA 请求过于频繁，请稍后手动重试"
            }
            if (status in 300..399) {
                return "NGA 返回了重定向，请检查论坛域名后重试"
            }
            if (status >= 500) {
                return "NGA 服务暂时不可用，请稍后重试"
            }
            return ACCESS_ERROR
        }

        @Throws(IOException::class, PageException::class)
        private fun readBody(body: ResponseBody?, contentTypeHeader: String?): String {
            if (body == null || body.contentLength() > MAX_RESPONSE_BYTES) {
                throw PageException(RESPONSE_ERROR)
            }
            val source = body.source()
            source.request(MAX_RESPONSE_BYTES + 1L)
            if (source.buffer.size > MAX_RESPONSE_BYTES) {
                throw PageException("NGA 内容过长，暂时无法总结")
            }
            val type = body.contentType()
            // OkHttp returns null for both absent and malformed media types; only absence permits
            // the legacy GBK fallback. A declared but invalid type/charset is a protocol failure.
            if (contentTypeHeader != null && type == null) {
                throw PageException(RESPONSE_ERROR)
            }
            var charset = type?.charset()
            if (charset == null && type != null &&
                type.toString().lowercase(Locale.ROOT).contains("charset=")
            ) {
                throw PageException(RESPONSE_ERROR)
            }
            // The pinned NGA list representation defaults to GBK; an explicit charset wins.
            if (charset == null) {
                charset = Charset.forName("GBK")
            }
            val bytes = source.readByteArray()
            return try {
                charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: CharacterCodingException) {
                throw PageException(RESPONSE_ERROR)
            }
        }

        @JvmStatic
        @Throws(PageException::class)
        fun parsePage(
            raw: String?,
            uid: String?,
            kind: ProfileSummaryLoader.Kind?,
        ): ProfileSummaryLoader.Page {
            return ProfileSummaryLoader.Page(uid, kind, parseEntries(raw, uid, kind))
        }

        @JvmStatic
        @Throws(PageException::class)
        fun parseData(raw: String?): JSONObject {
            if (raw == null || raw.length > MAX_RESPONSE_BYTES) {
                throw PageException(RESPONSE_ERROR)
            }
            var text = raw.trim()
            if (text.startsWith(PREFIX)) {
                text = text.substring(PREFIX.length).trim()
            }
            if (text.endsWith(";")) {
                text = text.substring(0, text.length - 1)
            }
            if (text.startsWith("<")) {
                throw PageException(ACCESS_ERROR)
            }
            return try {
                val root = SafeJsonParser.parseObject(text) ?: throw PageException(RESPONSE_ERROR)
                if (root.containsKey("error")) {
                    throw PageException(ACCESS_ERROR)
                }
                val data = `object`(root["data"])
                if (data == null || data.containsKey("__MESSAGE")) {
                    throw PageException(ACCESS_ERROR)
                }
                data
            } catch (exception: PageException) {
                throw exception
            } catch (_: RuntimeException) {
                throw PageException(RESPONSE_ERROR)
            }
        }

        @Throws(PageException::class)
        private fun parseEntries(
            raw: String?,
            uid: String?,
            kind: ProfileSummaryLoader.Kind?,
        ): List<ProfileSummaryInput.Entry> {
            return try {
                val data = parseData(raw)
                val rows = `object`(data["__T"])
                val rowCount = data["__T__ROWS"]
                if (rows == null || rowCount !is Number || rowCount.toInt() < 0) {
                    throw PageException(RESPONSE_ERROR)
                }
                val keys = ArrayList<Int>()
                for (key in rows.keys) {
                    if (INDEX_KEY_PATTERN.matches(key)) {
                        keys.add(key.toInt())
                    }
                }
                keys.sort()
                if (keys.isEmpty() && rowCount.toInt() != 0) {
                    throw PageException(RESPONSE_ERROR)
                }
                val entries = ArrayList<ProfileSummaryInput.Entry>()
                for (index in keys) {
                    val row = `object`(rows[index.toString()]) ?: throw PageException(RESPONSE_ERROR)
                    // NGA mixes unavailable placeholders into otherwise usable activity pages.
                    if (hasUnavailableMarker(row)) {
                        continue
                    }
                    val authored = if (kind == ProfileSummaryLoader.Kind.REPLIES) {
                        `object`(row["__P"])
                    } else {
                        row
                    }
                    if (kind == ProfileSummaryLoader.Kind.REPLIES && hasUnavailableMarker(authored)) {
                        continue
                    }
                    if (authored == null || uid != scalar(authored["authorid"])) {
                        throw PageException("NGA 返回的内容与当前用户不符，请重新发起总结")
                    }
                    var reply = ""
                    if (kind == ProfileSummaryLoader.Kind.REPLIES) {
                        val content = authored["content"] as? String
                            ?: throw PageException("NGA 未提供回复正文，暂时无法总结")
                        reply = content
                    }
                    val title = scalar(row["subject"])
                    if (title.isEmpty()) {
                        throw PageException(RESPONSE_ERROR)
                    }
                    if (kind == ProfileSummaryLoader.Kind.TOPICS) {
                        positiveId(row["tid"])
                    }
                    entries.add(
                        ProfileSummaryInput.Entry(
                            title,
                            board(row),
                            date(authored["postdate"], ZoneId.systemDefault()),
                            reply,
                        ),
                    )
                    if (entries.size == ProfileSummaryInput.MAX_ITEMS_PER_PAGE) {
                        break
                    }
                }
                entries
            } catch (exception: PageException) {
                throw exception
            } catch (_: RuntimeException) {
                // Do not retain the parser exception: its text may contain the original response.
                throw PageException(RESPONSE_ERROR)
            }
        }

        @JvmStatic
        fun hasUnavailableMarker(row: JSONObject?): Boolean {
            if (row == null) {
                return false
            }
            val denied = row["denied"]
            val error = row["error"]
            return (denied is String && denied.trim().isNotEmpty()) ||
                (error is String && error.trim().isNotEmpty())
        }

        @JvmStatic
        fun `object`(value: Any?): JSONObject? = value as? JSONObject

        @JvmStatic
        fun scalar(value: Any?): String = if (value is String || value is Number) value.toString() else ""

        @JvmStatic
        @Throws(PageException::class)
        fun positiveId(value: Any?): String {
            val id = scalar(value)
            if (!UID_PATTERN.matches(id)) {
                throw PageException(RESPONSE_ERROR)
            }
            return id
        }

        private fun board(row: JSONObject): String {
            var parent = `object`(row["parent"])
            if (parent == null) {
                val parentText = row["parent"] as? String
                if (parentText != null && parentText.length <= 4096) {
                    parent = SafeJsonParser.parseObject(parentText)
                }
            }
            val name = if (parent == null) "" else scalar(parent["2"])
            return if (name.isEmpty()) "版面 ${scalar(row["fid"])}" else name
        }

        @JvmStatic
        fun date(value: Any?, zone: ZoneId): String {
            val number = scalar(value)
            if (!TIMESTAMP_PATTERN.matches(number)) {
                return "日期未提供"
            }
            // Match the legacy app's SimpleDateFormat/Calendar use of the device's display zone.
            return Instant.ofEpochSecond(number.toLong()).atZone(zone).toLocalDate().toString()
        }
    }
}
