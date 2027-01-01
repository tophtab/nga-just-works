package sp.phone.ai

import com.alibaba.fastjson2.JSON
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.ConnectionSpec
import okhttp3.CookieJar
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSink

/** A standalone, cancellable, UTF-8 client with no NGA or system credential transport. */
class AiSummaryClient {
    private val http: OkHttpClient
    private val modelsHttp: OkHttpClient
    private val summaryHttp: OkHttpClient
    private val testEndpoint: HttpUrl?

    interface Callback {
        /** Cumulative snapshots on the transport thread; UI callers dispatch to the main thread. */
        fun onProgress(answer: String, reasoning: String) {}
        fun onSuccess(text: String)
        fun onError(error: AiError)
    }

    interface ModelsCallback {
        /** Runs on the transport thread; UI callers must dispatch to the main thread. */
        fun onSuccess(models: List<String>)
        fun onError(error: AiError)
    }

    constructor() {
        testEndpoint = null
        http = createTransport(CALL_TIMEOUT_MILLIS)
        modelsHttp = createModelsTransport(http)
        summaryHttp = createSummaryTransport(http, SUMMARY_TIMEOUT_MILLIS)
    }

    /** Local fake-server endpoint and deadline seam only. */
    internal constructor(loopbackEndpoint: HttpUrl?, timeoutMillis: Long) {
        if (loopbackEndpoint == null || timeoutMillis <= 0 || timeoutMillis > CALL_TIMEOUT_MILLIS
            || !("localhost" == loopbackEndpoint.host
                || "127.0.0.1" == loopbackEndpoint.host
                || "::1" == loopbackEndpoint.host)
        ) {
            throw IllegalArgumentException("Only a local test endpoint is allowed")
        }
        testEndpoint = loopbackEndpoint
        http = createTransport(timeoutMillis)
        modelsHttp = createModelsTransport(http)
        summaryHttp = createSummaryTransport(http, timeoutMillis)
    }

    fun summarize(config: AiConfig?, prompt: String?, callback: Callback?): Call {
        return send(config, prompt, true, callback)
    }

    fun testConnection(config: AiConfig?, callback: Callback?): Call {
        return send(config, "请只回复：连接成功", false, callback)
    }

    /** Fetches service metadata using the current draft, before a model has been chosen. */
    fun listModels(endpoint: String?, apiKey: String?, callback: ModelsCallback?): Call {
        var completionUrl = AiConfig.normalizeEndpoint(endpoint).toHttpUrl()
        val key = AiConfig.normalizeApiKey(apiKey)
        if (callback == null) {
            throw IllegalArgumentException("缺少 AI 请求回调")
        }
        if (testEndpoint != null) {
            completionUrl = AiConfig.normalizeEndpoint(testEndpoint.toString()).toHttpUrl()
        }
        // The normalized URL ends in /chat/completions. Keep the prefix, encoding, and port.
        val lastSegment = completionUrl.pathSize - 1
        val modelsUrl = completionUrl.newBuilder()
            .removePathSegment(lastSegment)
            .setPathSegment(lastSegment - 1, "models")
            .build()
        val request = Request.Builder()
            .url(modelsUrl)
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .get()
            .build()
        return enqueue(
            modelsHttp,
            request,
            { response, _ -> AiResponseParser.modelIds(readBoundedUtf8(response.body, MAX_RESPONSE_BYTES)) },
            callback::onSuccess,
            callback::onError,
        )
    }

    private fun send(config: AiConfig?, prompt: String?, streaming: Boolean, callback: Callback?): Call {
        if (config == null) {
            throw IllegalArgumentException("请先配置 AI")
        }
        if (callback == null) {
            throw IllegalArgumentException("缺少 AI 请求回调")
        }
        if (prompt == null || prompt.trim { it <= ' ' }.isEmpty() || prompt.length > MAX_PROMPT_CHARS) {
            throw IllegalArgumentException("待总结内容为空或过长")
        }
        val message = LinkedHashMap<String, Any>()
        message["role"] = "user"
        message["content"] = prompt
        val payload = LinkedHashMap<String, Any>()
        payload["model"] = config.model
        payload["messages"] = listOf(message)
        payload["stream"] = streaming
        payload["max_tokens"] = COMPLETION_TOKEN_LIMIT

        val request = Request.Builder()
            .url(testEndpoint ?: config.endpoint.toHttpUrl())
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Accept", if (streaming) "text/event-stream, application/json" else "application/json")
            .post(singleUseBody(JSON.toJSONString(payload)))
            .build()
        return enqueue(
            if (streaming) summaryHttp else http,
            request,
            { response, call -> readCompletion(response, call, callback, streaming) },
            callback::onSuccess,
            callback::onError,
        )
    }

