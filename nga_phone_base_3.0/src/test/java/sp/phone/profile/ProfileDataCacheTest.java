package sp.phone.profile;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Before;
import org.junit.Test;
import sp.phone.http.bean.AdminForumsData;
import sp.phone.http.bean.ProfileData;
import sp.phone.http.bean.ReputationData;

/** Real cache/DTO semantics. No Android, HTTP, credentials, disk persistence or Gradle. */
public class ProfileDataCacheTest {
    private final AtomicLong now = new AtomicLong(1_000L);
    private ProfileDataCache cache;
    private ProfileDataCache.Login login;

    @Before public void setup() {
        cache = new ProfileDataCache(now::get, 300_000L);
        login = cache.onAccountChanged("https://bbs.nga.cn/", "101");
    }

    private ProfileData data(String uid) {
        ProfileData data = new ProfileData();
        data.setUid(uid);
        data.setUserName("cache-test-user");
        data.setSign("old-signature");
        data.setAvatarUrl("https://example.invalid/avatar-a.png");
        data.setMoney("12345");
        data.setFrame("25");
        data.setEmailAddress("test-contact@example.invalid");
        data.setPhoneNumber("synthetic-contact-value");
        data.setMemberGroup("group");
        data.setPostCount("17");
        data.setRegisterDate("2001-01-01");
        data.setMuted(true);
        data.setMutedTime("test-muted-time");
        data.setNuked(false);
        data.ipLoc = "test-location";
        data.setAdminForums(new ArrayList<>(Arrays.asList(new AdminForumsData("414", "test-board"))));
        data.setReputationEntryList(new ArrayList<>(Arrays.asList(new ReputationData("test-reputation", "12"))));
        return data;
    }

    private ProfileDataCache.Request ownRequest() {
        return cache.beginRequest("uid=101", true);
    }

    private void populate() {
        assertTrue(cache.put(ownRequest(), data("101")));
    }

    @Test public void freshSelfSnapshotHitsWithoutAnotherRequest() {
        populate();
        int requests = 1;
        for (int recreation = 0; recreation < 5; recreation++) {
            if (cache.get(cache.getLogin(), "101") == null) requests++;
        }
        assertEquals("Five recreated owners must not fetch a fresh self profile again", 1, requests);
    }

    @Test public void successDoesNotExpireAtTheOldTtlBoundary() {
        populate();
        now.addAndGet(299_999L);
        assertNotNull(cache.get(login, "101"));
        now.incrementAndGet();
        assertNotNull(cache.get(login, "101"));
    }

    @Test public void slowSuccessStillDoesNotExpireAtTheOldTtl() {
        ProfileDataCache.Request request = ownRequest();
        now.addAndGet(299_000L);
        assertTrue(cache.put(request, data("101")));
        now.addAndGet(299_999L);
        assertNotNull(cache.get(login, "101"));
        now.incrementAndGet();
        assertNotNull(cache.get(login, "101"));
    }

    @Test public void processMonotonicClockCannotExpireAReusableSummary() {
        populate();
        now.decrementAndGet();
        assertNotNull(cache.get(login, "101"));
        now.set(1_000L);
        assertNotNull(cache.get(login, "101"));
    }

    @Test public void manualInvalidationRetiresEarlierSelfCallbacks() {
        populate();
        ProfileDataCache.Request old = ownRequest();
        cache.invalidate(login);
        assertNull(cache.get(login, "101"));
        assertFalse(cache.accepts(old, "101"));
        assertFalse(cache.put(old, data("101")));
        assertTrue(cache.put(ownRequest(), data("101")));
    }

    @Test public void successfulEditInvalidationRequiresANewServerSnapshot() {
        populate();
        long editGeneration = cache.generation();
        assertTrue(cache.isSameLoginGeneration(editGeneration));
        cache.invalidate(login);
        assertNull(cache.get(login, "101"));
        ProfileData fresh = data("101");
        fresh.setSign("new-server-signature");
        assertTrue(cache.put(ownRequest(), fresh));
        assertEquals("new-server-signature", cache.get(login, "101").getSign());
    }

    @Test public void cancelledEditDoesNotMutateAnExistingSnapshot() {
        populate();
        assertEquals("old-signature", cache.get(login, "101").getSign());
        assertEquals("old-signature", cache.get(login, "101").getSign());
    }

    @Test public void logoutClearsSelfDataAndRejectsTheOldCallback() {
        populate();
        ProfileDataCache.Request old = ownRequest();
        cache.onAccountChanged("https://bbs.nga.cn/", null);
        assertNull(cache.getLogin());
        assertNull(cache.get(login, "101"));
        assertFalse(cache.accepts(old, "101"));
        assertFalse(cache.put(old, data("101")));
    }

