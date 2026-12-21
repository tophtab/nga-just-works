package sp.phone.profile

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Disposable observations and failure metadata; all access is confined to the repository owner. */
class AuthorLocationCache {

    enum class Kind { OBSERVATION, FAILURE, NETWORK_FAILURE, RATE_LIMIT }

    data class Key(
        val origin: String,
        val account: String,
        val author: Int,
    ) {
        constructor(session: ProfileSession, author: Int) : this(session.origin, session.accountUid, author)
    }

    data class Entry(
        val key: Key,
        val kind: Kind,
        val location: String?,
        val observedAt: Long,
        val expiresAt: Long,
    ) {
        fun isFresh(now: Long): Boolean = observedAt <= now && now < expiresAt
    }

    private val entries = LinkedHashMap<Key, Entry>()

    internal fun restore(stored: List<Entry>, now: Long) {
        entries.clear()
        stored.sortedBy { it.observedAt }.forEach { entry ->
            if (entry.isFresh(now)) put(entry)
        }
    }

    internal fun get(key: Key, now: Long): Entry? {
        val entry = entries[key] ?: return null
        if (!entry.isFresh(now)) {
            entries.remove(key)
            return null
        }
        return entry
    }

    internal fun isPaused(session: ProfileSession, now: Long): Boolean = get(Key(session, 0), now) != null

    internal fun observe(key: Key, location: String?, now: Long) {
        put(Entry(key, Kind.OBSERVATION, location, now, addTime(now, FRESH_MILLIS)))
    }

    internal fun fail(key: Key, now: Long) {
        put(Entry(key, Kind.FAILURE, null, now, addTime(now, FAILURE_MILLIS)))
    }

    internal fun failNetwork(key: Key, now: Long) {
        put(Entry(key, Kind.NETWORK_FAILURE, null, now, addTime(now, NETWORK_FAILURE_MILLIS)))
    }

    internal fun pause(session: ProfileSession, now: Long, retryAt: Long) {
        put(Entry(Key(session, 0), Kind.RATE_LIMIT, null, now, maxOf(addTime(now, RATE_LIMIT_MILLIS), retryAt)))
    }

    internal fun snapshot(): List<Entry> = ArrayList(entries.values)

    private fun put(entry: Entry) {
        entries.remove(entry.key)
        entries[entry.key] = entry
        while (entries.size > MAX_ENTRIES) {
            // Observation churn in another account must not shorten an active server pause.
            val victim = entries.values.firstOrNull { it.kind != Kind.RATE_LIMIT }?.key
                ?: entries.keys.first()
            entries.remove(victim)
        }
    }

    companion object {
        const val FRESH_MILLIS = 24L * 60L * 60L * 1000L
        const val NETWORK_FAILURE_MILLIS = 30_000L
        const val FAILURE_MILLIS = 10L * 60L * 1000L
        const val RATE_LIMIT_MILLIS = 30L * 60L * 1000L
        const val MAX_ENTRIES = 1000

        internal fun addTime(start: Long, duration: Long): Long =
            if (duration > Long.MAX_VALUE - start) Long.MAX_VALUE else start + duration
    }
}

/** Versioned, bounded app-private file. Call only on the service's single disk executor. */
internal class AuthorLocationStore(private val file: File) {

