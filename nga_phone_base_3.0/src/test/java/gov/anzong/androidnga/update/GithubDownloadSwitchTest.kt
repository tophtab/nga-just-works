package gov.anzong.androidnga.update

import androidx.lifecycle.SavedStateHandle
import com.alibaba.fastjson2.JSON
import gov.anzong.androidnga.testutil.runVmTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GithubDownloadSwitchTest {
    @get:Rule val cache = TemporaryFolder()
    private val bytes = ByteArray(128 * 1024) { it.toByte() }
    private val release = requireNotNull(GithubReleaseParser.parse(JSON.parseObject(GithubReleaseParserTest.fixture()).apply {
        getJSONArray("assets").getJSONObject(0).apply {
            put("size", bytes.size)
            put("digest", "sha256:" + bytes.toByteString().sha256().hex())
        }
    }.toJSONString()))
    private val urls = CopyOnWriteArrayList<String>()
    private val remembered = CopyOnWriteArrayList<String>()
    private val direct = GithubDownloadSource.GITHUB
    private val mirror = GithubDownloadSource.GHPROXY_NET

    private fun transport(
        preferred: GithubDownloadSource = direct,
        accepts: () -> Boolean = { true },
        handle: Interceptor.Chain.() -> Response,
    ): GithubApkDownloader {
        val client = GithubReleaseRepository.newClient().newBuilder().addInterceptor { chain ->
            urls.add(chain.request().url.toString())
            chain.handle()
        }.build()
        var now = 0L
        return GithubApkDownloader({ cache.root }, { _, _ -> accepts() }, client,
            nowMs = { now += 500; now }, preferredHost = { preferred.host }, rememberHost = remembered::add)
    }

    private fun Interceptor.Chain.reply(body: ResponseBody = bytes.toResponseBody(), code: Int = 200) =
        Response.Builder().request(request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body).build()

    private suspend fun CountDownLatch.reached() = withContext(Dispatchers.IO) {
        assertTrue("Request did not reach controlled point", await(5, TimeUnit.SECONDS))
    }

    private suspend fun GithubInstallSession.awaitResult() = withTimeout(5_000) { ui.first { !it.phase.transferring }.phase }

    @Test fun oldReadFinishesLateButOnlyTheNewVerifiedFileCanBeHandedOff() = runVmTest { scope, _ ->
        val oldReading = CountDownLatch(1)
        val lateRead = CountDownLatch(1)
        val oldClosed = CountDownLatch(1)
        val verify = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val download = transport(accepts = { verify.countDown(); finish.await(5, TimeUnit.SECONDS) }) {
            if (request().url.host != direct.host) return@transport reply()
            val oldCall = call()
            val slow = object : ForwardingSource(Buffer().write(ByteArray(bytes.size))) {
                var started = false
                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (started) {
                        oldReading.countDown()
                        if (!lateRead.await(5, TimeUnit.SECONDS)) throw IOException("test timed out")
                    }
                    started = true
                    return super.read(sink, minOf(byteCount, 8192L))
                }
                override fun close() {
                    super.close()
                    if (oldCall.isCanceled()) oldClosed.countDown()
                }
            }
            reply(slow.buffer().asResponseBody(contentLength = bytes.size.toLong()))
        }
        val session = GithubInstallSession(SavedStateHandle(), release, download, scope)
        try {
            session.selectSource(mirror) // The notes screen has no live request.
            session.start()
            oldReading.reached()
            val original = requireNotNull(session.ui.value.progress)
            assertTrue(original.bytes > 0L && original.bytesPerSecond > 0L)
            session.selectSource(direct)
            assertEquals(original, session.ui.value.progress)
            session.selectSource(mirror)
            assertEquals(ApkProgress(mirror.host, total = release.apkSize), session.ui.value.progress)
            session.selectSource(mirror)
            verify.reached()
            assertEquals(InstallPhase.CHECKING, session.ui.value.phase)
            session.selectSource(direct)
            lateRead.countDown()
            oldClosed.reached()
            assertEquals(InstallPhase.CHECKING, session.ui.value.phase)
            assertTrue(remembered.isEmpty())
            val sheet = GithubInstallViewModel(session)
            assertSame(session, sheet.leave(explicitCancel = false))
            val saved = SavedStateHandle()
            session.moveTo(saved)
            finish.countDown()
            assertEquals(InstallPhase.READY, session.awaitResult())
            session.selectSource(direct)
            val apk = requireNotNull(session.takeReady(allowed = false))
            assertEquals(apk.name, saved.get<String>("verified_update_apk"))
            assertArrayEquals(bytes, apk.readBytes())
            assertEquals(listOf(apk), cache.root.listFiles()!!.toList())
            session.returnedFromSettings(allowed = true)
            assertEquals(InstallPhase.READY, session.awaitResult())
            assertEquals(apk, session.takeReady(allowed = true))
            assertNull(session.takeReady(allowed = true))
            assertEquals(listOf(release.apkUrl, "https://ghproxy.net/" + release.apkUrl), urls)
            assertEquals(listOf(mirror.host), remembered)
        } finally { lateRead.countDown(); finish.countDown() }
    }

    @Test fun manualChoiceOverridesLastSuccessButBadBytesStillFallBackOnce() = runVmTest { scope, _ ->
        val waiting = CountDownLatch(1)
        val stop = CountDownLatch(1)
        val client = transport(preferred = mirror) {
            when (request().url.host) {
                mirror.host -> {
                    waiting.countDown()
                    stop.await(5, TimeUnit.SECONDS)
                    throw IOException("stale failure")
                }
                direct.host -> reply(ByteArray(bytes.size).toResponseBody())
                else -> reply()
            }
        }
        val session = GithubInstallSession(SavedStateHandle(), release, client, scope)
        session.start()
        try {
            waiting.reached()
            session.selectSource(direct)
            assertEquals(InstallPhase.READY, session.awaitResult())
        } finally { stop.countDown() }
        assertEquals(listOf("https://ghproxy.net/" + release.apkUrl, release.apkUrl,
            "https://gh-proxy.com/" + release.apkUrl), urls)
        assertEquals(listOf("gh-proxy.com"), remembered)
        assertArrayEquals(bytes, requireNotNull(session.takeReady(allowed = true)).readBytes())
    }

    @Test fun rapidChoicesOnlyUseTheLastOneAndExhaustionOffersTheOriginalUrlOnce() = runVmTest { scope, _ ->
        val first = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val client = transport {
            if (urls.size == 1) {
                first.countDown()
                resume.await(5, TimeUnit.SECONDS)
            }
            reply(code = 502)
        }
        val session = GithubInstallSession(SavedStateHandle(), release, client, scope)
        session.start()
        try {
            first.reached()
            session.selectSource(mirror)
            session.selectSource(GithubDownloadSource.AKAMS)
            assertEquals(InstallPhase.BROWSER_READY, session.awaitResult())
        } finally { resume.countDown() }
        assertEquals(listOf("", "https://github.akams.cn/", "", "https://gh-proxy.com/", "https://ghproxy.net/")
            .map { it + release.apkUrl }, urls)
        assertEquals(release.apkUrl, session.takeBrowserUrl())
        assertNull(session.takeBrowserUrl())
        assertNull(session.takeReady(allowed = true))
        assertTrue(remembered.isEmpty())
        assertTrue(cache.root.listFiles()!!.isEmpty())
    }
}
