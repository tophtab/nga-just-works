package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Host integration guards; action lease behaviour is exercised in the profile owner tests. */
class MiuixHomeProfileActionsContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val source = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt").readText()
    private val compact = source.replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun profileActionsPublishIntoTheSingleHostOnlyWhileDestinationIsSettled() {
        assertTrue(compact.contains("varprofileActionsbyremember{mutableStateOf(emptyList<MiuixDrawerEntry>())}"))
        assertTrue(compact.contains("onActionsChanged={profileActions=it}"))
        assertTrue(compact.contains("if(profileActive)profileActions.forEach"))
        assertTrue(compact.contains("active=profileActive"))
        assertTrue(compact.contains("derivedStateOf{selectedId==\"profile\"&&!navigationPending&&!pager.isScrollInProgress&&pager.settledPage==2&&pager.currentPageOffsetFraction==0f}"))
        assertEquals(1, Regex("MiuixActions\\(").findAll(source).count())
    }

    @Test fun onlyDuplicatedLegacyTopicRoutesAreSuppressedWhenProfileActionsAreAvailable() {
        assertTrue(compact.contains("valprofileHasActions=profileActive&&profileActions.isNotEmpty()"))
        assertTrue(compact.contains("it.title==\"我的主题\"||it.title==\"我的回复\""))
        assertTrue(compact.contains("!profileHasActions||"))
        assertTrue(compact.contains("entries.forEach"))
        assertTrue(compact.contains("badgeCount=notificationCount"))
    }
}
