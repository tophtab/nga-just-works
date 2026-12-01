package gov.anzong.androidnga.update

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class GithubReleaseRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private val originalUrls = mutableListOf<String>()
    @Before fun setup() {
        server = MockWebServer()
        server.start()
        client = GithubReleaseRepository.newClient().newBuilder().addInterceptor { chain ->
            synchronized(originalUrls) { originalUrls.add(chain.request().url.toString()) }
            chain.proceed(chain.request().newBuilder().url(server.url("/repos/tophtab/nga-just-works/releases/latest")).build())
        }.build()
    }
    @After fun cleanup() {
        client.dispatcher.executorService.shutdownNow()
        client.connectionPool.evictAll()
        server.shutdown()
    }
    @Test fun sendsOnlyThePinnedAnonymousMainRepoRequestAndDecodesTheExactApk() {
        server.enqueue(MockResponse().setBody(GithubReleaseParserTest.fixture()))
        assertEquals("6.3.8", requireNotNull(fetch()).version.tag)
        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("/repos/tophtab/nga-just-works/releases/latest", request.path)
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
        assertEquals("2022-11-28", request.getHeader("X-GitHub-Api-Version"))
        assertNull(request.getHeader("Authorization"))
        assertEquals(listOf(GithubRelease.LATEST_ENDPOINT), originalUrls)
    }
    @Test fun errorsMalformedJsonAndRateLimitsAreSilentNoUpdate() {
        listOf(MockResponse().setResponseCode(403).setBody("rate limited"), MockResponse().setResponseCode(404), MockResponse().setResponseCode(500), MockResponse().setBody("{"), MockResponse().setBody("null")).forEach {
            server.enqueue(it)
            assertNull(fetch())
        }
        assertEquals(5, server.requestCount)
    }
    @Test fun refusesRedirectsInsteadOfFollowingAForkOrOtherHost() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "https://github.com/fork-owner/nga-just-works/releases/latest"))
        assertNull(fetch())
        assertEquals(1, server.requestCount)
    }
    @Test fun rejectsBothDeclaredAndStreamedOversizedResponses() {
        server.enqueue(MockResponse().setBody("x".repeat(GithubReleaseParser.MAX_RESPONSE_BYTES + 1)))
        assertNull(fetch())
        server.enqueue(MockResponse().setChunkedBody("x".repeat(GithubReleaseParser.MAX_RESPONSE_BYTES + 1), 4096))
        assertNull(fetch())
    }
    @Test fun configuredTimeoutsAndRetryPolicyAreBounded() {
        val actual = GithubReleaseRepository.newClient()
        assertEquals(5_000, actual.connectTimeoutMillis)
        assertEquals(8_000, actual.readTimeoutMillis)
        assertEquals(12_000, actual.callTimeoutMillis)
        assertEquals(5_000, actual.writeTimeoutMillis)
        assertFalse(actual.followRedirects)
        assertFalse(actual.followSslRedirects)
        assertFalse(actual.retryOnConnectionFailure)
    }
    @Test fun aStalledRealRequestTimesOutAndCompletesOnce() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val shortClient = client.newBuilder().callTimeout(150, TimeUnit.MILLISECONDS).build()
        val count = AtomicInteger()
        val done = CountDownLatch(1)
        GithubReleaseRepository(shortClient).load { assertNull(it); count.incrementAndGet(); done.countDown() }
        assertTrue(done.await(3, TimeUnit.SECONDS))
        assertEquals(1, count.get())
    }
    @Test fun cancelledRequestsDoNotPublishALateResult() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val called = CountDownLatch(1)
        val request = GithubReleaseRepository(client).load { called.countDown() }
        assertNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        request.cancel()
        assertFalse(called.await(250, TimeUnit.MILLISECONDS))
    }
    private fun fetch(): GithubRelease? {
        val done = CountDownLatch(1)
        val result = AtomicReference<GithubRelease?>()
        val count = AtomicInteger()
        GithubReleaseRepository(client).load { result.set(it); count.incrementAndGet(); done.countDown() }
        assertTrue("Request did not finish", done.await(3, TimeUnit.SECONDS))
        assertEquals(1, count.get())
        return result.get()
    }
}
