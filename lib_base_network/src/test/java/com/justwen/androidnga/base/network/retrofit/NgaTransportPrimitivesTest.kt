package com.justwen.androidnga.base.network.retrofit

import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Connection
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

class NgaTransportPrimitivesTest {

    @Test
    fun normalizeHttpsOriginAcceptsAllNgaHostsAndRejectsUnsafeInputs() {
        for (host in listOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")) {
            assertEquals("https://$host", NgaTransportPrimitives.normalizeHttpsOrigin("https://$host"))
            assertEquals("https://$host", NgaTransportPrimitives.normalizeHttpsOrigin("HTTPS://${host.uppercase()}:443/"))
        }
        for (bad in listOf(
            null, "", " ", "http://bbs.nga.cn", "ftp://bbs.nga.cn",
            "https://evil.example", "https://bbs.nga.cn.evil.com", "https://img.nga.cn",
            "https://bbs.nga.cn:8443", "https://bbs.nga.cn:", "https://user@bbs.nga.cn",
            "https://bbs.nga.cn/read.php", "https://bbs.nga.cn?a=1", "https://bbs.nga.cn#frag",
            "https://%62bs.nga.cn", "https://bbs%2enga.cn", " https://bbs.nga.cn", "https://bbs.nga.cn\\x",
        )) {
            assertNull("Expected rejection for: $bad", NgaTransportPrimitives.normalizeHttpsOrigin(bad))
        }
    }

    @Test
    fun uidCidValidationAndCookieFormattingEnforceBoundsAndCharacterRules() {
        assertEquals("1", NgaTransportPrimitives.normalizePositiveUid("1"))
        assertEquals(Int.MAX_VALUE.toString(), NgaTransportPrimitives.normalizePositiveUid(Int.MAX_VALUE.toString()))
        for (badUid in listOf(null, "", "0", "01", "-1", "2147483648", "99999999999", "12a", "1; x=1")) {
            assertNull("Expected invalid UID: $badUid", NgaTransportPrimitives.normalizePositiveUid(badUid))
        }

        assertTrue(NgaTransportPrimitives.isValidCid("abc-123_X.~!"))
        assertTrue(NgaTransportPrimitives.isValidCid("x".repeat(512), maxLength = 512))
        assertFalse(NgaTransportPrimitives.isValidCid("x".repeat(513), maxLength = 512))
        assertTrue(NgaTransportPrimitives.isValidCid("x".repeat(4096)))
        assertFalse(NgaTransportPrimitives.isValidCid("x".repeat(4097)))
        for (badCid in listOf(null, "", "a b", "a;b", "a,b", "a\"b", "a\\b", "a\r\nb", "a\u007fb", "中文")) {
            assertFalse("Expected invalid CID: $badCid", NgaTransportPrimitives.isValidCid(badCid))
        }

        assertEquals(
            "ngaPassportUid=42; ngaPassportCid=tok_1",
            NgaTransportPrimitives.formatSessionCookie("42", "tok_1"),
        )
        assertNull(NgaTransportPrimitives.formatSessionCookie("042", "tok_1"))
        assertNull(NgaTransportPrimitives.formatSessionCookie("42", "x".repeat(17), maxCidLength = 16))
    }

    @Test
    fun isolatedClientEnforcesSafeguardsTimeoutsAndOptional503Stripping() {
        val plain = NgaTransportPrimitives.newIsolatedClient()
        assertFalse(plain.followRedirects() || plain.followSslRedirects() || plain.retryOnConnectionFailure())
        assertSame(CookieJar.NO_COOKIES, plain.cookieJar())
        assertSame(Authenticator.NONE, plain.authenticator())
        assertSame(Authenticator.NONE, plain.proxyAuthenticator())
        assertNull(plain.cache())
        assertTrue(plain.interceptors().isEmpty() && plain.networkInterceptors().isEmpty())

        val configured = NgaTransportPrimitives.newIsolatedClient(
            connectTimeoutSeconds = 10,
            readTimeoutSeconds = 15,
            callTimeoutSeconds = 20,
            strip503RetryAfter = true,
        )
        assertEquals(10_000, configured.connectTimeoutMillis())
        assertEquals(15_000, configured.readTimeoutMillis())
        assertEquals(20_000, configured.callTimeoutMillis())
        assertSame(CookieJar.NO_COOKIES, configured.cookieJar())
        assertSame(Authenticator.NONE, configured.authenticator())
        assertSame(Authenticator.NONE, configured.proxyAuthenticator())
        assertEquals(1, configured.networkInterceptors().size)

        val interceptor = configured.networkInterceptors().single()
        val req = Request.Builder().url("https://bbs.nga.cn/").build()
        val r503 = interceptor.intercept(stubChain(req, 503, "0"))
        assertNull(r503.header("Retry-After"))
        val r429 = interceptor.intercept(stubChain(req, 429, "60"))
        assertEquals("60", r429.header("Retry-After"))
    }

