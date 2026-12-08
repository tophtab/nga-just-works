package gov.anzong.androidnga.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wiring guards only. Painted geometry and real gestures are covered by instrumented tests. */
class MiuixGithubUpdateFloatingContractTest {
    private val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
    private val ui = File(root, "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/update/MiuixGithubUpdateSheet.kt").readText()

    @Test fun officialFloatingDialogIsTheOnlyUpdateSurface() {
        assertTrue("Use the official detached dialog surface", ui.contains("import top.yukonga.miuix.kmp.window.WindowDialog"))
        assertEquals(1, Regex("\\bWindowDialog\\(").findAll(ui).count())
        assertFalse("The edge-attached sheet surface is retired", ui.contains("WindowBottomSheet"))
        assertFalse("Dialog has no sheet-only header slot", ui.contains("endAction ="))
    }

    @Test fun detachedSurfaceKeepsRealOutsideMarginInsetsAndExistingWideWindowLimit() {
        assertTrue(ui.contains("outsideMargin = DialogDefaults.outsideMargin"))
        assertTrue(ui.contains("defaultWindowInsetsPadding = true"))
        assertTrue("Do not shrink the previous 640dp sheet to the dialog's 420dp default", ui.contains("maxWidth = 640.dp"))
        assertTrue("This is bottom-floating, not a new centered tablet presentation", ui.contains("largeScreen = false"))
        assertTrue(ui.contains("insideMargin = DpSize(24.dp, 24.dp)"))
        assertTrue("Measure the actual outer surface rather than content padding", ui.contains("testTag(\"github_update_floating_surface\")"))
    }

    @Test fun titleAndMoreActionAreInsideTheMeasuredViewportAboveNotesAndFooter() {
        val viewport = ui.indexOf("BoxWithConstraints {")
        val header = ui.indexOf("testTag(\"github_update_header\")")
        val date = ui.indexOf("R.string.github_updater_date")
        val notes = ui.indexOf("MiuixReleaseNotes(")
        val buttons = ui.indexOf("MiuixDialogButtons(")
        assertTrue(viewport >= 0 && header > viewport && date > header && notes > date && buttons > notes)
        assertTrue("The title and 48dp overflow control share one header", ui.contains("verticalAlignment = Alignment.CenterVertically"))
        assertTrue(ui.contains("MiuixTheme.textStyles.title3"))
        assertTrue(ui.contains("testTag(\"github_update_more\")"))
        assertTrue(ui.contains("minWidth = 48.dp") && ui.contains("minHeight = 48.dp"))
        assertTrue(ui.contains("Modifier.weight(1f, fill = false).testTag(\"github_update_notes\")"))
        assertEquals("Only release notes scroll", 1, Regex("verticalScroll\\(").findAll(ui).count())
    }

    @Test fun downwardHeaderDismissalSurvivesWithoutHijackingNotesScrolling() {
        assertTrue("Official floating dialog has no native sheet drag", ui.contains("detectVerticalDragGestures("))
        assertTrue(ui.contains(".dismissOnHeaderDrag(enabled = show, onDismiss = dismiss)"))
        assertTrue(ui.contains("val threshold = 80.dp.toPx()"))
        assertTrue("Reverse movement must subtract, not accumulate multiple short pulls", ui.contains("(distance + delta).coerceAtLeast(0f)"))
        assertTrue(ui.contains("onDragStart = { distance = 0f") && ui.contains("onDragCancel = { distance = 0f }"))
        assertTrue("A completed gesture resets before committing once", ui.contains("val shouldDismiss = distance >= threshold\n                distance = 0f\n                if (shouldDismiss) currentDismiss()"))
        assertTrue(ui.contains("if (!enabled) return@pointerInput"))
        assertTrue("The gesture is attached only to the header", ui.indexOf(".dismissOnHeaderDrag(") < ui.indexOf("R.string.github_updater_date"))
    }

    @Test fun originalStateAndExternalActionOwnershipRemainSingleShot() {
        val request = ui.indexOf("state.requestDismiss()")
        val visible = ui.indexOf("show = state.show", request)
        assertTrue(request >= 0 && visible > request)
        assertTrue(ui.contains("onDismissRequest = dismiss"))
        assertTrue(ui.contains("onDismissFinished = onDismissFinished"))
        assertTrue(ui.contains("state.performAction { onOpen(release.apkUrl) }"))
        assertTrue(ui.contains("if (selected == 0) onOpen(release.releasePageUrl) else onSkip()"))
        assertTrue(ui.contains("if (show && action()) requestDismiss()"))
        assertTrue(ui.contains("if (!pendingDismiss || finished) return"))
        assertTrue("The user requested the overflow menu's official dim/shadow layer", ui.contains("enableWindowDim = true"))
    }

    @Test fun cancelledDragCannotCommitDismissalBeforePointerRelease() {
        val end = ui.substringAfter("onDragEnd = {").substringBefore("        ) { change, delta ->")
        val drag = ui.substringAfter("        ) { change, delta ->").substringBefore("\n        }\n")
        assertTrue("Commit only a completed downward gesture", end.contains("currentDismiss()"))
        assertFalse("Crossing the threshold during MOVE must remain cancellable", drag.contains("currentDismiss()"))
        assertTrue(ui.contains("onDragCancel = { distance = 0f }"))
    }

    @Test fun referenceHeaderIsBalancedAroundTheWholeSurfaceWithoutDuplicateVersionOrNotesLabel() {
        val header = ui.substringAfter(".testTag(\"github_update_header\")")
            .substringBefore("R.string.github_updater_date")
        assertTrue("Balance the 48dp overflow control on both sides", header.contains("Spacer(Modifier.width(48.dp))"))
        assertTrue(header.contains("testTag(\"github_update_title\")"))
        assertTrue(header.contains("textAlign = TextAlign.Center"))
        assertTrue(header.contains("fontWeight = FontWeight.Bold"))
        assertFalse(ui.contains("R.string.github_updater_version"))
        assertFalse(ui.contains("R.string.github_updater_notes_heading"))
        assertTrue("Use the library's readable paragraph role", ui.contains("MiuixTheme.textStyles.paragraph"))
    }
}
