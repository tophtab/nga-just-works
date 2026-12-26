package com.justwen.androidnga.base.network.retrofit

import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class RetrofitHelperCdnCookieTest {
    private class FakeChain(
        private val request: Request,
        private val reply: (Request) -> Response,
    ) : Interceptor.Chain {
        val proceeded = mutableListOf<Request>()
        override fun request(): Request = request
        override fun proceed(request: Request): Response {
            proceeded += request
            return reply(request)
        }
        override fun connection(): Connection? = null
        override fun call(): Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    private fun response(request: Request, code: Int, setCookie: String? = null): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("fixture")
            .apply {
                if (setCookie != null) header("Set-Cookie", setCookie)
                if (code == 302) header("Location", request.url().toString())
            }
            .body(ResponseBody.create(null, ByteArray(0)))
            .build()

    private fun request(method: String, url: String): Request {
        val builder = Request.Builder().url(url).header("Cookie", "ngaPassportUid=1; ngaPassportCid=c")
        return if (method == "POST") {
            builder.post(RequestBody.create(MediaType.parse("application/x-www-form-urlencoded"), "")).build()
        } else {
            builder.get().build()
        }
    }

    @Test
    fun capturesChallengeCookieAndSendsItOnlyOnGetPageRequests() {
        val store = NgaCdnCookieStore { 1_000L }
        val interceptor = RetrofitHelper.cdnCookieInterceptor(store)

        val firstRequest = request("GET", "https://bbs.nga.cn/thread.php?fid=-7&page=1&lite=js&noprefix")
        val firstChain = FakeChain(firstRequest) { req ->
            response(req, 302, "C3VK=abc123; Max-Age=300; Path=/")
        }
        val firstResponse = interceptor.intercept(firstChain)
        assertEquals(302, firstResponse.code())
        assertEquals("ngaPassportUid=1; ngaPassportCid=c", firstChain.proceeded.single().header("Cookie"))
        assertEquals("C3VK=abc123", store.cookieHeader("bbs.nga.cn"))

        val secondChain = FakeChain(firstRequest) { req -> response(req, 200) }
        interceptor.intercept(secondChain)
        assertEquals(
            "ngaPassportUid=1; ngaPassportCid=c; C3VK=abc123",
            secondChain.proceeded.single().header("Cookie"),
        )

        val postRequest = request("POST", "https://bbs.nga.cn/nuke.php?__lib=post")
        val postChain = FakeChain(postRequest) { req -> response(req, 200) }
        interceptor.intercept(postChain)
        assertEquals("ngaPassportUid=1; ngaPassportCid=c", postChain.proceeded.single().header("Cookie"))

        val otherHost = request("GET", "https://example.com/thread.php")
        val otherChain = FakeChain(otherHost) { req -> response(req, 200) }
        interceptor.intercept(otherChain)
        assertEquals("ngaPassportUid=1; ngaPassportCid=c", otherChain.proceeded.single().header("Cookie"))
    }

    @Test
    fun capturesRotatedCookieFromSuccessfulResponse() {
        val store = NgaCdnCookieStore { 1_000L }
        val interceptor = RetrofitHelper.cdnCookieInterceptor(store)
        val chain = FakeChain(request("GET", "https://bbs.nga.cn/read.php?tid=1")) { req ->
            response(req, 200, "C3VK=abc123; Max-Age=300; Path=/")
        }
        interceptor.intercept(chain)
        assertEquals("C3VK=abc123", store.cookieHeader("bbs.nga.cn"))
        assertNull(store.cookieHeader("ngabbs.com"))
    }
}
