package gov.anzong.androidnga.activity.compose.board

import android.app.Application
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.DialogWindowProvider
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.MiuixTopicListCallbacks
import gov.anzong.androidnga.ui.miuix.MiuixTopicListPage
import gov.anzong.androidnga.ui.miuix.MiuixTopicListState
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import gov.anzong.androidnga.ui.topic.ClassicTopicListScreen
import gov.anzong.androidnga.ui.topic.TopicListChromeConfig
import gov.anzong.androidnga.ui.topic.TopicListScreenCallbacks
import gov.anzong.androidnga.ui.topic.TopicListUiState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.param.TopicListParam
import top.yukonga.miuix.kmp.theme.MiuixTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookmarkGroupsRenderTest {
    private val vm get() = ForumBoardViewModel

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Suppress("DEPRECATION")
    private fun withWindow(glass: Boolean, check: MiuixComposeTestWindow.(FragmentActivity) -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        val prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(app)
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val original = prefs.getString(key, null)
        MiuixControls.setGlassEnabled(glass, prefs)
        vm.refreshBookmarkBoards()
        val before = ForumBoardRepository.readBookmarkData(app.filesDir)
        try {
            Robolectric.buildActivity(BoardHost::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { window ->
                    WindowRecomposerPolicy.withFactory({ window.recomposer }) { window.check(owner.get()) }
                }
            }
        } finally {
            ForumBoardRepository.writeBookmarkBoard(app.filesDir, before.boards, before.groups)
            vm.refreshBookmarkBoards()
            prefs.edit().putString(key, original).commit()
        }
    }

    private fun nodes(text: String) = dialogNodes().filter { (_, node) ->
        !node.boundsInRoot.isEmpty && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
    }
    private fun label(text: String) = nodes(text).singleOrNull() ?: error("Missing or repeated: $text")
    private fun field() = dialogNodes().single { (_, node) -> node.config.contains(SemanticsActions.SetText) }.second
    private fun MiuixComposeTestWindow.enter(name: String) {
        assertTrue(requireNotNull(field().config[SemanticsActions.SetText].action).invoke(AnnotatedString(name)))
        drawDialogs(6)
    }
    private fun MiuixComposeTestWindow.touch(target: Pair<View, SemanticsNode>, hold: Boolean = false) {
        val (view, node) = target
        val p = node.boundsInRoot.center
        val started = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action, p.x, p.y, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            try { view.dispatchTouchEvent(e) } finally { e.recycle() }
            drawDialogs(if (hold && action == MotionEvent.ACTION_DOWN) 40 else 1)
        }
        drawDialogs()
    }

    private fun withOpenEditor(check: MiuixComposeTestWindow.(BookmarkGroups, String) -> Unit) = withWindow(false) {
        val one = vm.bookmarkGroups.value
        val two = requireNotNull(one.create("原名"))
        assertTrue(vm.editGroups(one, two))
        setContent { NgaMiuixTheme { ForumBoardBookmarkContent(false, vm, false) } }
        drawDialogs()
        touch(label("原名"), hold = true)
        assertEquals("原名", field().config[SemanticsProperties.EditableText].text)
        check(two, two.items.last().id)
    }

    @Test fun staleConfirmCannotUndoAnotherRename() = withOpenEditor { original, id ->
        val latest = requireNotNull(original.rename(id, "新名"))
        assertTrue(vm.editGroups(original, latest))
        drawDialogs()
        touch(label("确认"))
        vm.refreshBookmarkBoards()
        assertEquals(latest, vm.bookmarkGroups.value)
        assertFalse(vm.editGroups(original, requireNotNull(original.delete(id))))
    }

    @Test fun staleImeAndDeleteAreBlockedAfterRenameOrRemoval() {
        for (remove in listOf(false, true)) withOpenEditor { original, id ->
            enter("草稿")
            val latest = requireNotNull(if (remove) original.delete(id) else original.rename(id, "新名"))
            assertTrue(vm.editGroups(original, latest))
            // The old button is still attached before the next frame: the model must reject it.
            assertTrue(requireNotNull(label("删除").second.config[SemanticsActions.OnClick].action).invoke())
            assertEquals(latest, vm.bookmarkGroups.value)
            drawDialogs()
            assertTrue(requireNotNull(field().config[SemanticsActions.OnImeAction].action).invoke())
            drawDialogs()
            assertEquals(latest, vm.bookmarkGroups.value)
            label("分组已更名或删除，请重新打开。")
            assertTrue(label("确认").second.config.contains(SemanticsProperties.Disabled))
            assertTrue(nodes("删除").isEmpty())
            touch(label("取消"))
            assertTrue(nodes("编辑收藏分组").isEmpty())
            vm.refreshBookmarkBoards()
            assertEquals(latest, vm.bookmarkGroups.value)
        }
    }

    @Test fun imeSaveKeepsUnrelatedChanges() = withOpenEditor { original, id ->
        enter("草稿")
        val latest = requireNotNull(original.rename(original.firstId, "其他组"))
        assertTrue(vm.editGroups(original, latest))
        drawDialogs()
        assertTrue(requireNotNull(field().config[SemanticsActions.OnImeAction].action).invoke())
        drawDialogs()
        vm.refreshBookmarkBoards()
        assertEquals(latest.rename(id, "草稿"), vm.bookmarkGroups.value)
    }

    @Test fun editorsUseTheFocusedPrimaryOutlineAndSeparateHelpAndActions() {
        for (glass in listOf(false, true)) for (editing in listOf(false, true)) withWindow(glass) {
            val groups = requireNotNull(BookmarkGroups().create("游戏"))
            val selected = if (editing) groups.items.last() else null
            var primary = 0
            setContent {
                NgaMiuixTheme {
                    primary = MiuixTheme.colorScheme.primary.toArgb()
                    BookmarkGroupSheet(groups, selected, { _, _ -> false }, {})
                }
            }
            drawDialogs()
            val (view, input) = dialogNodes().single { it.second.config.contains(SemanticsActions.SetText) }
            val rect = input.boundsInWindow
            val dp = decor.resources.displayMetrics.density
            val confirm = label("确认").second.boundsInWindow
            val secondary = label(if (editing) "删除" else "取消").second.boundsInWindow
            assertEquals(16f * dp, confirm.top - rect.bottom, 1f)
            assertEquals(secondary.top, confirm.top, 1f)
            assertEquals(20f * dp, confirm.left - secondary.right, 1f)
            assertEquals(secondary.width, confirm.width, 1f)
            if (editing) {
                val hint = label("删除后，组内板块会移至「我的收藏」。").second.boundsInWindow
                assertEquals(rect.left, hint.left, 1f)
                assertEquals(12f * dp, rect.top - hint.bottom, 1f)
            }
            assertTrue(input.config.getOrNull(SemanticsProperties.Focused) == true)
            val window = generateSequence(view) { it.parent as? View }.filterIsInstance<DialogWindowProvider>().first().window
            val root = window.decorView
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            try {
                var result = -1
                PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(PixelCopy.SUCCESS, result)
                for (x in listOf(rect.left.toInt() + 1, rect.right.toInt() - 2)) {
                    assertEquals("glass=$glass edit=$editing x=$x", primary, image.getPixel(x, rect.center.y.toInt()))
                }
            } finally { image.recycle() }
        }
    }

    private fun icon(text: String) = dialogNodes().single { (_, node) ->
        !node.boundsInRoot.isEmpty && node.config.contains(SemanticsActions.OnClick) &&
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true
    }

    // The real home reads UserManager on first composition. Isolate it from account startup tests.
    @Config(instrumentedPackages = ["gov.anzong.androidnga.activity.compose.board"])
    @Test fun classicAndExpressiveGroupDialogsCreateInSharedModel() {
        for (expressive in listOf(false, true)) withWindow(false) { host ->
            AppDatabase.init(RuntimeEnvironment.getApplication())
            vm.addBookmarkBoard("旧板块", 321, 0)
            val drawer = NavigationDrawerFragment()
            host.supportFragmentManager.beginTransaction().add(drawer, "home").commitNow()
            setContent {
                if (expressive) ExpressiveTheme(darkTheme = false, dynamicColor = false) { drawer.NavigationDrawerView() }
                else ClassicTheme(darkTheme = false) { drawer.NavigationDrawerView() }
            }
            drawDialogs()
            touch(icon("更多选项"))
            touch(label("新建收藏分组"))
            val instructions = "长按收藏分组标题以删除或编辑，拖动板块可切换分组"
            label(instructions)
            enter("常用")
            touch(label("确认"))
            vm.refreshBookmarkBoards()
            assertEquals(listOf("我的收藏", "常用"), vm.bookmarkGroups.value.items.map { it.name })
            drawDialogs()
            assertTrue(nodes("新建收藏分组").isEmpty())
            val old = label("旧板块").second.boundsInRoot
            assertTrue("Empty section must appear below the first grid", label("常用").second.boundsInRoot.top >= old.bottom)
            val id = vm.bookmarkGroups.value.items.last().id
            assertTrue(vm.putInGroup("新板块", 322, 0, null, id))
            drawDialogs()
            assertTrue(label("新板块").second.boundsInRoot.top >= label("常用").second.boundsInRoot.bottom)
            touch(label("常用"), hold = true)
            assertTrue(nodes(instructions).isEmpty())
            assertEquals("常用", field().config[SemanticsProperties.EditableText].text)
            enter("常看")
            touch(label("确认"))
            vm.refreshBookmarkBoards()
            drawDialogs()
            touch(label("常看"), hold = true)
            touch(label(host.getString(R.string.delete)))
            vm.refreshBookmarkBoards()
            drawDialogs()
            assertEquals(1, vm.bookmarkGroups.value.items.size)
            assertTrue(nodes("常看").isEmpty())
            assertEquals(1, nodes("旧板块").size)
            assertEquals(1, nodes("新板块").size)
        }
    }

    @Test fun classicAndExpressiveStarsSelectMoveAndRemove() {
        for (expressive in listOf(false, true)) withWindow(false) { activity ->
            val host = activity as BoardHost
            val callbacks = TopicListScreenCallbacks(bookmarkTarget = { host.board })
            val screen: @Composable () -> Unit = {
                ClassicTopicListScreen(host, TopicListUiState(), TopicListChromeConfig(), false, callbacks)
            }
            setContent {
                if (expressive) ExpressiveTheme(darkTheme = false, dynamicColor = false, content = screen)
                else ClassicTheme(darkTheme = false, content = screen)
            }
            drawDialogs()
            touch(icon("添加至收藏板块"))
            touch(icon("取消收藏"))
            assertEquals(2, host.direct)
            val one = vm.bookmarkGroups.value
            val two = requireNotNull(one.create("常用"))
            assertTrue(vm.editGroups(one, two))
            drawDialogs()
            touch(icon("添加至收藏板块"))
            assertEquals("Wait for a group choice", 2, host.direct)
            assertFalse(vm.isBookmarkBoard(186, 24))
            touch(label("常用"))
            vm.refreshBookmarkBoards()
            assertEquals(two.items.last().id, vm.bookmarkGroups.value.groupOf("186_24"))
            touch(icon("取消收藏"))
            touch(label("我的收藏"))
            assertEquals(1, vm.bookmarkBoardsLiveData.value.size)
            assertEquals(one.firstId, vm.bookmarkGroups.value.groupOf("186_24"))
            touch(icon("取消收藏"))
            touch(label("取消收藏"))
            vm.refreshBookmarkBoards()
            assertFalse(vm.isBookmarkBoard(186, 24))
        }
    }

    @Test fun editGroupsFromGridInBothControlStyles() {
        listOf(false, true).forEach { glass -> withWindow(glass) {
            vm.addBookmarkBoard("旧板块", 321, 0)
            setContent { NgaMiuixTheme { ForumBoardBookmarkContent(false, vm, false) } }
            drawDialogs()
            assertTrue(nodes("我的收藏").isEmpty())
            val firstTop = label("旧板块").second.boundsInRoot.top
            val add = label("+新建收藏分组")
            assertTrue(add.second.boundsInRoot.top > label("旧板块").second.boundsInRoot.bottom)
            assertEquals(decor.width / 2f, add.second.boundsInRoot.center.x, 1f)
            touch(add)
            assertEquals("", field().config[SemanticsProperties.EditableText].text)
            enter("  我的收藏  ")
            assertTrue(label("确认").second.config.contains(SemanticsProperties.Disabled))
            enter("游戏")
            touch(label("确认"))
            assertTrue(nodes("旧板块").isEmpty())
            assertTrue(label("游戏").second.config[SemanticsProperties.Selected])
            val id = vm.bookmarkGroups.value.items.last().id
            assertTrue(vm.putInGroup("新板块", 321, 27, null, id))
            drawDialogs()
            label("新板块")
            touch(label("我的收藏"))
            assertTrue(label("旧板块").second.boundsInRoot.top > firstTop)
            assertTrue(nodes("新板块").isEmpty())
            touch(label("游戏"), hold = true)
            assertEquals("游戏", field().config[SemanticsProperties.EditableText].text)
            assertTrue(label("删除").second.boundsInRoot.right < label("确认").second.boundsInRoot.left)
            enter("硬件")
            touch(label("确认"))
            assertTrue(nodes("游戏").isEmpty())
            vm.refreshBookmarkBoards()
            drawDialogs()
            touch(label("硬件"))
            label("新板块")
            touch(label("硬件"), hold = true)
            touch(label("删除"))
            vm.refreshBookmarkBoards()
            drawDialogs()
            assertTrue(nodes("硬件").isEmpty())
            assertTrue(nodes("我的收藏").isEmpty())
            assertEquals(firstTop, label("旧板块").second.boundsInRoot.top, 1f)
            label("新板块")
            touch(label("+新建收藏分组"))
            enter("常用")
            touch(label("确认"))
            assertTrue(label("常用").second.config[SemanticsProperties.Selected])
            label("我的收藏")
        } }
    }

    class BoardHost : FragmentActivity(), MiuixChromeOwner {
        override val miuixChrome = MiuixChromeState()
        override val isMiuixStyle = true
        override val isExpressiveStyle = false
        val board = TopicListParam().apply { fid = 186; stid = 24; title = "星标测试" }
        var direct = 0
        override fun onCreatePanelMenu(featureId: Int, menu: Menu): Boolean {
            if (featureId != Window.FEATURE_OPTIONS_PANEL) return false
            val added = ForumBoardViewModel.isBookmarkBoard(board.fid, board.stid)
            val id = if (added) R.id.menu_remove_bookmark else R.id.menu_add_bookmark
            menu.add(0, id, 0, if (added) "取消收藏" else "添加至收藏板块")
                .setIcon(R.drawable.ic_miuix_favorites).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            return true
        }
        override fun onPreparePanel(featureId: Int, view: View?, menu: Menu) = true
        override fun onMenuItemSelected(featureId: Int, item: MenuItem): Boolean {
            direct++
            if (item.itemId == R.id.menu_remove_bookmark) ForumBoardViewModel.removeBookmarkBoard(board.fid, board.stid)
            else ForumBoardViewModel.addBookmarkBoard(board.title.orEmpty(), board.fid, board.stid)
            return true
        }
    }

    @Test fun starShowsGroupsOnlyWhenAvailableAndNeverDuplicatesABoard() {
        listOf(false, true).forEach { glass -> withWindow(glass) { activity ->
            val host = activity as BoardHost
            val callbacks = MiuixTopicListCallbacks(null, {}, {}, bookmarkTarget = { host.board })
            val state = MiuixTopicListState()
            setContent { NgaMiuixTheme { MiuixTopicListPage(host, state, callbacks) } }
            drawDialogs()
            touch(icon("添加至收藏板块"))
            assertEquals(1, host.direct)
            touch(icon("取消收藏"))
            assertEquals(2, host.direct)
            val one = vm.bookmarkGroups.value
            val two = requireNotNull(one.create("硬件"))
            assertTrue(vm.editGroups(one, two))
            drawDialogs()
            val anchor = icon("添加至收藏板块")
            touch(anchor)
            assertEquals("A group must be selected before adding", 2, host.direct)
            assertFalse(vm.isBookmarkBoard(186, 24))
            assertFalse(label("我的收藏").second.config[SemanticsProperties.Selected])
            val choice = label("硬件")
            assertEquals(glass, anchor.first.rootView === choice.first.rootView)
            touch(choice)
            assertTrue(vm.isBookmarkBoard(186, 24))
            vm.refreshBookmarkBoards()
            assertEquals(two.items.last().id, vm.bookmarkGroups.value.groupOf("186_24"))
            touch(icon("取消收藏"))
            assertTrue(label("硬件").second.config[SemanticsProperties.Selected])
            touch(label("我的收藏"))
            assertEquals(1, vm.bookmarkBoardsLiveData.value.size)
            assertEquals(one.firstId, vm.bookmarkGroups.value.groupOf("186_24"))
            touch(icon("取消收藏"))
            touch(label("取消收藏"))
            assertFalse(vm.isBookmarkBoard(186, 24))
        } }
    }
}
