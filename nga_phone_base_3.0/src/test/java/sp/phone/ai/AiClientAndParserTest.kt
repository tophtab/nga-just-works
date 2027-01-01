package sp.phone.ai

import com.alibaba.fastjson2.JSON
import com.justwen.androidnga.base.network.retrofit.NgaTransportPrimitives
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AiClientAndParserTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    @Test
    fun responseParserHandlesChoicesReasoningAliasesExhaustionAndModelIds() {
        val progress = mutableListOf<Pair<String, String>>()
        val json = """{"choices":[{"message":{"content":"结论","reasoning_content":"思考","reasoning":"忽略"},"finish_reason":"stop"}]}"""
        assertEquals("结论", AiResponseParser.completionText(json) { a, r -> progress += a to r })
        assertEquals(listOf("结论" to "思考"), progress)

        // Reasoning alias when native field empty, and legacy unquoted keys.
        assertEquals("ok", AiResponseParser.firstText("""{"choices":[{"message":{"content":"ok","reasoning":"alt"}}]}"""))
        assertEquals("ok", AiResponseParser.firstText("""{choices:[{message:{content:"ok"}}]}"""))

        // Exhaustion keeps partial answer via progress, throws distinct error.
        val partial = mutableListOf<Pair<String, String>>()
        val exhausted = assertThrows(AiResponseParser.InvalidResponseException::class.java) {
            AiResponseParser.completionText("""{"choices":[{"message":{"content":"半截","reasoning":"思路"},"finish_reason":"length"}]}""") { a, r -> partial += a to r }
        }
        assertEquals(AiError.OUTPUT_EXHAUSTED, exhausted.error)
        assertEquals(listOf("半截" to "思路"), partial)

        // Missing shapes, empty/reasoning-only, serialized envelopes, malformed JSON all fail safely.
        for (bad in listOf(
            null, "", "{}", """{"choices":[]}""",
            """{"choices":[{"message":{"content":""}}]}""",
            """{"choices":[{"message":{"content":"","reasoning_content":"only"}}]}""",
            """{"choices":[{"message":{"content":"{\"choices\":[{\"delta\":{\"content\":\"x\"}}]}"}}]}""",
            "{not-json-secret-value",
        )) {
            val ex = assertThrows(AiResponseParser.InvalidResponseException::class.java) { AiResponseParser.firstText(bad) }
            assertFalse((ex.message ?: "").contains("secret-value"))
        }

        // Model IDs preserve provider order, deduplicate, and reject invalid/oversized lists.
        val models = AiResponseParser.modelIds("""{"data":[{"id":"gpt-4o"},{"id":"claude-3"},{"id":"gpt-4o"}]}""")
        assertEquals(listOf("gpt-4o", "claude-3"), models)
        assertThrows(UnsupportedOperationException::class.java) { (models as MutableList).add("x") }
        for (badModels in listOf("""{"data":"nope"}""", """{"data":[{"id":123}]}""", """{"data":[{"id":"   "}]}""")) {
            assertThrows(AiResponseParser.InvalidResponseException::class.java) { AiResponseParser.modelIds(badModels) }
        }
        val tooMany = buildString {
            append("""{"data":[""")
            repeat(AiResponseParser.MAX_MODELS + 1) { if (it > 0) append(','); append("""{"id":"m$it"}""") }
            append("]}")
        }
        assertEquals(AiError.RESPONSE_TOO_LARGE, assertThrows(AiResponseParser.InvalidResponseException::class.java) { AiResponseParser.modelIds(tooMany) }.error)
    }

    @Test
    fun streamParserHandlesSseFramingThinkingTagsChoiceIndexAndErrors() {
        val sse = (
            "data: {\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"原思\"}}]}\r\n\r\n" +
                "data: {\"choices\":[{\"index\":1,\"delta\":{\"content\":\"忽略\"}}]}\n\n" +
                "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"<think>内\"}}]}\n\n" +
                "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"思</think>正文\"}}]}\n\n" +
                "data: {\"usage\":{\"total_tokens\":10},\"choices\":[]}\n\n" +
                "data: [DONE]\n\n"
            )
        val updates = mutableListOf<Pair<String, String>>()
        val answer = AiStreamParser.read(ByteArrayInputStream(sse.toByteArray(StandardCharsets.UTF_8))) { a, r -> updates += a to r }
        assertEquals("正文", answer)
        assertEquals("正文" to "原思内思", updates.last())

        // Unclosed think stays reasoning -> no answer error.
        val unclosed = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"<think>卡住\"}}]}\n\ndata: [DONE]\n\n"
        assertThrows(AiResponseParser.InvalidResponseException::class.java) {
            AiStreamParser.read(ByteArrayInputStream(unclosed.toByteArray())) { _, _ -> }
        }

        // Length truncation vs premature EOF keep partial progress with distinct errors.
        val truncSse = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"片段\"},\"finish_reason\":\"length\"}]}\n\n"
        val truncProgress = mutableListOf<String>()
        val truncErr = assertThrows(AiResponseParser.InvalidResponseException::class.java) {
            AiStreamParser.read(ByteArrayInputStream(truncSse.toByteArray())) { a, _ -> truncProgress += a }
        }
        assertEquals(AiError.OUTPUT_EXHAUSTED, truncErr.error)
        assertEquals("片段", truncProgress.last())

        val eofSse = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"未完\"}}]}\n\n"
        val eofErr = assertThrows(AiResponseParser.InvalidResponseException::class.java) {
            AiStreamParser.read(ByteArrayInputStream(eofSse.toByteArray())) { _, _ -> }
        }
        assertEquals(AiError.INTERRUPTED_RESPONSE, eofErr.error)
    }

    @Test
    fun summaryClientStreamsFallsBackToJsonClassifiesErrorsAndEnforcesSecurity() {
        // Production transport has no cookies/auth/redirects/retries.
        val prod = AiSummaryClient()
        assertEquals(CookieJar.NO_COOKIES, prod.transportForTest().cookieJar)
        assertEquals(Authenticator.NONE, prod.transportForTest().authenticator)
        assertFalse(prod.transportForTest().followRedirects)
        assertFalse(prod.transportForTest().retryOnConnectionFailure)

        val cfg = AiConfig(server.url("/v1/chat/completions").toString(), "sk-secret", "gpt-4o")
        val client = AiSummaryClient(server.url("/v1/chat/completions"), 5_000L)

        // Streaming SSE request payload & progress.
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
            "data: {\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"想\"}}]}\n\n" +
                "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"答\"}}]}\n\n" +
                "data: [DONE]\n\n",
        ))
        val (text, err, progress) = awaitSummary { cb -> client.summarize(cfg, "总结这段", cb) }
        assertEquals("答", text)
        assertEquals(null, err)
        assertEquals("答" to "想", progress.last())
        val req = server.takeRequest()
        assertEquals("Bearer sk-secret", req.getHeader("Authorization"))
        val body = JSON.parseObject(req.body.readUtf8())
        assertEquals("gpt-4o", body.getString("model"))
        assertEquals(true, body.getBoolean("stream"))

        // JSON fallback on connection test (stream=false).
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"choices":[{"message":{"content":"连接成功","reasoning_content":"快"}}]}""",
        ))
        val (connText, connErr, _) = awaitSummary { cb -> client.testConnection(cfg, cb) }
        assertEquals("连接成功", connText)
        assertEquals(null, connErr)
        assertEquals(false, JSON.parseObject(server.takeRequest().body.readUtf8()).getBoolean("stream"))

        // HTTP status errors & redirects never retry or expose body.
        for ((code, expected) in listOf(401 to AiError.AUTHENTICATION, 429 to AiError.RATE_LIMIT, 503 to AiError.SERVER, 302 to AiError.ADDRESS)) {
            server.enqueue(MockResponse().setResponseCode(code).addHeader("Location", server.url("/other")).addHeader("Retry-After", "0").setBody("secret-body"))
            val (_, e, _) = awaitSummary { cb -> client.summarize(cfg, "hi", cb) }
            assertEquals("code=$code", expected, e)
            assertNotNull(server.takeRequest())
        }
        assertEquals(0, server.requestCount - 6)

        // Invalid inputs rejected synchronously before network.
        assertThrows(IllegalArgumentException::class.java) { client.summarize(null, "hi", noopCallback()) }
        assertThrows(IllegalArgumentException::class.java) { client.summarize(cfg, "   ", noopCallback()) }
    }

    @Test
    fun modelsClientFallsBackFromRootNotFoundOrHtmlOnceAndNeverOnCustomPrefix() {
        // Root 404 -> /v1/models fallback.
        val rootClient = AiSummaryClient(server.url("/chat/completions"), 5_000L)
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"m-1"},{"id":"m-2"}]}"""))
        val (models, err) = awaitModels { cb -> rootClient.listModels(server.url("/").toString(), "sk-k", cb) }
        assertEquals(null, err)
        assertEquals(listOf("m-1", "m-2"), models)
        assertEquals("/models", server.takeRequest().path)
        assertEquals("/v1/models", server.takeRequest().path)

        // Root HTML 200 -> /v1/models fallback.
        server.enqueue(MockResponse().setBody("<!doctype html><html><body>SPA</body></html>"))
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"m-html"}]}"""))
        val (htmlModels, htmlErr) = awaitModels { cb -> rootClient.listModels(server.url("/").toString(), "sk-k", cb) }
        assertEquals(null, htmlErr)
        assertEquals(listOf("m-html"), htmlModels)
        assertEquals("/models", server.takeRequest().path)
        assertEquals("/v1/models", server.takeRequest().path)

        // Explicit custom prefix never falls back.
        val customClient = AiSummaryClient(server.url("/proxy/chat/completions"), 5_000L)
        server.enqueue(MockResponse().setResponseCode(404))
        val (_, customErr) = awaitModels { cb -> customClient.listModels(server.url("/proxy").toString(), "sk-k", cb) }
        assertEquals(AiError.ADDRESS, customErr)
        assertEquals("/proxy/models", server.takeRequest().path)
        assertTrue(server.takeRequest(100, TimeUnit.MILLISECONDS) == null)
    }

    @Test
    fun multipleAiSummaryClientsSharePoolAndDispatcherAndReuseConnections() {
        val first = AiSummaryClient()
        val second = AiSummaryClient()
        val t1 = first.transportForTest()
        val t2 = second.transportForTest()
        val s1 = first.summaryTransportForTest()
        val s2 = second.summaryTransportForTest()

        assertSame(t1.connectionPool, t2.connectionPool)
        assertSame(t1.dispatcher, t2.dispatcher)
        assertSame(t1.connectionPool, s1.connectionPool)
        assertSame(t1.dispatcher, s2.dispatcher)

        for (transport in listOf(t1, t2, s1, s2)) {
            assertSame(CookieJar.NO_COOKIES, transport.cookieJar)
            assertSame(Authenticator.NONE, transport.authenticator)
            assertSame(Authenticator.NONE, transport.proxyAuthenticator)
            assertFalse(transport.followRedirects)
            assertFalse(transport.followSslRedirects)
            assertFalse(transport.retryOnConnectionFailure)
            assertNull(transport.cache)
        }

        val ngaIsolated = NgaTransportPrimitives.newIsolatedClient()
        assertNotSame(t1.connectionPool, ngaIsolated.connectionPool)
        assertNotSame(t1.dispatcher, ngaIsolated.dispatcher)

        val cfg = AiConfig(server.url("/v1/chat/completions").toString(), "sk-secret", "gpt-4o")
        val c1 = AiSummaryClient(server.url("/v1/chat/completions"), 5_000L)
        val c2 = AiSummaryClient(server.url("/v1/chat/completions"), 5_000L)
        repeat(2) {
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"content":"ok"}}]}"""),
            )
        }

        assertEquals("ok", awaitSummary { cb -> c1.testConnection(cfg, cb) }.first)
        assertEquals("ok", awaitSummary { cb -> c2.testConnection(cfg, cb) }.first)
        assertEquals(0, server.takeRequest().sequenceNumber)
        assertEquals(1, server.takeRequest().sequenceNumber)
    }

    private fun awaitSummary(call: (AiSummaryClient.Callback) -> okhttp3.Call): Triple<String?, AiError?, List<Pair<String, String>>> {
        val latch = CountDownLatch(1)
        var text: String? = null
        var error: AiError? = null
        val progress = mutableListOf<Pair<String, String>>()
        call(object : AiSummaryClient.Callback {
            override fun onProgress(answer: String, reasoning: String) { progress += answer to reasoning }
            override fun onSuccess(textResult: String) { text = textResult; latch.countDown() }
            override fun onError(e: AiError) { error = e; latch.countDown() }
        })
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return Triple(text, error, progress)
    }

    private fun awaitModels(call: (AiSummaryClient.ModelsCallback) -> okhttp3.Call): Pair<List<String>?, AiError?> {
        val latch = CountDownLatch(1)
        var models: List<String>? = null
        var error: AiError? = null
        call(object : AiSummaryClient.ModelsCallback {
            override fun onSuccess(m: List<String>) { models = m; latch.countDown() }
            override fun onError(e: AiError) { error = e; latch.countDown() }
        })
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return models to error
    }

    private fun noopCallback() = object : AiSummaryClient.Callback {
        override fun onSuccess(text: String) {}
        override fun onError(error: AiError) {}
    }
}
