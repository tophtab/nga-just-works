package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** New layout/entry-owner wiring. Native geometry and actual actions have separate checks. */
class MiuixProfileCompactInlineContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val base = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer")
    private fun source(file: String) = File(base, file).takeIf(File::isFile)?.readText().orEmpty()
    private fun compact(file: String) = source(file).replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "").replace(Regex("\\s+"), "")

    @Test fun informationPairsUseTwoEqualWidthColumnsAndCompleteWrappingValues() {
        val screen = compact("MiuixMyProfileScreen.kt")
        val content = compact("MiuixMyProfileContent.kt")
        assertTrue("The page uses the real paired info renderer", screen.contains("MiuixMyProfileInfo(details)"))
        assertTrue(content.contains("funMiuixMyProfileInfo(details:MiuixMyProfileDetails)"))
        assertTrue(content.contains("fields.chunked(2).forEachIndexed"))
        assertTrue(content.contains("Modifier.weight(1f).testTag(\"miuix_profile_field_"))
        assertTrue("Odd field keeps the same column width", content.contains("Spacer(Modifier.weight(1f))"))
        assertFalse("Full field values must wrap, not clip or ellipsize", content.contains("maxLines="))
        assertFalse(content.contains("TextOverflow.Ellipsis"))
        for (field in listOf("email", "phone", "group", "postCount", "moneyLabel", "status", "registeredAt", "ipLocation", "mutedTime")) {
            assertTrue("Preserve the field: $field", content.contains("details.$field"))
        }
    }

    @Test fun originalActionsRenderAsDirectPairedButtonsInsideTheProfilePage() {
        val screen = compact("MiuixMyProfileScreen.kt")
        val content = compact("MiuixMyProfileContent.kt")
        assertTrue(screen.contains("varinlineEntriesbyremember{mutableStateOf(emptyList<MiuixDrawerEntry>())}"))
        assertTrue(screen.contains("onEntriesChanged={inlineEntries=it}"))
        assertTrue(screen.contains("MiuixMyProfileActionGrid(inlineEntries)"))
        assertTrue(content.contains("entries.chunked(2).forEachIndexed"))
        assertTrue(content.contains("onClick=entry.onClick"))
        assertTrue(content.contains("minHeight=48.dp"))
        assertTrue(content.contains("testTag(\"miuix_profile_action_"))
        assertFalse("Do not move the More popup itself inside the page", screen.contains("WindowListPopup"))
        assertFalse(content.contains("WindowListPopup"))
    }

    @Test fun retiredShellPublicationCannotLeaveDuplicateProfileMenuEntries() {
        val screen = compact("MiuixMyProfileScreen.kt")
        val home = compact("MiuixHomeScreen.kt")
        val actions = compact("MiuixMyProfileActions.kt")
        assertFalse(screen.contains("onActionsChanged"))
        assertFalse(home.contains("profileActions"))
        assertFalse(home.contains("onActionsChanged"))
        assertFalse(actions.contains("onActionsChanged"))
        assertTrue("Suppress only duplicated profile tools in the active page", home.contains("!profileActive||!(it.title==\"我的主题\"||it.title==\"我的回复\")"))
        assertTrue(home.contains("entries.forEach"))
        assertTrue(home.contains("badgeCount=notificationCount"))
        assertEquals("Keep the one existing host menu for global tools", 1, Regex("MiuixActions\\(").findAll(source("MiuixHomeScreen.kt")).count())
        assertTrue(actions.contains("onEntriesChanged(emptyList())"))
        assertTrue(actions.contains("vallease=fence.capture()?:return"))
    }

    @Test fun legacySectionHeadingsAndRelationshipDescriptionsRemainVisible() {
        val screen = source("MiuixMyProfileScreen.kt")
        val content = source("MiuixMyProfileContent.kt")
        assertTrue(content.contains("Text(\"基础信息\""))
        assertTrue(content.contains("Text(\"声望\""))
        assertTrue(content.contains("表示与 论坛/某版面/某用户 的关系"))
        assertTrue(screen.contains("在以下版面担任版主"))
        assertTrue(content.contains("semantics { heading() }"))
    }
}
