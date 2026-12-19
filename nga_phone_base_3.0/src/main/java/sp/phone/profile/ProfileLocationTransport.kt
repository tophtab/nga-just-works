package sp.phone.profile

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import java.util.function.LongSupplier

/** A bounded USER.PROFILE read without the legacy task's UI, logger, or shared interceptors. */
class ProfileLocationTransport(
    private val calls: Call.Factory,
    private val clock: LongSupplier,
) : AuthorLocationRepository.Transport {

    constructor(clock: LongSupplier) : this(newClient(), clock)

    override fun fetch(
        session: ProfileSession?,
        author: Int,
        callback: Consumer<ProfileLocationResult>,
    ): AuthorLocationRepository.Cancellation {
        if (session == null || author <= 0) {
            callback.accept(ProfileLocationResult.failure())
            return AuthorLocationRepository.Cancellation { }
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
                callback.accept(ProfileLocationResult.networkFailure())
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { closeable ->
                        readResponse(closeable, author, clock.asLong)
                    }
                } catch (_: IOException) {
                    ProfileLocationResult.networkFailure()
                } catch (_: RuntimeException) {
                    ProfileLocationResult.failure()
                }
                callback.accept(result)
            }
        })
        return AuthorLocationRepository.Cancellation { call.cancel() }
    }

    companion object {
        const val MAX_RESPONSE_BYTES: Int = 256 * 1024
        private val PROFILE_CHARSET: Charset = Charset.forName("GBK")
        private val DIGITS_REGEX = Regex("[0-9]+")

        @JvmStatic
        fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                // OkHttp retries 503 + Retry-After: 0 even when connection retries
                // are disabled. Remove only its 503 follow-up hint before that layer sees
                // it; preserve status/body and all 429 retry metadata for our classifier.
                if (response.code == 503) {
                    response.newBuilder().removeHeader("Retry-After").build()
                } else {
                    response
                }
            }
            .build()

        @JvmStatic
        @Throws(IOException::class)
        fun readResponse(response: Response, author: Int, now: Long): ProfileLocationResult {
            val code = response.code
            if (code == 429) {
                return ProfileLocationResult.rateLimit(retryAt(response.header("Retry-After"), now))
            }
            if (code == 503 || code in 300 until 500) {
                // Includes redirects, authentication, challenge and unknown site rejection.
                // A 503 stops supplemental reads even without a usable error body. Otherwise
                // the queue would keep querying other authors through the same failing endpoint.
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
                val maxRead = minOf(buffer.size, MAX_RESPONSE_BYTES + 1 - output.size())
                val count = stream.read(buffer, 0, maxRead)
                if (count == -1) break
                output.write(buffer, 0, count)
                if (output.size() > MAX_RESPONSE_BYTES) {
                    return null
                }
            }
            return output.toByteArray()
        }

        @JvmStatic
        fun retryAt(value: String?, now: Long): Long {
            val minimum = AuthorLocationCache.addTime(now, AuthorLocationCache.RATE_LIMIT_MILLIS)
            if (value == null || value.length > 128) {
                return minimum
            }
            val trimmed = value.trim()
            return try {
                if (DIGITS_REGEX.matches(trimmed)) {
                    val seconds = trimmed.toLong()
                    val millis = if (seconds > Long.MAX_VALUE / 1000) Long.MAX_VALUE else seconds * 1000
                    maxOf(minimum, AuthorLocationCache.addTime(now, millis))
                } else {
                    val serverTime = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant()
                        .toEpochMilli()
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
