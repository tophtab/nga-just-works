package gov.anzong.androidnga.activity.compose.drawer

import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.activity.AvatarChangeFlow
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
        AvatarChangeFlow.reset()
    }
    private inner class Fixture(uid: String, external: Boolean = false) {
        var current: MiuixMyProfileOwner? = viewer
        var state = MiuixMyProfileState(owner = viewer, details = details(uid),
            target = if (external) MiuixMyProfileTarget("username=Viewer", null, "Viewer") else null)
        val fence = MiuixMyProfileActionFence({ state }, { current }).also { it.setHost(true, true) }
        var loads = 0
        var signatureLaunches = 0
        val controller = MiuixMyProfileController(MiuixMyProfileLoader { _, callback ->
            loads++
            callback(details(uid))
            MiuixMyProfileCancel {}
        }) {}
        val session = MiuixMyProfileSession(controller, { current }) { work -> work(); MiuixMyProfileCancel {} }
        var entries = emptyList<MiuixDrawerEntry>()
        val feedback = mutableListOf<String?>()
        val activity = FragmentActivity()
        val actions = MiuixMyProfileActions(activity, fence, session, { entries = it }, { feedback += it },
            { _, _ -> signatureLaunches++ })
        fun publish() = actions.publish()
        fun cancelEntry() = entries.single { it.title == "title-${R.string.cancel_ban_thisone}" }
        fun addEntry() = entries.single { it.title == "title-${R.string.ban_thisone}" }
    }
    @Test fun avatarActionUsesSharedFlowAndRefreshesOnceOnlyAfterSuccessForItsUid() {
        val f = Fixture("101")
        f.session.start()
        f.publish()
        val initialLoads = f.loads
        f.entries.single { it.title == "修改头像" }.onClick()
        assertEquals(1, AvatarChangeFlow.starts)
        assertSame(f.activity, AvatarChangeFlow.lastHost)
        assertEquals(initialLoads, f.loads)
        AvatarChangeFlow.success!!.run()
        assertEquals(initialLoads + 1, f.loads)
        AvatarChangeFlow.success!!.run()
        assertEquals(initialLoads + 1, f.loads)
        assertTrue(f.feedback.isEmpty())
    }
    @Test fun avatarCallbackCannotRefreshAfterAccountSwitchOrUidChange() {
        val f = Fixture("101")
        f.session.start()
        f.publish()
        val before = f.loads
        f.entries.single { it.title == "修改头像" }.onClick()
        val success = AvatarChangeFlow.success!!
        f.current = MiuixMyProfileOwner.create("202", "Other", null, "session-b")
        UserManager.INSTANCE.active = User("202", "Other", "session-b")
        f.state = f.state.copy(owner = f.current, details = details("202"), ownerKey = Any())
        success.run()
        assertEquals(before, f.loads)
    }
    @Test fun avatarCompletionRechecksOwnerAfterUiThreadDispatch() {
        val f = Fixture("101")
        f.session.start()
        f.publish()
        f.entries.single { it.title == "修改头像" }.onClick()
        val before = f.loads
        f.activity.queueUi = true
        AvatarChangeFlow.success!!.run()
        assertEquals("Callback must marshal state changes to UI", before, f.loads)
        f.current = MiuixMyProfileOwner.create("202", "Other", null, "session-b")
        f.activity.drainUi()
        assertEquals("Queued completion must recheck its owner", before, f.loads)
    }
    @Test fun avatarSuccessBeforeStartDefersRefreshToOriginalOwner() {
        val f = Fixture("101")
        f.session.start()
        f.publish()
        f.entries.single { it.title == "修改头像" }.onClick()
        val before = f.loads
        f.session.stop()
        f.fence.setHost(true, false)
        AvatarChangeFlow.success!!.run()
        assertEquals(before, f.loads)
        f.fence.setHost(true, true)
        f.session.start()
        assertEquals(before + 1, f.loads)
        AvatarChangeFlow.success!!.run()
        assertEquals(before + 1, f.loads)
    }
    @Test fun avatarCallbackCannotRefreshReadonlyTarget() {
        val f = Fixture("101", external = true)
        f.publish()
        val before = f.loads
        assertFalse(f.entries.any { it.title == "修改头像" })
        assertEquals(before, f.loads)
    }
    @Test fun signatureStillUsesItsOriginalEditorAndNoAvatarFlow() {
        val f = Fixture("101")
        assertNotNull(f.actions.signatureAction())
        f.actions.signatureAction()!!.invoke()
        assertEquals(1, f.signatureLaunches)
        assertEquals(0, AvatarChangeFlow.starts)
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
