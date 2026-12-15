package gov.anzong.androidnga.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/** Pure policy and filesystem boundary for the app's redownloadable Glide image cache. */
public final class AutoClearCachePolicy {
    public static final String PREFERENCE_KEY = "auto_clear_cache_mb";
    public static final String GLIDE_CACHE_DIRECTORY = "image_manager_disk_cache";
    public static final long COOLDOWN_MILLIS = 15L * 60L * 1000L;
    private static final long MIB = 1024L * 1024L;
    private static final String OWN_PROFILE_CACHE_DIRECTORY = "own-profiles-v1";
    private static final Pattern PROFILE_FILE = Pattern.compile("([0-9a-f]{64}|[1-9][0-9]{0,9})\\.bin");
    private static final Pattern PROFILE_TEMP_FILE = Pattern.compile("([0-9a-f]{64}|[1-9][0-9]{0,9})\\.tmp-[0-9]+");
    private static final Pattern IMAGE_FILE = Pattern.compile("[0-9a-f]{64}\\.0(?:\\.tmp)?");
    private static final Pattern JOURNAL_OPERATION = Pattern.compile(
            "(?:CLEAN [0-9a-f]{64} [0-9]+|(?:DIRTY|REMOVE|READ) [0-9a-f]{64})");
    private static final long MAX_JOURNAL_BYTES = 8L * MIB;

    private AutoClearCachePolicy() { }

    /** Only the contract's exact string values enable cleanup; missing/unknown values are off. */
    public static long thresholdBytes(String value) {
        if ("50".equals(value)) return 50L * MIB;
        if ("100".equals(value)) return 100L * MIB;
        if ("200".equals(value)) return 200L * MIB;
        return 0L;
    }

    public static boolean shouldClear(String value, long cacheBytes) {
        long threshold = thresholdBytes(value);
        return threshold > 0L && cacheBytes >= threshold;
    }

