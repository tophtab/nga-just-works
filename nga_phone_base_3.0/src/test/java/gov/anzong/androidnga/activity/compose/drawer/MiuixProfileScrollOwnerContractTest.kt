package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Source connection regressions, not a claim of native fling execution. */
class MiuixProfileScrollOwnerContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val folder = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer")
    private fun source(name: String) = File(folder, name).readText()
    private fun compact(text: String) = text.replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun genericParentScrollBusyMustNotDeactivateTheProfile() {
        val home = compact(source("MiuixHomeScreen.kt"))
        val gate = home.substringAfter("valprofileActive").substringBefore("valscope=")
        assertFalse("A vertical child fling opens a horizontal scroll session with zero horizontal offset", gate.contains("pager.isScrollInProgress"))
        assertTrue("Use the real pager drag signal, not a renamed busy flag", home.contains("valpagerDraggedbypager.interactionSource.collectIsDraggedAsState()"))
        assertTrue(gate.contains("MiuixHomeNavigationPolicy.profileActive("))
        assertTrue(gate.contains("selectedId,navigationPending,pagerDragged,pager.currentPage,pager.settledPage,pager.currentPageOffsetFraction"))
    }

    @Test fun profileMenuRetainsOnlyAccountSwitchesAndLogin() {
        val home = compact(source("MiuixHomeScreen.kt"))
        assertFalse(home.contains("MiuixHomeAccount("))
        val account = compact(source("MiuixProfileAccountMenu.kt")).substringBefore("internalfunaccountLabel")
        assertFalse(account.contains("查看个人资料"))
        assertFalse(account.contains("查看资料或切换账号"))
        assertFalse(home.contains("onAccountClick"))
        assertTrue(account.contains("users.map{\"切换到\${accountLabel(it)}\"}+\"登录账号\""))
        assertTrue(account.contains("isSelected=option<users.size&&option==index"))
        assertTrue(account.contains("UserManager.setActiveIndex(option)"))
        assertFalse(account.contains("option-1"))
        val caller = source("NavigationDrawerFragment.kt").substringAfter("private fun MiuixHome()").substringBefore("private fun getTopAppBarData")
        assertFalse("Retire the unused Miuix-only profile launcher seam", caller.contains("onAccountClick"))
    }

    @Test fun scrollFixCannotRetireAccountSessionOrSignatureSafety() {
        val screen = compact(source("MiuixMyProfileScreen.kt"))
        assertTrue(screen.contains("fence.setHost(active,started.value)"))
        assertTrue(screen.contains("session.setActive(active)"))
        assertTrue(screen.contains("key(state.ownerKey)"))
        assertTrue(screen.contains("valscrollState=rememberLazyListState()"))
        assertTrue(screen.contains("MiuixMyProfileActionGrid(inlineEntries)"))
        assertTrue(compact(source("MiuixMyProfileSignature.kt")).contains("key(displaySignature)"))
        val session = compact(source("MiuixMyProfileSession.kt"))
        assertTrue(session.contains("controller.deactivate()"))
        assertTrue(session.contains("controller.stop()"))
    }
}