    @Test
    fun isolatedClientsShareConnectionPoolAndDispatcherWithoutCrossPollution() {
        val plain1 = NgaTransportPrimitives.newIsolatedClient()
        val plain2 = NgaTransportPrimitives.newIsolatedClient()
        assertSame(plain1, plain2)

        val customTimeouts = NgaTransportPrimitives.newIsolatedClient(
            connectTimeoutSeconds = 7,
            readTimeoutSeconds = 13,
            callTimeoutSeconds = 21,
        )
        val stripping = NgaTransportPrimitives.newIsolatedClient(
            readTimeoutSeconds = 19,
            strip503RetryAfter = true,
        )

        assertNotSame(plain1, customTimeouts)
        assertNotSame(plain1, stripping)
        assertNotSame(customTimeouts, stripping)

        assertSame(plain1.connectionPool(), customTimeouts.connectionPool())
        assertSame(plain1.dispatcher(), customTimeouts.dispatcher())
        assertSame(plain1.connectionPool(), stripping.connectionPool())
        assertSame(plain1.dispatcher(), stripping.dispatcher())

        assertNotEquals(7_000, plain1.connectTimeoutMillis())
        assertNotEquals(13_000, plain1.readTimeoutMillis())
        assertNotEquals(21_000, plain1.callTimeoutMillis())
        assertEquals(7_000, customTimeouts.connectTimeoutMillis())
        assertEquals(13_000, customTimeouts.readTimeoutMillis())
        assertEquals(21_000, customTimeouts.callTimeoutMillis())
        assertEquals(plain1.connectTimeoutMillis(), stripping.connectTimeoutMillis())
        assertEquals(19_000, stripping.readTimeoutMillis())

        assertTrue(plain1.interceptors().isEmpty() && plain1.networkInterceptors().isEmpty())
        assertTrue(customTimeouts.interceptors().isEmpty() && customTimeouts.networkInterceptors().isEmpty())
        assertTrue(stripping.interceptors().isEmpty())
        assertEquals(1, stripping.networkInterceptors().size)
    }

    @Test
    fun boundedReadsAndStrictDecodingEnforceLimitsAndRejectMalformedBytes() {
        val data = "hello".toByteArray(Charsets.UTF_8)
        assertArrayEquals(data, NgaTransportPrimitives.readBoundedBytes(ByteArrayInputStream(data), 5))
        assertNull(NgaTransportPrimitives.readBoundedBytes(ByteArrayInputStream(data), 4))
        assertArrayEquals(ByteArray(0), NgaTransportPrimitives.readBoundedBytes(ByteArrayInputStream(ByteArray(0)), 0))

        val zeroReadStream = object : InputStream() {
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        assertNull(NgaTransportPrimitives.readBoundedBytes(zeroReadStream, 16))

        val oversizedDeclared = object : ResponseBody() {
            override fun contentType() = null
            override fun contentLength() = 10L
            override fun source(): BufferedSource = Buffer().writeUtf8("ok")
        }
        assertNull(NgaTransportPrimitives.readBoundedBytes(oversizedDeclared, 5))
        assertArrayEquals(data, NgaTransportPrimitives.readBoundedBytes(ResponseBody.create(null, data), 5))

        val gbk = Charset.forName("GBK")
        val gbkBytes = "测试".toByteArray(gbk)
        assertEquals("测试", NgaTransportPrimitives.decodeStrict(gbkBytes, gbk))
        assertEquals("测", NgaTransportPrimitives.decodeStrict(gbkBytes, gbk, offset = 0, length = 2))
        assertThrows(CharacterCodingException::class.java) {
            NgaTransportPrimitives.decodeStrict(byteArrayOf(0x81.toByte(), 0x00), gbk)
        }
        assertThrows(CharacterCodingException::class.java) {
            NgaTransportPrimitives.decodeStrict(byteArrayOf(0xFF.toByte()), Charsets.UTF_8)
        }
    }

    @Test
    fun parseAllowedCharsetEnforcesAllowlistDefaultGbkMimeFilterAndStrictParams() {
        val gbk = Charset.forName("GBK")
        for ((header, expected) in listOf(
            null to gbk,
            "application/json" to gbk,
            "text/plain; charset=GBK" to gbk,
            "text/javascript; charset=\"gbk\"" to gbk,
            "application/json; charset=UTF-8" to Charsets.UTF_8,
            "application/json; charset=UTF8" to Charsets.UTF_8,
            "application/json; charset=GB2312" to Charset.forName("GB2312"),
            "application/json; charset=GB18030" to Charset.forName("GB18030"),
            "application/json; version=1; charset=utf-8" to Charsets.UTF_8,
        )) {
            assertEquals("Header: $header", expected, NgaTransportPrimitives.parseAllowedCharset(header))
        }

        val mimeAllowlist = setOf("application/json", "text/plain")
        assertEquals(Charsets.UTF_8, NgaTransportPrimitives.parseAllowedCharset("APPLICATION/JSON; charset=UTF-8", mimeAllowlist))
        assertNull(NgaTransportPrimitives.parseAllowedCharset("text/html; charset=UTF-8", mimeAllowlist))

        for (bad in listOf(
            "", "   ", "application/json; charset=ISO-8859-1", "application/json; charset=UTF-16",
            "application/json; charset=GBK; charset=GBK", "application/json; charset=GBK; charset=UTF-8",
            "application/json; charset", "application/json; charset=", "application/json; charset=\"GBK",
            "application/json; charset = GBK extra", "application/json; charsetfoo=GBK",
            "application/json;", "a".repeat(1025),
        )) {
            assertNull("Expected null for: $bad", NgaTransportPrimitives.parseAllowedCharset(bad))
        }
    }

    private fun stubChain(request: Request, code: Int, retryAfter: String): Interceptor.Chain =
        object : Interceptor.Chain {
            override fun request() = request
            override fun proceed(request: Request) = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("M")
                .header("Retry-After", retryAfter)
                .build()
            override fun call(): Call = error("unused")
            override fun connection(): Connection? = null
            override fun connectTimeoutMillis() = 0
            override fun withConnectTimeout(timeout: Int, unit: TimeUnit) = this
            override fun readTimeoutMillis() = 0
            override fun withReadTimeout(timeout: Int, unit: TimeUnit) = this
            override fun writeTimeoutMillis() = 0
            override fun withWriteTimeout(timeout: Int, unit: TimeUnit) = this
        }
}
