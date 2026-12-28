package gov.anzong.androidnga.update

import androidx.lifecycle.SavedStateHandle
import com.alibaba.fastjson2.JSON
import gov.anzong.androidnga.testutil.runVmTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GithubApkDownloaderTest {
    @get:Rule val cache = TemporaryFolder()
    private val bytes = ByteArray(192 * 1024) { it.toByte() }
    private val release = requireNotNull(GithubReleaseParser.parse(JSON.parseObject(GithubReleaseParserTest.fixture()).apply {
        getJSONArray("assets").getJSONObject(0).apply {
            put("size", bytes.size)
            put("digest", "sha256:" + bytes.toByteString().sha256().hex())
        }
    }.toJSONString()))
    private val urls = mutableListOf<String>()
    private val sources = listOf("", "https://gh-proxy.com/", "https://ghproxy.net/", "https://github.akams.cn/")
        .map { it + release.apkUrl }
    private val progress = mutableListOf<ApkProgress?>()
    private var now = 0L

    private fun transport(
        validate: (File, GithubRelease) -> Boolean = { _, _ -> true },
        directory: () -> File = { cache.root },
        preferredHost: () -> String? = { null },
        rememberHost: (String) -> Unit = {},
        output: (File) -> java.io.OutputStream = ::openUpdateOutput,
        respond: Interceptor.Chain.() -> Response,
    ): GithubApkDownloader {
        val calls = GithubReleaseRepository.newClient().newBuilder().addInterceptor { chain ->
            urls.add(chain.request().url.toString())
            if (chain.request().header("Authorization") != null || chain.request().header("Cookie") != null) {
                throw IOException("Unexpected credentials")
            }
            chain.respond()
        }.build()
        return GithubApkDownloader(directory, validate, calls, { now += 500; now }, preferredHost, rememberHost, output)
    }

    private fun Interceptor.Chain.reply(code: Int = 200, data: ByteArray = bytes, location: String? = null) =
        Response.Builder().request(request()).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .apply { if (location != null) header("Location", location) }.body(data.toResponseBody()).build()

    @Test fun directReportsRateAndRemainingSecondsAndReusesVerifiedCache() = runBlocking {
        val source = transport { reply() }
        val file = source.obtain(release, null, progress::add)
        assertArrayEquals(bytes, file.readBytes())
        val sample = progress.filterNotNull().first { it.bytes > 0 }
        // Okio is free to split a read below the requested buffer size. The clock advances 500 ms per read.
        assertTrue(sample.bytes in 1 until bytes.size.toLong())
        assertEquals(sample.bytes * 2, sample.bytesPerSecond)
        assertEquals(kotlin.math.ceil((bytes.size - sample.bytes).toDouble() / sample.bytesPerSecond).toLong(), sample.secondsLeft)
        assertEquals(bytes.size.toLong(), progress.filterNotNull().last().bytes)
        assertNull(progress.last())
        assertEquals(file, source.obtain(release, file.name, progress::add))
        file.writeBytes(ByteArray(bytes.size))
        assertTrue(runCatching { source.obtain(release, file.name, progress::add) }.exceptionOrNull() is InvalidApk)
        assertTrue(runCatching { source.obtain(release, "../${file.name}", progress::add) }.exceptionOrNull() is InvalidApk)
        assertEquals(sources.take(1), urls)
    }

    @Test fun connectionThenBadHttpThenWrongDigestUsesMirrorsInOrderAndResetsProgress() = runBlocking {
        val source = transport {
            when (urls.size) {
                1 -> throw java.net.SocketTimeoutException()
                2 -> reply(502)
                3 -> reply(data = ByteArray(bytes.size))
                else -> reply()
            }
        }
        val result = runCatching { source.obtain(release, null, progress::add) }
        assertEquals(sources, urls)
        assertArrayEquals(bytes, result.getOrThrow().readBytes())
        assertEquals(listOf("github.com", "gh-proxy.com", "ghproxy.net", "github.akams.cn"),
            progress.filterNotNull().filter { it.bytes == 0L && it.bytesPerSecond == 0L }.map { it.host })
    }

    @Test fun successfulSourceIsRememberedAndStartsTheNextUpdateAttempt() = runBlocking {
        var preferred: String? = null
        val first = transport(rememberHost = { preferred = it }) {
            if (urls.size == 1) throw java.net.SocketTimeoutException()
            reply()
        }
        first.obtain(release, null, progress::add)
        assertEquals(sources.take(2), urls)
        assertEquals("gh-proxy.com", preferred)

        urls.clear()
        val next = transport(preferredHost = { preferred }, rememberHost = { preferred = it }) { reply() }
        val newer = requireNotNull(GithubReleaseParser.parse(GithubReleaseParserTest.fixture("6.3.9")))
        next.obtain(newer, null, progress::add)
        assertEquals("https://gh-proxy.com/" + newer.apkUrl, urls.single())
        assertEquals("gh-proxy.com", preferred)
    }

    @Test fun aRememberedSourceFailureMovesThroughRemainingSourcesBeforeWrappingToDirect() = runBlocking {
        var preferred: String? = "ghproxy.net"
        val source = transport(preferredHost = { preferred }, rememberHost = { preferred = it }) {
            if (request().url.host != "github.com") throw IOException("offline source")
            reply()
        }
        source.obtain(release, null, progress::add)
        assertEquals(sources.drop(2) + sources.take(1), urls)
        assertEquals("github.com", preferred)
    }

    @Test fun redirectsAreLimitedToHttpsAssetHostsAndStopAfterSuccess() = runBlocking {
        val cdn = "https://release-assets.githubusercontent.com/path/to/asset?temporary=1"
        val file = transport {
            when (urls.size) {
                1 -> reply(302, location = "https://github.com.example.org/fake")
                2 -> reply(302, location = "http://gh-proxy.com/not-secure")
                3 -> reply(302, location = cdn)
                else -> reply()
            }
        }.obtain(release, null, progress::add)
        assertEquals(sources.take(3) + cdn, urls)
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test fun incompleteOrWrongPackagesNeverReachTheInstallerOrLeavePartialFiles() = runBlocking {
        val source = transport(validate = { _, _ -> false }) {
            when (urls.size) {
                1 -> reply(data = "<html>".toByteArray())
                2 -> reply(206)
                3 -> reply(data = bytes.copyOf(bytes.size - 1))
                else -> reply(data = ByteArray(bytes.size))
            }
        }
        assertTrue(runCatching { source.obtain(release, null, progress::add) }.exceptionOrNull() is GithubSourcesExhausted)
        assertEquals(sources, urls)
        assertTrue(cache.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun noLengthStillStreamsWithSpeedWithoutInventingAnEta() = runBlocking {
        val target = requireNotNull(GithubReleaseParser.parse(GithubReleaseParserTest.fixture()))
        val file = transport {
            reply().newBuilder().body(okio.Buffer().write(bytes).asResponseBody()).build()
        }.obtain(target, null, progress::add)
        assertArrayEquals(bytes, file.readBytes())
        assertTrue(progress.filterNotNull().any { it.bytesPerSecond > 0 && it.total == null && it.secondsLeft == null })
    }

    @Test fun verifiedDigestButIncompatiblePackageDoesNotDownloadTheSameApkFourTimes() = runBlocking {
        val saved = mutableListOf<String>()
        val source = transport(validate = { _, _ -> false }, rememberHost = saved::add) { reply() }
        assertTrue(runCatching { source.obtain(release, null, progress::add) }.exceptionOrNull() is InvalidApk)
        assertEquals(listOf(release.apkUrl), urls)
        assertTrue(saved.isEmpty())
        assertTrue(cache.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun networkFailureExhaustsAllSourcesAndCannotInstallAnErrorPage() = runBlocking {
        val saved = mutableListOf<String>()
        val source = transport(preferredHost = { "other.invalid" }, rememberHost = saved::add) { reply(404) }
        assertTrue(runCatching { source.obtain(release, null, progress::add) }.exceptionOrNull() is GithubSourcesExhausted)
        assertTrue(saved.isEmpty())
        assertEquals(sources, urls)
        assertTrue(cache.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun storageCloseFailureOnLastSourceNeverTriggersBrowserFallback() = runBlocking {
        val source = transport(output = { file ->
            object : java.io.FilterOutputStream(openUpdateOutput(file)) {
                override fun close() {
                    super.close()
                    throw IOException("storage close failed")
                }
            }
        }) { if (urls.size < sources.size) reply(503) else reply() }
        val error = runCatching { source.obtain(release, null, progress::add) }.exceptionOrNull()
        assertEquals(sources, urls)
        assertTrue("expected a local close error, got $error", error is UpdateStorageError)
        assertTrue(cache.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun evictionBeforeVerificationIsNotAnExhaustedDownload() = runBlocking {
        val source = transport { if (urls.size < sources.size) reply(503) else reply() }
        val error = runCatching {
            source.obtain(release, null, { if (it == null) check(cache.root.listFiles()!!.single().delete()) })
        }.exceptionOrNull()
        assertEquals(sources, urls)
        assertTrue("expected a local read error, got $error", error is UpdateStorageError)
    }

    @Test fun storageFailureNeverTriesAMirror() = runBlocking {
        val source = transport(directory = { cache.newFile() }) { reply() }
        assertTrue(runCatching { source.obtain(release, null, progress::add) }.exceptionOrNull() is UpdateStorageError)
        assertTrue(urls.isEmpty())
    }

    @Test fun closingSheetTransfersOnlyOneLiveDownloadAndOneVerifiedInstall() = runVmTest { scope, _ ->
        val session = GithubInstallSession(SavedStateHandle(), release, transport { reply() }, scope)
        val sheet = GithubInstallViewModel(session)
        session.start()
        assertSame(session, sheet.leave(explicitCancel = false))
        assertNull(sheet.leave(explicitCancel = true)) // Late dismissal of the old window.
        session.start()
        withTimeout(5_000) { session.ui.first { !it.phase.transferring } }
        assertEquals(InstallPhase.READY, session.ui.value.phase)
        val target = SavedStateHandle()
        session.moveTo(target)
        val file = requireNotNull(session.takeReady(allowed = true))
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(file.name, target.get<String>("verified_update_apk"))
        assertNull(session.takeReady(allowed = true))
        assertEquals(listOf(release.apkUrl), urls)
    }

    @Test fun cancellationStopsTheCallAndDoesNotTryAnotherHost() = runBlocking {
        val entered = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val source = transport {
            entered.countDown()
            while (!call().isCanceled()) Thread.sleep(5)
            stopped.countDown()
            throw IOException("cancelled")
        }
        val job = launch(Dispatchers.Default) { source.obtain(release, null, progress::add) }
        try { assertTrue(entered.await(3, TimeUnit.SECONDS)) } finally { job.cancelAndJoin() }
        assertTrue(stopped.await(2, TimeUnit.SECONDS))
        assertEquals(sources.take(1), urls)
        assertTrue(cache.root.listFiles().orEmpty().isEmpty())
    }
}
