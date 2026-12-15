package sp.phone.profile;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Before;
import org.junit.Test;
import sp.phone.http.bean.ProfileData;

/** Real filesystem tests; Android Context is not instantiated or mocked in Gradle sources. */
public class ProfileCacheStoreTest {
    private File temp;
    private File cacheDir;
    private static final String ORIGIN = "https://bbs.nga.cn";

    @Before public void setup() throws Exception {
        File scratch = new File(System.getProperty("java.io.tmpdir"));
        temp = Files.createTempDirectory(scratch.toPath(), "profile-cache-store-test").toFile();
        cacheDir = new File(temp, "cache");
        assertTrue(cacheDir.mkdirs());
    }

    private String key(String uid) { return ProfileCacheStore.identityKey(ORIGIN, uid, "synthetic-session-" + uid); }
    private File file(String uid) { return new File(cacheDir, "own-profiles-v1/" + key(uid) + ".bin"); }
    private ProfileData profile(String uid) {
        ProfileData data = new ProfileData();
        data.setUid(uid); data.setUserName("summary-name");
        data.setAvatarUrl("https://example.invalid/avatar.png");
        data.setMemberGroup("member"); data.setPostCount("42"); data.setRegisterDate("2001");
        data.setMoney("1234"); data.setFrame("25"); data.setSign("short-signature");
        data.setEmailAddress("private-email-must-not-persist@example.invalid");
        data.setPhoneNumber("private-phone-must-not-persist"); data.ipLoc = "private-location";
        return data;
    }
    private ProfileCacheStore.ProfileSummary summary(ProfileData data) {
        return ProfileCacheStore.ProfileSummary.fromProfileData(data, key(data.getUid()));
    }

    @Test public void roundTripSurvivesRecreationAndOnlyWhitelistedSummaryIsSerialized() throws Exception {
        assertTrue(new ProfileCacheStore(cacheDir).save(summary(profile("101"))));
        ProfileData loaded = new ProfileCacheStore(cacheDir).load("101", key("101")).toProfileData();
        assertEquals("101", loaded.getUid()); assertEquals("summary-name", loaded.getUserName());
        assertEquals("short-signature", loaded.getSign());
        assertNull(loaded.getEmailAddress()); assertNull(loaded.getPhoneNumber()); assertNull(loaded.ipLoc);
        String bytes = new String(Files.readAllBytes(file("101").toPath()), StandardCharsets.ISO_8859_1);
        for (String secret : new String[]{"private-email-must-not-persist", "private-phone-must-not-persist",
                "private-location", "synthetic-session", "cookie"}) assertFalse(bytes.contains(secret));
    }

    @Test public void accountsOriginsAndCredentialIncarnationsNeverShareAnEntry() {
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        assertTrue(store.save(summary(profile("101"))));
        ProfileData other = profile("202"); other.setUserName("other-account");
        assertTrue(store.save(summary(other)));
        assertEquals("summary-name", store.load("101", key("101")).toProfileData().getUserName());
        assertEquals("other-account", store.load("202", key("202")).toProfileData().getUserName());
        assertNull(store.load("202", key("101")));
        assertNull(store.load("101", ProfileCacheStore.identityKey("https://nga.178.com", "101", "synthetic-session-101")));
        assertNull(store.load("101", ProfileCacheStore.identityKey(ORIGIN, "101", "rotated-session")));
        assertNull(store.load("101", null)); assertNull(store.load("../202", key("202")));
        assertNull(ProfileCacheStore.ProfileSummary.fromProfileData(profile("0"), key("0")));
    }

    @Test public void damagedAndEmptyFilesAreRemovedAsMisses() throws Exception {
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        assertTrue(file("101").getParentFile().mkdirs());
        Files.write(file("101").toPath(), new byte[]{1, 2, 3, 4});
        assertNull(store.load("101", key("101"))); assertFalse(file("101").exists());
        assertTrue(file("202").createNewFile());
        assertNull(store.load("202", key("202"))); assertFalse(file("202").exists());
    }

