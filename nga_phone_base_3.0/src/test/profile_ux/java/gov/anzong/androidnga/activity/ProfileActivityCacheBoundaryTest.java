package gov.anzong.androidnga.activity;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import com.justwent.androidnga.bu.UserManager;
import gov.anzong.androidnga.R;
import gov.anzong.androidnga.Utils;
import gov.anzong.androidnga.activity.compose.drawer.MiuixOtherProfileView;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import sp.phone.common.User;
import sp.phone.http.bean.ProfileData;
import sp.phone.profile.ProfileDataCache;
import sp.phone.util.ActivityUtils;
import sp.phone.task.JsonProfileLoadTask;

/** JVM-only Activity/cache boundary; Android/HTTP edges are private and not Gradle test sources. */
public class ProfileActivityCacheBoundaryTest {
    private User a;
    private User b;

    private static void resetStatic(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, null);
    }

    private static void resetStatic(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, null);
    }

    @Before public void setup() throws Exception {
        ProfileDataCache.awaitDiskIdle();
        System.setProperty("profile.test.cache.dir", java.nio.file.Files.createTempDirectory(
                new java.io.File(System.getProperty("java.io.tmpdir")).toPath(), "profile-activity-cache").toString());
        resetStatic(ProfileDataCache.getInstance(), "store");
        Handler.clear();
        SystemClock.reset();
        resetStatic(sp.phone.profile.ProfileDataCacheAccounts.class, "instance");
        a = new User("101", "测试 用户", "synthetic-session-a");
        b = new User("202", "测试用户乙", "synthetic-session-b");
        UserManager.INSTANCE.reset(Arrays.asList(a, b), 0);
        Utils.origin = "https://bbs.nga.cn/";
        ProfileDataCache.getInstance().onAccountChanged(Utils.origin, null);
        JsonProfileLoadTask.tasks.clear();
        ActivityUtils.reset();
        MiuixOtherProfileView.creates = 0;
    }

    private ProfileData profile(String uid) {
        ProfileData data = new ProfileData();
        data.setUid(uid);
        data.setUserName("profile-" + uid);
        data.setAvatarUrl("https://example.invalid/avatar.png");
        data.setSign("server-signature");
        data.setFrame("0");
        data.setMoney("0");
        data.setMemberGroup("test-group");
        data.setEmailAddress("private-test@example.invalid");
        data.setPhoneNumber("synthetic-private-contact");
        data.setPostCount("1");
        data.setRegisterDate("2001-01-01");
        data.ipLoc = "test-location";
        return data;
    }

    private static void drain() {
        try {
            for (int i = 0; i < 5; i++) { ProfileDataCache.awaitDiskIdle(); Handler.drain(); }
        } catch (Exception error) { throw new AssertionError(error); }
    }

    private ProfileActivity create(boolean miuix, Intent target, Bundle saved) {
        ProfileActivity activity = new ProfileActivity();
        activity.setMiuixStyle(miuix);
        activity.setIntent(target);
        activity.onCreate(saved);
        activity.onStart();
        drain();
        return activity;
    }

    private ProfileActivity own(boolean miuix) {
        return create(miuix, new Intent().putExtra("uid", "101"), null);
    }

    private ProfileData current(ProfileActivity activity) throws Exception {
        Field field = ProfileActivity.class.getDeclaredField("mProfileData");
        field.setAccessible(true);
        return (ProfileData) field.get(activity);
    }

    private JsonProfileLoadTask latest() {
        List<JsonProfileLoadTask> tasks = JsonProfileLoadTask.tasks;
        return tasks.get(tasks.size() - 1);
    }

    private void destroy(ProfileActivity activity) {
        activity.onStop();
        activity.onDestroy();
    }

    private void select(int index) {
        UserManager.INSTANCE.setActiveIndex(index);
        drain();
    }

    @Test public void diskHitRestoresWithoutShowingTheNetworkProgressDialog() throws Exception {
        ProfileActivity first = own(true);
        latest().success(profile("101"));
        destroy(first);
        drain();
        for (boolean miuix : new boolean[]{false, true}) {
            Field entries = ProfileDataCache.class.getDeclaredField("entries");
            entries.setAccessible(true);
            ((java.util.Map<?, ?>) entries.get(ProfileDataCache.getInstance())).clear();
            ProfileActivity restored = own(miuix);
            assertEquals("server-signature", current(restored).getSign());
            assertEquals("A disk hit cannot issue another HTTP request", 1, JsonProfileLoadTask.tasks.size());
            assertEquals("A disk hit cannot open the network progress window", 1, ActivityUtils.notices);
            destroy(restored);
        }
    }

    @Test public void standaloneMotionOccursOnBindingAndNeverOnWarmResumeOrClassic() {
        gov.anzong.androidnga.ui.miuix.MiuixProfileStyle.reveals = 0;
        ProfileActivity screen = own(true);
        assertEquals(0, gov.anzong.androidnga.ui.miuix.MiuixProfileStyle.reveals);
        latest().success(profile("101"));
        assertEquals(1, gov.anzong.androidnga.ui.miuix.MiuixProfileStyle.reveals);
        screen.onStop(); screen.onStart(); drain();
        assertEquals(1, gov.anzong.androidnga.ui.miuix.MiuixProfileStyle.reveals);
        destroy(screen);
        ProfileActivity classic = own(false);
        assertEquals(1, gov.anzong.androidnga.ui.miuix.MiuixProfileStyle.reveals);
        destroy(classic);
        assertEquals(1, JsonProfileLoadTask.tasks.size());
    }

    @Test public void unchangedOwnedProfileDoesNotRecreateDocumentsOnResumeButAReplacementIsShown() throws Exception {
        ProfileActivity activity = own(true);
        latest().success(profile("101"));
        assertEquals(1, activity.mSignWebView.documents);
        for (int i = 0; i < 4; i++) {
            activity.onStop(); activity.onStart(); drain();
            assertEquals(1, JsonProfileLoadTask.tasks.size());
            assertEquals("Resume must retain an unchanged signature", 1, activity.mSignWebView.documents);
            assertEquals(1, activity.mAdminWebView.documents);
            assertEquals(1, activity.mFameWebView.documents);
        }
        activity.onStop();
        ProfileActivity editor = own(false);
        editor.onOptionsItemSelected(new MenuItem(R.id.item_refresh));
        ProfileData replacement = profile("101");
        replacement.setSign("replacement"); latest().success(replacement);
        destroy(editor);
        activity.onStart(); drain();
        assertEquals("replacement", current(activity).getSign());
        assertEquals(2, activity.mSignWebView.documents);
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        destroy(activity);
    }

    @Test public void bothAppearancesAndAllOwnTargetsReuseOneSuccessfulSnapshot() throws Exception {
        ProfileActivity first = own(false);
        latest().success(profile("101"));
        assertNotNull(current(first));
        destroy(first);
        for (boolean miuix : new boolean[]{false, true}) {
            for (Intent target : new Intent[]{new Intent().putExtra("uid", "101"),
                    new Intent().putExtra("username", "UID101"),
                    new Intent().putExtra("username", "测试 用户")}) {
                ProfileActivity activity = create(miuix, target, null);
                assertEquals("101", current(activity).getUid());
                destroy(activity);
            }
        }
        assertEquals("Only the first own profile should use HTTP", 1, JsonProfileLoadTask.tasks.size());
        assertEquals("Miuix own uid/alias/name must not route to another controller", 0, MiuixOtherProfileView.creates);
        assertEquals("No extra progress on a cache hit", 1, ActivityUtils.notices);
    }

    @Test public void manualRefreshIgnoresTheFreshCacheAndRetiresEarlierCallbacks() throws Exception {
        ProfileActivity activity = own(false);
        JsonProfileLoadTask first = latest();
        first.success(profile("101"));
        activity.onOptionsItemSelected(new MenuItem(R.id.item_refresh));
        JsonProfileLoadTask second = latest();
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        assertNull(current(activity));
        int dismisses = ActivityUtils.dismisses;
        first.error("stale-error");
        first.success(profile("101"));
        assertNull(current(activity));
        assertEquals(dismisses, ActivityUtils.dismisses);
        assertTrue(ActivityUtils.toasts.isEmpty());
        ProfileData data = profile("101");
        data.setSign("manual-fresh-signature");
        second.success(data);
        assertEquals("manual-fresh-signature", current(activity).getSign());
        assertEquals("manual-fresh-signature", ProfileDataCache.getInstance()
                .get(ProfileDataCache.getInstance().getLogin(), "101").getSign());
        destroy(activity);
    }

    @Test public void ttlIncludesElapsedTimeWhileTheHostIsStopped() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        activity.onStop();
        SystemClock.advance(ProfileDataCache.DEFAULT_TTL_MILLIS - 1L);
        activity.onStart();
        drain();
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        assertNotNull(current(activity));
        activity.onStop();
        SystemClock.advance(1L);
        activity.onStart();
        drain();
        assertEquals("Old TTL must not cause an owned profile reload", 1, JsonProfileLoadTask.tasks.size());
        assertNotNull(current(activity));
        destroy(activity);
    }

    @Test public void repeatedRefreshCancelsInFlightAndOldErrorsDoNotDismissTheNewRequest() throws Exception {
        ProfileActivity activity = own(true);
        JsonProfileLoadTask old = latest();
        activity.onOptionsItemSelected(new MenuItem(R.id.item_refresh));
        assertTrue(old.cancelled);
        int dismisses = ActivityUtils.dismisses;
        old.success(profile("101"));
        old.error("old-error");
        assertNull(current(activity));
        assertEquals(dismisses, ActivityUtils.dismisses);
        assertTrue(ActivityUtils.toasts.isEmpty());
        latest().success(profile("101"));
        assertNotNull(current(activity));
        destroy(activity);
    }

    @Test public void editedSignatureRequiresServerRefreshAndNullResultDataDoesNotCrash() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        activity.startChangeSignActivity();
        assertEquals(321, activity.lastRequest);
        activity.onStop();
        activity.onActivityResult(321, Activity.RESULT_OK, null);
        assertNull(current(activity));
        activity.onStart();
        drain();
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        ProfileData data = profile("101");
        data.setSign("new-server-signature");
        latest().success(data);
        assertEquals("new-server-signature", current(activity).getSign());
        destroy(activity);
    }

    @Test public void cancelledSignatureEditKeepsTheFreshSnapshot() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        activity.startChangeSignActivity();
        activity.onStop();
        activity.onActivityResult(321, Activity.RESULT_CANCELED, null);
        activity.onStart();
        drain();
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        assertEquals("server-signature", current(activity).getSign());
        destroy(activity);
    }

    @Test public void staleEditorCannotInvalidateTheSameUidAfterSwitchAwayAndBack() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        activity.startChangeSignActivity();
        activity.onStop();
        select(1);
        select(0);
        activity.onStart();
        drain();
        latest().success(profile("101"));
        int count = JsonProfileLoadTask.tasks.size();
        activity.onActivityResult(321, Activity.RESULT_OK, new Intent().putExtra("sign", "stale-edit"));
        assertEquals(count, JsonProfileLoadTask.tasks.size());
        assertEquals("server-signature", current(activity).getSign());
        destroy(activity);
    }

    @Test public void editorTicketSurvivesConfigurationRecreationButNotProcessMarkerMismatch() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        activity.startChangeSignActivity();
        Bundle saved = new Bundle();
        activity.onSaveInstanceState(saved);
        destroy(activity);
        ProfileActivity restored = create(true, new Intent().putExtra("uid", "101"), saved);
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        restored.onActivityResult(321, Activity.RESULT_OK, null);
        drain();
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        latest().success(profile("101"));
        restored.startChangeSignActivity();
        Bundle wrong = new Bundle();
        restored.onSaveInstanceState(wrong);
        wrong.putString("profile.data.cache.instance", "different-process-marker");
        destroy(restored);
        ProfileActivity cold = create(false, new Intent().putExtra("uid", "101"), wrong);
        cold.onActivityResult(321, Activity.RESULT_OK, null);
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        assertNotNull(current(cold));
        destroy(cold);
    }

    @Test public void avatarSuccessCallbackRefreshesOnlyTheCapturedLogin() throws Exception {
        ProfileActivity activity = own(true);
        latest().success(profile("101"));
        AvatarChangeFlow.selected = null;
        activity.onOptionsItemSelected(new MenuItem(R.id.menu_modify_avatar));
        Runnable successfulUpload = AvatarChangeFlow.selected;
        assertNotNull(successfulUpload);
        activity.onStop();
        activity.onStart();
        drain();
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        successfulUpload.run();
        successfulUpload.run();
        drain();
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        latest().success(profile("101"));
        activity.onOptionsItemSelected(new MenuItem(R.id.menu_modify_avatar));
        Runnable staleUpload = AvatarChangeFlow.selected;
        assertNotSame(successfulUpload, staleUpload);
        activity.onStop();
        select(1);
        select(0);
        activity.onStart();
        drain();
        latest().success(profile("101"));
        int count = JsonProfileLoadTask.tasks.size();
        staleUpload.run();
        assertEquals(count, JsonProfileLoadTask.tasks.size());
        assertNotNull(current(activity));
        destroy(activity);
    }

    @Test public void switchClearsPrivateContentImmediatelyAndWaitsForCookieSettlement() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        assertEquals(View.VISIBLE, activity.mAvatarIv.getVisibility());
        int oldCount = JsonProfileLoadTask.tasks.size();
        UserManager.INSTANCE.setActiveIndex(1);
        assertNull(current(activity));
        assertEquals(View.INVISIBLE, activity.mAvatarIv.getVisibility());
        assertEquals("Cookie still points to the old account inside index notification", oldCount, JsonProfileLoadTask.tasks.size());
        assertNull(ProfileDataCache.getInstance().getLogin());
        drain();
        assertEquals("A held account's sanitized snapshot survives normal selection changes", oldCount, JsonProfileLoadTask.tasks.size());
        assertEquals("101", current(activity).getUid());
        assertNull(current(activity).getPhoneNumber());
        assertEquals("uid=101", latest().query); // Never silently retarget an external route.
        latest().success(profile("101"));
        assertEquals("101", current(activity).getUid());
        assertNull(ProfileDataCache.getInstance().get(ProfileDataCache.getInstance().getLogin(), "202"));
        destroy(activity);
    }

    @Test public void oldCallbacksCannotRenderOrCacheAcrossSwitchAndSwitchBack() throws Exception {
        ProfileActivity activity = own(false);
        JsonProfileLoadTask old = latest();
        select(1);
        select(0);
        int dismisses = ActivityUtils.dismisses;
        old.success(profile("101"));
        old.error("stale-login-error");
        assertNull(current(activity));
        assertEquals(dismisses, ActivityUtils.dismisses);
        assertTrue(ActivityUtils.toasts.isEmpty());
        latest().success(profile("101"));
        assertNotNull(current(activity));
        destroy(activity);
    }

    @Test public void accountEventsBetweenActivitiesPreventSameUidReloginHits() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        destroy(activity);
        User replacement = new User("101", a.getNickName(), a.getCid());
        UserManager.INSTANCE.addUser(replacement);
        drain();
        ProfileActivity next = own(true);
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        assertNull(current(next));
        latest().success(profile("101"));
        destroy(next);
    }

    @Test public void logoutDoesNotReadDeletedUsersStaleGlobalIdentity() throws Exception {
        UserManager.INSTANCE.reset(Collections.singletonList(a), 0);
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        UserManager.INSTANCE.removeUser(0);
        UserManager.INSTANCE.forceStaleActive(a); // Baseline removeUser may leave an old active pointer.
        drain();
        assertNull(current(activity));
        assertNull(ProfileDataCache.getInstance().getLogin());
        assertEquals(View.INVISIBLE, activity.mAvatarIv.getVisibility());
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        destroy(activity);
    }

    @Test public void anonymousAndOtherProfileReadsNeverPopulateSelfCache() throws Exception {
        ProfileActivity other = create(false, new Intent().putExtra("uid", "202"), null);
        latest().success(profile("202"));
        assertEquals("202", current(other).getUid());
        assertNull(ProfileDataCache.getInstance().get(ProfileDataCache.getInstance().getLogin(), "101"));
        destroy(other);
        UserManager.INSTANCE.removeUser(1);
        UserManager.INSTANCE.removeUser(0);
        drain();
        ProfileActivity guest = create(false, new Intent().putExtra("uid", "101"), null);
        latest().success(profile("101"));
        assertNotNull(current(guest));
        assertNull(ProfileDataCache.getInstance().getLogin());
        destroy(guest);
    }

    @Test public void miuixOwnRouteDuringSelectionNotificationWaitsForTheNewCookie() throws Exception {
        sp.phone.profile.ProfileDataCacheAccounts.getInstance();
        ProfileActivity[] opened = new ProfileActivity[1];
        androidx.lifecycle.Observer<Integer> launch = index -> {
            if (index != null && index == 1) {
                ProfileActivity activity = new ProfileActivity();
                activity.setMiuixStyle(true);
                activity.setIntent(new Intent().putExtra("uid", "202"));
                activity.onCreate(null);
                activity.onStart();
                opened[0] = activity;
            }
        };
        UserManager.INSTANCE.getActiveIndexLiveData().observeForever(launch);
        UserManager.INSTANCE.setActiveIndex(1);
        assertEquals("Own route must not bypass its cache host while global cookies are unsettled", 0, MiuixOtherProfileView.creates);
        assertEquals("No request during the index callback", 0, JsonProfileLoadTask.tasks.size());
        drain();
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        assertEquals("uid=202", latest().query);
        latest().success(profile("202"));
        assertEquals("202", current(opened[0]).getUid());
        destroy(opened[0]);
        UserManager.INSTANCE.getActiveIndexLiveData().removeObserver(launch);
        ProfileActivity recreated = create(true, new Intent().putExtra("uid", "202"), null);
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        assertEquals("202", current(recreated).getUid());
        destroy(recreated);
    }

    @Test public void unnotifiedGlobalAccountMismatchRetiresTheCachedLoginImmediately() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        UserManager.INSTANCE.forceStaleActive(b);
        Menu menu = new Menu();
        activity.onCreateOptionsMenu(menu);
        activity.onPrepareOptionsMenu(menu);
        assertNull("A contradictory global cookie snapshot must clear private UI data", current(activity));
        assertNull(ProfileDataCache.getInstance().getLogin());
        UserManager.INSTANCE.forceStaleActive(a);
        drain();
        assertEquals("Returning to the same UID is a new login generation, not a cache hit", 2, JsonProfileLoadTask.tasks.size());
        assertNull(current(activity));
        latest().success(profile("101"));
        destroy(activity);
    }

    @Test public void malformedCredentialsOrUidCannotLeaveOldDataVisibleOrCached() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        a.setCid("invalid\nsynthetic-session");
        UserManager.INSTANCE.getUserListLiveData().setValue(UserManager.INSTANCE.getUserListLiveData().getValue());
        drain();
        assertNull(current(activity));
        assertNull(ProfileDataCache.getInstance().getLogin());
        assertEquals(View.INVISIBLE, activity.mAvatarIv.getVisibility());
        a.setCid("synthetic-session-a");
        a.setUserId("001");
        UserManager.INSTANCE.getUserListLiveData().setValue(UserManager.INSTANCE.getUserListLiveData().getValue());
        drain();
        assertNull(ProfileDataCache.getInstance().getLogin());
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        destroy(activity);
    }

    @Test public void miuixOtherEntryKeepsItsExistingControllerAndNeverBindsClassicViews() {
        ProfileActivity other = create(true, new Intent().putExtra("uid", "303"), null);
        assertEquals(1, MiuixOtherProfileView.creates);
        assertEquals("uid=303", MiuixOtherProfileView.query);
        assertEquals(0, JsonProfileLoadTask.tasks.size());
        assertNull(other.mSignWebView);
        destroy(other);
    }

    @Test public void removingANonSelectedHeldAccountClearsItsPrivatePageImmediatelyAndRejectsLateReply() throws Exception {
        ProfileActivity held = create(true, new Intent().putExtra("uid", "202"), null);
        JsonProfileLoadTask old = latest(); old.success(profile("202"));
        assertEquals("synthetic-private-contact", current(held).getPhoneNumber());
        UserManager.INSTANCE.getUserListLiveData().setValue(Collections.singletonList(a));
        assertNull("Removing a held target must clear its private fields even when selected A is unchanged", current(held));
        old.success(profile("202")); assertNull(current(held)); drain();
        assertEquals("101", ProfileDataCache.getInstance().getLogin().getUid());
        ProfileData publicData = profile("202"); publicData.setPhoneNumber(null); publicData.setEmailAddress(null);
        latest().success(publicData); assertNull(current(held).getPhoneNumber()); destroy(held);
    }

    @Test public void silentCredentialRotationOfANonSelectedHeldTargetRejectsItsOldResponse() throws Exception {
        ProfileActivity held = create(false, new Intent().putExtra("uid", "202"), null);
        JsonProfileLoadTask old = latest();
        b.setCid("rotated-held-session-b");
        old.success(profile("202"));
        assertNull("Recheck every held identity, not only the selected viewer's cookie", current(held));
        drain(); assertEquals(2, JsonProfileLoadTask.tasks.size());
        ProfileData newData = profile("202"); newData.setSign("new-held-incarnation"); latest().success(newData);
        old.success(profile("202")); assertEquals("new-held-incarnation", current(held).getSign()); destroy(held);
    }

    @Test public void stoppedNonSelectedHeldAccountRefreshIsNotLostOnReentry() throws Exception {
        ProfileActivity held = create(true, new Intent().putExtra("uid", "202"), null);
        latest().success(profile("202"));
        held.onStop();
        held.onOptionsItemSelected(new MenuItem(R.id.item_refresh));
        held.onStart(); drain();
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        assertNull(current(held));
        ProfileData updated = profile("202"); updated.setSign("held-edited-signature"); latest().success(updated);
        destroy(held);
        ProfileActivity reopened = create(false, new Intent().putExtra("uid", "202"), null);
        assertEquals("held-edited-signature", current(reopened).getSign());
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        assertEquals("101", ProfileDataCache.getInstance().getLogin().getUid());
        destroy(reopened);
    }

    @Test public void emptyOptionalProfileFieldsRemainSafeOnTheFirstResponseAndTheCacheHit() throws Exception {
        ProfileActivity first = own(false);
        ProfileData empty = new ProfileData(); empty.setUid("101"); empty.setUserName("Minimal summary");
        latest().success(empty);
        assertNotNull(current(first)); destroy(first);
        ProfileActivity second = own(true);
        assertNotNull(current(second)); assertEquals(1, JsonProfileLoadTask.tasks.size()); destroy(second);
    }

    @Test public void responseUidMismatchAndErrorsCannotSeedANewCacheHit() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("202"));
        assertNull(current(activity));
        destroy(activity);
        activity = own(true);
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        latest().error("synthetic-network-error");
        assertNull(current(activity));
        destroy(activity);
        activity = own(false);
        assertEquals(3, JsonProfileLoadTask.tasks.size());
        latest().success(profile("101"));
        destroy(activity);
    }

    @Test public void stoppingTheOldActivityCannotDismissTheNewActivitysLoadingIndicator() throws Exception {
        ProfileActivity old = own(false);
        JsonProfileLoadTask oldTask = latest();
        ProfileActivity next = own(true);
        assertSame(next, ActivityUtils.progressOwner);
        old.onStop();
        assertSame("STOP of an old owner must only dismiss that owner's loading indicator", next, ActivityUtils.progressOwner);
        old.onDestroy();
        oldTask.error("old-activity-error");
        oldTask.success(profile("101"));
        assertSame(next, ActivityUtils.progressOwner);
        latest().success(profile("101"));
        assertNull(ActivityUtils.progressOwner);
        assertNotNull(current(next));
        destroy(next);
    }

    @Test public void stoppedAndDestroyedHostsRejectSuccessAndErrorWithoutEvictingTheNextOwner() throws Exception {
        ProfileActivity activity = own(false);
        JsonProfileLoadTask old = latest();
        activity.onStop();
        old.success(profile("101"));
        old.error("stopped-error");
        assertNull(current(activity));
        assertTrue(ActivityUtils.toasts.isEmpty());
        activity.onStart();
        drain();
        JsonProfileLoadTask current = latest();
        activity.onStop();
        activity.onDestroy();
        current.success(profile("101"));
        current.error("destroyed-error");
        ProfileActivity next = own(true);
        assertEquals(3, JsonProfileLoadTask.tasks.size());
        assertNull(current(next));
        latest().success(profile("101"));
        destroy(next);
    }

    @Test public void unrelatedAccountAvatarAndNameChangesDoNotInvalidateOwnSnapshot() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        b.setAvatarUrl("https://example.invalid/another-avatar.png");
        UserManager.INSTANCE.addUser(new User("202", "changed-other-name", "other-new-session"));
        drain();
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        assertNotNull(current(activity));
        a.setNickName("updated-own-display-name");
        a.setAvatarUrl("https://example.invalid/new-own-avatar.png");
        UserManager.INSTANCE.getUserListLiveData().setValue(UserManager.INSTANCE.getUserListLiveData().getValue());
        drain();
        assertEquals(1, JsonProfileLoadTask.tasks.size());
        destroy(activity);
    }

    @Test public void ownCredentialMutationAndOriginChangeCannotReuseOldData() throws Exception {
        ProfileActivity activity = own(false);
        latest().success(profile("101"));
        a.setCid("different-synthetic-session");
        UserManager.INSTANCE.getUserListLiveData().setValue(UserManager.INSTANCE.getUserListLiveData().getValue());
        drain();
        assertEquals(2, JsonProfileLoadTask.tasks.size());
        assertNull(current(activity));
        latest().success(profile("101"));
        destroy(activity);
        Utils.origin = "https://nga.178.com/";
        ProfileActivity newOrigin = own(true);
        assertEquals(3, JsonProfileLoadTask.tasks.size());
        assertNull(current(newOrigin));
        latest().success(profile("101"));
        destroy(newOrigin);
    }

    @Test public void menuOffersManualRefreshInTheClassicSelfHostOfEitherAppearance() {
        for (boolean miuix : new boolean[]{false, true}) {
            ProfileActivity activity = own(miuix);
            latest().success(profile("101"));
            Menu menu = new Menu();
            activity.onCreateOptionsMenu(menu);
            assertNotNull(menu.findItem(R.id.item_refresh));
            destroy(activity);
        }
    }
}
