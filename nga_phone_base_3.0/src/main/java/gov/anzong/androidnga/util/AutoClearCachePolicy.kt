package gov.anzong.androidnga.util

import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

/** Pure policy and filesystem boundary for the app's redownloadable Glide image cache. */
object AutoClearCachePolicy {
    const val PREFERENCE_KEY = "auto_clear_cache_mb"
    const val GLIDE_CACHE_DIRECTORY = "image_manager_disk_cache"
    const val COOLDOWN_MILLIS = 15L * 60L * 1000L
    private const val MIB = 1024L * 1024L
    private const val OWN_PROFILE_CACHE_DIRECTORY = "own-profiles-v1"
    private val PROFILE_FILE = Pattern.compile("([0-9a-f]{64}|[1-9][0-9]{0,9})\\.bin")
    private val PROFILE_TEMP_FILE = Pattern.compile("([0-9a-f]{64}|[1-9][0-9]{0,9})\\.tmp-[0-9]+")
    private val IMAGE_FILE = Pattern.compile("[0-9a-f]{64}\\.0(?:\\.tmp)?")
    private val JOURNAL_OPERATION = Pattern.compile(
        "(?:CLEAN [0-9a-f]{64} [0-9]+|(?:DIRTY|REMOVE|READ) [0-9a-f]{64})",
    )
    private const val MAX_JOURNAL_BYTES = 8L * MIB

    /** Only the contract's exact string values enable cleanup; missing/unknown values are off. */
    @JvmStatic
    fun thresholdBytes(value: String?): Long = when (value) {
        "50" -> 50L * MIB
        "100" -> 100L * MIB
        "200" -> 200L * MIB
        else -> 0L
    }

    @JvmStatic
    fun shouldClear(
        value: String?,
        cacheBytes: Long,
    ): Boolean {
        val threshold = thresholdBytes(value)
        return threshold > 0L && cacheBytes >= threshold
    }

