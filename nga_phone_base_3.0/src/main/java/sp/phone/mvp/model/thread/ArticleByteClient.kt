package sp.phone.mvp.model.thread

import com.justwen.androidnga.base.network.retrofit.NgaCdnCookieStore
import com.justwen.androidnga.base.network.retrofit.converter.NgaGbkDecoder
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.MalformedInputException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Scoped thread page transport (read.php + app_api.php). No shared account interceptors or Cookie lookup. */
class ArticleByteClient(
    private val calls: Call.Factory = newClient(),
    private val cdnCookies: NgaCdnCookieStore = NgaCdnCookieStore.shared,
) {
    suspend fun read(operation: ArticleOperation): String {
        var attempts = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            when (val outcome = attempt(operation)) {
                is Attempt.Decoded -> return outcome.text
                is Attempt.Retryable -> {
                    if (attempts + 1 >= MAX_ATTEMPTS) throw outcome.failure
                }
            }
            attempts++
        }
    }

    private suspend fun attempt(operation: ArticleOperation): Attempt {
        val origin = validateOrigin(operation.origin)
        val host = URI(origin).host!!
        val request = request(operation, cdnCookies.cookieHeader(host))
        return suspendCancellableCoroutine { cont ->
            if (!cont.isActive) return@suspendCancellableCoroutine
            val call = suspendRunCatching { calls.newCall(request) }.getOrElse { error ->
                if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(error))
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation { call.cancel() }
            suspendRunCatching {
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(e))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val outcome = suspendRunCatching {
                            response.use { res ->
                                val refreshed = cdnCookies.updateFrom(
                                    res.request.url.host,
                                    res.headers.values("Set-Cookie"),
                                )
                                if (res.code == 302 && refreshed && isSelfRedirect(res.request.url, res.header("Location"))) {
                                    return@suspendRunCatching Attempt.Retryable(
                                        ArticleFailure(ArticleFailureKind.ACCESS, httpStatus = 302),
                                    )
                                }
                                ArticleErrors.classifyHttp(res.code)
                                Attempt.Decoded(decode(res, operation))
                            }
                        }
                        if (!cont.isActive) return
                        outcome.onSuccess(cont::resume)
                            .onFailure { cont.resumeWithException(ArticleErrors.failure(it)) }
                    }
                })
            }.onFailure { error ->
                if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(error))
            }
        }
    }

    private sealed interface Attempt {
        data class Decoded(val text: String) : Attempt
        data class Retryable(val failure: ArticleFailure) : Attempt
    }

    private fun isSelfRedirect(url: HttpUrl, location: String?): Boolean {
        val target = location?.toHttpUrlOrNull() ?: return false
        return target.scheme == url.scheme && target.host == url.host && target.port == url.port &&
            target.encodedPath == url.encodedPath && target.encodedQuery == url.encodedQuery
    }

    companion object {
        const val MAX_BODY_BYTES = 4 * 1024 * 1024
        private const val MAX_ATTEMPTS = 3
        private val allowedCharsets = setOf("UTF-8", "UTF8", "GBK", "GB2312", "GB18030")

        fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE)
            .proxyAuthenticator(Authenticator.NONE)
            .build()

        fun validateOrigin(origin: String): String {
            val uri = try {
                URI(origin)
            } catch (_: Exception) {
                throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            }
            val host = uri.host?.lowercase(Locale.ROOT)
            if (uri.scheme != "https" || host == null || !NgaCdnCookieStore.isNgaHost(host) ||
                uri.rawUserInfo != null || uri.port !in listOf(-1, 443) || uri.rawQuery != null ||
                uri.rawFragment != null || uri.rawPath !in listOf("", "/") || uri.rawAuthority?.contains('%') == true
            ) {
                throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            }
            return "https://$host"
        }

        fun request(operation: ArticleOperation, cdnCookie: String? = null): Request {
            val origin = validateOrigin(operation.origin)
            val query = operation.key.query
            if (!query.isValid() || operation.page <= 0) throw ArticleFailure(ArticleFailureKind.CONTENT)
            val cookie = NgaCdnCookieStore.mergeCookieHeader(operation.account.cookieHeader(), cdnCookie).orEmpty()
            val builder = Request.Builder()
                .header("Cookie", cookie)
                .header("User-Agent", operation.userAgent)
                .header("X-User-Agent", "Nga_Official")
            if (operation.source == ArticleSource.APP_API) {
                val fields = FormBody.Builder().add("page", operation.page.toString())
                if (query.tid != 0) fields.add("tid", query.tid.toString())
                if (query.pid != 0) fields.add("pid", query.pid.toString())
                if (query.authorId != 0) fields.add("authorid", query.authorId.toString())
                builder.url("$origin/app_api.php?__lib=post&__act=list").post(fields.build())
            } else {
                val url = buildString {
                    append(origin).append("/read.php?&page=").append(operation.page).append("&__output=8&noprefix&v2")
                    if (query.tid != 0) append("&tid=").append(query.tid)
                    if (query.pid != 0) append("&pid=").append(query.pid)
                    if (query.authorId != 0) append("&authorid=").append(query.authorId)
                }
                builder.url(url).get()
            }
            return builder.build()
        }

        private val gbkCharsets = setOf(
            Charset.forName("GBK"),
            Charset.forName("GB2312"),
            Charset.forName("GB18030"),
        )

        private val jsonPrefix = "/*\$js\$*/".toByteArray(Charsets.US_ASCII)

        /** Only distinguish the two accepted object prefixes; never log raw payloads. */
        private fun ByteArray.firstPayloadByte(offset: Int): Char? {
            var start = offset
            while (start < size && this[start].toInt().toChar().isWhitespace()) start++
            if (jsonPrefix.indices.all { getOrNull(start + it) == jsonPrefix[it] }) {
                start += jsonPrefix.size
                while (start < size && this[start].toInt().toChar().isWhitespace()) start++
            }
            return getOrNull(start)?.toInt()?.toChar()
        }

        private fun decode(response: Response, operation: ArticleOperation): String {
            val body = response.body ?: throw ArticleFailure(ArticleFailureKind.EMPTY)
            val declared = body.contentLength()
            if (declared > MAX_BODY_BYTES) throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            val bytes = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size().toLong() + count > MAX_BODY_BYTES) throw ArticleFailure(ArticleFailureKind.PROTOCOL)
                    bytes.write(buffer, 0, count)
                }
            }
            if (bytes.size() == 0) throw ArticleFailure(ArticleFailureKind.EMPTY)
            val encoded = bytes.toByteArray()
            val bom = encoded.size >= 3 && encoded[0] == 0xef.toByte() &&
                encoded[1] == 0xbb.toByte() && encoded[2] == 0xbf.toByte()
            val first = encoded.firstPayloadByte(if (bom) 3 else 0)
            if (first == '<') throw ArticleFailure(ArticleFailureKind.ACCESS, reason = ArticleFailureReason.HTML)
            fun unreadable(): Nothing {
                if (first != '{') throw ArticleFailure(ArticleFailureKind.PROTOCOL)
                val failure = ArticleFailure(ArticleFailureKind.PROTOCOL, reason = ArticleFailureReason.UNREADABLE_JSON)
                // A one-to-one byte view for structural inspection only, never a display decoder.
                val start = if (bom) 3 else 0
                val envelope = String(encoded, start, encoded.size - start, Charsets.ISO_8859_1)
                throw ArticleErrors.damagedPayload(envelope, operation, failure)
            }
            if (declared >= 0 && declared != encoded.size.toLong()) unreadable()
            val charset = try {
                if (bom) Charsets.UTF_8 else charset(response.header("Content-Type"))
            } catch (_: ArticleFailure) {
                unreadable()
            }
            return try {
                if (charset in gbkCharsets) {
                    NgaGbkDecoder.decode(encoded) { buf, offset, length ->
                        decodeStrictWithFallback(buf, offset, length, charset)
                    }
                } else {
                    decodeStrictWithFallback(encoded, 0, encoded.size, charset)
                }
            } catch (_: CharacterCodingException) {
                if (first != '{' || charset !in gbkCharsets) unreadable()
                // Keep successful GBK and mixed mappings. Never accept replacement characters
                // by silently decoding an invalid byte stream with the platform defaults.
                try {
                    decodeStrict(encoded, 0, encoded.size, Charsets.UTF_8)
                } catch (_: CharacterCodingException) {
                    unreadable()
                }
            }
        }

        private class TruncatedTail : CharacterCodingException()

        private fun decodeStrictWithFallback(
            bytes: ByteArray,
            offset: Int,
            length: Int,
            charset: Charset,
        ): String {
            return try {
                decodeStrict(bytes, offset, length, charset)
            } catch (error: CharacterCodingException) {
                if (charset != Charset.forName("GBK")) {
                    if (error is TruncatedTail) throw ArticleFailure(ArticleFailureKind.FORMAT)
                    throw error
                }
                // NGA may label GB18030 content as GBK. Preserve successful GBK mappings.
                try {
                    decodeStrict(bytes, offset, length, Charset.forName("GB18030"))
                } catch (fallback: CharacterCodingException) {
                    if (error is TruncatedTail) throw ArticleFailure(ArticleFailureKind.FORMAT)
                    throw fallback
                }
            }
        }

        private fun decodeStrict(
            bytes: ByteArray,
            offset: Int,
            length: Int,
            charset: Charset,
        ): String {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return try {
                decoder.decode(ByteBuffer.wrap(bytes, offset, length)).toString()
            } catch (error: MalformedInputException) {
                if (offset + length == bytes.size && truncatedTail(bytes, offset, length, charset)) {
                    throw TruncatedTail()
                }
                throw error
            }
        }

        private fun truncatedTail(
            bytes: ByteArray,
            offset: Int,
            length: Int,
            charset: Charset,
        ): Boolean {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val input = ByteBuffer.wrap(bytes, offset, length)
            val output = CharBuffer.allocate(
                (length * decoder.maxCharsPerByte()).toInt().coerceAtLeast(1) + 16,
            )
            val result = decoder.decode(input, output, true)
            if (result.isMalformed) {
                // OpenJDK reports the malformed sequence start in input.position(); Android's
                // ICU decoder advances past it. Accept either convention only when the prefix
                // before the malformed bytes decodes cleanly, so a middle error followed by
                // valid bytes cannot masquerade as a truncated tail.
                val beforeStart = input.position() > 0 &&
                    input.position() + result.length() == input.limit() &&
                    decodesCleanly(bytes, offset, input.position(), charset)
                val beforeAdvanced = input.position() == input.limit() &&
                    input.position() > result.length() &&
                    decodesCleanly(bytes, offset, input.position() - result.length(), charset)
                return beforeStart || beforeAdvanced
            }
            if (!result.isUnderflow) return false
            // Android's ICU decoder reports an incomplete final multibyte sequence on flush().
            return decoder.flush(output).isMalformed && output.position() > 0
        }

        private fun decodesCleanly(
            bytes: ByteArray,
            offset: Int,
            length: Int,
            charset: Charset,
        ): Boolean {
            if (length <= 0) return false
            return try {
                charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, length))
                true
            } catch (_: CharacterCodingException) {
                false
            }
        }

        internal fun charset(contentType: String?): Charset {
            if (contentType == null) return Charset.forName("GBK")
            val pieces = contentType.split(';').drop(1).map(String::trim)
            val declarations = pieces.filter { it.substringBefore('=').trim().equals("charset", true) }
            if (declarations.isEmpty()) {
                if (pieces.any { it.startsWith("charset", true) }) throw ArticleFailure(ArticleFailureKind.PROTOCOL)
                return Charset.forName("GBK")
            }
            if (declarations.size != 1 || '=' !in declarations[0]) throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            val declared = declarations[0].substringAfter('=').trim()
            val name = if (declared.startsWith('"') && declared.endsWith('"') && declared.length > 2) {
                declared.substring(1, declared.length - 1)
            } else {
                declared
            }
            if (name.uppercase(Locale.ROOT) !in allowedCharsets) {
                throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            }
            return Charset.forName(name)
        }
    }
}
