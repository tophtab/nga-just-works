package gov.anzong.androidnga.activity.compose.drawer

import android.app.Activity
import com.justwent.androidnga.bu.UserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.filter.FilterManager
import gov.anzong.androidnga.base.kv.DataStore
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import sp.phone.common.User

/** Real action publisher/dispatch plus real local filter; routes, icons and Activity are fixtures. */
class MiuixProfileActionsBoundaryTest {
    private val user = User("101", "Viewer", "session-a")
    private val viewer = MiuixMyProfileOwner.create("101", "Viewer", null, "session-a")!!
    private fun details(uid: String) = MiuixMyProfileDetails(uid, "Viewer", null, "会员", "1", "2020", "0", "正常", "sign", null)
    @Before fun reset() {
        UserManager.INSTANCE.active = user
        FilterManager.userFilterList.clear()
        DataStore.workAs("filter").reset()
    }
    private inner class Fixture(uid: String, external: Boolean = false) {
        var current: MiuixMyProfileOwner? = viewer
        val state = MiuixMyProfileState(owner = viewer, details = details(uid),
            target = if (external) MiuixMyProfileTarget("username=Viewer", null, "Viewer") else null)
        val fence = MiuixMyProfileActionFence({ state }, { current }).also { it.setHost(true, true) }
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, _ ->
            fail("Blacklist action must not refresh profile data"); MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { current }) { work -> work(); MiuixMyProfileCancel {} }
        var entries = emptyList<MiuixDrawerEntry>()
        val feedback = mutableListOf<String?>()
        val activity = Activity()
        val actions = MiuixMyProfileActions(activity, fence, session, { entries = it }, { feedback += it }, { _, _ -> }, { _, _ -> })
        fun publish() = actions.publish()
        fun cancelEntry() = entries.single { it.title == "title-${R.string.cancel_ban_thisone}" }
        fun addEntry() = entries.single { it.title == "title-${R.string.ban_thisone}" }
    }
    @Test fun legacySelfEntryCanBeExplicitlyRemovedThenItsActionDisappears() {
        FilterManager.userFilterList += User("101", "Legacy self")
        val f = Fixture("101")
        f.publish()
        val old = f.cancelEntry()
        old.onClick()
        assertFalse(FilterManager.filterUserById("101"))
        assertFalse(f.entries.any { it.title == "title-${R.string.ban_thisone}" || it.title == "title-${R.string.cancel_ban_thisone}" })
        assertEquals(1, DataStore.workAs("filter").writes)
        old.onClick()
        assertEquals(1, DataStore.workAs("filter").writes)
    }
    @Test fun externallyResolvedSelfKeepsOnlyTheLegacyRemovalPath() {
        val f = Fixture("101", external = true)
        f.publish()
        assertFalse(f.entries.any { it.title == "title-${R.string.ban_thisone}" })
        FilterManager.userFilterList += User("101", "Legacy self")
        f.publish()
        f.cancelEntry().onClick()
        assertFalse(FilterManager.filterUserById("101"))
        assertEquals(1, DataStore.workAs("filter").writes)
    }
    @Test fun retainedSelfCancelNeverAddsAfterAnotherEntryPointRemovedTheRecord() {
        FilterManager.userFilterList += User("101", "Legacy self")
        val f = Fixture("101")
        f.publish()
        val old = f.cancelEntry()
        FilterManager.removeFilterUser("101")
        old.onClick()
        assertFalse(FilterManager.filterUserById("101"))
        assertTrue(f.feedback.isEmpty())
        assertEquals(1, DataStore.workAs("filter").writes)
    }
    @Test fun otherUserCanBeAddedAndRemovedWithoutReloadingOrReusingTheOldClosure() {
        val f = Fixture("202", external = true)
        f.publish()
        val old = f.addEntry()
        old.onClick()
        assertTrue(FilterManager.filterUserById("202"))
        old.onClick()
        assertEquals(1, DataStore.workAs("filter").writes)
        f.cancelEntry().onClick()
        assertFalse(FilterManager.filterUserById("202"))
        assertEquals(2, DataStore.workAs("filter").writes)
    }
    @Test fun retainedAddCannotUndoASeparateBlock() {
        val f = Fixture("202", external = true)
        f.publish()
        val old = f.addEntry()
        FilterManager.addFilterUser("Other", "202")
        old.onClick()
        assertTrue(FilterManager.filterUserById("202"))
        assertTrue(f.feedback.isEmpty())
        assertEquals(1, DataStore.workAs("filter").writes)
    }
    @Test fun oldOtherUserActionCannotRunAfterViewerSwitchesToThatTarget() {
        val f = Fixture("202", external = true)
        f.publish()
        val old = f.addEntry()
        f.current = MiuixMyProfileOwner.create("202", "Other", null, "session-b")
        UserManager.INSTANCE.active = User("202", "Other", "session-b")
        old.onClick()
        assertFalse(FilterManager.filterUserById("202"))
        assertEquals(0, DataStore.workAs("filter").writes)
        assertTrue(f.feedback.isEmpty())
    }
    @Test fun sameUidCredentialChangeRejectsLegacyRemoval() {
        FilterManager.userFilterList += User("101", "Legacy self")
        val f = Fixture("101", external = true)
        f.publish()
        val old = f.cancelEntry()
        f.current = MiuixMyProfileOwner.create("101", "Viewer", null, "session-new")
        UserManager.INSTANCE.active = User("101", "Viewer", "session-new")
        old.onClick()
        assertTrue(FilterManager.filterUserById("101"))
        assertEquals(0, DataStore.workAs("filter").writes)
    }
}