    fun read(): List<AuthorLocationCache.Entry> {
        if (!file.isFile || file.length() > MAX_BYTES) return emptyList()
        return try {
            FileInputStream(file).use { stream ->
                val buffer = ByteArray(8192)
                val output = ByteArrayOutputStream()
                while (true) {
                    val count = stream.read(buffer)
                    if (count == -1) break
                    if (output.size() + count > MAX_BYTES) return emptyList()
                    output.write(buffer, 0, count)
                }
                decode(String(output.toByteArray(), StandardCharsets.UTF_8))
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    fun write(entries: List<AuthorLocationCache.Entry>) {
        val temporary = File("${file.path}.tmp")
        try {
            val bytes = encode(entries).toByteArray(StandardCharsets.UTF_8)
            if (bytes.size > MAX_BYTES) return
            val parent = file.parentFile
            if (parent != null && !parent.isDirectory && !parent.mkdirs()) return
            FileOutputStream(temporary).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            try {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (_: IOException) {
            // Cache loss only causes a later miss. Do not log cached profile/account material.
        } catch (_: RuntimeException) {
            // Cache loss only causes a later miss.
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    companion object {
        private const val VERSION = 1
        private const val MAX_BYTES = 1024 * 1024

        private fun encode(entries: List<AuthorLocationCache.Entry>): String {
            val root = JSONObject()
            root["version"] = VERSION
            val rows = JSONArray()
            val first = maxOf(0, entries.size - AuthorLocationCache.MAX_ENTRIES)
            for (i in first until entries.size) {
                val entry = entries[i]
                val row = JSONObject()
                row["origin"] = entry.key.origin
                row["account"] = entry.key.account
                row["author"] = entry.key.author
                // Keep v1 readable by older builds: network failure writes FAILURE + networkExpires.
                val network = entry.kind == AuthorLocationCache.Kind.NETWORK_FAILURE
                row["kind"] = if (network) "FAILURE" else entry.kind.name
                if (network) row["networkExpires"] = entry.expiresAt
                if (entry.location != null) row["location"] = entry.location
                row["observed"] = entry.observedAt
                row["expires"] = if (network) {
                    AuthorLocationCache.addTime(entry.observedAt, AuthorLocationCache.FAILURE_MILLIS)
                } else {
                    entry.expiresAt
                }
                rows.add(row)
            }
            root["entries"] = rows
            return JSON.toJSONString(root)
        }

        private fun decode(source: String): List<AuthorLocationCache.Entry> {
            val root = JSON.parseObject(source) ?: return emptyList()
            if (root.getIntValue("version") != VERSION || root["entries"] !is JSONArray) return emptyList()
            val rows = root.getJSONArray("entries")
            if (rows.size > AuthorLocationCache.MAX_ENTRIES) return emptyList()
            val result = ArrayList<AuthorLocationCache.Entry>(rows.size)
            for (item in rows) {
                val row = item as? JSONObject ?: return emptyList()
                val origin = row.getString("origin")
                val account = row.getString("account")
                val author = row.getIntValue("author")
                val observed = row.getLongValue("observed")
                var expires = row.getLongValue("expires")
                val kindName = row.getString("kind") ?: return emptyList()
                var kind = AuthorLocationCache.Kind.valueOf(kindName)
                val location = row["location"]
                if (origin == null || origin != ProfileSession.normalizeOrigin(origin) ||
                    !ProfileSession.isUid(account, guestAllowed = true) ||
                    observed < 0L || expires <= observed ||
                    kind == AuthorLocationCache.Kind.NETWORK_FAILURE || // memory-only kind; wire uses FAILURE
                    (location != null && location !is String) ||
                    (location is String && !ProfileLocationParser.isDisplayableLocation(location)) ||
                    (if (kind == AuthorLocationCache.Kind.RATE_LIMIT) author != 0 else author <= 0) ||
                    (kind != AuthorLocationCache.Kind.OBSERVATION && location != null) ||
                    (kind == AuthorLocationCache.Kind.OBSERVATION &&
                        expires != AuthorLocationCache.addTime(observed, AuthorLocationCache.FRESH_MILLIS)) ||
                    (kind == AuthorLocationCache.Kind.FAILURE &&
                        expires != AuthorLocationCache.addTime(observed, AuthorLocationCache.FAILURE_MILLIS)) ||
                    (kind == AuthorLocationCache.Kind.RATE_LIMIT &&
                        expires < AuthorLocationCache.addTime(observed, AuthorLocationCache.RATE_LIMIT_MILLIS))
                ) {
                    return emptyList()
                }
                if (row.containsKey("networkExpires")) {
                    val networkExpires = row.getLongValue("networkExpires")
                    if (kind != AuthorLocationCache.Kind.FAILURE ||
                        networkExpires != AuthorLocationCache.addTime(observed, AuthorLocationCache.NETWORK_FAILURE_MILLIS)
                    ) {
                        return emptyList()
                    }
                    kind = AuthorLocationCache.Kind.NETWORK_FAILURE
                    expires = networkExpires
                }
                result.add(
                    AuthorLocationCache.Entry(
                        AuthorLocationCache.Key(origin, account, author),
                        kind,
                        location,
                        observed,
                        expires,
                    ),
                )
            }
            return result
        }
    }
}