    @Test public void switchAndSwitchBackCannotReuseTheFirstLoginGeneration() {
        populate();
        ProfileDataCache.Request old = ownRequest();
        long oldGeneration = cache.generation();
        cache.onAccountChanged("https://bbs.nga.cn/", "202");
        ProfileDataCache.Login back = cache.onAccountChanged("https://bbs.nga.cn/", "101");
        assertFalse(cache.isSameLoginGeneration(oldGeneration));
        assertNotNull(cache.get(back, "101"));
        assertNull(cache.get(login, "101"));
        assertFalse(cache.put(old, data("101")));
    }

    @Test public void reloginWithTheSameUidStillCreatesANewGeneration() {
        populate();
        ProfileDataCache.Request old = ownRequest();
        cache.onAccountChanged("https://bbs.nga.cn/", "101");
        assertNotNull(cache.get(cache.getLogin(), "101"));
        assertFalse(cache.put(old, data("101")));
    }

    @Test public void allValidConfiguredForumOriginsSupportSelfCachingWithoutRepairingBadOrigins() {
        for (String origin : new String[]{"https://bbs.ngacn.cc/", "https://bbs.nga.cn/",
                "https://nga.178.com/", "https://nga.donews.com/", "https://ngabbs.com/"}) {
            login = cache.onAccountChanged(origin, "101");
            assertNotNull(origin, login);
            populate();
            assertNotNull(origin, cache.get(login, "101"));
        }
        for (String origin : new String[]{null, "https://nga.178.com\"/", "https://example.invalid/",
                "https://bbs.nga.cn/?token=unexpected", "https://user@bbs.nga.cn/", "file:///bbs.nga.cn"}) {
            assertNull(String.valueOf(origin), cache.onAccountChanged(origin, "101"));
        }
    }

    @Test public void differentForumOriginCannotReuseData() {
        populate();
        ProfileDataCache.Request old = ownRequest();
        cache.onAccountChanged("https://nga.178.com/", "101");
        assertNull(cache.get(cache.getLogin(), "101"));
        assertFalse(cache.put(old, data("101")));
    }

    @Test public void anonymousRequestCanRenderButNeverPopulateSelfCache() {
        cache.onAccountChanged("https://bbs.nga.cn/", null);
        ProfileDataCache.Request request = cache.beginRequest("uid=101", false);
        assertTrue(cache.accepts(request, "101"));
        assertFalse(cache.put(request, data("101")));
        assertNull(cache.get(null, "101"));
    }

    @Test public void anotherUsersResponseCanRenderButNeverPopulateSelfCache() {
        ProfileDataCache.Request request = cache.beginRequest("uid=202", false);
        assertTrue(cache.accepts(request, "202"));
        assertFalse(cache.put(request, data("202")));
        assertNull(cache.get(login, "202"));
        assertNull(cache.get(login, "101"));
    }

    @Test public void cachedSelfCannotSatisfyAnotherTarget() {
        populate();
        assertNull(cache.get(login, "202"));
        assertNotNull(cache.get(login, "101"));
    }

    @Test public void errorOrNullSuccessDoesNotCreateAnEntry() {
        ProfileDataCache.Request request = ownRequest();
        assertFalse(cache.put(request, null));
        assertNull(cache.get(login, "101"));
    }

    @Test public void mismatchedUidNeverReplacesTheSelfSnapshot() {
        populate();
        ProfileDataCache.Request request = ownRequest();
        assertFalse(cache.accepts(request, "202"));
        assertFalse(cache.put(request, data("202")));
        assertEquals("101", cache.get(login, "101").getUid());
    }

    @Test public void usernameSelfRequestStillRequiresTheCurrentUid() {
        ProfileDataCache.Request request = cache.beginRequest("username=cache-test-user", true);
        assertFalse(cache.accepts(request, "202"));
        assertTrue(cache.put(request, data("101")));
    }

    @Test public void uidAndEncodedUsernameAreMatchedExactlyWithoutRepair() {
        assertTrue(ProfileDataCache.isSelfTarget("uid=101", "101", "test%20user"));
        assertTrue(ProfileDataCache.isSelfTarget("username=test%20user", "101", "test%20user"));
        for (String query : new String[] {null, "", "uid=0101", "uid=+101", "uid=101&x=1", "uid=-101", "username=test user", "username=", "uid=202"}) {
            assertFalse(String.valueOf(query), ProfileDataCache.isSelfTarget(query, "101", "test%20user"));
        }
        assertFalse(ProfileDataCache.isSelfTarget("uid=0", "0", "name"));
    }

    @Test public void malformedLoginIdsAreNotCacheOwners() {
        for (String uid : new String[] {null, "", "0", "-1", "001", "+1", " 101", "101 ", "2147483648", "1\n", "abc"}) {
            assertNull(String.valueOf(uid), cache.onAccountChanged("https://bbs.nga.cn/", uid));
        }
        assertNotNull(cache.onAccountChanged("https://bbs.nga.cn/", "2147483647"));
    }

