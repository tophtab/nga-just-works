package sp.phone.profile

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URISyntaxException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.concurrent.TimeUnit

/** An immutable request identity. It is never serialized or included in diagnostics. */
class ProfileSession private constructor(
    val origin: String,
    val accountUid: String,
    internal val cookie: String,
    internal val userAgent: String,
) {
    override fun equals(other: Any?): Boolean =
        other is ProfileSession &&
            origin == other.origin &&
            accountUid == other.accountUid &&
            cookie == other.cookie &&
            userAgent == other.userAgent

    override fun hashCode(): Int {
        var result = origin.hashCode()
        result = 31 * result + accountUid.hashCode()
        result = 31 * result + cookie.hashCode()
        result = 31 * result + userAgent.hashCode()
        return result
    }

    companion object {
        private val HOSTS = setOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "ngabbs.com")

        fun create(origin: String?, uid: String?, cid: String?, userAgent: String?): ProfileSession? {
            val normalized = normalizeOrigin(origin) ?: return null
            if (!isHeaderText(userAgent, 1024)) return null
            if (uid == null && cid == null) {
                return ProfileSession(normalized, "0", "", userAgent!!)
            }
            if (!isUid(uid, guestAllowed = false) || cid.isNullOrEmpty() || cid.length > 512) return null
            for (c in cid) {
                if (c.code <= 0x20 || c.code >= 0x7f || c == ';' || c == ',' || c == '"' || c == '\\') {
                    return null
                }
            }
            return ProfileSession(normalized, uid!!, "ngaPassportUid=$uid; ngaPassportCid=$cid", userAgent!!)
        }

        internal fun normalizeOrigin(value: String?): String? {
            if (value == null) return null
            return try {
                val uri = URI(value)
                val host = uri.host ?: return null
                if (!"https".equals(uri.scheme, ignoreCase = true) ||
                    host.lowercase(Locale.ROOT) !in HOSTS ||
                    uri.rawUserInfo != null ||
                    (uri.port != -1 && uri.port != 443) ||
                    uri.rawQuery != null ||
                    uri.rawFragment != null ||
                    !(uri.rawPath.isEmpty() || uri.rawPath == "/")
                ) {
                    null
                } else {
                    "https://${host.lowercase(Locale.ROOT)}"
                }
            } catch (_: URISyntaxException) {
                null
            }
        }

        internal fun isUid(uid: String?, guestAllowed: Boolean): Boolean {
            if (guestAllowed && uid == "0") return true
            if (uid.isNullOrEmpty() || uid.length > 10 || uid[0] == '0') return false
            if (uid.any { it !in '0'..'9' }) return false
            return uid.toLongOrNull()?.let { it <= Int.MAX_VALUE } == true
        }

        private fun isHeaderText(value: String?, bound: Int): Boolean {
            if (value.isNullOrEmpty() || value.length > bound) return false
            return value.all { it.code in 0x20..0x7e }
        }
    }
}

/** No raw response or account material crosses the supplemental read boundary. */
class ProfileLocationResult private constructor(
    val kind: Kind,
    val location: String?,
    val retryAt: Long,
) {
    enum class Kind { SUCCESS, FAILURE, NETWORK_FAILURE, RATE_LIMIT, SESSION_REJECTED }

    companion object {
        fun success(location: String?): ProfileLocationResult = ProfileLocationResult(Kind.SUCCESS, location, 0L)
        fun failure(): ProfileLocationResult = ProfileLocationResult(Kind.FAILURE, null, 0L)
        fun networkFailure(): ProfileLocationResult = ProfileLocationResult(Kind.NETWORK_FAILURE, null, 0L)
        fun rejected(): ProfileLocationResult = ProfileLocationResult(Kind.SESSION_REJECTED, null, 0L)
        fun rateLimit(retryAt: Long): ProfileLocationResult = ProfileLocationResult(Kind.RATE_LIMIT, null, retryAt)
    }
}

