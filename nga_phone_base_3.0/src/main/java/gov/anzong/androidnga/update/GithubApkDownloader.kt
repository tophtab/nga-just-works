package gov.anzong.androidnga.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

internal data class ApkProgress(
    val host: String,
    val bytes: Long = 0,
    val total: Long? = null,
    val bytesPerSecond: Long = 0,
) {
    val secondsLeft: Long? get() = total?.takeIf { bytesPerSecond > 0 }?.let {
        (it - bytes + bytesPerSecond - 1) / bytesPerSecond
    }
}

internal class InvalidApk(val matchesReleaseDigest: Boolean = false) : IOException()
internal class UpdateStorageError(cause: IOException) : IOException(cause)
internal class GithubSourcesExhausted : IOException("No update source returned a valid package")

/** Menu choices and transport share this allowlist. Neither the UI nor preferences supply a URL. */
internal enum class GithubDownloadSource(val host: String) {
    GITHUB("github.com"), GH_PROXY("gh-proxy.com"), GHPROXY_NET("ghproxy.net"), AKAMS("github.akams.cn");

    val prefix get() = if (this == GITHUB) "" else "https://$host/"
}

private fun githubDownloadSources(preferredHost: String?): List<GithubDownloadSource> {
    val sources = GithubDownloadSource.entries
    val preferred = sources.indexOfFirst { it.host == preferredHost }
    return if (preferred <= 0) sources else sources.drop(preferred) + sources.take(preferred)
}

/** Open only the already allocated file. Cancellation must not recreate a deleted partial. */
internal fun openUpdateOutput(file: File): OutputStream =
    Files.newOutputStream(file.toPath(), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)

/** Anonymous transport, separate from both forum cookies and release discovery. */
internal class GithubApkDownloader(
    private val directory: () -> File,
    private val accepts: (File, GithubRelease) -> Boolean,
    private val calls: Call.Factory = Call.Factory { client.newCall(it) },
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val preferredHost: () -> String? = { null },
    private val rememberHost: (String) -> Unit = {},
    private val output: (File) -> OutputStream = ::openUpdateOutput,
) {
    suspend fun obtain(
        release: GithubRelease,
        cachedName: String?,
        progress: (ApkProgress?) -> Unit,
        firstSource: GithubDownloadSource? = null,
    ): File {
        var created: File? = null
        var delivered = false
        try {
            return withContext(Dispatchers.IO) {
                val folder = directory()
                if (cachedName != null) {
                    if (!FILE_NAME.matches(cachedName)) throw InvalidApk()
                    val existing = File(folder, cachedName)
                    verify(existing, release)
                    return@withContext existing
                }
                if (!folder.isDirectory && !folder.mkdirs()) throw UpdateStorageError(IOException())
                // Leave an already handed-off file intact while the package installer reads it.
                val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
                folder.listFiles()?.filter { FILE_NAME.matches(it.name) && it.lastModified() < cutoff }?.forEach { it.delete() }
                val file = localIo { File.createTempFile("update-", ".apk", folder) }.also { created = it }
                for (source in githubDownloadSources(firstSource?.host ?: preferredHost())) {
                    ensureActive()
                    // Always prepend the original, validated asset URL. Never forward the CDN's signed URL.
                    val url = (source.prefix + release.apkUrl).toHttpUrl()
                    progress(ApkProgress(source.host, total = release.apkSize))
                    try {
                        transfer(url, release, file, progress)
                        progress(null)
                        verify(file, release)
                        ensureActive()
                        rememberHost(source.host)
                        return@withContext file
                    } catch (e: UpdateStorageError) {
                        throw e
                    } catch (e: IOException) {
                        ensureActive()
                        // Another mirror cannot fix an incompatible, byte-identical official APK.
                        if (e is InvalidApk && e.matchesReleaseDigest) throw e
                    }
                }
                throw GithubSourcesExhausted()
            }.also { delivered = true }
        } finally {
            if (!delivered) created?.delete()
        }
    }

    private suspend fun verify(file: File, release: GithubRelease) {
        val length = localIo { Files.size(file.toPath()) }
        if (length !in 1..GithubRelease.MAX_APK_BYTES || release.apkSize?.let { it != length } == true) throw InvalidApk()
        release.apkDigest?.let { expected ->
            val sha = MessageDigest.getInstance("SHA-256")
            val context = currentCoroutineContext()
            localIo {
                file.inputStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        context.ensureActive()
                        val n = input.read(buf)
                        if (n == -1) break
                        sha.update(buf, 0, n)
                    }
                }
            }
            if ("sha256:" + sha.digest().toByteString().hex() != expected) throw InvalidApk()
        }
        if (!accepts(file, release)) throw InvalidApk(matchesReleaseDigest = release.apkDigest != null)
    }

    private suspend fun transfer(source: HttpUrl, release: GithubRelease, file: File, report: (ApkProgress) -> Unit) {
        var url = source
        repeat(5) {
            currentCoroutineContext().ensureActive()
            val request = Request.Builder().url(url).header("User-Agent", "NGA-Just-Works-Android")
                .header("Accept-Encoding", "identity").build()
            val next = requestToFile(request, file, release, source.host, report) ?: return
            if (!next.isHttps || next.port != 443 || next.username.isNotEmpty() || next.password.isNotEmpty() ||
                next.fragment != null || (next.host != source.host && next.host !in CDN_HOSTS)) throw IOException()
            url = next
        }
        throw IOException("Too many redirects")
    }

    private suspend fun requestToFile(
        request: Request, file: File, release: GithubRelease, host: String, report: (ApkProgress) -> Unit,
    ): HttpUrl? = suspendCancellableCoroutine { continuation ->
        val call = calls.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use { res ->
                        if (res.isRedirect) {
                            return@use res.header("Location")?.let(request.url::resolve) ?: throw IOException()
                        }
                        if (res.code != 200) throw IOException("HTTP ${res.code}")
                        val body = res.body ?: throw InvalidApk()
                        val declared = body.contentLength().takeIf { it >= 0 }
                        val total = release.apkSize ?: declared
                        if (total != null && (total !in 1..GithubRelease.MAX_APK_BYTES || declared != null && total != declared)) {
                            throw InvalidApk()
                        }
                        val input = body.byteStream()
                        val buf = ByteArray(64 * 1024)
                        var written = 0L
                        var sampleBytes = 0L
                        var sampleAt = nowMs()
                        var rate = 0L
                        if (!continuation.isActive) return@use null
                        val out = localIo { output(file) }
                        try {
                            while (continuation.isActive) {
                                val n = input.read(buf)
                                if (n < 0) break
                                written += n
                                if (written > (total ?: GithubRelease.MAX_APK_BYTES)) throw InvalidApk()
                                localIo { out.write(buf, 0, n) }
                                val time = nowMs()
                                if (time - sampleAt >= 300 || written == total) {
                                    val delta = time - sampleAt
                                    if (delta > 0) rate = (written - sampleBytes) * 1000 / delta
                                    sampleAt = time
                                    sampleBytes = written
                                    report(ApkProgress(host, written, total, rate))
                                }
                            }
                        } finally {
                            localIo { out.close() }
                        }
                        if (written == 0L || total != null && written != total) throw InvalidApk()
                        null
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }

    private inline fun <T> localIo(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw UpdateStorageError(e)
    }

    private companion object {
        val FILE_NAME = Regex("update-[0-9]+\\.apk")
        val CDN_HOSTS = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com")
        val client by lazy {
            GithubReleaseRepository.newClient().newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.MINUTES).build()
        }
    }
}
