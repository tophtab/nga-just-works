package sp.phone.profile

import com.alibaba.fastjson2.JSONObject
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.nio.charset.Charset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ProfileLocationParserAndTransportTest {

    private val gbk: Charset = Charset.forName("GBK")

    private fun script(body: String) = "<html><body><script>$body</script></body></html>"
    private fun profile(json: String) = script("__UCPUSER = $json;")

    @Test
    fun sessionValidationEnforcesHostHeaderAndCredentialBoundaries() {
        val guest = ProfileSession.create("https://BBS.NGA.CN/", null, null, "Mozilla/5.0")
        assertNotNull(guest)
        assertEquals("https://bbs.nga.cn", guest!!.origin)
        assertEquals("0", guest.accountUid)
        assertEquals("", guest.cookie)

        val user = ProfileSession.create("https://nga.178.com:443", "42", "abc-123_X", "UA 1.0")
        assertNotNull(user)
        assertEquals("https://nga.178.com", user!!.origin)
        assertEquals("ngaPassportUid=42; ngaPassportCid=abc-123_X", user.cookie)

        val donews = ProfileSession.create("https://nga.donews.com/", "42", "x".repeat(512), "UA 1.0")
        assertNotNull(donews)
        assertEquals("https://nga.donews.com", donews!!.origin)

        listOf(
            ProfileSession.create("http://bbs.nga.cn", "42", "cid", "UA"),
            ProfileSession.create("https://evil.example", "42", "cid", "UA"),
            ProfileSession.create("https://bbs.nga.cn:8443", "42", "cid", "UA"),
            ProfileSession.create("https://bbs.nga.cn/path", "42", "cid", "UA"),
            ProfileSession.create("https://bbs.nga.cn?a=1", "42", "cid", "UA"),
            ProfileSession.create("https://bbs.nga.cn", "042", "cid", "UA"),
            ProfileSession.create("https://bbs.nga.cn", "42", "bad;cid", "UA"),
            ProfileSession.create("https://bbs.nga.cn", "42", "x".repeat(513), "UA"),
            ProfileSession.create("https://bbs.nga.cn", "42", "cid", "UA\r\nEvil: 1"),
            ProfileSession.create("https://bbs.nga.cn", "42", null, "UA"),
        ).forEach { assertNull(it) }
    }

    @Test
    fun parserExtractsInlineUcpUserAndRejectsDecoysAndMalformedData() {
        val ok = ProfileLocationParser.parse(profile("""{"uid":42,"username":"u","ipLoc":" \u3000广东\u00a0 "}"""), 42)
        assertEquals(ProfileLocationResult.Kind.SUCCESS, ok.kind)
        assertEquals("广东", ok.location)

        val withComments = ProfileLocationParser.parse(
            script("""/* lead */ var __UCPUSER /* data */ = /* data */ {"uid":42,"ipLoc":"中国香港"};"""),
            42,
        )
        assertEquals("中国香港", withComments.location)

        // Missing or whitespace-only ipLoc is a valid empty observation.
        listOf("", ",\"ipLoc\":null", ",\"ipLoc\":\"\"", ",\"ipLoc\":\" \\u3000\\u00a0 \"").forEach { suffix ->
            val r = ProfileLocationParser.parse(profile("""{"uid":42$suffix}"""), 42)
            assertEquals(ProfileLocationResult.Kind.SUCCESS, r.kind)
            assertNull(r.location)
        }

        // Decoys outside live inline JS or non-assignment statements are ignored -> SESSION_REJECTED.
        val realAfterDecoys = """
            <!-- <script>__UCPUSER = {"uid":42,"ipLoc":"上海"};</script> -->
            <template><script>__UCPUSER = {"uid":42,"ipLoc":"上海"};</script></template>
            <textarea><script>__UCPUSER = {"uid":42,"ipLoc":"上海"};</script></textarea>
            <script src="/app.js">__UCPUSER = {"uid":42,"ipLoc":"上海"};</script>
            <script type="application/json">__UCPUSER = {"uid":42,"ipLoc":"上海"};</script>
            <script>
              const s = '__UCPUSER = {"uid":42,"ipLoc":"上海"};';
              const t = `__UCPUSER = {"uid":42,"ipLoc":"上海"}; ${'$'}{`nested __UCPUSER = {"uid":42,"ipLoc":"上海"};`}`;
              const r = /__UCPUSER = {"uid":42,"ipLoc":"上海"};/;
              other.__UCPUSER = {"uid":42,"ipLoc":"上海"};
              if (__UCPUSER == {"uid":42,"ipLoc":"上海"}) {}
            </script>
        """.trimIndent()
        assertEquals(ProfileLocationResult.Kind.SESSION_REJECTED, ProfileLocationParser.parse(realAfterDecoys, 42).kind)
        assertEquals("广东", ProfileLocationParser.parse(realAfterDecoys + profile("""{"uid":42,"ipLoc":"广东"}"""), 42).location)

        // Error envelope or wrong UID rejects session.
        listOf(
            profile("""{"error":{"0":"请登录"}}"""),
            profile("""{"uid":99,"ipLoc":"广东"}"""),
            profile("""{"ipLoc":"广东"}"""),
        ).forEach {
            assertEquals(ProfileLocationResult.Kind.SESSION_REJECTED, ProfileLocationParser.parse(it, 42).kind)
        }

        // Malformed JS object / single quotes / $ref / non-displayable ipLoc fail.
        listOf(
            script("""__UCPUSER = {"uid":42,"ipLoc":"广东"}.extra;"""),
            """<script>__UCPUSER = {"uid":42,"ipLoc":"广东"};""",
            profile("""{uid:42,ipLoc:'广东'}"""),
            profile("""{"uid":42,"value":"广东","ipLoc":{"${'$'}ref":"${'$'}.value"}}"""),
            profile("""{"uid":42,"ipLoc":[}"""),
            profile("""{"uid":42,"ipLoc":123}"""),
            profile("""{"uid":42,"ipLoc":"127.0.0.1"}"""),
            profile("""{"uid":42,"ipLoc":"未知"}"""),
            profile("""{"uid":42,"ipLoc":${JSONObject.toJSONString("a".repeat(81))}}"""),
        ).forEach {
            assertEquals(ProfileLocationResult.Kind.FAILURE, ProfileLocationParser.parse(it, 42).kind)
        }
    }

    @Test
    fun transportHeadersStatusClassificationAnd503NoRetry() {
        val now = 1_700_000_000_000L
        assertEquals(now + 3600_000L, ProfileLocationTransport.retryAt("3600", now))
        assertEquals(now + AuthorLocationCache.RATE_LIMIT_MILLIS, ProfileLocationTransport.retryAt("5", now))
        assertEquals(now + AuthorLocationCache.RATE_LIMIT_MILLIS, ProfileLocationTransport.retryAt("invalid", now))

        val baseClient = ProfileLocationTransport.newClient()
        assertFalse(baseClient.followRedirects || baseClient.followSslRedirects || baseClient.retryOnConnectionFailure)
        assertSame(CookieJar.NO_COOKIES, baseClient.cookieJar)
        assertSame(Authenticator.NONE, baseClient.authenticator)
        assertSame(Authenticator.NONE, baseClient.proxyAuthenticator)

        MockWebServer().use { server ->
            server.start()
            val baseUrl = server.url("/")
            val rewriteClient = baseClient.newBuilder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val redirected = req.url.newBuilder()
                        .scheme(baseUrl.scheme)
                        .host(baseUrl.host)
                        .port(baseUrl.port)
                        .build()
                    chain.proceed(req.newBuilder().url(redirected).build())
                }
                .build()
            val transport = ProfileLocationTransport(rewriteClient) { now }
            val session = ProfileSession.create("https://bbs.nga.cn", "7", "cid-token", "TestUA/1")!!

            fun fetchSync(response: MockResponse): ProfileLocationResult {
                server.enqueue(response)
                var result: ProfileLocationResult? = null
                val latch = CountDownLatch(1)
                transport.fetch(session, 42) { r ->
                    result = r
                    latch.countDown()
                }
                latch.await(5, TimeUnit.SECONDS)
                return result!!
            }

            // 1. 200 GBK success + exact headers.
            val html = """<html><body><script>__UCPUSER = {"uid":42,"ipLoc":"广东"};</script></body></html>"""
            val ok = fetchSync(MockResponse().setResponseCode(200).setBody(Buffer().write(html.toByteArray(gbk))))
            assertEquals(ProfileLocationResult.Kind.SUCCESS, ok.kind)
            assertEquals("广东", ok.location)
            val recorded = server.takeRequest()
            assertEquals("/nuke.php?func=ucp&uid=42", recorded.path)
            assertEquals("https://bbs.nga.cn/nuke.php?func=ucp&uid=42", recorded.getHeader("Referer"))
            assertEquals("ngaPassportUid=7; ngaPassportCid=cid-token", recorded.getHeader("Cookie"))
            assertEquals("TestUA/1", recorded.getHeader("User-Agent"))
            assertEquals("Nga_Official", recorded.getHeader("X-User-Agent"))

            // 2. 503 + Retry-After: 0 must NOT trigger OkHttp auto-retry and classifies SESSION_REJECTED.
            val before503 = server.requestCount
            val r503 = fetchSync(MockResponse().setResponseCode(503).addHeader("Retry-After", "0").setBody("busy"))
            assertEquals(ProfileLocationResult.Kind.SESSION_REJECTED, r503.kind)
            assertEquals(before503 + 1, server.requestCount)
            server.takeRequest()

            // 3. 429 preserves Retry-After and maps to RATE_LIMIT.
            val r429 = fetchSync(MockResponse().setResponseCode(429).addHeader("Retry-After", "7200"))
            assertEquals(ProfileLocationResult.Kind.RATE_LIMIT, r429.kind)
            assertEquals(now + 7200_000L, r429.retryAt)
            server.takeRequest()

            // 4. 302 / 403 -> SESSION_REJECTED; oversized & invalid GBK -> FAILURE.
            listOf(302, 403).forEach { code ->
                assertEquals(ProfileLocationResult.Kind.SESSION_REJECTED, fetchSync(MockResponse().setResponseCode(code)).kind)
                server.takeRequest()
            }
            val oversized = ByteArray(ProfileLocationTransport.MAX_RESPONSE_BYTES + 1) { 'a'.code.toByte() }
            assertEquals(
                ProfileLocationResult.Kind.FAILURE,
                fetchSync(MockResponse().setResponseCode(200).setBody(Buffer().write(oversized))).kind,
            )
            server.takeRequest()
            val invalidGbk = byteArrayOf(0x81.toByte(), 0x00)
            assertEquals(
                ProfileLocationResult.Kind.FAILURE,
                fetchSync(MockResponse().setResponseCode(200).setBody(Buffer().write(invalidGbk))).kind,
            )
            server.takeRequest()

            // Confirm readResponse directly handles unexpected 500 without crashing.
            val client = OkHttpClient()
            server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))
            client.newCall(Request.Builder().url(server.url("/x")).build()).execute().use { resp ->
                assertEquals(ProfileLocationResult.Kind.SESSION_REJECTED, ProfileLocationTransport.readResponse(resp, 42, now).kind)
            }
        }
    }
}
