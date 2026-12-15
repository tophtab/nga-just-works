package gov.anzong.androidnga.activity.compose.drawer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source ownership guards; device geometry is checked separately, not inferred here. */
class MiuixHomeTitleSpacingContractTest {
    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val source = File(root,
        "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/MiuixHomeScreen.kt",
    ).readText()
    private val bar = compact(source.substringAfter("SmallTopAppBar(").substringBefore("bottomBar = {"))

    private fun compact(text: String) = text
        .replace(Regex("(?s)/\\*.*?\\*/|//[^\\r\\n]*"), "")
        .replace(Regex("\\s+"), "")

    @Test fun titleIsMeasuredByTheNativeTitleSlotInsteadOfTheNavigationSlot() {
        assertTrue(bar.contains("title=title,"))
        assertFalse(bar.contains("title=\"\""))
        assertFalse(bar.contains("navigationIcon={"))
        assertFalse(bar.contains("maxWidth/2"))
    }

    @Test fun horizontalSafeDrawingHasOneOwnerAndTitleKeepsMinimumStartClearance() {
        assertTrue(compact(source).contains("MIUIX_HOME_TITLE_START_PADDING=24.dp"))
        assertTrue(bar.contains("titlePadding=MIUIX_HOME_TITLE_START_PADDING,"))
        assertTrue(bar.contains(
            "modifier=Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),",
        ))
        assertTrue(bar.contains("defaultWindowInsetsPadding=false,"))
        assertTrue(bar.contains("navigationIconPadding=0.dp,"))
    }

    @Test fun nativeActionSlotAndFullWidthTopBarRemainBeforeTheRail() {
        assertTrue(bar.contains("actions={"))
        assertTrue(bar.contains("MiuixActions(buildList{"))
        assertTrue(bar.contains("actionIconPadding=MiuixCardHorizontalMargin,"))
        assertTrue(source.indexOf("SmallTopAppBar(") < source.indexOf("MiuixHomeCategoryRail("))
        assertTrue(source.contains("MiuixChromeTopBar(navigationSurface.chrome)"))
    }
}