    /**
     * Scans only the exact, flat Glide cache directory directly below the app cache root.
     * Returns -1 on any unsafe, unreadable, symlinked, nested, or unexpected entry so callers
     * fail closed. The files directory is explicitly disjoint from the deletion target.
     */
    @JvmStatic
    fun safeCacheBytes(cacheDirectory: File?, cacheRoot: File?, filesDirectory: File?): Long {
        if (cacheDirectory == null || cacheRoot == null || filesDirectory == null) return -1L
        return try {
            val rootPath = cacheRoot.toPath().toAbsolutePath().normalize()
            val cachePath = cacheDirectory.toPath().toAbsolutePath().normalize()
            val filesPath = filesDirectory.toPath().toAbsolutePath().normalize()
            if (cachePath != rootPath.resolve(GLIDE_CACHE_DIRECTORY)) return -1L
            if (Files.isSymbolicLink(rootPath) || Files.isSymbolicLink(cachePath) ||
                Files.isSymbolicLink(filesPath)
            ) return -1L
            if (!Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS) ||
                !Files.isDirectory(cachePath, LinkOption.NOFOLLOW_LINKS) ||
                !Files.isDirectory(filesPath, LinkOption.NOFOLLOW_LINKS)
            ) return -1L

            val canonicalRoot = cacheRoot.canonicalFile.toPath()
            val canonicalCache = cacheDirectory.canonicalFile.toPath()
            val canonicalFiles = filesDirectory.canonicalFile.toPath()
            val expectedCache = canonicalRoot.resolve(GLIDE_CACHE_DIRECTORY)
            if (canonicalCache != expectedCache) return -1L
            if (canonicalCache.startsWith(canonicalFiles) || canonicalFiles.startsWith(canonicalCache)) return -1L

            val entries = cacheDirectory.listFiles() ?: return -1L
            var bytes = 0L
            for (entry in entries) {
                val path = entry.toPath().toAbsolutePath().normalize()
                if (cachePath != path.parent || Files.isSymbolicLink(path) ||
                    !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                ) return -1L
                val canonicalEntry = entry.canonicalFile.toPath()
                if (canonicalCache != canonicalEntry.parent) return -1L
                val size = Files.size(path)
                val name = entry.name
                if ("journal" == name || "journal.bkp" == name) {
                    // Glide may open a journal before clearing. Never allow it to reconstruct
                    // a ../ path from a corrupt key, even though the journal file itself is safe.
                    if (!safeJournal(path, size)) return -1L
                } else if ("journal.tmp" != name && !IMAGE_FILE.matcher(name).matches()) {
                    return -1L
                }
                if (size < 0L || Long.MAX_VALUE - bytes < size) return -1L
                bytes += size
            }
            // A directory swapped during the scan is not an eligible deletion target.
            if (Files.isSymbolicLink(cachePath) || Files.isSymbolicLink(rootPath) ||
                canonicalCache != cacheDirectory.canonicalFile.toPath() ||
                canonicalRoot != cacheRoot.canonicalFile.toPath()
            ) return -1L
            bytes
        } catch (_: IOException) {
            -1L
        } catch (_: SecurityException) {
            -1L
        } catch (_: UnsupportedOperationException) {
            -1L
        }
    }

    /**
     * Counts only app-owned, rebuildable image/profile cache files. Unknown cache-root siblings
     * are deliberately untouched and excluded; unsafe entries inside an owned subtree fail closed.
     */
    @JvmStatic
    fun safeAppCacheBytes(cacheRoot: File?, filesDirectory: File?): Long {
        if (cacheRoot == null || filesDirectory == null) return -1L
        return try {
            val rootPath = cacheRoot.toPath().toAbsolutePath().normalize()
            val filesPath = filesDirectory.toPath().toAbsolutePath().normalize()
            if (Files.isSymbolicLink(rootPath) || Files.isSymbolicLink(filesPath) ||
                !Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS) ||
                !Files.isDirectory(filesPath, LinkOption.NOFOLLOW_LINKS)
            ) return -1L
            val canonicalRoot = cacheRoot.canonicalFile.toPath()
            val canonicalFiles = filesDirectory.canonicalFile.toPath()
            // Framework cache/files roots may have a stable canonical ancestor alias. Preserve
            // the existing Glide contract: reject a linked root itself, compare canonical roots
            // for separation, and require every owned child to stay exactly under that root.
            if (canonicalRoot.startsWith(canonicalFiles) || canonicalFiles.startsWith(canonicalRoot)) return -1L

            val glideCache = File(cacheRoot, GLIDE_CACHE_DIRECTORY)
            val glidePath = glideCache.toPath().toAbsolutePath().normalize()
            if (rootPath.resolve(GLIDE_CACHE_DIRECTORY) != glidePath || Files.isSymbolicLink(glidePath)) return -1L
            val glideBytes = if (!Files.exists(glidePath, LinkOption.NOFOLLOW_LINKS)) {
                0L
            } else {
                safeCacheBytes(glideCache, cacheRoot, filesDirectory).also {
                    if (it < 0L) return -1L
                }
            }

            val profileCache = File(cacheRoot, OWN_PROFILE_CACHE_DIRECTORY)
            val profilePath = profileCache.toPath().toAbsolutePath().normalize()
            if (rootPath.resolve(OWN_PROFILE_CACHE_DIRECTORY) != profilePath ||
                Files.isSymbolicLink(profilePath)
            ) return -1L
            var profileBytes = 0L
            if (Files.exists(profilePath, LinkOption.NOFOLLOW_LINKS)) {
                val canonicalProfile = canonicalRoot.resolve(OWN_PROFILE_CACHE_DIRECTORY)
                if (!Files.isDirectory(profilePath, LinkOption.NOFOLLOW_LINKS) ||
                    canonicalProfile != profileCache.canonicalFile.toPath()
                ) return -1L
                val entries = profileCache.listFiles() ?: return -1L
                for (entry in entries) {
                    val path = entry.toPath().toAbsolutePath().normalize()
                    if (profilePath != path.parent || Files.isSymbolicLink(path) ||
                        !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ||
                        canonicalProfile != entry.canonicalFile.toPath().parent
                    ) return -1L
                    val name = entry.name
                    if (PROFILE_FILE.matcher(name).matches()) {
                        val key = name.substring(0, name.length - 4)
                        if (!validProfileFileKey(key)) return -1L
                        val size = Files.size(path)
                        if (size < 0L || Long.MAX_VALUE - profileBytes < size) return -1L
                        profileBytes += size
                    } else if (PROFILE_TEMP_FILE.matcher(name).matches()) {
                        val key = name.substring(0, name.indexOf(".tmp-"))
                        if (!validProfileFileKey(key)) return -1L
                        // The owning ProfileCacheStore serializes deletion against writes. Count
                        // transient bytes toward the limit too, but never delete them directly.
                        val size = Files.size(path)
                        if (size < 0L || Long.MAX_VALUE - profileBytes < size) return -1L
                        profileBytes += size
                    } else {
                        return -1L
                    }
                }
                if (Files.isSymbolicLink(profilePath) ||
                    canonicalProfile != profileCache.canonicalFile.toPath()
                ) return -1L
            }
            if (Files.isSymbolicLink(rootPath) || Files.isSymbolicLink(filesPath) ||
                canonicalRoot != cacheRoot.canonicalFile.toPath() ||
                canonicalFiles != filesDirectory.canonicalFile.toPath()
            ) return -1L
            if (Long.MAX_VALUE - glideBytes < profileBytes) return -1L
            glideBytes + profileBytes
        } catch (_: IOException) {
            -1L
        } catch (_: SecurityException) {
            -1L
        } catch (_: UnsupportedOperationException) {
            -1L
        }
    }

    /** Verify owner effects, not just byte totals: even a zero-byte payload must be removed. */
    @JvmStatic
    fun areOwnedCachesCleared(cacheRoot: File?, filesDirectory: File?): Boolean {
        if (safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return false
        return try {
            val images = File(cacheRoot, GLIDE_CACHE_DIRECTORY)
            val profiles = File(cacheRoot, OWN_PROFILE_CACHE_DIRECTORY)
            if (Files.exists(images.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                val entries = images.listFiles() ?: return false
                for (entry in entries) {
                    if (IMAGE_FILE.matcher(entry.name).matches()) return false
                }
            }
            if (Files.exists(profiles.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                val entries = profiles.listFiles()
                if (entries == null || entries.isNotEmpty()) return false
            }
            // Recheck the same allowlisted boundary after inspecting remnants.
            safeAppCacheBytes(cacheRoot, filesDirectory) >= 0L
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }
    }

    private fun validProfileFileKey(key: String?): Boolean {
        // Current records are origin/login-identity digests; keep old UID-named records clearable
        // during migration as well. Neither spelling is transformed or used to reach another path.
        if (key == null) return false
        if (key.matches(Regex("[0-9a-f]{64}"))) return true
        if (!key.matches(Regex("[1-9][0-9]{0,9}"))) return false
        return try {
            key.toInt() > 0
        } catch (_: NumberFormatException) {
            false
        }
    }

    @Throws(IOException::class)
    private fun safeJournal(path: Path, bytes: Long): Boolean {
        if (bytes < 0L || bytes > MAX_JOURNAL_BYTES) return false
        BufferedReader(
            InputStreamReader(
                Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS),
                StandardCharsets.US_ASCII,
            ),
        ).use { reader ->
            if ("libcore.io.DiskLruCache" != reader.readLine() ||
                "1" != reader.readLine() ||
                "1" != reader.readLine() ||
                "1" != reader.readLine() ||
                "" != reader.readLine()
            ) return false
            while (true) {
                val line = reader.readLine() ?: break
                if (!JOURNAL_OPERATION.matcher(line).matches()) return false
            }
            return true
        }
    }

    /** A wall-clock rollback or invalid clock must not bypass the persisted cooldown. */
    @JvmStatic
    fun isAttemptDue(nowMillis: Long, lastAttemptMillis: Long): Boolean {
        if (nowMillis <= 0L || lastAttemptMillis < 0L || nowMillis < lastAttemptMillis) return false
        return lastAttemptMillis == 0L || nowMillis - lastAttemptMillis >= COOLDOWN_MILLIS
    }

    /** Process-wide single-flight gate; release in a finally block after every scheduled run. */
    class RunGate {
        private val running = AtomicBoolean()

        fun tryAcquire(): Boolean = running.compareAndSet(false, true)

        fun release() {
            running.set(false)
        }
    }
}
