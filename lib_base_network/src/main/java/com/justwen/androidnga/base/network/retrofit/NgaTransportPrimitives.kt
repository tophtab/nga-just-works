package com.justwen.androidnga.base.network.retrofit

import okhttp3.Authenticator
import okhttp3.Cache
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URISyntaxException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Stateless NGA transport primitives shared across scoped feature clients:
 * HTTPS origin normalization, UID/CID cookie validation, isolated OkHttpClient creation,
 * bounded body reads, strict charset decoding, and Content-Type charset allowlist parsing.
 */
object NgaTransportPrimitives {
    const val DEFAULT_MAX_CID_LENGTH = 4096
    private const val MAX_CONTENT_TYPE_LENGTH = 1024

    val DEFAULT_CHARSET: Charset = Charset.forName("GBK")
    val ALLOWED_CHARSETS: Set<String> = setOf("UTF-8", "UTF8", "GBK", "GB2312", "GB18030")

    private val UID_REGEX = Regex("[1-9][0-9]{0,9}")
    private val CONTENT_TYPE_PARAM = Pattern.compile(
        "([!#$%&'*+.^_`|~0-9A-Za-z-]+)\\s*=\\s*(?:\"([^\"\\r\\n]*)\"|([!#$%&'*+.^_`|~0-9A-Za-z-]+))",
    )

    /**
     * Validates an HTTPS NGA origin backed by [NgaCdnCookieStore.isNgaHost] and normalizes it
     * to `https://<lowercase-host>`, rejecting userinfo, non-443 ports, queries, fragments,
     * non-root paths, and malformed/percent-encoded authorities.
     */
    fun normalizeHttpsOrigin(origin: String?): String? {
        if (origin == null) return null
        return try {
            val uri = URI(origin)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            val rawPath = uri.rawPath ?: return null
            val rawAuthority = uri.rawAuthority ?: return null
            if (!"https".equals(uri.scheme, ignoreCase = true) ||
                !NgaCdnCookieStore.isNgaHost(host) ||
                uri.rawUserInfo != null ||
                (uri.port != -1 && uri.port != 443) ||
                uri.rawQuery != null ||
                uri.rawFragment != null ||
                (rawPath.isNotEmpty() && rawPath != "/") ||
                !(rawAuthority.equals(host, ignoreCase = true) ||
                    rawAuthority.equals("$host:443", ignoreCase = true))
            ) {
                null
            } else {
                "https://$host"
            }
        } catch (_: URISyntaxException) {
            null
        }
    }

    /** Returns [uid] if it is a canonical positive integer in `1..Int.MAX_VALUE`, else `null`. */
    fun normalizePositiveUid(uid: String?): String? = uid?.takeIf {
        UID_REGEX.matches(it) && it.toLongOrNull()?.let { n -> n <= Int.MAX_VALUE } == true
    }

    /** Returns `true` when [cid] is non-empty printable ASCII without quote, comma, semicolon, or backslash. */
    fun isValidCid(cid: String?, maxLength: Int = DEFAULT_MAX_CID_LENGTH): Boolean {
        if (cid.isNullOrEmpty() || maxLength <= 0 || cid.length > maxLength) return false
        return cid.all { c ->
            c.code in 0x21..0x7e && c != '"' && c != ',' && c != ';' && c != '\\'
        }
    }

    /** Validates [uid] and [cid] and formats `ngaPassportUid=<uid>; ngaPassportCid=<cid>`, or `null` if invalid. */
    fun formatSessionCookie(
        uid: String?,
        cid: String?,
        maxCidLength: Int = DEFAULT_MAX_CID_LENGTH,
    ): String? {
        val validUid = normalizePositiveUid(uid) ?: return null
        if (!isValidCid(cid, maxCidLength)) return null
        return "ngaPassportUid=$validUid; ngaPassportCid=$cid"
    }