    /**
     * Scans only the exact, flat Glide cache directory directly below the app cache root.
     * Returns -1 on any unsafe, unreadable, symlinked, nested, or unexpected entry so callers
     * fail closed. The files directory is explicitly disjoint from the deletion target.
     */
    public static long safeCacheBytes(File cacheDirectory, File cacheRoot, File filesDirectory) {
        if (cacheDirectory == null || cacheRoot == null || filesDirectory == null) return -1L;
        try {
            Path rootPath = cacheRoot.toPath().toAbsolutePath().normalize();
            Path cachePath = cacheDirectory.toPath().toAbsolutePath().normalize();
            Path filesPath = filesDirectory.toPath().toAbsolutePath().normalize();
            if (!cachePath.equals(rootPath.resolve(GLIDE_CACHE_DIRECTORY))) return -1L;
            if (Files.isSymbolicLink(rootPath) || Files.isSymbolicLink(cachePath)
                    || Files.isSymbolicLink(filesPath)) return -1L;
            if (!Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isDirectory(cachePath, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isDirectory(filesPath, LinkOption.NOFOLLOW_LINKS)) return -1L;

            Path canonicalRoot = cacheRoot.getCanonicalFile().toPath();
            Path canonicalCache = cacheDirectory.getCanonicalFile().toPath();
            Path canonicalFiles = filesDirectory.getCanonicalFile().toPath();
            Path expectedCache = canonicalRoot.resolve(GLIDE_CACHE_DIRECTORY);
            if (!canonicalCache.equals(expectedCache)) return -1L;
            if (canonicalCache.startsWith(canonicalFiles) || canonicalFiles.startsWith(canonicalCache)) return -1L;

            File[] entries = cacheDirectory.listFiles();
            if (entries == null) return -1L;
            long bytes = 0L;
            for (File entry : entries) {
                Path path = entry.toPath().toAbsolutePath().normalize();
                if (!cachePath.equals(path.getParent()) || Files.isSymbolicLink(path)
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return -1L;
                Path canonicalEntry = entry.getCanonicalFile().toPath();
                if (!canonicalCache.equals(canonicalEntry.getParent())) return -1L;
                long size = Files.size(path);
                String name = entry.getName();
                if ("journal".equals(name) || "journal.bkp".equals(name)) {
                    // Glide may open a journal before clearing. Never allow it to reconstruct
                    // a ../ path from a corrupt key, even though the journal file itself is safe.
                    if (!safeJournal(path, size)) return -1L;
                } else if (!"journal.tmp".equals(name) && !IMAGE_FILE.matcher(name).matches()) {
                    return -1L;
                }
                if (size < 0L || Long.MAX_VALUE - bytes < size) return -1L;
                bytes += size;
            }
            // A directory swapped during the scan is not an eligible deletion target.
            if (Files.isSymbolicLink(cachePath) || Files.isSymbolicLink(rootPath)
                    || !canonicalCache.equals(cacheDirectory.getCanonicalFile().toPath())
                    || !canonicalRoot.equals(cacheRoot.getCanonicalFile().toPath())) return -1L;
            return bytes;
        } catch (IOException | SecurityException | UnsupportedOperationException e) {
            return -1L;
        }
    }

    /**
     * Counts only app-owned, rebuildable image/profile cache files. Unknown cache-root siblings
     * are deliberately untouched and excluded; unsafe entries inside an owned subtree fail closed.
     */
    public static long safeAppCacheBytes(File cacheRoot, File filesDirectory) {
        if (cacheRoot == null || filesDirectory == null) return -1L;
        try {
            Path rootPath = cacheRoot.toPath().toAbsolutePath().normalize();
            Path filesPath = filesDirectory.toPath().toAbsolutePath().normalize();
            if (Files.isSymbolicLink(rootPath) || Files.isSymbolicLink(filesPath)
                    || !Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isDirectory(filesPath, LinkOption.NOFOLLOW_LINKS)) return -1L;
            Path canonicalRoot = cacheRoot.getCanonicalFile().toPath();
            Path canonicalFiles = filesDirectory.getCanonicalFile().toPath();
            // Framework cache/files roots may have a stable canonical ancestor alias. Preserve
            // the existing Glide contract: reject a linked root itself, compare canonical roots
            // for separation, and require every owned child to stay exactly under that root.
            if (canonicalRoot.startsWith(canonicalFiles) || canonicalFiles.startsWith(canonicalRoot)) return -1L;

            File glideCache = new File(cacheRoot, GLIDE_CACHE_DIRECTORY);
            long glideBytes;
            Path glidePath = glideCache.toPath().toAbsolutePath().normalize();
            if (!rootPath.resolve(GLIDE_CACHE_DIRECTORY).equals(glidePath) || Files.isSymbolicLink(glidePath)) return -1L;
            if (!Files.exists(glidePath, LinkOption.NOFOLLOW_LINKS)) {
                glideBytes = 0L;
            } else {
                glideBytes = safeCacheBytes(glideCache, cacheRoot, filesDirectory);
                if (glideBytes < 0L) return -1L;
            }

            File profileCache = new File(cacheRoot, OWN_PROFILE_CACHE_DIRECTORY);
            Path profilePath = profileCache.toPath().toAbsolutePath().normalize();
            if (!rootPath.resolve(OWN_PROFILE_CACHE_DIRECTORY).equals(profilePath)
                    || Files.isSymbolicLink(profilePath)) return -1L;
            long profileBytes = 0L;
            if (Files.exists(profilePath, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isDirectory(profilePath, LinkOption.NOFOLLOW_LINKS)
                        || !canonicalRoot.resolve(OWN_PROFILE_CACHE_DIRECTORY)
                        .equals(profileCache.getCanonicalFile().toPath())) return -1L;
                File[] entries = profileCache.listFiles();
                if (entries == null) return -1L;
                Path canonicalProfile = canonicalRoot.resolve(OWN_PROFILE_CACHE_DIRECTORY);
                for (File entry : entries) {
                    Path path = entry.toPath().toAbsolutePath().normalize();
                    if (!profilePath.equals(path.getParent()) || Files.isSymbolicLink(path)
                            || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                            || !canonicalProfile.equals(entry.getCanonicalFile().toPath().getParent())) return -1L;
                    String name = entry.getName();
                    if (PROFILE_FILE.matcher(name).matches()) {
                        String key = name.substring(0, name.length() - 4);
                        if (!validProfileFileKey(key)) return -1L;
                        long size = Files.size(path);
                        if (size < 0L || Long.MAX_VALUE - profileBytes < size) return -1L;
                        profileBytes += size;
                    } else if (PROFILE_TEMP_FILE.matcher(name).matches()) {
                        String key = name.substring(0, name.indexOf(".tmp-"));
                        if (!validProfileFileKey(key)) return -1L;
                        // The owning ProfileCacheStore serializes deletion against writes. Count
                        // transient bytes toward the limit too, but never delete them directly.
                        long size = Files.size(path);
                        if (size < 0L || Long.MAX_VALUE - profileBytes < size) return -1L;
                        profileBytes += size;
                    } else {
                        return -1L;
                    }
                }
                if (Files.isSymbolicLink(profilePath)
                        || !canonicalProfile.equals(profileCache.getCanonicalFile().toPath())) return -1L;
            }
            if (Files.isSymbolicLink(rootPath) || Files.isSymbolicLink(filesPath)
                    || !canonicalRoot.equals(cacheRoot.getCanonicalFile().toPath())
                    || !canonicalFiles.equals(filesDirectory.getCanonicalFile().toPath())) return -1L;
            if (Long.MAX_VALUE - glideBytes < profileBytes) return -1L;
            return glideBytes + profileBytes;
        } catch (IOException | SecurityException | UnsupportedOperationException e) {
            return -1L;
        }
    }

    /** Verify owner effects, not just byte totals: even a zero-byte payload must be removed. */
    public static boolean areOwnedCachesCleared(File cacheRoot, File filesDirectory) {
        if (safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return false;
        try {
            File images = new File(cacheRoot, GLIDE_CACHE_DIRECTORY);
            File profiles = new File(cacheRoot, OWN_PROFILE_CACHE_DIRECTORY);
            if (Files.exists(images.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                File[] entries = images.listFiles();
                if (entries == null) return false;
                for (File entry : entries) {
                    if (IMAGE_FILE.matcher(entry.getName()).matches()) return false;
                }
            }
            if (Files.exists(profiles.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                File[] entries = profiles.listFiles();
                if (entries == null || entries.length != 0) return false;
            }
            // Recheck the same allowlisted boundary after inspecting remnants.
            return safeAppCacheBytes(cacheRoot, filesDirectory) >= 0L;
        } catch (SecurityException | UnsupportedOperationException ignored) {
            return false;
        }
    }

    private static boolean validProfileFileKey(String key) {
        // Current records are origin/login-identity digests; keep old UID-named records clearable
        // during migration as well. Neither spelling is transformed or used to reach another path.
        if (key == null) return false;
        if (key.matches("[0-9a-f]{64}")) return true;
        if (!key.matches("[1-9][0-9]{0,9}")) return false;
        try { return Integer.parseInt(key) > 0; }
        catch (NumberFormatException ignored) { return false; }
    }

    private static boolean safeJournal(Path path, long bytes) throws IOException {
        if (bytes < 0L || bytes > MAX_JOURNAL_BYTES) return false;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS), StandardCharsets.US_ASCII))) {
            if (!"libcore.io.DiskLruCache".equals(reader.readLine())
                    || !"1".equals(reader.readLine())
                    || !"1".equals(reader.readLine())
                    || !"1".equals(reader.readLine())
                    || !"".equals(reader.readLine())) return false;
            String line;
            while ((line = reader.readLine()) != null) {
                if (!JOURNAL_OPERATION.matcher(line).matches()) return false;
            }
            return true;
        }
    }

    /** A wall-clock rollback or invalid clock must not bypass the persisted cooldown. */
    public static boolean isAttemptDue(long nowMillis, long lastAttemptMillis) {
        if (nowMillis <= 0L || lastAttemptMillis < 0L || nowMillis < lastAttemptMillis) return false;
        return lastAttemptMillis == 0L || nowMillis - lastAttemptMillis >= COOLDOWN_MILLIS;
    }

    /** Process-wide single-flight gate; release in a finally block after every scheduled run. */
    public static final class RunGate {
        private final AtomicBoolean running = new AtomicBoolean();

        public boolean tryAcquire() {
            return running.compareAndSet(false, true);
        }

        public void release() {
            running.set(false);
        }
    }
}
