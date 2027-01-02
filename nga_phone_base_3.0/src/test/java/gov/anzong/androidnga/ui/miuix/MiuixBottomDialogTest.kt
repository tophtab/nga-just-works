package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.graphics.Insets
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets as ComposeInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import com.alibaba.fastjson2.JSON
import com.justwen.androidnga.ui.compose.miuix.MiuixButtonSurface
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import com.justwen.androidnga.ui.compose.miuix.MiuixDialogButtons
import com.justwen.androidnga.ui.compose.miuix.MiuixJumpSheet
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.glassButtonsEnabled
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.MiuixSearchPage
import gov.anzong.androidnga.activity.compose.SearchModel
import gov.anzong.androidnga.activity.compose.SearchViewModel
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_BOARD
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_TOPIC
import gov.anzong.androidnga.activity.compose.filter.FilterWordViewModel
import gov.anzong.androidnga.activity.compose.filter.FilterRulesPage
import gov.anzong.androidnga.activity.compose.filter.FilterStoreEngine
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.update.GithubReleaseParser
import gov.anzong.androidnga.update.GithubReleaseParserTest
import gov.anzong.androidnga.update.GithubUpdateSheetState
import gov.anzong.androidnga.update.InstallPhase
import gov.anzong.androidnga.update.InstallUi
import gov.anzong.androidnga.update.MiuixGithubUpdateSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.ui.fragment.dialog.BoardSettingsActions
import sp.phone.ui.fragment.dialog.MiuixBoardSettingsSheet
import sp.phone.ui.fragment.dialog.MiuixBoardSettingsState
import sp.phone.ui.fragment.dialog.MiuixInputDialogHost
import sp.phone.ui.fragment.dialog.MiuixInputDialogState
import sp.phone.ui.fragment.dialog.ReaderJump
import sp.phone.ui.fragment.dialog.ReaderJumpContent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixBottomDialogTest {
    @Test fun updateFollowsTheBottomSheetSetting() {
        val release = requireNotNull(GithubReleaseParser.parse(GithubReleaseParserTest.fixture()))
        for (glass in listOf(true, false)) {
            val state = GithubUpdateSheetState()
            val leaves = mutableListOf<Boolean>()
            var skipped = 0
            var finished = 0
            withDialog({
                NgaMiuixTheme(glassControls = glass) {
                    MiuixGithubUpdateSheet(release, state, "2026-11-01", InstallUi(InstallPhase.NOTES),
                        onUpdate = {}, onSelectSource = {}, onLeave = { leaves += it }, onOpen = { false }, onSkip = { skipped++; false },
                        onDismissFinished = { finished++ })
                }
            }) {
                val root = assertSurface("github_update_floating_surface", glass)
                val more = tagged("github_update_more").second
                assertTrue(requireNotNull(more.config[SemanticsActions.OnClick].action).invoke())
                drawDialogs()
                val skip = root.resources.getString(R.string.github_updater_skip)
                val (menuRoot, action) = dialogNodes().single { (_, node) ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == skip } == true
                }
                assertEquals("Only glass menus share the sheet's popup host", glass, menuRoot === root)
                assertTrue(requireNotNull(action.config[SemanticsActions.OnClick].action).invoke())
                drawDialogs()
                assertEquals(1, skipped)
                assertTrue("Failed skip must leave the update sheet open", state.show)
                assertSame(root, assertSurface("github_update_floating_surface", glass))
                drag(root, tagged("github_update_header").second, cancel = true)
                assertTrue("Cancelled gesture leaves the sheet open", leaves.isEmpty() && state.show)
                drag(root, tagged("github_update_header").second, cancel = false)
                assertEquals("Header drag is not explicit download cancellation", listOf(false), leaves)
                assertEquals(1, finished)
            }
        }
    }

    @Test fun updateReleaseNotesScrollWithoutDismissingTheSheet() {
        val payload = JSON.parseObject(GithubReleaseParserTest.fixture()).apply {
            put("body", (1..40).joinToString("\n") { "- Release note $it" })
        }
        val release = requireNotNull(GithubReleaseParser.parse(payload.toJSONString()))
        val state = GithubUpdateSheetState()
        withDialog({
            NgaMiuixTheme(glassControls = true) {
                MiuixGithubUpdateSheet(release, state, "2026-11-01", InstallUi(InstallPhase.NOTES),
                    onUpdate = {}, onSelectSource = {}, onLeave = {}, onOpen = { false }, onSkip = { false }, onDismissFinished = {})
            }
        }) {
            fun notes() = tagged("github_update_notes").second
            fun scroll() = notes().config[SemanticsProperties.VerticalScrollAxisRange].value()
            val root = assertSurface("github_update_floating_surface", glass = true)
            val header = tagged("github_update_header").second.boundsInRoot
            assertEquals(0f, scroll(), 0f)
            drag(root, notes(), cancel = false, distanceDp = -120f)
            assertTrue("Long notes must actually scroll", scroll() > 0f)
            drag(root, notes(), cancel = false, distanceDp = 160f)
            assertTrue("Dragging the notes back to the top cannot dismiss", state.show)
            assertEquals(0f, scroll(), 0f)
            drag(root, notes(), cancel = false, distanceDp = 200f)
            assertTrue("The notes are never a sheet dismiss handle", state.show)
            assertEquals(header, tagged("github_update_header").second.boundsInRoot)
        }
    }

    @Test fun jumpToFloorFollowsTheBottomSheetSetting() {
        for (glass in listOf(false, true)) {
            var buttonGlass: Boolean? = null
            withDialog({
                NgaMiuixTheme(glassControls = glass) {
                    MiuixButtonSurface(onGray = false) {
                        MiuixJumpSheet(true, "Jump", Modifier.testTag("jump"), {}, {}) {
                            val buttons = glassButtonsEnabled
                            SideEffect { buttonGlass = buttons }
                            Box(Modifier.fillMaxWidth().height(140.dp))
                        }
                    }
                }
            }) {
                assertSurface("jump", glass)
                assertEquals("The opening card does not own sheet buttons", glass, buttonGlass)
            }
        }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun addFilterAndActionsFitAboveImeWithAFullHeightHost() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        for (glass in listOf(true, false)) {
            val submissions = mutableListOf<String>()
            val vm = FilterWordViewModel(FilterStoreEngine(onWordsChanged = { _, words ->
                submissions += words.single().keyword.orEmpty()
            }))
            withDialog({
                NgaMiuixTheme(glassControls = glass) {
                    // A modal can be launched below an inset consumer without a resized root.
                    MiuixPage(title = "屏蔽规则", largeTitle = false,
                        modifier = Modifier.consumeWindowInsets(ComposeInsets.ime)) { page ->
                        FilterRulesPage(vm, page)
                    }
                }
            }) {
                clickText(app.getString(R.string.filter_words, 0))
                drawDialogs()
                val add = dialogNodes().single { (_, n) ->
                    n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(app.getString(R.string.filter_add)) == true &&
                        n.config.getOrNull(SemanticsActions.OnClick) != null
                }.second
                assertTrue(add.config[SemanticsActions.OnClick].action!!.invoke())
                drawDialogs()
                val label = app.getString(R.string.filter_save)
                val root = dialogNodes().single { (_, n) -> n.config.getOrNull(SemanticsActions.SetText) != null }.first.rootView
                val field = { dialogNodes().single { (_, n) -> n.config.getOrNull(SemanticsActions.SetText) != null }.second }
                assertTrue(field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("多久时间")))
                for (keyboard in listOf(0, 380, 512, 0)) {
                    root.dispatchApplyWindowInsets(WindowInsets.Builder()
                        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboard))
                        .setVisible(WindowInsets.Type.ime(), keyboard > 0).build())
                    drawDialogs(22)
                    val button = textAction(label).boundsInWindow
                    val editable = field().boundsInWindow
                    assertTrue("$glass/$keyboard: input=$editable, confirm=$button root=${root.height}",
                        editable.height > 24 && editable.bottom <= button.top && button.height >= 44 &&
                            button.bottom <= root.height - maxOf(24, keyboard))
                }
                clickText(label)
                drawDialogs()
                assertEquals(listOf("多久时间"), submissions)
            }
        }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun emptyFilterTipsUseTheSameLeadingInsetAsPopulatedRules() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val vm = FilterWordViewModel(FilterStoreEngine())
        val hint = RuntimeEnvironment.getApplication().getString(R.string.filter_local_users)
        withDialog({
            NgaMiuixTheme { MiuixPage(title = "屏蔽规则", largeTitle = false) { FilterRulesPage(vm, it) } }
        }) {
            val tips = dialogNodes().first { (_, n) -> n.config.getOrNull(SemanticsProperties.Text)
                ?.any { it.text == hint } == true && n.boundsInWindow.width > 0 }.second.boundsInWindow
            assertEquals("Empty rules should use Miuix supporting text", 28f, tips.left, 1f)
            assertTrue("The empty-state note belongs below the tabs", tips.center.y < decor.height / 3f)
        }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun boardToolsEditorsHaveAnIndependentImeBoundary() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        for (glass in listOf(true, false)) {
            for (action in listOf(BoardSettingsActions.ADD_BY_ID, BoardSettingsActions.READ_URL)) {
                val state = MiuixBoardSettingsState(true, "板块", "123", "", "https://bbs.nga.cn/thread.php?fid=123")
                withDialog({
                    NgaMiuixTheme(glassControls = glass) {
                        MiuixPage(title = "", modifier = Modifier.consumeWindowInsets(ComposeInsets.ime)) {
                            MiuixBoardSettingsSheet(action, state, {}, {}, {})
                        }
                    }
                }) {
                    val root = assertSurface("board_settings_floating_surface", glass)
                    val label = app.getString(if (action == BoardSettingsActions.ADD_BY_ID) R.string.board_tools_add else R.string.ok)
                    root.dispatchApplyWindowInsets(WindowInsets.Builder()
                        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 405))
                        .setVisible(WindowInsets.Type.ime(), true).build())
                    drawDialogs(32)
                    val button = textAction(label).boundsInWindow
                    assertTrue("$action/$glass confirm=$button root=${root.height}", button.height >= 44 && button.bottom <= root.height - 405)
                    assertTrue(dialogNodes().any { (_, n) -> n.config.getOrNull(SemanticsActions.SetText) != null &&
                        n.boundsInWindow.height > 24 && n.boundsInWindow.bottom <= button.top })
                }
            }
        }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun settingsFieldAndConfirmationMoveTogetherWithoutLosingDraft() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        for (glass in listOf(true, false)) {
            val confirmed = mutableListOf<String>()
            val request = MiuixSettingsDialogSpec("输入", initialText = "之前",
                confirmation = { value, _ -> confirmed += value; true })
            withDialog({
                NgaMiuixTheme(glassControls = glass) {
                    MiuixPage(title = "", modifier = Modifier.consumeWindowInsets(ComposeInsets.ime)) {
                        MiuixSettingsDialog(request) {}
                    }
                }
            }) {
                val root = assertSurface("settings_floating_dialog", glass)
                val field = dialogNodes().single { it.second.config.getOrNull(SemanticsActions.SetText) != null }.second
                assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("修改后")))
                assertEditorAboveIme(root, "settings_dialog_confirm")
                assertTrue(tagged("settings_dialog_confirm").second.config[SemanticsActions.OnClick].action!!.invoke())
                drawDialogs()
                assertEquals(listOf("修改后"), confirmed)
            }
        }
    }

    private fun MiuixComposeTestWindow.assertEditorAboveIme(root: View, tag: String) {
        for (height in listOf(396, 0)) {
            root.rootView.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
                .setVisible(WindowInsets.Type.ime(), height > 0).build())
            drawDialogs(35)
            val button = tagged(tag).second.boundsInWindow
            val edit = dialogNodes().single { it.second.config.getOrNull(SemanticsActions.SetText) != null }.second.boundsInWindow
            assertTrue("$tag input=$edit confirm=$button ime=$height", edit.height > 24 && edit.bottom <= button.top &&
                button.height >= 44 && button.bottom <= root.rootView.height - height)
        }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun reportAndCommentDialogsKeepTheInputAndFooterAboveTheKeyboard() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val prefs = ContextUtils.getDefaultSharedPreferences(app)
        val key = gov.anzong.androidnga.common.PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val previous = prefs.getString(key, null)
        try {
            for (glass in listOf(true, false)) for (comment in listOf(true, false)) {
                MiuixControls.setGlassEnabled(glass, prefs)
                Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                    val activity = owner.get()
                    val fragment = androidx.fragment.app.DialogFragment().apply { showsDialog = false }
                    activity.supportFragmentManager.beginTransaction().add(fragment, "input").commitNow()
                    MiuixComposeTestWindow(activity).use { window ->
                        val state = MiuixInputDialogState()
                        val view = if (comment) MiuixInputDialogHost.createReplyView(fragment, state) { _, _ -> false }
                        else MiuixInputDialogHost.createTextView(fragment, state) { false }
                        (window.decor as ViewGroup).addView(view, -1, -1)
                        try {
                            window.drawDialogs()
                            val root = tagged("miuix_input_field").first.rootView
                            val label = app.getString(if (comment) R.string.input_dialog_send else android.R.string.ok)
                            val initial = textAction(label).boundsInWindow.bottom
                            for (height in listOf(390, 0)) {
                                root.dispatchApplyWindowInsets(WindowInsets.Builder()
                                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
                                    .setVisible(WindowInsets.Type.ime(), height > 0).build())
                                window.drawDialogs(40)
                                val button = textAction(label).boundsInWindow
                                val input = tagged("miuix_input_field").second.boundsInWindow
                                assertTrue("glass=$glass, comment=$comment: $input/$button", input.height > 24 &&
                                    input.bottom <= button.top && button.height >= 44 && button.bottom <= root.height - height)
                                if (height == 0) assertEquals(initial, button.bottom, 2f)
                            }
                        } finally {
                            MiuixInputDialogHost.detach(view)
                        }
                    }
                }
            }
        } finally {
            prefs.edit().putString(key, previous).commit()
        }
    }

    @Test fun destructiveActionsKeepTheirCompactGap() {
        for (glass in listOf(true, false)) {
            withDialog({
                NgaMiuixTheme(glassControls = glass) {
                    MiuixPage(title = "") {
                        com.justwen.androidnga.ui.compose.miuix.MiuixBottomDialog(show = true, onDismissRequest = {}, onDismissFinished = {}) {
                            MiuixDialogButtons(
                                confirmText = "清除", dismissText = "取消", destructive = true,
                                onConfirm = {}, onDismiss = {},
                            )
                        }
                    }
                }
            }) {
                val cancel = textAction("取消").boundsInRoot
                val confirm = textAction("清除").boundsInRoot
                val density = dialogNodes().first().first.resources.displayMetrics.density
                assertEquals(12f * density, confirm.left - cancel.right, 1f)
                assertEquals(cancel.width, confirm.width, 1f)
            }
        }
    }

    @Test fun jumpFieldAndActionsStayAboveNavigationAndIme() {
        for (glass in listOf(true, false)) {
            val jump = ReaderJump(1, 12, 235, canPage = false, canFloor = true, floorDraft = "123")
            withDialog({
                NgaMiuixTheme(glassControls = glass) {
                    MiuixPage(title = "", modifier = Modifier.consumeWindowInsets(ComposeInsets.ime)) {
                        MiuixJumpSheet(true, "Jump", Modifier.testTag("jump"), {}, {}) {
                            Column {
                                ReaderJumpContent(jump, miuix = true, submit = {})
                                MiuixDialogButtons(confirmText = "Submit", onConfirm = {}, onDismiss = {})
                            }
                        }
                    }
                }
            }) {
                val root = assertSurface("jump", glass)
                fun submitBottom() = textAction("Submit").boundsInRoot.bottom
                val startingBottom = submitBottom()
                for ((navigation, ime) in listOf(24 to 0, 24 to 108, 24 to 0, 0 to 0)) {
                    root.dispatchApplyWindowInsets(WindowInsets.Builder()
                        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
                        .setVisible(WindowInsets.Type.navigationBars(), navigation > 0)
                        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                        .setVisible(WindowInsets.Type.ime(), ime > 0)
                        .build())
                    drawDialogs()
                    assertEquals("glass=$glass nav=$navigation ime=$ime: overlap is consumed once",
                        maxOf(navigation, ime).toFloat(), startingBottom - submitBottom(), 2f)
                    val field = tagged("miuix_input_field").second
                    assertTrue("Editable field stays above the actions", field.boundsInRoot.bottom < submitBottom())
                    assertEquals("123", jump.input.text.toString())
                }
            }
        }
    }

    @Test fun standardJumpRetainsDragDismissalWithoutClosingOnTouchCancel() {
        val open = mutableStateOf(true)
        var requests = 0
        var finished = 0
        withDialog({
            NgaMiuixTheme(glassControls = false) {
                MiuixJumpSheet(open.value, "Jump", Modifier.testTag("jump"),
                    onDismissRequest = { requests++; open.value = false }, onDismissFinished = { finished++ }) {
                    Box(Modifier.fillMaxWidth().height(160.dp))
                }
            }
        }) {
            val (root, title) = dialogNodes().single { (_, node) ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Jump" } == true
            }
            drag(root, title, cancel = true)
            assertEquals(0, requests)
            drag(root, title, cancel = false)
            assertEquals(1, requests)
            assertEquals(1, finished)
        }
    }

    @Test fun confirmationKeepsItsHostThroughExitAndAdoptsTheNextStyleOnReopen() {
        val glass = mutableStateOf(true)
        val open = mutableStateOf(true)
        var finished = 0
        val tag = "miuix_confirmation_floating_surface"
        withDialog({
            NgaMiuixTheme(glassControls = glass.value) {
                MiuixPage("Page", captureContentForBlur = false) {
                    MiuixConfirmationDialog(open.value, "Delete?", "One item", "OK", "Cancel",
                        onConfirm = {}, onNegative = {}, onCancel = {}, onDismissFinished = { finished++ })
                }
            }
        }) {
            for (before in listOf(true, false)) {
                val root = assertSurface(tag, before)
                glass.value = !before
                drawDialogs()
                assertSame("Do not replace an open dialog", root, assertSurface(tag, before))
                open.value = false
                drawDialogs(2)
                assertEquals("An exit is not a finished dismissal", if (before) 0 else 1, finished)
                drawDialogs()
                assertEquals(if (before) 1 else 2, finished)
                assertTrue(dialogNodes().none { it.second.config.getOrNull(SemanticsProperties.TestTag) == tag })
                open.value = true
                drawDialogs()
                assertSurface(tag, !before)
            }
        }
    }

    @Test fun realSearchHistoryConfirmationFollowsTheSwitch() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val history = SearchModel().apply {
            putHistory(SEARCH_MODE_TOPIC, "topic history")
            putHistory(SEARCH_MODE_BOARD, "board history")
        }
        val viewModel = SearchViewModel(SavedStateHandle())
        // Match rememberMiuixPreference's current application, not a previously cached test context.
        val prefs = ContextUtils.getDefaultSharedPreferences(app)
        val tag = "miuix_confirmation_floating_surface"
        MiuixControls.setGlassEnabled(false, prefs)
        withDialog({ MiuixSearchPage(viewModel, onBack = {}, onSearch = { error("Clearing history cannot search") }) }) {
            clickText(app.getString(R.string.miuix_search_clear_history))
            drawDialogs()
            assertSurface(tag, glass = false)
            clickText(app.getString(R.string.search_clear_history_cancel))
            drawDialogs()
            assertEquals(listOf("topic history"), history.getSearchHistory(SEARCH_MODE_TOPIC))

            MiuixControls.setGlassEnabled(true, prefs)
            drawDialogs()
            clickText(app.getString(R.string.miuix_search_clear_history))
            drawDialogs()
            assertSurface(tag, glass = true)
            clickText(app.getString(R.string.search_clear_history_confirm))
            drawDialogs()
            assertEquals(emptyList<String>(), history.getSearchHistory(SEARCH_MODE_TOPIC))
            assertEquals(listOf("board history"), history.getSearchHistory(SEARCH_MODE_BOARD))
        }
    }

    private fun textAction(text: String): SemanticsNode = dialogNodes().single { (_, node) ->
            !node.boundsInRoot.isEmpty && node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }.second

    private fun clickText(text: String) {
        assertTrue(requireNotNull(textAction(text).config[SemanticsActions.OnClick].action).invoke())
    }

    private fun withDialog(content: @Composable () -> Unit, check: MiuixComposeTestWindow.() -> Unit) {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.addOverlay(content)
                window.drawDialogs()
                window.check()
            }
        }
    }

    private fun MiuixComposeTestWindow.drag(root: View, node: SemanticsNode, cancel: Boolean, distanceDp: Float = 120f) {
        val center = node.boundsInRoot.center
        val down = SystemClock.uptimeMillis()
        for (step in 0..12) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                12 -> if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                center.x, center.y + step * distanceDp / 12 * root.resources.displayMetrics.density, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { root.dispatchTouchEvent(event) } finally { event.recycle() }
            drawDialogs(1)
        }
        drawDialogs()
    }

    private fun tagged(tag: String) = dialogNodes().single { it.second.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private fun assertSurface(tag: String, glass: Boolean): View {
        val (root, surface) = tagged(tag)
        val density = root.resources.displayMetrics.density
        val safe = requireNotNull(root.rootWindowInsets).getInsets(
            WindowInsets.Type.navigationBars() or WindowInsets.Type.captionBar(),
        )
        val outside = if (glass) 0f else 12f * density
        val width = minOf(640f * density, root.width - outside * 2 - if (glass) 0 else safe.left + safe.right)
        val dimensions = "root=${root.width}x${root.height}, panel=${surface.size} at ${surface.positionInRoot}"
        assertTrue("The modal root must be laid out: $dimensions", width > 0 && surface.size.height > 0)
        assertEquals("$tag glass=$glass: bottom gap ($dimensions)", if (glass) 0f else safe.bottom + outside,
            root.height - surface.positionInRoot.y - surface.size.height, 2f)
        assertEquals("$tag glass=$glass: outside gutters", width, surface.size.width.toFloat(), 2f)
        return root
    }

}
