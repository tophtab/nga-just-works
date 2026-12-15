package sp.phone.profile;

import static org.junit.Assert.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Before;
import org.junit.Test;
import sp.phone.http.bean.ProfileData;

public class ProfileDataCachePersistenceTest {
    private static final String ORIGIN = "https://bbs.nga.cn";
    private File cacheDir;
    private Map<String, String> identities;
    private String key(String uid) { return ProfileCacheStore.identityKey(ORIGIN, uid, "session-" + uid); }
    private ProfileData profile(String uid) {
        ProfileData data = new ProfileData(); data.setUid(uid); data.setUserName("name-" + uid);
        data.setMoney("0"); data.setFrame("0"); data.setSign("signature-" + uid);
        data.setPhoneNumber("private-phone"); return data;
    }
    @Before public void setup() throws Exception {
        cacheDir = Files.createTempDirectory(new File(System.getProperty("java.io.tmpdir")).toPath(), "own-profile-persistence").toFile();
        identities = new HashMap<>(); identities.put("101", key("101")); identities.put("202", key("202"));
    }
    private ProfileDataCache owner(String uid) {
        ProfileDataCache cache = new ProfileDataCache(() -> 0L, 1L);
        cache.syncHeldAccounts(cacheDir, identities); cache.onAccountChanged(ORIGIN, uid, "session-" + uid);
        return cache;
    }
    private ProfileData restore(ProfileDataCache cache, String uid) throws Exception {
        AtomicReference<ProfileData> result = new AtomicReference<>(); CountDownLatch completed = new CountDownLatch(1);
        cache.restorePersistent(uid, key(uid), data -> { result.set(data); completed.countDown(); });
        assertTrue(completed.await(5, TimeUnit.SECONDS)); return result.get();
    }
    private CountDownLatch blockDisk() throws Exception {
        Field field = ProfileDataCache.class.getDeclaredField("DISK"); field.setAccessible(true);
        CountDownLatch started = new CountDownLatch(1); CountDownLatch release = new CountDownLatch(1);
        ((ExecutorService) field.get(null)).submit(() -> {
            started.countDown(); try { release.await(5, TimeUnit.SECONDS); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        });
        assertTrue(started.await(5, TimeUnit.SECONDS)); return release;
    }

    @Test public void workerStorageRestoresInARecreatedOwnerWithoutATtlOrPrivateContactData() throws Exception {
        ProfileDataCache first = owner("101");
        assertTrue(first.put(first.beginRequest("uid=101", true), profile("101")));
        ProfileDataCache.awaitDiskIdle();
        ProfileDataCache restarted = owner("101"); assertNull(restarted.get(restarted.getLogin(), "101"));
        ProfileData hit = restore(restarted, "101"); assertNotNull(hit); assertEquals("signature-101", hit.getSign());
        assertNull(hit.getPhoneNumber()); assertNotNull(restarted.get(restarted.getLogin(), "101"));
    }

    @Test public void nonSelectedButHeldAccountPersistsAndCannotUseTheSelectedAccountsSnapshot() throws Exception {
        ProfileDataCache cache = owner("101");
        assertTrue(cache.put(cache.beginOwnedRequest("uid=202", "202", key("202")), profile("202")));
        ProfileDataCache.awaitDiskIdle(); ProfileDataCache restarted = owner("101");
        assertEquals("name-202", restore(restarted, "202").getUserName());
        assertEquals("101", restarted.getLogin().getUid()); assertNull(restarted.getOwned("202", key("101")));
        assertNull(restarted.get(restarted.getLogin(), "202"));
    }

    @Test public void switchingPreservesAnAcceptedQueuedSuccessButRejectsTheLateRequest() throws Exception {
        ProfileDataCache cache = owner("101"); ProfileDataCache.awaitDiskIdle();
        ProfileDataCache.Request old = cache.beginRequest("uid=101", true);
        CountDownLatch release = blockDisk();
        try {
            assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")));
            cache.suspendSelection(); cache.onAccountChanged(ORIGIN, "202", "session-202");
            assertFalse(cache.put(old, profile("101")));
        } finally { release.countDown(); }
        ProfileDataCache.awaitDiskIdle();
        cache.suspendSelection(); cache.onAccountChanged(ORIGIN, "101", "session-101");
        assertNotNull(cache.get(cache.getLogin(), "101"));
        assertNotNull(restore(owner("101"), "101"));
    }

    @Test public void switchingBetweenAlreadyHeldAccountsDoesNotQueueAccountRemoval() throws Exception {
        ProfileDataCache cache = owner("101");
        assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")));
        ProfileDataCache.awaitDiskIdle();
        CountDownLatch release = blockDisk();
        try {
            cache.suspendSelection();
            cache.onAccountChanged(ORIGIN, "202", "session-202");
            cache.suspendSelection();
            cache.onAccountChanged(ORIGIN, "101", "session-101");
        } finally { release.countDown(); }
        ProfileDataCache.awaitDiskIdle();
        assertNotNull("Switching among accounts held by the same UserManager snapshot must preserve disk data",
                restore(owner("101"), "101"));
    }

    @Test public void clearRejectsBothAQueuedWriteAndALateReplyAndDoesNotTouchSiblings() throws Exception {
        ProfileDataCache cache = owner("101"); ProfileDataCache.awaitDiskIdle();
        ProfileDataCache.Request late = cache.beginRequest("uid=101", true); CountDownLatch release = blockDisk();
        try {
            assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")));
            ProfileCacheStore.clearAllFiles(cacheDir);
            assertNull(cache.get(cache.getLogin(), "101")); assertFalse(cache.put(late, profile("101")));
        } finally { release.countDown(); }
        ProfileDataCache.awaitDiskIdle(); assertNull(restore(cache, "101"));
        assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")));
        ProfileDataCache.awaitDiskIdle(); assertNotNull(restore(owner("101"), "101"));
    }

    @Test public void delayedDiskReadsAreDiscardedAfterSelectionChangeOrClear() throws Exception {
        for (boolean clear : new boolean[]{false, true}) {
            ProfileDataCache cache = owner("101"); assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")));
            ProfileDataCache.awaitDiskIdle(); ProfileDataCache restarted = owner("101"); ProfileDataCache.awaitDiskIdle();
            AtomicReference<ProfileData> result = new AtomicReference<>(); CountDownLatch done = new CountDownLatch(1);
            CountDownLatch release = blockDisk();
            try {
                restarted.restorePersistent("101", key("101"), data -> { result.set(data); done.countDown(); });
                if (clear) ProfileCacheStore.clearAllFiles(cacheDir);
                else { restarted.suspendSelection(); restarted.onAccountChanged(ORIGIN, "202", "session-202"); }
            } finally { release.countDown(); }
            assertTrue(done.await(5, TimeUnit.SECONDS)); assertNull(result.get());
        }
    }

    @Test public void rapidLogoutReloginWithReusedCredentialsNeverRevivesThePreLogoutFile() throws Exception {
        ProfileDataCache cache = owner("101"); assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101")));
        ProfileDataCache.awaitDiskIdle(); CountDownLatch release = blockDisk();
        try {
            cache.syncHeldAccounts(cacheDir, Collections.emptyMap()); cache.onAccountChanged(ORIGIN, null, null);
            cache.syncHeldAccounts(cacheDir, identities); cache.onAccountChanged(ORIGIN, "101", "session-101");
            assertNull(cache.get(cache.getLogin(), "101"));
        } finally { release.countDown(); }
        ProfileDataCache.awaitDiskIdle(); assertNull(restore(cache, "101"));
    }

    @Test public void removingAnUnrelatedHeldAccountCannotInvalidateTheSelectedAccountsReadOrRequest() throws Exception {
        ProfileDataCache first = owner("101"); assertTrue(first.put(first.beginRequest("uid=101", true), profile("101")));
        ProfileDataCache.awaitDiskIdle(); ProfileDataCache restarted = owner("101"); ProfileDataCache.awaitDiskIdle();
        long loginGeneration = restarted.generation(); ProfileDataCache.Request own = restarted.beginRequest("uid=101", true);
        AtomicReference<ProfileData> result = new AtomicReference<>(); CountDownLatch completed = new CountDownLatch(1);
        CountDownLatch release = blockDisk();
        try {
            restarted.restorePersistent("101", key("101"), data -> { result.set(data); completed.countDown(); });
            restarted.syncHeldAccounts(cacheDir, Collections.singletonMap("101", key("101")));
            assertEquals(loginGeneration, restarted.generation());
            assertTrue(restarted.isCurrent(own));
        } finally { release.countDown(); }
        assertTrue(completed.await(5, TimeUnit.SECONDS)); assertNotNull(result.get());
        assertTrue(restarted.put(own, profile("101"))); ProfileDataCache.awaitDiskIdle();
    }

    @Test public void refreshAndCredentialRotationRejectOlderReadAndWriteTickets() throws Exception {
        ProfileDataCache cache = owner("101"); ProfileDataCache.Request old = cache.beginRequest("uid=101", true);
        cache.invalidate(cache.getLogin()); assertFalse(cache.put(old, profile("101")));
        assertTrue(cache.put(cache.beginRequest("uid=101", true), profile("101"))); ProfileDataCache.awaitDiskIdle();
        identities.put("101", ProfileCacheStore.identityKey(ORIGIN, "101", "rotated-session"));
        cache.syncHeldAccounts(cacheDir, identities); cache.onAccountChanged(ORIGIN, "101", "rotated-session");
        assertNull(cache.getOwned("101", key("101"))); ProfileDataCache.awaitDiskIdle();
        assertNull(new ProfileCacheStore(cacheDir).load("101", key("101")));
    }
}