    @Test public void clearIsSynchronousPreservesSiblingsAndRejectsAQueuedWrite() throws Exception {
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        assertTrue(store.save(summary(profile("101"))));
        File sibling = new File(cacheDir, "author-locations-v1/keep.json");
        assertTrue(sibling.getParentFile().mkdirs()); assertTrue(sibling.createNewFile());
        long before = ProfileCacheStore.captureEpoch();
        AtomicInteger cleared = new AtomicInteger(); Runnable clearer = cleared::incrementAndGet;
        ProfileCacheStore.registerMemoryClearer(clearer);
        try { ProfileCacheStore.clearAllFiles(cacheDir); }
        finally { ProfileCacheStore.unregisterMemoryClearer(clearer); }
        assertNull(store.load("101", key("101"))); assertTrue(sibling.exists());
        assertFalse(store.saveIfEpoch(summary(profile("202")), before)); assertFalse(file("202").exists());
        assertEquals(1, cleared.get());
    }

    @Test public void accountRemovalPrunesOnlyTheRemovedIdentity() {
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        assertTrue(store.save(summary(profile("101")))); assertTrue(store.save(summary(profile("202"))));
        store.retainIdentities(Collections.singleton(key("202")), ProfileCacheStore.captureEpoch());
        assertNull(store.load("101", key("101"))); assertNotNull(store.load("202", key("202")));
    }

    @Test public void symlinkedRootIsNotFollowedOnReadWriteOrClear() throws Exception {
        File outside = new File(temp, "outside"); assertTrue(outside.mkdirs());
        File keep = new File(outside, "keep"); assertTrue(keep.createNewFile());
        Files.createSymbolicLink(new File(cacheDir, "own-profiles-v1").toPath(), outside.toPath());
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        assertFalse(store.save(summary(profile("101")))); assertNull(store.load("101", key("101")));
        ProfileCacheStore.clearAllFiles(cacheDir); assertTrue(keep.exists());
    }

    @Test public void clearUnlinksDanglingCacheSymlinksWithoutTouchingTheirTargets() throws Exception {
        File root = new File(cacheDir, "own-profiles-v1"); assertTrue(root.mkdirs());
        File absent = new File(temp, "absent-outside-target");
        java.nio.file.Path link = new File(root, "dangling").toPath();
        Files.createSymbolicLink(link, absent.toPath());
        ProfileCacheStore.clearAllFiles(cacheDir);
        assertFalse(Files.exists(link, java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertFalse(root.exists()); assertFalse(absent.exists());
    }

    @Test public void structuredAccountFlagsNeverPersistTheirRawPrivatePayload() throws Exception {
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        ProfileData data = profile("101"); data.setMuted(true);
        data.setMutedTime("{\"phone\":\"private-flag-contact\",\"cookie\":\"private-flag-cookie\"}");
        assertTrue(store.save(summary(data)));
        String bytes = new String(Files.readAllBytes(file("101").toPath()), StandardCharsets.ISO_8859_1);
        assertFalse(bytes.contains("private-flag-contact")); assertFalse(bytes.contains("private-flag-cookie"));
        assertEquals("[账号标记]", store.load("101", key("101")).mutedTime);
    }

    @Test public void nullUidOnlyAndOversizedResponsesAreNotCacheEntries() {
        ProfileCacheStore store = new ProfileCacheStore(cacheDir);
        assertFalse(store.save(null));
        assertNull(ProfileCacheStore.ProfileSummary.fromProfileData(new ProfileData(), key("101")));
        ProfileData uidOnly = new ProfileData(); uidOnly.setUid("101");
        assertNull(ProfileCacheStore.ProfileSummary.fromProfileData(uidOnly, key("101")));
        ProfileData oversized = profile("101"); oversized.setSign(String.join("", Collections.nCopies(20000, "x")));
        assertNull(summary(oversized));
    }
}
