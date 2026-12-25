package sp.phone.mvp.model.thread

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class ArticleByteClientTest {
    private val account = ArticleAccount.from(true, "42", "synthetic-session")
    private val full = ArticleQuery(39215028, 0, 0, 0)

    private fun operation(
        source: ArticleSource = ArticleSource.APP_API,
        query: ArticleQuery = full,
        origin: String = "https://bbs.nga.cn",
        account: ArticleAccount = this.account,
        page: Int = 1,
    ) = ArticleOperation(
        ArticleRequestKey(query, 1, source, 20, account.owner, page),
        origin,
        account,
        "Synthetic-UA/1.0",
    )

    @Test
    fun requestBuildsExpectedReadPhpAndAppApiShapeAndRedactsAccountStrings() {
        val cases = listOf(
            Triple(full, mapOf("page" to "2", "tid" to "39215028"), "&page=2&__output=8&noprefix&v2&tid=39215028"),
            Triple(ArticleQuery(39215028, 0, 77, 0), mapOf("page" to "2", "tid" to "39215028", "authorid" to "77"), "&page=2&__output=8&noprefix&v2&tid=39215028&authorid=77"),
            Triple(ArticleQuery(0, 856575823, 77, 1), mapOf("page" to "2", "pid" to "856575823", "authorid" to "77"), "&page=2&__output=8&noprefix&v2&pid=856575823&authorid=77"),
        )
        cases.forEach { (query, formExpected, normalQuery) ->
            ArticleSource.entries.forEach { source ->
                val op = operation(source = source, query = query, page = 2)
                assertFalse(op.toString().contains("synthetic-session"))
                assertFalse(account.toString().contains("synthetic-session"))
                val (result, factory) = read(testBody("ok".toByteArray()), op)
                assertEquals("ok", result.getOrThrow())
                val req = factory.requests.single()
                assertEquals("ngaPassportUid=42; ngaPassportCid=synthetic-session", req.header("Cookie"))
                assertEquals("Synthetic-UA/1.0", req.header("User-Agent"))
                assertEquals("Nga_Official", req.header("X-User-Agent"))
                if (source == ArticleSource.APP_API) {
                    assertEquals("POST", req.method)
                    assertEquals("https://bbs.nga.cn/app_api.php?__lib=post&__act=list", req.url.toString())
                    val form = req.body as FormBody
                    assertEquals(formExpected, (0 until form.size).associate { form.name(it) to form.value(it) })
                } else {
                    assertEquals("GET", req.method)
                    assertEquals("https://bbs.nga.cn/read.php?$normalQuery", req.url.toString())
                    assertNull(req.body)
                }
            }
        }
    }

    @Test
    fun originValidationAllowsOnlyProjectHttpsHostsAndGuestUsesEmptyCookie() {
        listOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com").forEach { host ->
            val guest = ArticleAccount.from(false, null, null)
            val (result, factory) = read(testBody("ok".toByteArray()), operation(origin = "https://$host:443/", account = guest))
            assertEquals("ok", result.getOrThrow())
            assertEquals(host, factory.requests.single().url.host)
            assertEquals("", factory.requests.single().header("Cookie"))
        }
        listOf(
            "http://bbs.nga.cn", "https://bbs.nga.cn:8443", "https://bbs.nga.cn/read.php",
            "https://evil.example", "https://user@bbs.nga.cn", "https://%62bs.nga.cn",
        ).forEach { badOrigin ->
            val (result, factory) = read(testBody("nope".toByteArray()), operation(origin = badOrigin))
            assertFailure(result, ArticleFailureKind.PROTOCOL)
            assertTrue(factory.requests.isEmpty())
        }
    }

    @Test
    fun decodingFallsBackFromGbkToGb18030AndClassifiesTruncatedMalformedOversizedAndEmptyBodies() {
        // U+20000 is valid in GB18030 (4-byte) and unmappable in GBK.
        val gb18030Only = "\uD840\uDC00中文"
        val gb18030Bytes = gb18030Only.toByteArray(Charset.forName("GB18030"))
        val (gb18030Result, _) = read(testBody(gb18030Bytes), operation(), contentType = "text/plain; charset=GBK")
        assertEquals(gb18030Only, gb18030Result.getOrThrow())

        // Truncated trailing GBK lead byte -> FORMAT (eligible for compat fallback).
        val truncatedGbk = "测试".toByteArray(Charset.forName("GBK")) + byteArrayOf(0xB0.toByte())
        assertFailure(read(testBody(truncatedGbk), operation(), contentType = "text/plain; charset=GBK").first, ArticleFailureKind.FORMAT)

        // GBK read.php payload with embedded UTF-8 jdata (e.g. tid=11828336 / tid=19317848).
        val gbk = Charset.forName("GBK")
        listOf("手游评分版", "*火影忍者-疾风传*").forEach { skw ->
            val mixed = """{"data":{"__T":{"jdata":"{\"skw\": \"""".toByteArray(gbk) +
                skw.toByteArray(Charsets.UTF_8) +
                """\"}","subject":"测试"}}}""".toByteArray(gbk)
            val (mixedResult, _) = read(testBody(mixed), operation(), contentType = "text/plain; charset=GBK")
            assertEquals("""{"data":{"__T":{"jdata":"{\"skw\": \"$skw\"}","subject":"测试"}}}""", mixedResult.getOrThrow())
        }

        // Malformed byte in the middle of UTF-8 -> PROTOCOL (not truncated tail).
        val malformedMiddle = byteArrayOf('a'.code.toByte(), 0xFF.toByte(), 'b'.code.toByte())
        assertFailure(read(testBody(malformedMiddle), operation(), contentType = "application/json; charset=UTF-8").first, ArticleFailureKind.PROTOCOL)

        // Unsupported charset -> PROTOCOL.
        assertFailure(read(testBody("ok".toByteArray()), operation(), contentType = "text/plain; charset=ISO-8859-1").first, ArticleFailureKind.PROTOCOL)

        // Empty body -> EMPTY.
        assertFailure(read(testBody(ByteArray(0)), operation()).first, ArticleFailureKind.EMPTY)

        // Oversized declared or streamed body -> PROTOCOL.
        assertFailure(
            read(testBody("x".toByteArray(), declaredLength = ArticleByteClient.MAX_BODY_BYTES + 1L), operation()).first,
            ArticleFailureKind.PROTOCOL,
        )
        assertFailure(
            read(testBody(ByteArray(ArticleByteClient.MAX_BODY_BYTES + 1), declaredLength = -1L), operation()).first,
            ArticleFailureKind.PROTOCOL,
        )
    }

    @Test fun mislabeledUtf8JsonRecoversLocallyAndOnlyDamagedPayloadsAllowNativeFallback() {
        val text = """{"data":{"__T":{"subject":"中"}}}"""
        for (type in listOf(null, "text/javascript; charset=GBK", "application/json; charset=GB2312")) {
            val result = read(testBody(text.toByteArray()), operation(), contentType = type).first
            assertEquals("Strict UTF-8 after declared decoding fails: $type", text, result.getOrNull())
        }
        val malformed = """{"data":{"subject":"?"}}""".toByteArray().apply { this[indexOf(63)] = 0xff.toByte() }
        val damaged = read(testBody(malformed), operation()).first.exceptionOrNull() as ArticleFailure
        assertEquals(ArticleFailureKind.PROTOCOL, damaged.kind)
        assertTrue("A bad JSON encoding must not skip native recovery", damaged.allowsAppFallback())
        val wrapped = "/*\$js\$*/".toByteArray() + malformed
        val legacy = read(testBody(wrapped), operation()).first.exceptionOrNull() as ArticleFailure
        assertTrue("The normal NGA JSON wrapper is also a payload", legacy.allowsAppFallback())
        val short = read(testBody(malformed, malformed.size + 2L), operation()).first.exceptionOrNull() as ArticleFailure
        assertTrue("Content-Length mismatch on JSON should recover natively", short.allowsAppFallback())
        val invalidHost = read(testBody(malformed), operation(origin = "https://invalid.example")).first.exceptionOrNull() as ArticleFailure
        assertFalse(invalidHost.allowsAppFallback())
        val badHtml = "<html>?</html>".toByteArray().apply { this[indexOf(63)] = 0xff.toByte() }
        val html = read(testBody(badHtml), operation()).first.exceptionOrNull() as ArticleFailure
        assertFalse(html.allowsAppFallback())
    }

    @Test
    fun cancellationCancelsUnderlyingCallAndPropagatesCancellationException() = runBlocking {
        val started = CountDownLatch(1)
        val cancelled = AtomicBoolean(false)
        val client = ArticleByteClient(Call.Factory { req ->
            object : Call {
                override fun request(): Request = req
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) { started.countDown() }
                override fun cancel() { cancelled.set(true) }
                override fun isExecuted(): Boolean = true
                override fun isCanceled(): Boolean = cancelled.get()
                override fun timeout(): Timeout = Timeout.NONE
                override fun clone(): Call = this
            }
        })
        var sawCancellation = false
        val job = launch(Dispatchers.Default) {
            try {
                client.read(operation())
            } catch (e: CancellationException) {
                sawCancellation = true
                throw e
            }
        }
        assertTrue(started.await(2, TimeUnit.SECONDS))
        job.cancel()
        job.join()
        assertTrue(cancelled.get())
        assertTrue(sawCancellation)
    }

    private fun read(
        body: ResponseBody,
        operation: ArticleOperation,
        status: Int = 200,
        contentType: String? = "application/json; charset=UTF-8",
    ): Pair<Result<String>, RecordingFactory> {
        val factory = RecordingFactory(body, status, contentType)
        val result = runBlocking { runCatching { ArticleByteClient(factory).read(operation) } }
        return result to factory
    }

    private fun assertFailure(result: Result<String>, kind: ArticleFailureKind) {
        val failure = result.exceptionOrNull() as? ArticleFailure
        assertEquals(kind, failure?.kind)
    }

    private fun testBody(bytes: ByteArray, declaredLength: Long = bytes.size.toLong()): ResponseBody =
        object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength(): Long = declaredLength
            override fun source(): BufferedSource = Buffer().write(bytes)
        }

    private class RecordingFactory(
        private val body: ResponseBody,
        private val status: Int,
        private val contentType: String?,
    ) : Call.Factory {
        val requests = mutableListOf<Request>()

        override fun newCall(request: Request): Call {
            requests.add(request)
            return object : Call {
                override fun request(): Request = request
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) {
                    val response = Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(status)
                        .message("OK")
                        .apply { if (contentType != null) header("Content-Type", contentType) }
                        .body(body)
                        .build()
                    responseCallback.onResponse(this, response)
                }

                override fun cancel() = Unit
                override fun isExecuted(): Boolean = true
                override fun isCanceled(): Boolean = false
                override fun timeout(): Timeout = Timeout.NONE
                override fun clone(): Call = this
            }
        }
    }
}
