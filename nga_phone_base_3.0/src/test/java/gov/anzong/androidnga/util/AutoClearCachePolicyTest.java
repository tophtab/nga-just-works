package gov.anzong.androidnga.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Exercises the cleanup policy against real temporary files, without touching user data. */
public class AutoClearCachePolicyTest {
    private static final long MIB = 1024L * 1024L;
    private static final String FIRST_KEY = "a".repeat(64);
    private static final String SECOND_KEY = "b".repeat(64);
    private Path temporary;
    private Path cacheParent;
    private Path cache;
    private Path protectedFiles;

    @Before public void createFixture() throws Exception {
        Path scratch = Paths.get(System.getProperty("java.io.tmpdir")).toRealPath();
        Files.createDirectories(scratch);
        temporary = Files.createTempDirectory(scratch, "fixture-");
        cacheParent = Files.createDirectory(temporary.resolve("cache"));
        protectedFiles = Files.createDirectory(temporary.resolve("files"));
        cache = Files.createDirectory(cacheParent.resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY));
    }

    @After public void removeFixture() throws Exception {
        if (temporary == null) return;
        try (java.util.stream.Stream<Path> paths = Files.walk(temporary)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) {
                Files.deleteIfExists(path);
            }
        }
    }

    @Test public void acceptsOnlyTheThreeStringPreferenceValues() {
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes(null));
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes("0"));
        assertEquals(50L * MIB, AutoClearCachePolicy.thresholdBytes("50"));
        assertEquals(100L * MIB, AutoClearCachePolicy.thresholdBytes("100"));
        assertEquals(200L * MIB, AutoClearCachePolicy.thresholdBytes("200"));
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes("050"));
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes("false"));
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes("2000"));
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes("500"));
        assertEquals(0L, AutoClearCachePolicy.thresholdBytes(""));
    }

    @Test public void checksFiftyAndOneHundredMiBBoundariesUsingRealFiles() throws Exception {
        Path entry = Files.createFile(cache.resolve(FIRST_KEY + ".0"));
        try (RandomAccessFile file = new RandomAccessFile(entry.toFile(), "rw")) {
            file.setLength(50L * MIB - 1L);
        }
        assertEquals(50L * MIB - 1L, safeSize());
        assertFalse(AutoClearCachePolicy.shouldClear("50", safeSize()));
        assertTrue(Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS));

        try (RandomAccessFile file = new RandomAccessFile(entry.toFile(), "rw")) {
            file.setLength(50L * MIB);
        }
        assertTrue(AutoClearCachePolicy.shouldClear("50", safeSize()));
        assertFalse(AutoClearCachePolicy.shouldClear("100", safeSize()));

        try (RandomAccessFile file = new RandomAccessFile(entry.toFile(), "rw")) {
            file.setLength(100L * MIB - 1L);
        }
        assertFalse(AutoClearCachePolicy.shouldClear("100", safeSize()));
        try (RandomAccessFile file = new RandomAccessFile(entry.toFile(), "rw")) {
            file.setLength(100L * MIB);
        }
        assertTrue(AutoClearCachePolicy.shouldClear("100", safeSize()));
        try (RandomAccessFile file = new RandomAccessFile(entry.toFile(), "rw")) {
            file.setLength(100L * MIB + 1L);
        }
        assertTrue(AutoClearCachePolicy.shouldClear("100", safeSize()));
        assertFalse(AutoClearCachePolicy.shouldClear("0", safeSize()));
        assertFalse(AutoClearCachePolicy.shouldClear("invalid", safeSize()));
    }

    @Test public void appCacheTotalsCoilAndOwnProfileFilesButExcludesProtectedAppFiles() throws Exception {
        Path first = Files.write(cache.resolve(FIRST_KEY + ".0"), new byte[12]);
        Path second = Files.write(cache.resolve(SECOND_KEY + ".1"), new byte[20]);
        Path third = Files.write(cache.resolve(SECOND_KEY + ".1.tmp"), new byte[10]);
        Path ownProfiles = Files.createDirectory(cacheParent.resolve("own-profiles-v1"));
        Path profile = Files.write(ownProfiles.resolve("101.bin"), new byte[40]);
        Path avatar = Files.write(ownProfiles.resolve("102.bin"), new byte[50]);
        Path profileTemp = Files.write(ownProfiles.resolve("103.tmp-1"), new byte[60]);
        Path draft = Files.write(protectedFiles.resolve("draft.txt"), new byte[41]);
        assertEquals(192L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
        assertTrue(Files.exists(first));
        assertTrue(Files.exists(second));
        assertTrue(Files.exists(third));
        assertTrue(Files.exists(profile));
        assertTrue(Files.exists(avatar));
        assertTrue(Files.exists(profileTemp));
        assertTrue(Files.exists(draft));
    }

    @Test public void rejectsUnsafeOwnProfileCacheEntriesWithoutTraversingSymlinks() throws Exception {
        Path outside = Files.createDirectory(temporary.resolve("outside-profiles"));
        Path keep = Files.write(outside.resolve("keep.bin"), new byte[70]);
        Path ownProfiles = Files.createDirectory(cacheParent.resolve("own-profiles-v1"));
        Files.createSymbolicLink(ownProfiles.resolve("linked.bin"), keep);
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
        assertTrue(Files.exists(keep));
        Files.delete(ownProfiles.resolve("linked.bin"));
        Files.createDirectory(ownProfiles.resolve("nested"));
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
    }

    @Test public void identityBoundProfileRecordsAndActiveTempsCountTowardTheSameTotal() throws Exception {
        Path profiles = Files.createDirectory(cacheParent.resolve("own-profiles-v1"));
        Files.write(profiles.resolve("c".repeat(64) + ".bin"), new byte[40]);
        Files.write(profiles.resolve("d".repeat(64) + ".bin"), new byte[50]);
        Files.write(profiles.resolve("c".repeat(64) + ".tmp-1"), new byte[60]);
        assertEquals(150L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
    }

    @Test public void allEnabledLimitsUseInclusiveMiBBoundariesAndUnknownValuesRemainOff() {
        for (String setting : new String[] {"50", "100", "200"}) {
            long limit = Long.parseLong(setting) * MIB;
            assertFalse(AutoClearCachePolicy.shouldClear(setting, limit - 1L));
            assertTrue(AutoClearCachePolicy.shouldClear(setting, limit));
            assertTrue(AutoClearCachePolicy.shouldClear(setting, limit + 1L));
        }
        for (String setting : new String[] {"0", " 200", "200 ", "0200", "200.0", "-200", "500"}) {
            assertFalse(AutoClearCachePolicy.shouldClear(setting, Long.MAX_VALUE));
        }
    }

    @Test public void trustedFrameworkRootAliasKeepsCanonicalImageCacheBoundary() throws Exception {
        Files.write(cache.resolve(FIRST_KEY + ".1"), new byte[12]);
        Path alias = temporary.resolve("framework-root-alias");
        Files.createSymbolicLink(alias, temporary);
        assertEquals(12L, AutoClearCachePolicy.safeCacheBytes(alias.resolve("cache/" + AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY).toFile(),
                alias.resolve("cache").toFile(), alias.resolve("files").toFile()));
        assertEquals(12L, AutoClearCachePolicy.safeAppCacheBytes(alias.resolve("cache").toFile(),
                alias.resolve("files").toFile()));
    }

    @Test public void missingImageCacheStillCountsOwnProfilesAndRejectsAReplacedCacheRoot() throws Exception {
        Files.delete(cache);
        Path profiles = Files.createDirectory(cacheParent.resolve("own-profiles-v1"));
        Files.write(profiles.resolve("101.bin"), new byte[42]);
        assertEquals(42L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
        Path alias = temporary.resolve("cache-alias");
        Files.createSymbolicLink(alias, cacheParent);
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(alias.toFile(), protectedFiles.toFile()));
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), profiles.toFile()));
    }

    @Test public void unknownCacheRootSiblingsIncludingActiveUploadsAreExcludedAndUntouched() throws Exception {
        Files.write(cache.resolve(FIRST_KEY + ".1"), new byte[12]);
        Path draft = Files.writeString(cacheParent.resolve("draft.txt"), "keep draft");
        Path offline = Files.writeString(cacheParent.resolve("offline-post.json"), "keep offline");
        Path upload = Files.writeString(cacheParent.resolve("upload.tmp"), "keep active upload");
        Path userDownloads = Files.createDirectory(temporary.resolve("downloads"));
        Path outside = Files.writeString(userDownloads.resolve("saved.jpg"), "keep downloaded file");
        Files.createSymbolicLink(cacheParent.resolve("unknown-cache-link"), userDownloads);
        assertEquals(12L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
        assertEquals("keep draft", Files.readString(draft));
        assertEquals("keep offline", Files.readString(offline));
        assertEquals("keep active upload", Files.readString(upload));
        assertEquals("keep downloaded file", Files.readString(outside));
    }

    @Test public void countsOnlyFlatCacheFilesAndNeverDeletesProtectedSiblings() throws Exception {
        Path first = Files.write(cache.resolve(FIRST_KEY + ".0"), new byte[12]);
        Path second = Files.write(cache.resolve(SECOND_KEY + ".1.tmp"), new byte[30]);
        Path draft = Files.write(protectedFiles.resolve("draft.txt"), new byte[41]);
        assertEquals(42L, AutoClearCachePolicy.safeCacheBytes(cache.toFile(), cacheParent.toFile(), protectedFiles.toFile()));
        assertTrue(Files.exists(first));
        assertTrue(Files.exists(second));
        assertTrue(Files.exists(draft));
        assertEquals(41L, Files.size(draft));
    }

    @Test public void rejectsSymlinksNestedDirectoriesAndPathsOutsideExpectedImageCache() throws Exception {
        Path external = Files.createDirectory(temporary.resolve("outside"));
        Files.write(external.resolve("keep"), new byte[77]);
        Path linkRoot = cacheParent.resolve("linked-cache");
        Files.createSymbolicLink(linkRoot, external);
        assertEquals(-1L, AutoClearCachePolicy.safeCacheBytes(linkRoot.toFile(), cacheParent.toFile(), protectedFiles.toFile()));
        assertTrue(Files.exists(external.resolve("keep")));

        Files.createSymbolicLink(cache.resolve(FIRST_KEY + ".1"), external.resolve("keep"));
        assertEquals(-1L, safeSize());
        Files.delete(cache.resolve(FIRST_KEY + ".1"));
        Files.createDirectory(cache.resolve("nested-directory"));
        assertEquals(-1L, safeSize());
        assertEquals(-1L, AutoClearCachePolicy.safeCacheBytes(external.toFile(), cacheParent.toFile(), protectedFiles.toFile()));
        assertEquals(-1L, AutoClearCachePolicy.safeCacheBytes(cache.toFile(), cacheParent.toFile(), cache.toFile()));
        assertEquals(77L, Files.size(external.resolve("keep")));
    }

    @Test public void rejectsUnknownFilesAndUnsafeJournalKeys() throws Exception {
        Path unexpected = Files.write(cache.resolve("draft.txt"), new byte[19]);
        assertEquals(-1L, safeSize());
        assertEquals(19L, Files.size(unexpected));
        Files.delete(unexpected);
        String header = "libcore.io.DiskLruCache\n1\n1\n2\n\n";
        Files.writeString(cache.resolve("journal"), header + "CLEAN ../../files/account 16 42\n");
        assertEquals(-1L, safeSize());
        Files.writeString(cache.resolve("journal"), "libcore.io.DiskLruCache\n1\n1\n1\n\nCLEAN " + FIRST_KEY + " 42\n");
        assertEquals(-1L, safeSize());
        Files.writeString(cache.resolve("journal"), header + "CLEAN " + FIRST_KEY + " 16 42\n");
        assertEquals(Files.size(cache.resolve("journal")), safeSize());
    }

    @Test public void countsAndSafelyReclaimsLegacyImageCacheDirectory() throws Exception {
        Path legacy = Files.createDirectory(cacheParent.resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY));
        Path legacyEntry = Files.write(legacy.resolve(FIRST_KEY + ".0"), new byte[25]);
        Path legacyJournal = Files.writeString(legacy.resolve("journal"),
                "libcore.io.DiskLruCache\n1\n1\n1\n\nCLEAN " + FIRST_KEY + " 25\n");
        Path currentEntry = Files.write(cache.resolve(SECOND_KEY + ".1"), new byte[15]);
        long expected = 25L + Files.size(legacyJournal) + 15L;
        assertEquals(expected, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
        assertFalse(AutoClearCachePolicy.areOwnedCachesCleared(cacheParent.toFile(), protectedFiles.toFile()));

        AutoClearCachePolicy.clearLegacyImageCache(cacheParent.toFile(), protectedFiles.toFile());
        assertFalse(Files.exists(legacyEntry));
        assertFalse(Files.exists(legacy));
        assertTrue(Files.exists(currentEntry));
        assertEquals(15L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));

        // Unsafe legacy cache fails closed and is never modified.
        Path unsafeLegacy = Files.createDirectory(cacheParent.resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY));
        Path outside = Files.writeString(temporary.resolve("outside-legacy.txt"), "keep outside");
        Files.createSymbolicLink(unsafeLegacy.resolve(FIRST_KEY + ".0"), outside);
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), protectedFiles.toFile()));
        AutoClearCachePolicy.clearLegacyImageCache(cacheParent.toFile(), protectedFiles.toFile());
        assertEquals("keep outside", Files.readString(outside));
        assertTrue(Files.exists(unsafeLegacy));
    }

    @Test public void rejectsAnExactNamedCacheRootSymlinkAndMissingDirectories() throws Exception {
        Files.delete(cache);
        assertEquals(-1L, safeSize());
        Path outside = Files.createDirectory(temporary.resolve("outside-cache"));
        Path keep = Files.write(outside.resolve(FIRST_KEY + ".0"), new byte[13]);
        Files.createSymbolicLink(cache, outside);
        assertEquals(-1L, safeSize());
        assertEquals(13L, Files.size(keep));
    }

    @Test public void enforcesCooldownAndAllowsFirstOrExpiredAttempt() {
        long day = AutoClearCachePolicy.COOLDOWN_MILLIS;
        assertTrue(AutoClearCachePolicy.isAttemptDue(10_000L, 0L));
        assertFalse(AutoClearCachePolicy.isAttemptDue(10_000L, 10_000L));
        assertFalse(AutoClearCachePolicy.isAttemptDue(10_000L + day - 1L, 10_000L));
        assertTrue(AutoClearCachePolicy.isAttemptDue(10_000L + day, 10_000L));
        assertFalse(AutoClearCachePolicy.isAttemptDue(9_999L, 10_000L));
        assertFalse(AutoClearCachePolicy.isAttemptDue(-1L, 0L));
    }

    @Test public void runGateAllowsOnlyOneConcurrentCleanup() throws Exception {
        AutoClearCachePolicy.RunGate gate = new AutoClearCachePolicy.RunGate();
        assertTrue(gate.tryAcquire());
        assertFalse(gate.tryAcquire());
        gate.release();
        assertTrue(gate.tryAcquire());
        gate.release();

        int workers = 12;
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(workers);
        AtomicInteger winners = new AtomicInteger();
        for (int i = 0; i < workers; i++) {
            new Thread(() -> {
                ready.countDown();
                try {
                    start.await();
                    if (gate.tryAcquire()) {
                        winners.incrementAndGet();

                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals(1, winners.get());
        gate.release();
    }

    private long safeSize() {
        return AutoClearCachePolicy.safeCacheBytes(cache.toFile(), cacheParent.toFile(), protectedFiles.toFile());
    }
}