    @Test public void malformedResponseUidCannotRenderOrBeCached() {
        ProfileDataCache.Request request = ownRequest();
        for (String uid : new String[] {null, "", "0", "001", "+101", " 101", "101 ", "2147483648", "1\n", "abc"}) {
            assertFalse(String.valueOf(uid), cache.accepts(request, uid));
            assertFalse(String.valueOf(uid), cache.put(request, data(uid)));
        }
    }

    @Test public void negativeAnonymousProfileIdsCanRenderButAreNotSelf() {
        ProfileDataCache.Request request = cache.beginRequest("uid=-101", false);
        assertTrue(cache.accepts(request, "-101"));
        assertFalse(cache.put(request, data("-101")));
    }

    @Test public void retiredRequestCannotRenderOrRepopulateTheCache() {
        ProfileDataCache.Request request = ownRequest();
        cache.retire(request);
        assertFalse(cache.isCurrent(request));
        assertFalse(cache.accepts(request, "101"));
        assertFalse(cache.put(request, data("101")));
    }

    @Test public void stoppingAnOwnerDoesNotEvictItsSuccessfulSnapshot() {
        populate();
        ProfileDataCache.Request request = ownRequest();
        cache.retire(request);
        assertNotNull(cache.get(login, "101"));
    }

    @Test public void olderCompletionCannotOverwriteANewerSuccessfulRequest() {
        ProfileDataCache.Request first = ownRequest();
        ProfileDataCache.Request second = ownRequest();
        ProfileData fresh = data("101");
        fresh.setSign("latest-signature");
        assertTrue(cache.put(second, fresh));
        assertFalse(cache.put(first, data("101")));
        assertEquals("latest-signature", cache.get(login, "101").getSign());
    }

    @Test public void writingAndReadingCopyEveryMutableProfileField() {
        ProfileData source = data("101");
        assertTrue(cache.put(ownRequest(), source));
        source.setSign("mutated-source");
        source.setAvatarUrl("mutated-avatar");
        source.setUid("202");
        source.getAdminForums().clear();
        source.getReputationEntryList().clear();
        ProfileData first = cache.get(login, "101");
        assertEquals("old-signature", first.getSign());
        assertEquals("https://example.invalid/avatar-a.png", first.getAvatarUrl());
        assertEquals("101", first.getUid());
        assertEquals(1, first.getAdminForums().size());
        assertEquals(1, first.getReputationEntryList().size());
        first.setSign("mutated-read");
        first.getAdminForums().clear();
        first.getReputationEntryList().clear();
        ProfileData second = cache.get(login, "101");
        assertEquals("old-signature", second.getSign());
        assertNull(second.getEmailAddress());
        assertNull(second.getPhoneNumber());
        assertEquals("12345", second.getMoney());
        assertEquals("25", second.getFrame());
        assertEquals("group", second.getMemberGroup());
        assertEquals("17", second.getPostCount());
        assertEquals("2001-01-01", second.getRegisterDate());
        assertTrue(second.isMuted());
        assertEquals("test-muted-time", second.getMutedTime());
        assertFalse(second.isNuked());
        assertNull(second.ipLoc);
        assertEquals("414", second.getAdminForums().get(0).getFid());
        assertEquals("test-board", second.getAdminForums().get(0).getForumName());
        assertEquals("test-reputation", second.getReputationEntryList().get(0).getName());
        assertEquals("12", second.getReputationEntryList().get(0).getData());
    }

    @Test public void invalidatingAnOldLoginCannotClearTheNewAccountsEntry() {
        ProfileDataCache.Login oldLogin = login;
        login = cache.onAccountChanged("https://bbs.nga.cn/", "202");
        assertTrue(cache.put(cache.beginRequest("uid=202", true), data("202")));
        cache.invalidate(oldLogin);
        assertNotNull(cache.get(login, "202"));
    }

    @Test public void cancelledOrInvalidRequestIsNeverCurrent() {
        assertFalse(cache.isCurrent(null));
        assertFalse(cache.accepts(null, "101"));
        cache.retire(null);
        cache.invalidate(null);
    }

    @Test public void requestFromADifferentCacheInstanceIsNotCurrent() {
        ProfileDataCache other = new ProfileDataCache(now::get, 300_000L);
        other.onAccountChanged("https://bbs.nga.cn/", "101");
        ProfileDataCache.Request foreignOther = other.beginRequest("uid=202", false);
        assertFalse(cache.isCurrent(foreignOther));
        assertFalse(cache.accepts(foreignOther, "202"));
        ProfileDataCache.Request foreignOwn = other.beginRequest("uid=101", true);
        assertFalse(cache.isCurrent(foreignOwn));
        assertFalse(cache.put(foreignOwn, data("101")));
    }

    @Test public void loginAndRequestDiagnosticsContainNoProfileIdentity() {
        assertFalse(login.toString().contains("101"));
        assertFalse(ownRequest().toString().contains("101"));
    }
}