    private fun <T> enqueue(
        transport: OkHttpClient,
        request: Request,
        parser: ResponseParser<T>,
        onSuccess: (T) -> Unit,
        onError: (AiError) -> Unit,
    ): Call {
        val call = transport.newCall(request)
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: Call, e: IOException) {
                onError(classifyFailure(call, e))
            }

            override fun onResponse(call: Call, response: Response) {
                var result: T? = null
                var error: AiError? = null
                try {
                    response.use { res ->
                        if (!res.isSuccessful) {
                            // Error bodies are deliberately neither parsed nor exposed.
                            error = AiError.forHttpStatus(res.code)
                        } else {
                            result = parser.parse(res, call)
                        }
                    }
                } catch (invalid: AiResponseParser.InvalidResponseException) {
                    error = invalid.error
                } catch (_: CharacterCodingException) {
                    error = AiError.INVALID_RESPONSE
                } catch (_: ResponseTooLargeException) {
                    error = AiError.RESPONSE_TOO_LARGE
                } catch (failure: IOException) {
                    error = classifyFailure(call, failure)
                } catch (_: RuntimeException) {
                    error = AiError.INVALID_RESPONSE
                }
                // Cancellation can arrive while the response is being decoded.
                if (call.isCanceled() && error != AiError.TIMEOUT) {
                    error = AiError.CANCELLED
                }
                val finalError = error
                if (finalError == null) {
                    @Suppress("UNCHECKED_CAST")
                    onSuccess(result as T)
                } else {
                    onError(finalError)
                }
            }
        })
        return call
    }

    @JvmName("transportForTest")
    internal fun transportForTest(): OkHttpClient = http

    @JvmName("summaryTransportForTest")
    internal fun summaryTransportForTest(): OkHttpClient = summaryHttp

    private fun interface ResponseParser<T> {
        @Throws(IOException::class, AiResponseParser.InvalidResponseException::class)
        fun parse(response: Response, call: Call): T
    }

    private class BoundedInputStream(
        input: InputStream,
        private val limit: Int,
    ) : FilterInputStream(input) {
        private var count = 0

        @Throws(IOException::class)
        override fun read(): Int {
            val value = `in`.read()
            if (value != -1 && ++count > limit) {
                throw ResponseTooLargeException()
            }
            return value
        }

        @Throws(IOException::class)
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            val read = `in`.read(bytes, offset, minOf(length, limit - count + 1))
            if (read != -1) {
                count += read
                if (count > limit) {
                    throw ResponseTooLargeException()
                }
            }
            return read
        }
    }

    private class ResponseTooLargeException : IOException("AI response exceeds limit")

    companion object {
        const val MAX_PROMPT_CHARS: Int = 64 * 1024
        const val MAX_RESPONSE_BYTES: Int = 256 * 1024
        const val MAX_SUMMARY_RESPONSE_BYTES: Int = 8 * 1024 * 1024
        private const val COMPLETION_TOKEN_LIMIT = 10_000
        private val JSON_TYPE: MediaType = "application/json; charset=utf-8".toMediaType()
        private const val CALL_TIMEOUT_MILLIS = 60_000L
        private const val SUMMARY_TIMEOUT_MILLIS = 180_000L
        private const val MAX_HTML_PREFIX_BYTES = 512L
        private val HTML_DOCUMENT_PREFIX = Pattern.compile(
            "\\A\\ufeff?[\\t\\n\\f\\r ]*(?:<!doctype[\\t\\n\\f\\r ]+html(?=[\\t\\n\\f\\r >])" +
                "|<html(?=[\\t\\n\\f\\r />]))",
            Pattern.CASE_INSENSITIVE,
        )

        @Throws(IOException::class, AiResponseParser.InvalidResponseException::class)
        private fun readCompletion(
            response: Response,
            call: Call,
            callback: Callback,
            summary: Boolean,
        ): String {
            val body = response.body
            val limit = if (summary) MAX_SUMMARY_RESPONSE_BYTES else MAX_RESPONSE_BYTES
            // A call deadline also sets isCanceled(). Always flush received text; the controller
            // rejects obsolete generations after deliberate cancellation, retry, or target change.
            val progress = AiResponseParser.ProgressListener(callback::onProgress)
            val type = body?.contentType()
            if (summary && type != null && "text".equals(type.type, ignoreCase = true)
                && "event-stream".equals(type.subtype, ignoreCase = true)
            ) {
                if (body.contentLength() > limit) {
                    throw ResponseTooLargeException()
                }
                return try {
                    AiStreamParser.read(BoundedInputStream(body.byteStream(), limit), progress)
                } catch (failure: CharacterCodingException) {
                    throw failure
                } catch (failure: ResponseTooLargeException) {
                    throw failure
                } catch (failure: IOException) {
                    if (classifyFailure(call, failure) == AiError.NETWORK) {
                        throw AiResponseParser.InvalidResponseException(AiError.INTERRUPTED_RESPONSE)
                    }
                    throw failure
                }
            }
            return AiResponseParser.completionText(readBoundedUtf8(body, limit), progress)
        }

        @Throws(IOException::class)
        private fun readBoundedUtf8(body: ResponseBody?, limit: Int): String {
            if (body == null) {
                return ""
            }
            if (body.contentLength() > limit || body.source().request(limit + 1L)) {
                throw ResponseTooLargeException()
            }
            // request(limit + 1) returned false, so EOF was reached with at most limit bytes buffered.
            val bytes = body.source().readByteArray()
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }

        private fun classifyFailure(call: Call, failure: IOException): AiError {
            // OkHttp's total call deadline also cancels its internal Call. Preserve timeout meaning.
            if (failure is InterruptedIOException) {
                return AiError.TIMEOUT
            }
            if (call.isCanceled()) {
                return AiError.CANCELLED
            }
            return AiError.NETWORK
        }

        private fun singleUseBody(json: String): RequestBody {
            val bytes = json.toByteArray(StandardCharsets.UTF_8)
            return object : RequestBody() {
                override fun contentType(): MediaType = JSON_TYPE

                override fun contentLength(): Long = bytes.size.toLong()

                override fun isOneShot(): Boolean {
                    // retryOnConnectionFailure(false) alone does not cover every HTTP follow-up
                    // (notably 503 + Retry-After: 0). OkHttp 4.12 retains that first response here.
                    return true
                }

                @Throws(IOException::class)
                override fun writeTo(sink: BufferedSink) {
                    sink.write(bytes)
                }
            }
        }

        private val sharedBaseTransport: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .cookieJar(CookieJar.NO_COOKIES)
                .authenticator(Authenticator.NONE)
                .proxyAuthenticator(Authenticator.NONE)
                .eventListener(EventListener.NONE)
                .cache(null)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
                .build()
        }

        private fun createTransport(timeoutMillis: Long): OkHttpClient {
            return sharedBaseTransport.newBuilder()
                .connectTimeout(minOf(timeoutMillis, 15_000L), TimeUnit.MILLISECONDS)
                .readTimeout(minOf(timeoutMillis, 45_000L), TimeUnit.MILLISECONDS)
                .writeTimeout(minOf(timeoutMillis, 15_000L), TimeUnit.MILLISECONDS)
                .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                .build()
        }

        private fun createSummaryTransport(base: OkHttpClient, timeoutMillis: Long): OkHttpClient {
            // newBuilder shares the isolated dispatcher/pool; discovery and connection-test
            // deadlines remain unchanged. Summaries allow more time for the model's default thinking.
            return base.newBuilder()
                .readTimeout(minOf(timeoutMillis, 60_000L), TimeUnit.MILLISECONDS)
                .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                .build()
        }

        private fun createModelsTransport(base: OkHttpClient): OkHttpClient {
            // Both discovery attempts share one Call/deadline and the isolated dispatcher/pool.
            // Keep this compatibility policy off the billable POST transport.
            return base.newBuilder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    val response = chain.proceed(request)
                    if ("/models" != request.url.encodedPath) {
                        return@addInterceptor response
                    }
                    val fallback = try {
                        !chain.call().isCanceled()
                            && (response.code == 404 || response.code == 405
                            || (response.isSuccessful && startsWithHtmlDocument(response)))
                    } catch (failure: Throwable) {
                        if (failure is IOException || failure is RuntimeException || failure is Error) {
                            response.close()
                        }
                        throw failure
                    }
                    if (!fallback || chain.call().isCanceled()) {
                        return@addInterceptor response
                    }
                    response.close()
                    val fallbackUrl = request.url.newBuilder().encodedPath("/v1/models").build()
                    chain.proceed(request.newBuilder().url(fallbackUrl).build())
                }
                .addNetworkInterceptor { chain ->
                    val response = chain.proceed(chain.request())
                    // As with NgaProfilePageSource, disable OkHttp's 503 + Retry-After: 0
                    // GET follow-up; only the single explicit discovery fallback is allowed.
                    if (response.code == 503) {
                        response.newBuilder().removeHeader("Retry-After").build()
                    } else {
                        response
                    }
                }
                .build()
        }

        @Throws(IOException::class)
        private fun startsWithHtmlDocument(response: Response): Boolean {
            if (response.body == null) {
                return false
            }
            // Content-Type is unreliable on compatible gateways. Inspect only a small document
            // prefix without consuming it; JSON, including mislabeled JSON, keeps its strict parser.
            response.peekBody(MAX_HTML_PREFIX_BYTES).use { prefix ->
                return HTML_DOCUMENT_PREFIX.matcher(String(prefix.bytes(), StandardCharsets.UTF_8)).find()
            }
        }
    }
}
