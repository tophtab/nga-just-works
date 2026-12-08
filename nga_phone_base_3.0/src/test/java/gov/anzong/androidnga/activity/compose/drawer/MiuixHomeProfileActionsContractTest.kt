package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** The page owns profile buttons; the single Shell menu retains only global tools. */
class MiuixHomeProfileActionsContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val source = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt").readText()
    private val compact = source.replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun profileActionsDoNotPublishToTheHostAndActiveRequestGateIsUnchanged() {
        assertFalse(compact.contains("profileActions"))
        assertFalse(compact.contains("onActionsChanged"))
        assertTrue(compact.contains("active=profileActive"))
        assertTrue(compact.contains("derivedStateOf{MiuixHomeNavigationPolicy.profileActive("))
        assertTrue(compact.contains("selectedId,navigationPending,pagerDragged,pager.currentPage,pager.settledPage,pager.currentPageOffsetFraction"))
        assertEquals(1, Regex("MiuixActions\\(").findAll(source).count())
    }

    @Test fun profileDuplicateRoutesStayOutOfMoreWhileOtherGlobalToolsRemain() {
        assertTrue(compact.contains("!profileActive||!(it.title==\"我的主题\"||it.title==\"我的回复\")"))
        assertTrue(compact.contains("entries.forEach"))
        assertTrue(compact.contains("badgeCount=notificationCount"))
        assertTrue(compact.contains("homeMenu.filter{it.type!=OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW}"))
    }
}
