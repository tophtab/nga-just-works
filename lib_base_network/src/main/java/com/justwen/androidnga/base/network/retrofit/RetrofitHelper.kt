package com.justwen.androidnga.base.network.retrofit

import android.content.Context
import android.text.TextUtils
import android.webkit.WebSettings
import com.justwen.androidnga.base.network.retrofit.converter.JsonStringConvertFactory
import gov.anzong.androidnga.base.logger.Logger
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.StringUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.ForumUtils
import gov.anzong.androidnga.common.util.NLog
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import retrofit2.Retrofit
import java.net.URLDecoder

/**
 * Created by Justwen on 2017/10/10.
 */
class RetrofitHelper internal constructor(
    initialBaseUrl: String,
    initialUserAgent: String? = "",
) {

    private val baseClient: OkHttpClient = buildBaseClient()

    private var mRetrofit: Retrofit

    private var mBaseUrl: String = initialBaseUrl

    var userAgent: String? = initialUserAgent

    fun interface CookieProvider {
        fun getCookie(): String?
    }

    init {
        mRetrofit = createRetrofit()
    }

    private constructor() : this(
        initialBaseUrl = ForumUtils.getAvailableDomain(),
        initialUserAgent = null,
    ) {
        val context = ContextUtils.getContext()
        val sp = context.getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)

        sp.registerOnSharedPreferenceChangeListener { _, key ->
            if (PreferenceKey.KEY_NGA_DOMAIN == key) {
                mBaseUrl = ForumUtils.getAvailableDomain()
                mRetrofit = createRetrofit()
            }
        }

        userAgent = sp.getString(PreferenceKey.USER_AGENT, null)

        if (TextUtils.isEmpty(userAgent)) {
            userAgent = WebSettings.getDefaultUserAgent(context)
            PreferenceUtils.putData(PreferenceKey.USER_AGENT, userAgent)
        }
    }

    fun createRetrofit(): Retrofit = createRetrofit(mBaseUrl, null)

    fun createRetrofit(baseUrl: String): Retrofit = createRetrofit(baseUrl, null)

    fun createRetrofit(builder: OkHttpClient.Builder?): Retrofit = createRetrofit(mBaseUrl, builder)

    fun createRetrofit(baseUrl: String, builder: OkHttpClient.Builder?): Retrofit {
        val client = builder?.build() ?: baseClient
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .addConverterFactory(JsonStringConvertFactory.create())
            .client(client)
            .build()
    }

    fun createOkHttpClientBuilder(): OkHttpClient.Builder = baseClient.newBuilder()

    private fun buildBaseClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
        builder.addInterceptor { chain ->
            val original = chain.request()

            var cookie = original.header("Cookie")
            if (cookie == null && mCookieProvider != null) {
                cookie = mCookieProvider?.getCookie()
            }
            val request = original.newBuilder()
                .header("Cookie", cookie.orEmpty())
                .header("User-Agent", userAgent.orEmpty())
                .header("X-User-Agent", "Nga_Official")
                .method(original.method(), original.body())
                .build()
            chain.proceed(request)
        }
        builder.addInterceptor { chain ->
            var request = chain.request()
            try {
                if (request.method().equals("post", ignoreCase = true)) {
                    var body = StringUtils.requestBody2String(request.body())
                    body = URLDecoder.decode(body, "utf-8")
                    if (body.contains("charset=gbk") || body.contains("charset=GBK")) {
                        request = request.newBuilder()
                            .post(
                                RequestBody.create(
                                    MediaType.parse("application/x-www-form-urlencoded;charset=GBK"),
                                    body,
                                )
                            )
                            .build()
                    }
                }
            } catch (e: Exception) {
                NLog.e(e.message)
            }
            chain.proceed(request)
        }
        builder.addInterceptor { chain ->
            val request = chain.request()
            Logger.d(request.toString())
            chain.proceed(request)
        }
        builder.addNetworkInterceptor(cdnCookieInterceptor())
        return builder.build()
    }

    fun getService(service: Class<*>): Any = mRetrofit.create(service)

    val serviceKt: RetrofitServiceKt
        get() = mRetrofit.create(RetrofitServiceKt::class.java)

    private object SingleTonHolder {
        val sInstance: RetrofitHelper = RetrofitHelper()
    }

    companion object {
        private var mCookieProvider: CookieProvider? = null

        fun setCookieProvider(cookieProvider: CookieProvider?) {
            mCookieProvider = cookieProvider
        }

        fun getInstance(): RetrofitHelper = SingleTonHolder.sInstance

        internal fun cdnCookieInterceptor(store: NgaCdnCookieStore = NgaCdnCookieStore.shared): Interceptor =
            Interceptor { chain ->
                val request = chain.request()
                val host = request.url().host()
                val ngaHost = NgaCdnCookieStore.isNgaHost(host)
                val challenge = if (ngaHost && request.method() == "GET" &&
                    NgaCdnCookieStore.isChallengePath(request.url().encodedPath())
                ) {
                    store.cookieHeader(host)
                } else null
                val outgoing = if (challenge == null) request else request.newBuilder()
                    .header("Cookie", NgaCdnCookieStore.mergeCookieHeader(request.header("Cookie"), challenge) ?: challenge)
                    .build()
                val response = chain.proceed(outgoing)
                if (ngaHost) {
                    store.updateFrom(host, response.headers().values("Set-Cookie"))
                }
                response
            }
    }
}
