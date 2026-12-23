package gov.anzong.androidnga.update

import okhttp3.Call
import okhttp3.OkHttpClient
import okio.Buffer
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Anonymous, pinned latest-release request with bounded resources and no redirects/retries. */
class GithubReleaseRepository private constructor(
    private val callsProvider: () -> Call.Factory,
) : GithubReleaseLoader {
    internal constructor() : this({ defaultClient })
    internal constructor(calls: Call.Factory) : this({ calls })

    private val calls: Call.Factory by lazy(LazyThreadSafetyMode.NONE) { callsProvider() }
    override fun load(callback: (GithubRelease?) -> Unit): GithubUpdateRequest {
        val delivered = AtomicBoolean(false)
        fun deliver(release: GithubRelease?) {
            if (delivered.compareAndSet(false, true)) callback(release)
        }
        val request = Request.Builder()
            .url(GithubRelease.LATEST_ENDPOINT)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "NGA-Just-Works-Android")
            .get()
            .build()
        val call = calls.newCall(request)
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: Call, e: IOException) { deliver(null) }
            override fun onResponse(call: Call, response: okhttp3.Response) {
                val release = response.use { result ->
                    if (!result.isSuccessful) return@use null
                    val body = result.body ?: return@use null
                    if (body.contentLength() > GithubReleaseParser.MAX_RESPONSE_BYTES) return@use null
                    val text = body.source().let { source ->
                        val buffer = Buffer()
                        try {
                            while (buffer.size <= GithubReleaseParser.MAX_RESPONSE_BYTES) {
                                val remaining = GithubReleaseParser.MAX_RESPONSE_BYTES.toLong() + 1L - buffer.size
                                val read = source.read(buffer, minOf(8192L, remaining))
                                if (read == -1L) break
                            }
                        } catch (_: IOException) { return@use null }
                        if (buffer.size > GithubReleaseParser.MAX_RESPONSE_BYTES) null else buffer.readUtf8()
                    }
                    text?.let(GithubReleaseParser::parse)
                }
                deliver(release)
            }
        })
        return GithubUpdateRequest {
            delivered.set(true)
            call.cancel()
        }
    }

    companion object {
        private val defaultClient: OkHttpClient by lazy { newClient() }

        internal fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }
}
