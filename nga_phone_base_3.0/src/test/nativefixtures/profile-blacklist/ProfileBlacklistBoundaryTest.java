package gov.anzong.androidnga.activity;

import android.view.Menu;
import com.justwent.androidnga.bu.UserManager;
import gov.anzong.androidnga.activity.compose.filter.FilterManager;
import gov.anzong.androidnga.base.kv.DataStore;
import gov.anzong.androidnga.base.util.ToastUtils;
import gov.anzong.androidnga.R;
import org.junit.Before;
import org.junit.Test;
import sp.phone.common.User;
import sp.phone.common.UserManagerImpl;
import sp.phone.http.bean.ProfileData;
import static org.junit.Assert.*;

/** Real FilterManager, UserManagerImpl and exact extracted classic methods; only hosts are fake. */
public class ProfileBlacklistBoundaryTest {
    private final User me = new User("101", "Viewer", "session-a");
    @Before public void reset() {
        UserManager.INSTANCE.active = me;
        FilterManager.INSTANCE.getUserFilterList().clear();
        DataStore.workAs("filter").reset();
        ToastUtils.reset();
    }
    private ProfileActivityProbe host(String uid, boolean guessedSelf) {
        ProfileActivityProbe host = new ProfileActivityProbe();
        host.fixtureProfile(new ProfileData(uid, "Viewer"), guessedSelf);
        return host;
    }
    @Test public void bothLocalAddOverloadsRefuseCurrentUidWithoutWriting() {
        FilterManager.INSTANCE.addFilterUser("Viewer", me.getUserId());
        FilterManager.INSTANCE.addFilterUser(new User(me.getUserId(), "Different display name"));
        assertFalse(FilterManager.INSTANCE.filterUserById(me.getUserId()));
        assertEquals(0, DataStore.workAs("filter").writes);
    }
    @Test public void legacyAdapterCannotBypassTheLocalSelfGate() {
        UserManagerImpl.getInstance().addToBlackList("Viewer", me.getUserId());
        assertFalse(UserManagerImpl.getInstance().checkBlackList(me.getUserId()));
        assertEquals(0, DataStore.workAs("filter").writes);
    }
    @Test public void classicExternalSelfHidesNewBlacklistUsingLoadedUid() {
        ProfileActivityProbe host = host(me.getUserId(), false);
        Menu menu = new Menu();
        host.onPrepareOptionsMenu(menu);
        assertFalse(menu.findItem(R.id.menu_ban_this_one).visible);
        assertFalse(menu.findItem(R.id.menu_send_message).visible);
    }
    @Test public void forcedClassicSelfActionNeverReportsASuccessfulAddition() {
        host(me.getUserId(), false).banThisSB();
        assertFalse(FilterManager.INSTANCE.filterUserById(me.getUserId()));
        assertEquals(0, DataStore.workAs("filter").writes);
        assertEquals(0, ToastUtils.successes);
    }
    @Test public void selfRecordIsNotAutoRemovedAndClassicCanExplicitlyRemoveIt() {
        FilterManager.INSTANCE.getUserFilterList().add(new User(me.getUserId(), "Legacy self"));
        FilterManager.INSTANCE.getUserFilterList().add(new User("202", "Other"));
        ProfileActivityProbe host = host(me.getUserId(), false);
        Menu menu = new Menu();
        host.onPrepareOptionsMenu(menu);
        assertTrue(menu.findItem(R.id.menu_ban_this_one).visible);
        assertEquals(R.string.cancel_ban_thisone, menu.findItem(R.id.menu_ban_this_one).title);
        assertTrue(FilterManager.INSTANCE.filterUserById(me.getUserId()));
        assertEquals(0, DataStore.workAs("filter").writes);
        host.banThisSB();
        assertFalse(FilterManager.INSTANCE.filterUserById(me.getUserId()));
        assertTrue(FilterManager.INSTANCE.filterUserById("202"));
        assertEquals(1, DataStore.workAs("filter").writes);
        assertEquals(1, ToastUtils.successes);
    }
    @Test public void classicStaleAddCannotUndoASeparateBlock() {
        ProfileActivityProbe host = host("202", false);
        host.onPrepareOptionsMenu(new Menu());
        FilterManager.INSTANCE.addFilterUser("Other", "202");
        host.banThisSB();
        assertTrue(FilterManager.INSTANCE.filterUserById("202"));
        assertEquals(1, DataStore.workAs("filter").writes);
        assertEquals(0, ToastUtils.successes);
    }
    @Test public void classicMenuIsRejectedAfterSwitchingToAnotherAccount() {
        ProfileActivityProbe host = host("202", false);
        host.onPrepareOptionsMenu(new Menu());
        UserManager.INSTANCE.active = new User("303", "Other", "session-b");
        host.banThisSB();
        assertFalse(FilterManager.INSTANCE.filterUserById("202"));
        assertEquals(0, DataStore.workAs("filter").writes);
        assertEquals(0, ToastUtils.successes);
    }
    @Test public void otherUidWithSameNameIsNotGivenSelfPermissions() {
        ProfileActivityProbe host = host("2101", true);
        Menu menu = new Menu();
        host.onPrepareOptionsMenu(menu);
        assertTrue(menu.findItem(R.id.menu_ban_this_one).visible);
        assertTrue(menu.findItem(R.id.menu_send_message).visible);
        assertFalse(menu.findItem(R.id.menu_modify_avatar).visible);
        host.banThisSB();
        assertTrue(FilterManager.INSTANCE.filterUserById("2101"));
        host.banThisSB(); // Replaying the same menu item is inert.
        assertTrue(FilterManager.INSTANCE.filterUserById("2101"));
        host.onPrepareOptionsMenu(menu);
        assertEquals(R.string.cancel_ban_thisone, menu.findItem(R.id.menu_ban_this_one).title);
        host.banThisSB();
        assertFalse(FilterManager.INSTANCE.filterUserById("2101"));
    }
}
