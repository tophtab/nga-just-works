package gov.anzong.androidnga.appearance.stats

import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Never shares the forum's clients, interceptors, cookie stores, credentials or logs. */
internal class AppearanceStatisticsHttpTransport(private val injectedCalls: Call.Factory? = null) : AppearanceStatisticsTransport {
    private val calls by lazy { injectedCalls ?: newClient() }

    override fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest {
        val call = calls.newCall(request(event))
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = callback(false)
            override fun onResponse(call: Call, response: Response) {
                response.use { callback(it.code == 204 && (it.body?.contentLength() ?: 0L) == 0L) }
            }
        })
        return AppearanceStatisticsRequest { call.cancel() }
    }

    companion object {
        private const val HOST = "nga-appearance-stats.ghr0229.workers.dev"
        private const val JSON = "application/json; charset=utf-8"
        private val APPEARANCES = setOf("classic", "miuix", "expressive")
        fun request(event: AppearanceStatisticsEvent): Request {
            require(validAppearanceStatisticsId(event.installationId) && event.sequence in 1..AppearanceStatisticsEvent.MAX_SEQUENCE)
            require(event.appearance == null || event.appearance in APPEARANCES)
            require(event.profile == null || event.profile.isValidFor(event.appearance))
            val path = if (event.appearance == null) "/v1/opt-out" else "/v1/appearance"
            val appearance = event.appearance?.let { ",\"appearance\":\"$it\"" } ?: ""
            val details = if (event.appearance != null) event.profile?.let {
                val settings = if (it.legacy) "" else
                    ",\"predictive_back\":\"${it.predictiveBack}\",\"auto_clear_cache\":\"${it.autoClearCache}\",\"board_tabs\":\"${it.boardTabs}\",\"auto_check_updates\":\"${it.autoCheckUpdates}\""
                ",\"details\":{\"version\":\"${it.version}\",\"bottom_bar\":\"${it.bottomBar}\",\"tablet_mode\":\"${it.tabletMode}\",\"tablet_split\":\"${it.tabletSplit}\",\"home_layout\":\"${it.homeLayout}\"$settings}"
            } ?: "" else ""
            val body = "{\"installation_id\":\"${event.installationId}\",\"sequence\":${event.sequence}$appearance$details}"
            return Request.Builder().url("https://$HOST$path").header("Content-Type", JSON)
                .post(body.toRequestBody(JSON.toMediaType())).build()
        }

        fun newClient(): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE).proxyAuthenticator(Authenticator.NONE)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(12, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS).writeTimeout(5, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain ->
                validateDestination(chain.request())
                chain.proceed(chain.request())
            })
            // BridgeInterceptor adds okhttp's UA/cookies/etc after application interceptors.
            // Rebuild the wire header allowlist here, not merely on Request.Builder above.
            .addNetworkInterceptor(Interceptor { chain ->
                val request = chain.request()
                validateDestination(request)
                val length = request.body?.contentLength() ?: throw IOException("Missing stats body")
                if (length !in 1..512) throw IOException("Invalid stats body size")
                chain.proceed(request.newBuilder().headers(Headers.Builder()
                    .add("Content-Type", JSON).add("Content-Length", length.toString()).add("Host", HOST).build()).build())
            }).build()

        private fun validateDestination(request: Request) {
            val url = request.url
            if (url.scheme != "https" || url.host != HOST || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                url.query != null || url.fragment != null || url.encodedPath !in setOf("/v1/appearance", "/v1/opt-out") || request.method != "POST") {
                throw IOException("Rejected stats destination")
            }
        }
    }
}
