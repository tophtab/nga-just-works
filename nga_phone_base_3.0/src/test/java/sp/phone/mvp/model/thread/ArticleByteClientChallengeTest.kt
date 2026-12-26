package sp.phone.mvp.model.thread

import com.justwen.androidnga.base.network.retrofit.NgaCdnCookieStore
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ArticleByteClientChallengeTest {
    private val account = ArticleAccount.from(true, "42", "synthetic-session")
    private val query = ArticleQuery(39215028, 0, 0, 0)
    private val operation = ArticleOperation(
        ArticleRequestKey(query, 1, ArticleSource.READ_PHP, 20, account.owner, 1),
        "https://bbs.nga.cn",
        account,
        "Synthetic-UA/1.0",
    )
    private val valid = """{"data":{}}"""
    private val truncated = """{"data":{"__T":{"tid":39215028}"""

    private class ResponseSpec(
        val code: Int,
        val body: String,
        val contentType: String = "text/javascript; charset=GBK",
        val setCookie: String? = null,
        val location: String? = null,
        val rawBody: ByteArray? = null,
    )

    private class SequenceFactory(private val responses: List<ResponseSpec>) : Call.Factory {
        val requests = mutableListOf<Request>()
        private var index = 0

        override fun newCall(request: Request): Call {
            requests += request
            return object : Call {
                override fun request(): Request = request
                override fun execute(): Response = throw UnsupportedOperationException()
                override fun enqueue(responseCallback: Callback) {
                    val spec = responses.getOrNull(index++) ?: error("unexpected request")
                    val bytes = spec.rawBody ?: spec.body.toByteArray(Charsets.UTF_8)
                    val body = bytes.toResponseBody(spec.contentType.toMediaTypeOrNull())
                    val response = Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(spec.code)
                        .message("fixture")
                        .header("Content-Type", spec.contentType)
                        .apply {
                            spec.setCookie?.let { header("Set-Cookie", it) }
                            spec.location?.let { header("Location", if (it == "SELF") request.url.toString() else it) }
                        }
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

    private fun read(factory: SequenceFactory, store: NgaCdnCookieStore = NgaCdnCookieStore()): Result<String> =
        runBlocking { runCatching { ArticleByteClient(factory, store).read(operation) } }

    @Test
    fun selfRedirectWithChallengeCookieRetriesAndReusesCookie() {
        val store = NgaCdnCookieStore()
        val factory = SequenceFactory(listOf(
            ResponseSpec(302, "<html>302</html>", "text/html", "C3VK=abc123; Max-Age=300; Path=/", "SELF"),
            ResponseSpec(200, valid),
        ))
        assertEquals(valid, read(factory, store).getOrThrow())
        assertEquals(2, factory.requests.size)
        assertEquals("ngaPassportUid=42; ngaPassportCid=synthetic-session", factory.requests[0].header("Cookie"))
        assertEquals(
            "ngaPassportUid=42; ngaPassportCid=synthetic-session; C3VK=abc123",
            factory.requests[1].header("Cookie"),
        )
        assertEquals("C3VK=abc123", store.cookieHeader("bbs.nga.cn"))

        val next = SequenceFactory(listOf(ResponseSpec(200, valid)))
        assertEquals(valid, read(next, store).getOrThrow())
        assertTrue(next.requests.single().header("Cookie")!!.endsWith("; C3VK=abc123"))
    }

    @Test
    fun challengeCookieOnSuccessfulResponseIsStoredForNextRequest() {
        val store = NgaCdnCookieStore()
        val factory = SequenceFactory(listOf(
            ResponseSpec(200, valid, setCookie = "C3VK=rotated; Max-Age=300; Path=/"),
            ResponseSpec(200, valid),
        ))
        val client = ArticleByteClient(factory, store)
        runBlocking {
            assertEquals(valid, client.read(operation))
            assertEquals(valid, client.read(operation))
        }
        assertEquals(
            "ngaPassportUid=42; ngaPassportCid=synthetic-session; C3VK=rotated",
            factory.requests[1].header("Cookie"),
        )
    }

    @Test
    fun redirectWithoutCookieOrWithForeignLocationStaysAccessFailure() {
        val noCookie = SequenceFactory(listOf(ResponseSpec(302, "<html/>", "text/html", location = "SELF")))
        val noCookieFailure = read(noCookie).exceptionOrNull() as ArticleFailure
        assertEquals(ArticleFailureKind.ACCESS, noCookieFailure.kind)
        assertEquals(302, noCookieFailure.httpStatus)
        assertEquals(1, noCookie.requests.size)

        val foreign = SequenceFactory(listOf(
            ResponseSpec(302, "<html/>", "text/html", "C3VK=abc123; Max-Age=300; Path=/", "https://bbs.nga.cn/read.php?tid=1"),
        ))
        val foreignFailure = read(foreign).exceptionOrNull() as ArticleFailure
        assertEquals(ArticleFailureKind.ACCESS, foreignFailure.kind)
        assertEquals(302, foreignFailure.httpStatus)
        assertEquals(1, foreign.requests.size)
    }

    @Test
    fun repeatedSelfRedirectStopsAfterBudget() {
        val factory = SequenceFactory(listOf(
            ResponseSpec(302, "<html/>", "text/html", "C3VK=a1; Max-Age=300; Path=/", "SELF"),
            ResponseSpec(302, "<html/>", "text/html", "C3VK=a2; Max-Age=300; Path=/", "SELF"),
            ResponseSpec(302, "<html/>", "text/html", "C3VK=a3; Max-Age=300; Path=/", "SELF"),
        ))
        val failure = read(factory).exceptionOrNull() as ArticleFailure
        assertEquals(ArticleFailureKind.ACCESS, failure.kind)
        assertEquals(302, failure.httpStatus)
        assertEquals(3, factory.requests.size)
    }

    @Test
    fun truncatedJsonIsReturnedWithoutRetryForExistingNativeFallback() {
        val factory = SequenceFactory(listOf(ResponseSpec(200, truncated)))
        assertEquals(truncated, read(factory).getOrThrow())
        assertEquals(1, factory.requests.size)
    }

    @Test
    fun malformedMiddleBytesAreNotRetried() {
        val bad = "{\"data\":\"".toByteArray() + byteArrayOf(0xFF.toByte()) + "\"}".toByteArray()
        val factory = SequenceFactory(listOf(
            ResponseSpec(200, "", "application/json; charset=UTF-8", rawBody = bad),
        ))
        val failure = read(factory).exceptionOrNull() as ArticleFailure
        assertEquals(ArticleFailureKind.PROTOCOL, failure.kind)
        assertEquals(1, factory.requests.size)
    }
}