/** A bounded USER.PROFILE read without the legacy task's UI, logger, or shared interceptors. */
internal class ProfileLocationTransport(
    private val calls: Call.Factory = newClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) : AuthorLocationRepository.Transport {

    override fun fetch(
        session: ProfileSession,
        author: Int,
        callback: (ProfileLocationResult) -> Unit,
    ): AuthorLocationRepository.Cancellation {
        if (author <= 0) {
            callback(ProfileLocationResult.failure())
            return AuthorLocationRepository.Cancellation {}
        }
        val url = "${session.origin}/nuke.php?func=ucp&uid=$author"
        val request = Request.Builder()
            .url(url)
            .header("Referer", url)
            .header("Cookie", session.cookie)
            .header("User-Agent", session.userAgent)
            .header("X-User-Agent", "Nga_Official")
            .get()
            .build()
        val call = calls.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(ProfileLocationResult.networkFailure())
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { readResponse(it, author, clock()) }
                } catch (_: IOException) {
                    ProfileLocationResult.networkFailure()
                } catch (_: RuntimeException) {
                    ProfileLocationResult.failure()
                }
                callback(result)
            }
        })
        return AuthorLocationRepository.Cancellation { call.cancel() }
    }

    companion object {
        const val MAX_RESPONSE_BYTES = 256 * 1024
        private val PROFILE_CHARSET: Charset = Charset.forName("GBK")
        private val DIGITS_ONLY = Regex("[0-9]+")

        fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                // OkHttp retries 503 + Retry-After: 0 even when connection retries are disabled.
                // Remove only its 503 follow-up hint; preserve status/body and all 429 metadata.
                if (response.code == 503) response.newBuilder().removeHeader("Retry-After").build() else response
            }
            .build()

        internal fun readResponse(response: Response, author: Int, now: Long): ProfileLocationResult {
            val code = response.code
            if (code == 429) {
                return ProfileLocationResult.rateLimit(retryAt(response.header("Retry-After"), now))
            }
            if (code == 503 || code in 300..499) {
                // Redirects, auth, challenge, site rejection, or 503 stop supplemental reads.
                return ProfileLocationResult.rejected()
            }
            val body = response.body
            if (body == null || body.contentLength() > MAX_RESPONSE_BYTES) {
                return ProfileLocationResult.failure()
            }
            val bytes = readBounded(body.byteStream()) ?: return ProfileLocationResult.failure()
            return try {
                val text = PROFILE_CHARSET.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
                val parsed = ProfileLocationParser.parse(text, author)
                if (code != 200 && parsed.kind != ProfileLocationResult.Kind.SESSION_REJECTED) {
                    ProfileLocationResult.failure()
                } else {
                    parsed
                }
            } catch (_: CharacterCodingException) {
                ProfileLocationResult.failure()
            }
        }

        private fun readBounded(stream: InputStream): ByteArray? {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val limit = minOf(buffer.size, MAX_RESPONSE_BYTES + 1 - output.size())
                val count = stream.read(buffer, 0, limit)
                if (count == -1) break
                output.write(buffer, 0, count)
                if (output.size() > MAX_RESPONSE_BYTES) return null
            }
            return output.toByteArray()
        }

        internal fun retryAt(value: String?, now: Long): Long {
            val minimum = AuthorLocationCache.addTime(now, AuthorLocationCache.RATE_LIMIT_MILLIS)
            if (value == null || value.length > 128) return minimum
            val trimmed = value.trim()
            return try {
                if (DIGITS_ONLY.matches(trimmed)) {
                    val seconds = trimmed.toLong()
                    val millis = if (seconds > Long.MAX_VALUE / 1000L) Long.MAX_VALUE else seconds * 1000L
                    maxOf(minimum, AuthorLocationCache.addTime(now, millis))
                } else {
                    val serverTime = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant().toEpochMilli()
                    maxOf(minimum, serverTime)
                }
            } catch (_: NumberFormatException) {
                minimum
            } catch (_: DateTimeParseException) {
                minimum
            } catch (_: ArithmeticException) {
                minimum
            }
        }
    }
}
