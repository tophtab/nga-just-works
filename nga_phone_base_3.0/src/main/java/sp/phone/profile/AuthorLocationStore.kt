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
import java.util.Collections

/** Versioned, bounded app-private file. Call only on the service's single disk executor. */
class AuthorLocationStore(private val file: File) {

    fun read(): List<AuthorLocationCache.Entry> {
        if (!file.isFile || file.length() > MAX_BYTES) {
            return Collections.emptyList()
        }
        return try {
            FileInputStream(file).use { stream ->
                val buffer = ByteArray(8192)
                val output = ByteArrayOutputStream()
                while (true) {
                    val count = stream.read(buffer)
                    if (count == -1) break
                    if (output.size() + count > MAX_BYTES) {
                        return Collections.emptyList()
                    }
                    output.write(buffer, 0, count)
                }
                decode(String(output.toByteArray(), StandardCharsets.UTF_8))
            }
        } catch (_: IOException) {
            Collections.emptyList()
        } catch (_: RuntimeException) {
            Collections.emptyList()
        }
    }

    fun write(entries: List<AuthorLocationCache.Entry>) {
        val temporary = File("${file.path}.tmp")
        try {
            val bytes = encode(entries).toByteArray(StandardCharsets.UTF_8)
            if (bytes.size > MAX_BYTES) {
                return
            }
            val parent = file.parentFile
            if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
                return
            }
            FileOutputStream(temporary).use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (_: IOException) {
            // Cache loss only causes a later miss. Do not log cached profile/account material.
        } catch (_: RuntimeException) {
            // Cache loss only causes a later miss. Do not log cached profile/account material.
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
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
                // Keep v1 readable by older builds: they conservatively retain the legacy failure
                // duration, while this build recognizes the explicitly bounded network cooldown.
                val network = entry.kind == AuthorLocationCache.Kind.NETWORK_FAILURE
                row["kind"] = if (network) "FAILURE" else entry.kind.name
                if (network) row["networkExpires"] = entry.expiresAt
                row["location"] = entry.location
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
            val root = JSON.parseObject(source)
            if (root == null || root.getIntValue("version") != VERSION ||
                root["entries"] !is JSONArray
            ) {
                return Collections.emptyList()
            }
            val rows = root.getJSONArray("entries")
            if (rows.size > AuthorLocationCache.MAX_ENTRIES) {
                return Collections.emptyList()
            }
            val result = ArrayList<AuthorLocationCache.Entry>()
            for (item in rows) {
                if (item !is JSONObject) {
                    return Collections.emptyList()
                }
                val origin = item.getString("origin")
                val account = item.getString("account")
                val author = item.getIntValue("author")
                val observed = item.getLongValue("observed")
                var expires = item.getLongValue("expires")
                val kindName = item.getString("kind") ?: return Collections.emptyList()
                var kind = AuthorLocationCache.Kind.valueOf(kindName)
                val location = item["location"]
                if (origin == null || origin != ProfileSession.normalizeOrigin(origin) ||
                    !ProfileSession.isUid(account, true) || observed < 0 || expires <= observed ||
                    kind == AuthorLocationCache.Kind.NETWORK_FAILURE || // memory-only kind; wire uses FAILURE
                    !(location == null || location is String) ||
                    (location != null && !ProfileLocationParser.isDisplayableLocation(location as String)) ||
                    (if (kind == AuthorLocationCache.Kind.RATE_LIMIT) author != 0 else author <= 0) ||
                    (kind != AuthorLocationCache.Kind.OBSERVATION && location != null) ||
                    (kind == AuthorLocationCache.Kind.OBSERVATION &&
                        expires != AuthorLocationCache.addTime(observed, AuthorLocationCache.FRESH_MILLIS)) ||
                    (kind == AuthorLocationCache.Kind.FAILURE &&
                        expires != AuthorLocationCache.addTime(observed, AuthorLocationCache.FAILURE_MILLIS)) ||
                    (kind == AuthorLocationCache.Kind.RATE_LIMIT &&
                        expires < AuthorLocationCache.addTime(observed, AuthorLocationCache.RATE_LIMIT_MILLIS))
                ) {
                    return Collections.emptyList()
                }
                if (item.containsKey("networkExpires")) {
                    val networkExpires = item.getLongValue("networkExpires")
                    if (kind != AuthorLocationCache.Kind.FAILURE ||
                        networkExpires != AuthorLocationCache.addTime(
                            observed,
                            AuthorLocationCache.NETWORK_FAILURE_MILLIS,
                        )
                    ) {
                        return Collections.emptyList()
                    }
                    kind = AuthorLocationCache.Kind.NETWORK_FAILURE
                    expires = networkExpires
                }
                result.add(
                    AuthorLocationCache.Entry(
                        AuthorLocationCache.Key(origin, account!!, author),
                        kind,
                        location as String?,
                        observed,
                        expires,
                    ),
                )
            }
            return result
        }
    }
}
