package sp.phone.task

import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure JVM transport tests exercising the real Kotlin [SubBoardSubscriptionClient],
 * [SubBoardSubscriptionClient.Snapshot], and [SubBoardSubscriptionAction] with a local
 * fault-injecting OkHttp interceptor (no sockets opened).
 */
class SubBoardSubscriptionTransportTest {

    private fun testClientWithReadTimeout(
        recorded: MutableList<Request>,
        callStarts: AtomicInteger,
    ): OkHttpClient {
        return SubBoardSubscriptionClient.newClient().newBuilder()
            .addInterceptor(Interceptor { chain ->
                callStarts.incrementAndGet()
                recorded.add(chain.request())
                throw SocketTimeoutException("Read timed out")
            })
            .build()
    }

    private fun executeReadTimeout(
        origin: String,
        type: Int,
        target: Boolean,
        parentFid: String = "8",
        child: String = if (type == 1) "777" else "123",
    ): ProbeResult {
        val recorded = mutableListOf<Request>()
        val callStarts = AtomicInteger(0)
        val successes = AtomicInteger(0)
        val errors = AtomicInteger(0)
        val failureRef = AtomicReference<SubBoardSubscriptionClient.Failure?>()
        val latch = CountDownLatch(1)

        val snapshot = SubBoardSubscriptionClient.Snapshot(
            origin = origin,
            selected = true,
            uid = "10001",
            cid = "cid_token_test_123456",
            userAgent = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36",
        )
        val action = SubBoardSubscriptionAction.forTarget(type, target)
        val request = snapshot.request(type, parentFid, child, action)
        val client = SubBoardSubscriptionClient(testClientWithReadTimeout(recorded, callStarts))
        client.post(request).enqueue(object : SubBoardSubscriptionClient.Listener {
            override fun onSuccess(text: String) {
                successes.incrementAndGet()
                latch.countDown()
            }

            override fun onError(failure: SubBoardSubscriptionClient.Failure) {
                errors.incrementAndGet()
                failureRef.set(failure)
                latch.countDown()
            }
        })
        assertTrue("Expected callback within timeout", latch.await(5, TimeUnit.SECONDS))
        return ProbeResult(
            recorded = recorded,
            callStarts = callStarts.get(),
            successes = successes.get(),
            errors = errors.get(),
            failure = failureRef.get(),
        )
    }

    private data class ProbeResult(
        val recorded: List<Request>,
        val callStarts: Int,
        val successes: Int,
        val errors: Int,
        val failure: SubBoardSubscriptionClient.Failure?,
    )

    @Test
    fun unsubscribeFollowsSelectedHttpsBaseInActualRequest() {
        for (origin in listOf("https://bbs.nga.cn", "https://ngabbs.com", "https://nga.178.com")) {
            val result = executeReadTimeout(origin = origin, type = 0, target = false)
            assertEquals(1, result.recorded.size)
            val req = result.recorded.first()
            assertEquals("https", req.url.scheme)
            assertEquals(origin.removePrefix("https://"), req.url.host)
        }
    }

    @Test
    fun actualPostRetainsQueryAndReversedTypeOneAction() {
        for (origin in listOf("https://bbs.nga.cn", "https://ngabbs.com")) {
            for (type in listOf(0, 1, 2)) {
                for (target in listOf(false, true)) {
                    val result = executeReadTimeout(origin = origin, type = type, target = target)
                    val req = result.recorded.single()
                    assertEquals("POST", req.method)
                    assertEquals("/nuke.php", req.url.encodedPath)
                    val action = if (type == 1) {
                        if (target) "del" else "add"
                    } else {
                        if (target) "add" else "del"
                    }
                    val expectedChild = if (type == 1) "777" else "123"
                    assertEquals(
                        "__lib=user_option&__act=set&raw=3&type=$type&__output=8&fid=8&$action=$expectedChild",
                        req.url.encodedQuery,
                    )
                    assertEquals(0L, req.body?.contentLength())
                    assertTrue("All internal replays must be blocked", req.body?.isOneShot() == true)
                    assertEquals("Nga_Official", req.header("X-User-Agent"))
                    assertFalse(req.header("User-Agent").isNullOrBlank())
                }
            }
        }
    }

    @Test
    fun readTimeoutNeverReportsSuccessOrRepeatsMutation() {
        for (origin in listOf("https://bbs.nga.cn", "https://ngabbs.com")) {
            for (type in listOf(0, 1)) {
                for (target in listOf(false, true)) {
                    val result = executeReadTimeout(origin = origin, type = type, target = target)
                    assertEquals(1, result.recorded.size)
                    assertEquals(1, result.callStarts)
                    assertEquals(0, result.successes)
                    assertEquals(1, result.errors)
                }
            }
        }
    }

    @Test
    fun readTimeoutReportsUnknownOutcomeInsteadOfBareTransportError() {
        for (type in listOf(0, 1)) {
            val result = executeReadTimeout(origin = "https://bbs.nga.cn", type = type, target = false)
            assertEquals(0, result.successes)
            assertEquals(1, result.errors)
            val failure = result.failure
            assertNotNull(failure)
            assertEquals(SubBoardSubscriptionClient.Kind.UNKNOWN, failure!!.kind)
            assertTrue(
                "Possible-send write must surface 结果未知; actual=${failure.message}",
                failure.message?.contains("结果未知") == true,
            )
        }
    }

    @Test
    fun mutationClientDisablesRetriesRedirectsAndSharedHooks() {
        val client = SubBoardSubscriptionClient.newClient()
        assertFalse(client.retryOnConnectionFailure)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertEquals(CookieJar.NO_COOKIES, client.cookieJar)
        assertEquals(Authenticator.NONE, client.authenticator)
        assertEquals(Authenticator.NONE, client.proxyAuthenticator)
    }

    @Test
    fun snapshotRedactsCredentialsInToStringAndRejectsInvalidOrigins() {
        val snapshot = SubBoardSubscriptionClient.Snapshot(
            origin = "https://bbs.nga.cn",
            selected = true,
            uid = "10001",
            cid = "secret_cid_value",
            userAgent = "Mozilla/5.0",
        )
        assertFalse(snapshot.toString().contains("secret_cid_value"))
        assertFalse(snapshot.toString().contains("10001"))

        val rejected = runCatching {
            SubBoardSubscriptionClient.Snapshot(
                origin = "http://evil.example.com",
                selected = true,
                uid = "10001",
                cid = "secret_cid_value",
                userAgent = "Mozilla/5.0",
            )
        }.exceptionOrNull()
        assertTrue(rejected is SubBoardSubscriptionClient.Failure)
        assertEquals(
            SubBoardSubscriptionClient.Kind.PROTOCOL,
            (rejected as SubBoardSubscriptionClient.Failure).kind,
        )
    }
}
