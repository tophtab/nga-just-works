package com.justwen.androidnga.base.network.retrofit

/**
 * Holds NGA CDN challenge cookies (currently C3VK), which the edge issues with a
 * self-redirect and rotates on later responses. These are host/IP-bound edge cookies,
 * not account credentials; keep them in memory and never persist them.
 */
class NgaCdnCookieStore(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(val header: String, val expiresAtMillis: Long)

    private val entries = HashMap<String, Entry>()

    fun cookieHeader(host: String): String? = synchronized(entries) {
        val key = host.lowercase()
        val entry = entries[key] ?: return null
        if (entry.expiresAtMillis <= clock()) {
            entries.remove(key)
            null
        } else {
            entry.header
        }
    }

    /** Returns true when at least one C3VK cookie was parsed and stored. */
    fun updateFrom(host: String, setCookieHeaders: List<String>): Boolean {
        val now = clock()
        val key = host.lowercase()
        var updated = false
        for (header in setCookieHeaders) {
            val parsed = parseChallengeCookie(header, now) ?: continue
            synchronized(entries) {
                if (parsed.second <= now) {
                    entries.remove(key)
                } else {
                    entries[key] = Entry(parsed.first, parsed.second)
                    updated = true
                }
            }
        }
        return updated
    }

    fun clear() = synchronized(entries) { entries.clear() }

    companion object {
        const val COOKIE_NAME = "C3VK"
        private const val DEFAULT_TTL_MILLIS = 300_000L
        private val VALUE_PATTERN = Regex("[0-9A-Za-z._~-]{1,128}")
        private val NGA_HOSTS = setOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")
        private val CHALLENGE_PATHS = setOf("/read.php", "/thread.php", "/forum.php")

        val shared = NgaCdnCookieStore()

        fun isNgaHost(host: String): Boolean = host.lowercase() in NGA_HOSTS

        fun isChallengePath(path: String): Boolean = path in CHALLENGE_PATHS

        internal fun parseChallengeCookie(header: String, nowMillis: Long): Pair<String, Long>? {
            val parts = header.split(';')
            val pair = parts.firstOrNull()?.trim().orEmpty()
            val separator = pair.indexOf('=')
            if (separator <= 0) return null
            if (!pair.substring(0, separator).trim().equals(COOKIE_NAME, ignoreCase = true)) return null
            val value = pair.substring(separator + 1).trim()
            if (!VALUE_PATTERN.matches(value)) return null
            var maxAgeSeconds: Long? = null
            for (attribute in parts.drop(1)) {
                val trimmed = attribute.trim()
                if (trimmed.startsWith("max-age=", ignoreCase = true)) {
                    maxAgeSeconds = trimmed.substringAfter('=').trim().toLongOrNull()
                }
            }
            val ttlMillis = when {
                maxAgeSeconds == null -> DEFAULT_TTL_MILLIS
                maxAgeSeconds <= 0L -> 0L
                else -> maxAgeSeconds.coerceAtMost(Long.MAX_VALUE / 1000L) * 1000L
            }
            return "C3VK=$value" to (nowMillis + ttlMillis)
        }

        /** Appends or replaces the CDN cookie without dropping the account cookies already present. */
        fun mergeCookieHeader(existing: String?, challenge: String?): String? {
            if (challenge.isNullOrBlank()) return existing?.takeIf { it.isNotBlank() }
            val current = existing?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val filtered = current.filterNot { it.substringBefore('=').trim().equals(COOKIE_NAME, ignoreCase = true) }
            return (filtered + challenge).joinToString("; ")
        }
    }
}
