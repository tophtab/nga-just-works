package gov.anzong.androidnga.util;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Real scratch files; fake owner operations are confined to the reserved fixture children. */
public class AppCacheCoordinatorTest {
    private Path temporary, cache, files, images, profiles, image, profile, draft, upload, outside;
    private final List<String> calls = new ArrayList<>();

    @Before public void setup() throws Exception {
        temporary = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")).toRealPath(), "nga-app-cache-");
        cache = Files.createDirectory(temporary.resolve("cache"));
        files = Files.createDirectory(temporary.resolve("files"));
        images = Files.createDirectory(cache.resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY));
        profiles = Files.createDirectory(cache.resolve("own-profiles-v1"));
        image = Files.write(images.resolve("a".repeat(64) + ".1"), new byte[13]);
        profile = Files.write(profiles.resolve("101.bin"), new byte[27]);
        draft = Files.writeString(files.resolve("draft.txt"), "keep draft");
        upload = Files.writeString(cache.resolve("selected-upload.jpg"), "keep active upload");
        outside = Files.writeString(temporary.resolve("outside.txt"), "keep outside");
    }

    @After public void cleanup() throws Exception {
        try (var paths = Files.walk(temporary)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) Files.deleteIfExists(path);
        }
    }

    private class Owners implements AppCacheCoordinator.Owners {
        @Override public void prepareImages() { calls.add("prepare"); }
        @Override public void clearProfiles() { calls.add("profiles"); deleteChildren(profiles); }
        @Override public void clearImages() { calls.add("images"); deleteChildren(images); }
        @Override public boolean clearAvatarUrls() { calls.add("avatars"); return true; }
    }

    private void deleteChildren(Path directory) {
        try (var paths = Files.list(directory)) {
            for (Path child : paths.toArray(Path[]::new)) Files.delete(child);
        } catch (Exception error) { throw new RuntimeException(error); }
    }

    private AppCacheCoordinator.Result clear(AppCacheCoordinator.Owners owners) {
        return AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners, () -> true, () -> true);
    }

    private void protectedFiles() throws Exception {
        assertEquals("keep draft", Files.readString(draft));
        assertEquals("keep active upload", Files.readString(upload));
        assertEquals("keep outside", Files.readString(outside));
    }

    @Test public void invokesBothOwnersAndVerifiesFilesRemovedBeforeSuccess() throws Exception {
        assertEquals(40L, AutoClearCachePolicy.safeAppCacheBytes(cache.toFile(), files.toFile()));
        assertEquals(AppCacheCoordinator.Result.CLEARED, clear(new Owners()));
        assertEquals(List.of("prepare", "profiles", "images", "avatars"), calls);
        assertFalse(Files.exists(image));
        assertFalse(Files.exists(profile));
        protectedFiles();
    }

    @Test public void fakeNoOpProfileClearCannotBeReportedSuccessful() throws Exception {
        assertEquals(AppCacheCoordinator.Result.FAILED, clear(new Owners() {
            @Override public void clearProfiles() { calls.add("profiles-no-op"); }
        }));
        assertTrue(Files.exists(profile));
        protectedFiles();
    }

    @Test public void fakeNoOpImageClearCannotBeReportedSuccessful() {
        assertEquals(AppCacheCoordinator.Result.FAILED, clear(new Owners() {
            @Override public void clearImages() { calls.add("images-no-op"); }
        }));
        assertTrue(Files.exists(image));
    }

    @Test public void avatarOwnerFailureCannotBeReportedSuccessfulAfterClearingOtherCaches() throws Exception {
        assertEquals(AppCacheCoordinator.Result.FAILED, clear(new Owners() {
            @Override public boolean clearAvatarUrls() { calls.add("avatars-failed"); return false; }
        }));
        assertFalse(Files.exists(image));
        assertFalse(Files.exists(profile));
        assertEquals("avatars-failed", calls.get(calls.size() - 1));
        protectedFiles();
    }

    @Test public void zeroLengthCacheFilesStillHaveToBeRemoved() throws Exception {
        Files.write(image, new byte[0]); Files.write(profile, new byte[0]);
        assertEquals(AppCacheCoordinator.Result.FAILED, clear(new Owners() {
            @Override public void clearProfiles() { }
            @Override public void clearImages() { }
        }));
    }

    @Test public void ownerFailureIsNotSuccessAndNeverBroadensScope() throws Exception {
        assertEquals(AppCacheCoordinator.Result.FAILED, clear(new Owners() {
            @Override public void clearImages() { throw new IllegalStateException("fake disk failure"); }
        }));
        assertTrue(Files.exists(image));
        assertFalse(calls.contains("avatars"));
        protectedFiles();
    }

    @Test public void initialSymlinkCancelsBeforeOwnerInitialization() throws Exception {
        Files.createSymbolicLink(profiles.resolve("102.bin"), outside);
        assertEquals(AppCacheCoordinator.Result.UNSAFE, clear(new Owners()));
        assertTrue(calls.isEmpty());
        assertTrue(Files.exists(image));
        protectedFiles();
    }

    @Test public void symlinkAppearingDuringInitializationCancelsBeforeDeletion() throws Exception {
        assertEquals(AppCacheCoordinator.Result.UNSAFE, clear(new Owners() {
            @Override public void prepareImages() {
                super.prepareImages();
                try { Files.createSymbolicLink(images.resolve("b".repeat(64) + ".0"), outside); }
                catch (Exception error) { throw new RuntimeException(error); }
            }
        }));
        assertEquals(List.of("prepare"), calls);
        assertTrue(Files.exists(profile));
        protectedFiles();
    }

    @Test public void symlinkAppearingAfterProfileClearStopsImageOwner() throws Exception {
        assertEquals(AppCacheCoordinator.Result.UNSAFE, clear(new Owners() {
            @Override public void clearProfiles() {
                super.clearProfiles();
                try { Files.createSymbolicLink(images.resolve("b".repeat(64) + ".1"), outside); }
                catch (Exception error) { throw new RuntimeException(error); }
            }
        }));
        assertFalse(calls.contains("images"));
        protectedFiles();
    }

    @Test public void unknownNestedProfileOrUnexpectedFilesFailClosed() throws Exception {
        Files.createDirectory(profiles.resolve("nested"));
        assertEquals(AppCacheCoordinator.Result.UNSAFE, clear(new Owners()));
        assertTrue(calls.isEmpty());
    }

    @Test public void transientProfileBytesCountButAreRemovedOnlyByLockedOwner() throws Exception {
        Path active = Files.write(profiles.resolve("102.tmp-1"), new byte[80]);
        assertEquals(120L, AutoClearCachePolicy.safeAppCacheBytes(cache.toFile(), files.toFile()));
        assertEquals(AppCacheCoordinator.Result.CLEARED, clear(new Owners() {
            @Override public void clearProfiles() {
                assertTrue("coordinator must not directly delete active temp", Files.exists(active));
                super.clearProfiles();
            }
        }));
        assertFalse(Files.exists(active));
        protectedFiles();
    }

    @Test public void disabledDuringInitializationDoesNotClearAnyOwner() throws Exception {
        assertEquals(AppCacheCoordinator.Result.CANCELLED,
                AppCacheCoordinator.clear(cache.toFile(), files.toFile(), new Owners(), () -> false, () -> true));
        assertEquals(List.of("prepare"), calls);
        assertTrue(Files.exists(profile));
        assertTrue(Files.exists(image));
        protectedFiles();
    }

    @Test public void disabledAfterProfileClearStopsRemainingDeletion() {
        assertEquals(AppCacheCoordinator.Result.CANCELLED,
                AppCacheCoordinator.clear(cache.toFile(), files.toFile(), new Owners(), () -> true, () -> false));
        assertEquals(List.of("prepare", "profiles"), calls);
        assertTrue(Files.exists(image));
    }

    @Test public void validatedEmptyCoilJournalIsMetadataNotFailedDeletion() throws Exception {
        assertEquals(AppCacheCoordinator.Result.CLEARED, clear(new Owners() {
            @Override public void clearImages() {
                super.clearImages();
                try { Files.writeString(images.resolve("journal"), "libcore.io.DiskLruCache\n1\n1\n2\n\n"); }
                catch (Exception error) { throw new RuntimeException(error); }
            }
        }));
    }

    @Test public void unremovedLegacyImageCacheRemnantPreventsSuccessUntilReclaimed() throws Exception {
        Path legacy = Files.createDirectory(cache.resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY));
        Files.write(legacy.resolve("c".repeat(64) + ".0"), new byte[19]);
        assertEquals(59L, AutoClearCachePolicy.safeAppCacheBytes(cache.toFile(), files.toFile()));
        assertEquals(AppCacheCoordinator.Result.FAILED, clear(new Owners()));
        assertEquals(AppCacheCoordinator.Result.CLEARED, clear(new Owners() {
            @Override public void clearImages() {
                super.clearImages();
                AutoClearCachePolicy.clearLegacyImageCache(cache.toFile(), files.toFile());
            }
        }));
        assertFalse(Files.exists(legacy));
        protectedFiles();
    }
}
