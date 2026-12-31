package sp.phone.profile

import com.justwen.androidnga.base.network.retrofit.NgaTransportPrimitives
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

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
        private const val MAX_CID_LENGTH = 512

        fun create(origin: String?, uid: String?, cid: String?, userAgent: String?): ProfileSession? {
            val normalized = normalizeOrigin(origin) ?: return null
            if (!isHeaderText(userAgent, 1024)) return null
            if (uid == null && cid == null) {
                return ProfileSession(normalized, "0", "", userAgent!!)
            }
            val cookie = NgaTransportPrimitives.formatSessionCookie(uid, cid, maxCidLength = MAX_CID_LENGTH)
                ?: return null
            return ProfileSession(normalized, uid!!, cookie, userAgent!!)
        }

        internal fun normalizeOrigin(value: String?): String? =
            NgaTransportPrimitives.normalizeHttpsOrigin(value)

        internal fun isUid(uid: String?, guestAllowed: Boolean): Boolean =
            (guestAllowed && uid == "0") || NgaTransportPrimitives.normalizePositiveUid(uid) != null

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

        fun newClient(): OkHttpClient = NgaTransportPrimitives.newIsolatedClient(
            connectTimeoutSeconds = 10,
            readTimeoutSeconds = 10,
            callTimeoutSeconds = 20,
            strip503RetryAfter = true,
        )

        internal fun readResponse(response: Response, author: Int, now: Long): ProfileLocationResult {
            val code = response.code
            if (code == 429) {
                return ProfileLocationResult.rateLimit(retryAt(response.header("Retry-After"), now))
            }
            if (code == 503 || code in 300..499) {
                // Redirects, auth, challenge, site rejection, or 503 stop supplemental reads.
                return ProfileLocationResult.rejected()
            }
            val body = response.body ?: return ProfileLocationResult.failure()
            val bytes = NgaTransportPrimitives.readBoundedBytes(body, MAX_RESPONSE_BYTES)
                ?: return ProfileLocationResult.failure()
            return try {
                val text = NgaTransportPrimitives.decodeStrict(bytes, PROFILE_CHARSET)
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
