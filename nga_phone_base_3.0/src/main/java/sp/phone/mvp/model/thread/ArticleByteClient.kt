package sp.phone.mvp.model.thread

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.FormBody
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

/** THREAD.PAGE / THREAD.PAGE.APP_COMPAT only. No shared interceptors, converters or Cookie lookup. */
class ArticleByteClient @JvmOverloads constructor(private val calls: Call.Factory = newClient()) {
    suspend fun read(operation: ArticleOperation): String = suspendCancellableCoroutine { cont ->
        if (!cont.isActive) return@suspendCancellableCoroutine
        val call = try {
            calls.newCall(request(operation))
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(error))
            return@suspendCancellableCoroutine
        }
        cont.invokeOnCancellation { call.cancel() }
        try {
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { res ->
                            ArticleErrors.classifyHttp(res.code)
                            val raw = decode(res)
                            if (cont.isActive) cont.resume(raw)
                        }
                    } catch (error: Exception) {
                        if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(error))
                    }
                }
            })
        } catch (e: CancellationException) {
            throw e
        } catch (error: Exception) {
            if (cont.isActive) cont.resumeWithException(ArticleErrors.failure(error))
        }
    }

    companion object {
        const val MAX_BODY_BYTES = 4 * 1024 * 1024
        private val hosts = setOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")

        @JvmStatic fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .cookieJar(CookieJar.NO_COOKIES).authenticator(Authenticator.NONE)
            .proxyAuthenticator(Authenticator.NONE).build()

        @JvmStatic fun validateOrigin(origin: String): String {
            val uri = try { URI(origin) } catch (_: Exception) { throw ArticleFailure(ArticleFailureKind.PROTOCOL) }
            if (uri.scheme != "https" || uri.host?.lowercase(Locale.ROOT) !in hosts ||
                uri.rawUserInfo != null || uri.port !in listOf(-1, 443) || uri.rawQuery != null ||
                uri.rawFragment != null || uri.rawPath !in listOf("", "/") || uri.rawAuthority?.contains('%') == true) {
                throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            }
            return "https://${uri.host.lowercase(Locale.ROOT)}"
        }

        @JvmStatic fun request(operation: ArticleOperation): Request {
            val origin = validateOrigin(operation.origin)
            val query = operation.key.query
            if (!query.isValid() || operation.page <= 0) throw ArticleFailure(ArticleFailureKind.CONTENT)
            val builder = Request.Builder()
                .header("Cookie", operation.account.cookieHeader())
                .header("User-Agent", operation.userAgent)
                .header("X-User-Agent", "Nga_Official")
            if (operation.source == ArticleSource.APP_API) {
                // Justwen 2becba2a ArticleListModel.loadPageWithAppApi, GPL-3.0.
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

        internal fun decode(response: Response): String {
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
            if (declared >= 0 && declared != bytes.size().toLong()) throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            if (bytes.size() == 0) throw ArticleFailure(ArticleFailureKind.EMPTY)
            val charset = charset(response.header("Content-Type"))
            val encoded = bytes.toByteArray()
            return try {
                try {
                    decodeStrict(encoded, charset)
                } catch (error: CharacterCodingException) {
                    if (charset != Charset.forName("GBK")) {
                        if (error is TruncatedTail) throw ArticleFailure(ArticleFailureKind.FORMAT)
                        throw error
                    }
                    // NGA may label GB18030 content as GBK. Preserve successful GBK mappings.
                    try {
                        decodeStrict(encoded, Charset.forName("GB18030"))
                    } catch (fallback: CharacterCodingException) {
                        // A decodable prefix with only a final incomplete character is a
                        // truncated document, not an unsupported encoding. Keep FORMAT so the
                        // existing App/browser recovery can read the same page.
                        if (error is TruncatedTail) throw ArticleFailure(ArticleFailureKind.FORMAT)
                        throw fallback
                    }
                }
            } catch (failure: ArticleFailure) {
                throw failure
            } catch (_: Exception) { throw ArticleFailure(ArticleFailureKind.PROTOCOL) }
        }

        private class TruncatedTail : CharacterCodingException()

        private fun decodeStrict(bytes: ByteArray, charset: Charset): String {
            val decoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return try {
                decoder.decode(ByteBuffer.wrap(bytes)).toString()
            } catch (error: MalformedInputException) {
                if (truncatedTail(bytes, charset)) throw TruncatedTail()
                throw error
            }
        }

        /** True when the only malformed input is an incomplete sequence at the very end. */
        private fun truncatedTail(bytes: ByteArray, charset: Charset): Boolean {
            val decoder = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val input = ByteBuffer.wrap(bytes)
            val output = CharBuffer.allocate(
                (bytes.size * decoder.maxCharsPerByte()).toInt().coerceAtLeast(1) + 16)
            val result = decoder.decode(input, output, true)
            return result.isMalformed && input.position() > 0 &&
                input.position() + result.length() == input.limit()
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
            val name = if (declared.startsWith('"') && declared.endsWith('"') && declared.length > 2)
                declared.substring(1, declared.length - 1) else declared
            if (name.uppercase(Locale.ROOT) !in setOf("UTF-8", "UTF8", "GBK", "GB2312", "GB18030")) {
                throw ArticleFailure(ArticleFailureKind.PROTOCOL)
            }
            return Charset.forName(name)
        }
    }
}