    private val sharedIsolatedBaseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE)
            .proxyAuthenticator(Authenticator.NONE)
            .build()
    }

    /**
     * Returns an isolated [OkHttpClient] with redirects, SSL redirects, connection failure retries,
     * cookies, and host/proxy authenticators disabled, sharing the isolated connection pool and dispatcher.
     */
    fun newIsolatedClient(
        connectTimeoutSeconds: Long? = null,
        readTimeoutSeconds: Long? = null,
        callTimeoutSeconds: Long? = null,
        cache: Cache? = null,
        strip503RetryAfter: Boolean = false,
    ): OkHttpClient {
        if (connectTimeoutSeconds == null &&
            readTimeoutSeconds == null &&
            callTimeoutSeconds == null &&
            cache == null &&
            !strip503RetryAfter
        ) {
            return sharedIsolatedBaseClient
        }
        return sharedIsolatedBaseClient.newBuilder().apply {
            cache?.let { cache(it) }
            connectTimeoutSeconds?.let { connectTimeout(it, TimeUnit.SECONDS) }
            readTimeoutSeconds?.let { readTimeout(it, TimeUnit.SECONDS) }
            callTimeoutSeconds?.let { callTimeout(it, TimeUnit.SECONDS) }
            if (strip503RetryAfter) {
                addNetworkInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    // OkHttp retries 503 + Retry-After: 0 even when retryOnConnectionFailure is false.
                    // Remove only its 503 follow-up hint; preserve status/body and all 429 metadata.
                    if (response.code() == 503) response.newBuilder().removeHeader("Retry-After").build() else response
                }
            }
        }.build()
    }

    /**
     * Reads at most [maxBytes] from [body], returning `null` if the declared length or
     * streamed payload exceeds [maxBytes] (or a stream returns 0 bytes).
     */
    @Throws(IOException::class)
    fun readBoundedBytes(body: ResponseBody, maxBytes: Int): ByteArray? {
        if (body.contentLength() > maxBytes) return null
        return body.byteStream().use { readBoundedBytes(it, maxBytes) }
    }

    /** Reads at most [maxBytes] from [stream], returning `null` if the payload exceeds [maxBytes] or reads 0 bytes. */
    @Throws(IOException::class)
    fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        require(maxBytes >= 0) { "maxBytes must be non-negative" }
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val limit = minOf(buffer.size, maxBytes - output.size() + 1)
            val count = stream.read(buffer, 0, limit)
            if (count < 0) break
            if (count == 0) return null
            if (output.size().toLong() + count > maxBytes) return null
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    /** Strictly decodes [bytes] using [CodingErrorAction.REPORT] for malformed and unmappable sequences. */
    @Throws(CharacterCodingException::class)
    fun decodeStrict(
        bytes: ByteArray,
        charset: Charset,
        offset: Int = 0,
        length: Int = bytes.size - offset,
    ): String = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes, offset, length))
        .toString()

    /**
     * Parses a `Content-Type` header against [ALLOWED_CHARSETS], defaulting to [DEFAULT_CHARSET] (GBK)
     * when [contentType] is `null` or omits `charset`. Optionally enforces [allowedMimeTypes].
     */
    fun parseAllowedCharset(
        contentType: String?,
        allowedMimeTypes: Set<String>? = null,
    ): Charset? {
        if (contentType == null) return DEFAULT_CHARSET
        if (contentType.length > MAX_CONTENT_TYPE_LENGTH) return null
        val pieces = contentType.split(';')
        val mediaType = pieces[0].trim().lowercase(Locale.ROOT)
        if (mediaType.isEmpty()) return null
        if (allowedMimeTypes != null && mediaType !in allowedMimeTypes) return null
        var name = "GBK"
        var seenCharset = false
        for (i in 1 until pieces.size) {
            val matcher = CONTENT_TYPE_PARAM.matcher(pieces[i].trim())
            if (!matcher.matches()) return null
            val key = matcher.group(1) ?: return null
            if (key.equals("charset", ignoreCase = true)) {
                if (seenCharset) return null
                seenCharset = true
                name = matcher.group(2) ?: matcher.group(3) ?: return null
            } else if (key.lowercase(Locale.ROOT).startsWith("charset")) {
                return null
            }
        }
        if (name.uppercase(Locale.ROOT) !in ALLOWED_CHARSETS) return null
        return Charset.forName(name)
    }
}
