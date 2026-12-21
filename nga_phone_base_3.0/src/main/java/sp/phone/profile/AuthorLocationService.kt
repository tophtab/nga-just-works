package sp.phone.profile

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowPresentation
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Pure Kotlin + Coroutines author IP location resolver for reader pages.
 * Includes bounded LRU cache, in-flight UID deduplication, and safe __UCPUSER extraction.
 */
class AuthorLocationService(
    private val fetcher: suspend (origin: String, uid: Int, cookie: String, userAgent: String) -> String? = ::defaultFetchHtml,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class CacheEntry(val location: String?, val timestampMs: Long)

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_SIZE + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean = size > MAX_CACHE_SIZE
    }
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()
    private val concurrencyLimit = Semaphore(MAX_CONCURRENT_REQUESTS)

    fun extractAuthorIds(rows: List<ThreadRowInfo>): List<Int> = rows
        .asSequence()
        .filter { ArticleRowPresentation.hasUser(it) && !it.isanonymous && it.authorid > 0 }
        .map { it.authorid }
        .distinct()
        .toList()

    fun getCached(origin: String, accountKey: String, uid: Int): String? {
        val key = cacheKey(origin, accountKey, uid)
        val now = clock()
        synchronized(cacheLock) {
            val entry = cache[key] ?: return null
            if (now - entry.timestampMs > CACHE_TTL_MS) {
                cache.remove(key)
                return null
            }
            return entry.location
        }
    }

    suspend fun resolveForRows(
        rows: List<ThreadRowInfo>,
        origin: String,
        accountKey: String,
        cookie: String,
        userAgent: String,
        onLocationResolved: (uid: Int, location: String) -> Unit,
    ) {
        val uids = extractAuthorIds(rows)
        if (uids.isEmpty()) return
        val normalizedOrigin = origin.trimEnd('/')
        coroutineScope {
            for (uid in uids) {
                val key = cacheKey(normalizedOrigin, accountKey, uid)
                val cachedEntry = synchronized(cacheLock) {
                    cache[key]?.takeIf { clock() - it.timestampMs <= CACHE_TTL_MS }
                }
                if (cachedEntry != null) {
                    cachedEntry.location?.let { onLocationResolved(uid, it) }
                    continue
                }
                val deferred = inFlight.computeIfAbsent(key) {
                    async(ioDispatcher) {
                        concurrencyLimit.withPermit {
                            val result = suspendRunCatching {
                                fetcher(normalizedOrigin, uid, cookie, userAgent)
                            }.getOrNull()
                            val parsed = if (result != null) parseLocation(result, uid) else ParseOutcome.Failed
                            if (parsed is ParseOutcome.Resolved) {
                                synchronized(cacheLock) {
                                    cache[key] = CacheEntry(parsed.location, clock())
                                }
                                parsed.location
                            } else {
                                null
                            }
                        }
                    }
                }
                launchResult(uid, key, deferred, onLocationResolved)
            }
        }
    }

    private suspend fun launchResult(
        uid: Int,
        key: String,
        deferred: Deferred<String?>,
        onLocationResolved: (Int, String) -> Unit,
    ) {
        val location = try {
            deferred.await()
        } finally {
            inFlight.remove(key, deferred)
        }
        if (!location.isNullOrBlank()) {
            onLocationResolved(uid, location)
        }
    }

    private fun cacheKey(origin: String, accountKey: String, uid: Int): String = "$origin|$accountKey|$uid"

    sealed interface ParseOutcome {
        data class Resolved(val location: String?) : ParseOutcome
        data object Failed : ParseOutcome
    }

    companion object {
        private const val MAX_CACHE_SIZE = 256
        private const val CACHE_TTL_MS = 15L * 60L * 1000L
        private const val MAX_CONCURRENT_REQUESTS = 3
        private const val MAX_RESPONSE_BYTES = 256 * 1024
        private const val MAX_LOCATION_LENGTH = 80
        private val GBK: Charset = Charset.forName("GBK")
        private val REJECTED_VALUES = setOf("null", "undefined", "unknown", "n/a", "未知", "暂无", "不详", "-", "--")

        val shared: AuthorLocationService by lazy { AuthorLocationService() }

        private val httpClient: Call.Factory by lazy {
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        private suspend fun defaultFetchHtml(origin: String, uid: Int, cookie: String, userAgent: String): String? =
            withContext(Dispatchers.IO) {
                val url = "$origin/nuke.php?func=ucp&uid=$uid"
                val request = Request.Builder()
                    .url(url)
                    .header("Referer", url)
                    .apply {
                        if (cookie.isNotBlank()) header("Cookie", cookie)
                        if (userAgent.isNotBlank()) header("User-Agent", userAgent)
                    }
                    .header("X-User-Agent", "Nga_Official")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val stream = response.body?.byteStream() ?: return@withContext null
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_RESPONSE_BYTES) return@withContext null
                        out.write(buf, 0, read)
                    }
                    String(out.toByteArray(), GBK)
                }
            }

        /** Safely extracts `__UCPUSER = { ... }` from web profile HTML without executing JS. */
        fun parseLocation(html: String?, requestedUid: Int): ParseOutcome {
            if (html.isNullOrBlank() || requestedUid <= 0) return ParseOutcome.Failed
            val user = extractUcpUserObject(html) ?: return ParseOutcome.Failed
            if (user.containsKey("error")) return ParseOutcome.Failed
            if (user.containsKey("uid")) {
                val uidVal = user["uid"]
                if (uidVal !is String && uidVal !is Number) return ParseOutcome.Failed
                if (uidVal.toString() != requestedUid.toString()) return ParseOutcome.Failed
            } else {
                val username = user["username"] as? String
                if (username.isNullOrBlank() || !(user.containsKey("posts") || user.containsKey("group") || user.containsKey("regdate"))) {
                    return ParseOutcome.Failed
                }
            }
            val rawLoc = user["ipLoc"] ?: return ParseOutcome.Resolved(null)
            if (rawLoc !is String) return ParseOutcome.Failed
            val cleaned = rawLoc.trim()
            if (cleaned.isEmpty()) return ParseOutcome.Resolved(null)
            return if (isDisplayableLocation(cleaned)) ParseOutcome.Resolved(cleaned) else ParseOutcome.Failed
        }

        internal fun isDisplayableLocation(location: String): Boolean {
            if (location.isEmpty() || location.codePointCount(0, location.length) > MAX_LOCATION_LENGTH) return false
            if (location.lowercase(Locale.ROOT) in REJECTED_VALUES) return false
            var hasLetter = false
            var offset = 0
            while (offset < location.length) {
                val cp = location.codePointAt(offset)
                offset += Character.charCount(cp)
                when {
                    Character.isLetter(cp) -> hasLetter = true
                    cp == 0x2028 || cp == 0x2029 -> return false
                    Character.isSpaceChar(cp) -> Unit
                    Character.getType(cp) == Character.NON_SPACING_MARK.toInt() -> Unit
                    Character.getType(cp) == Character.COMBINING_SPACING_MARK.toInt() -> Unit
                    cp in ALLOWED_PUNCTUATION -> Unit
                    else -> return false
                }
            }
            return hasLetter
        }

        private val ALLOWED_PUNCTUATION = setOf(
            '-'.code, '·'.code, '\''.code, '’'.code, '('.code, ')'.code,
            '（'.code, '）'.code, ','.code, '，'.code, '、'.code, '.'.code,
        )

        private fun extractUcpUserObject(html: String): JSONObject? {
            val varIdx = html.indexOf("__UCPUSER")
            if (varIdx < 0) return null
            val eqIdx = html.indexOf('=', varIdx + "__UCPUSER".length)
            if (eqIdx < 0) return null
            var objStart = eqIdx + 1
            while (objStart < html.length && html[objStart].isWhitespace()) objStart++
            if (objStart >= html.length || html[objStart] != '{') return null
            val objEnd = findBalancedObjectEnd(html, objStart) ?: return null
            val json = html.substring(objStart, objEnd)
            val decoded = runCatching {
                JSON.parse(
                    json,
                    JSONReader.Feature.AllowUnQuotedFieldNames,
                    JSONReader.Feature.DisableReferenceDetect,
                    JSONReader.Feature.DisableSingleQuote,
                )
            }.getOrNull()
            return decoded as? JSONObject
        }

        private fun findBalancedObjectEnd(source: String, start: Int): Int? {
            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until source.length) {
                val c = source[i]
                if (inString) {
                    if (c.code < 0x20) return null
                    if (escaped) escaped = false
                    else if (c == '\\') escaped = true
                    else if (c == '"') inString = false
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> if (++depth > 48) return null
                        '}' -> if (--depth == 0) return i + 1
                    }
                }
            }
            return null
        }
    }
}
