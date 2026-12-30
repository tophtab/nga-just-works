package sp.phone.ui.fragment

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.appcompat.widget.PopupMenu
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.compose.board.ForumBoardRepository
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import gov.anzong.androidnga.ui.topic.TopicListRepository
import gov.anzong.androidnga.ui.topic.TopicListViewModel
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.mvp.model.convert.TopicConvertFactory
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.mvp.model.entity.TopicListInfo
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.task.SubBoardSubscriptionOperations

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SubBoardBookmarkTest {
    private val vm get() = ForumBoardViewModel

    class Host : FragmentActivity(), MiuixChromeOwner {
        override val isMiuixStyle = true
        override val miuixChrome = MiuixChromeState()
        override fun invalidateOptionsMenu() {
            super.invalidateOptionsMenu()
            miuixChrome.invalidateMenu()
        }
    }

    // Use the production Fragment, tab selection and menu dispatch, but no live board requests.
    class Board : TopicListFragment() {
        val children = listOf(
            SubBoard().apply { fid = -18; name = "独立子版"; boardHead = "601" },
            SubBoard().apply { fid = 186; stid = 22; name = "同版专题" },
            SubBoard().apply { stid = 23; name = "独立专题"; type = -1 },
        )
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            viewModel = TopicListViewModel(TopicListRepository(
                domainProvider = { "https://example.invalid" }, getString = { it },
                convertFactory = object : TopicConvertFactory() {
                    override fun getTopicListInfo(js: String?, page: Int) = TopicListInfo().apply {
                        if (js.orEmpty().contains("fid=186&")) subBoardList.addAll(children)
                    }
                },
            ), ioDispatcher = Dispatchers.Unconfined)
        }
        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
            if (activity is Host) super.onCreateView(inflater, container, savedInstanceState) else View(requireContext())
        fun select(key: String) {
            onBoardTabSelected(viewModel.uiState.value.boardOwnerToken, key)
            assertEquals(key, BoardSubTabs.routeKey(requireNotNull(mRequestParam)))
        }
        fun target() = bookmarkTarget()
        fun popup(prepare: Boolean = true) = PopupMenu(requireContext(), requireView()).also {
            requireActivity().onCreatePanelMenu(Window.FEATURE_OPTIONS_PANEL, it.menu)
            if (prepare) requireActivity().onPreparePanel(Window.FEATURE_OPTIONS_PANEL, null, it.menu)
        }
        fun selectMenuItem(item: MenuItem): Boolean =
            requireActivity().onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, item)
        fun actions() = popup().menu.let { (0 until it.size()).map(it::getItem).filter(MenuItem::isVisible) }
        fun star(added: Boolean): MenuItem {
            val action = actions().single { it.itemId == R.id.menu_add_bookmark || it.itemId == R.id.menu_remove_bookmark }
            assertEquals(if (added) R.id.menu_remove_bookmark else R.id.menu_add_bookmark, action.itemId)
            assertEquals(getString(if (added) R.string.menu_remove_bookmark_board else R.string.menu_add_bookmark_board), action.title)
            assertTrue(action.isEnabled)
            return action
        }
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    private fun withBoard(render: Boolean = false, test: Board.(MiuixComposeTestWindow?) -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        val key = PreferenceKey.KEY_BOARD_SUB_TABS
        val prefs = PreferenceUtils.getDefaultPreferences()
        val before = prefs.all[key] as? Boolean
        prefs.edit().putBoolean(key, true).commit()
        vm.refreshBookmarkBoards()
        val saved = ForumBoardRepository.readBookmarkData(app.filesDir)
        try {
            val host = if (render) Host::class.java else FragmentActivity::class.java
            Robolectric.buildActivity(host).setup().use { owner ->
                val board = Board().apply {
                    arguments = Bundle().apply { putParcelable(ParamKey.KEY_PARAM, TopicListParam().apply {
                        fid = 186; title = "主版"; boardHead = "600"
                    }) }
                }
                fun mount(window: MiuixComposeTestWindow?) {
                    owner.get().supportFragmentManager.beginTransaction().add(android.R.id.content, board).commitNow()
                    board.test(window)
                }
                if (render) MiuixComposeTestWindow(owner.get()).use { window ->
                    WindowRecomposerPolicy.withFactory({ window.recomposer }) { mount(window) }
                } else mount(null)
            }
        } finally {
            ForumBoardRepository.writeBookmarkBoard(app.filesDir, saved.boards, saved.groups)
            vm.refreshBookmarkBoards()
            prefs.edit().apply { if (before == null) remove(key) else putBoolean(key, before) }.commit()
        }
    }

    @Test fun pendingSubscriptionDoesNotBlockBookmarkOrRemoveItOnUnsubscribe() = withBoard {
        val session = SubBoardSubscriptionOperations.session()
        val child = children.first()
        // The board header can vary by tab. Subscription changes belong in the sub-board list.
        fun menuIds() = actions().map { it.itemId }.toSet() - R.id.menu_board_head
        val home = menuIds()
        for (tab in listOf("stid=23", "stid=22", "fid=-18")) {
            select(tab)
            assertEquals("Unexpected menu action on $tab", home, menuIds())
            assertTrue(actions().single { it.itemId == R.id.menu_sub_board }.isEnabled)
        }
        val change = requireNotNull(SubBoardSubscriptionOperations.begin(session, 186, child))
        try {
            assertEquals(home, menuIds())
            assertTrue(selectMenuItem(star(false)))
            star(true)
            assertTrue(SubBoardSubscriptionOperations.pending(session, 186, child))
            assertTrue(SubBoardSubscriptionOperations.complete(session, 186, child, change, true))
            assertEquals(home, menuIds())
            star(false)
            vm.refreshBookmarkBoards()
            assertTrue(vm.isBookmarkBoard(-18, 0))
            assertFalse(vm.isBookmarkBoard(186, 0))
        } finally {
            // Confirmations persist across Fragment and Robolectric Activity instances for this account.
            if (SubBoardSubscriptionOperations.pending(session, 186, child)) {
                SubBoardSubscriptionOperations.complete(session, 186, child, change, false)
            } else {
                val restore = requireNotNull(SubBoardSubscriptionOperations.begin(session, 186, child))
                assertTrue(SubBoardSubscriptionOperations.complete(session, 186, child, restore, true))
            }
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun groupPickerOnActualChildTabLeavesParentInItsOriginalGroup() = withBoard(render = true) { host ->
        val window = requireNotNull(host)
        val groups = vm.bookmarkGroups.value
        val split = requireNotNull(groups.create("子版分组"))
        assertTrue(vm.editGroups(groups, split))
        fun click(text: String, icon: Boolean = false) {
            window.drawDialogs()
            val node = dialogNodes().map { it.second }.single {
                !it.boundsInRoot.isEmpty && it.config.contains(SemanticsActions.OnClick) &&
                    if (icon) it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true
                    else it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == text } == true
            }
            assertTrue(requireNotNull(node.config[SemanticsActions.OnClick].action)())
        }
        val add = getString(R.string.menu_add_bookmark_board)
        val remove = getString(R.string.menu_remove_bookmark_board)
        click(add, icon = true)
        click(groups.items.first().name)
        assertTrue(vm.isBookmarkBoard(186, 0))
        select("stid=22")
        click(add, icon = true)
        click("子版分组")
        vm.refreshBookmarkBoards()
        assertEquals("同版专题", vm.bookmarkGroups.value.visible(vm.bookmarkBoardsLiveData.value, split.items.last().id).single().name)
        assertEquals(groups.firstId, vm.bookmarkGroups.value.groupOf("186_0"))
        click(remove, icon = true)
        click(remove)
        vm.refreshBookmarkBoards()
        assertFalse(vm.isBookmarkBoard(186, 22))
        assertTrue(vm.isBookmarkBoard(186, 0))
    }

    @Test fun newlyVisibleChildRemoveCannotReplayOnParent() = withBoard {
        assertTrue(selectMenuItem(star(false)))
        select("stid=22")
        val child = popup().menu
        val remove = child.findItem(R.id.menu_remove_bookmark)
        assertFalse(remove.isVisible)
        assertTrue(selectMenuItem(child.findItem(R.id.menu_add_bookmark)))
        assertTrue(remove.isVisible)
        assertTrue(vm.isBookmarkBoard(186, 22))
        select("fid=186")
        val parent = star(true)
        assertTrue(selectMenuItem(remove))
        vm.refreshBookmarkBoards()
        assertTrue("Replayed child remove deleted parent", vm.isBookmarkBoard(186, 0))
        assertTrue(vm.isBookmarkBoard(186, 22))
        assertTrue(parent.isVisible && remove.isVisible)
    }

    @Test fun reverseStarWorksOnlyInItsOwnMenu() = withBoard {
        val menu = popup().menu
        val add = menu.findItem(R.id.menu_add_bookmark)
        val remove = menu.findItem(R.id.menu_remove_bookmark)
        val other = popup().menu
        assertTrue(selectMenuItem(add))
        assertTrue(vm.isBookmarkBoard(186, 0))
        assertFalse(other.findItem(R.id.menu_remove_bookmark).isVisible)
        assertTrue(remove.isVisible && !add.isVisible)
        assertTrue(selectMenuItem(remove))
        assertFalse(vm.isBookmarkBoard(186, 0))
        assertTrue(add.isVisible && !remove.isVisible)
    }

    @Test fun unpreparedHiddenAndDisabledStarsCannotEditBookmarks() = withBoard {
        val unbound = popup(prepare = false).menu.findItem(R.id.menu_add_bookmark)
        unbound.isVisible = true
        val add = star(false)
        add.isEnabled = false
        assertTrue(selectMenuItem(add))
        assertFalse(vm.isBookmarkBoard(186, 0))
        add.isEnabled = true
        add.isVisible = false
        assertTrue(selectMenuItem(add))
        assertFalse(vm.isBookmarkBoard(186, 0))
        assertTrue(selectMenuItem(unbound))
        assertFalse("Unprepared star added parent", vm.isBookmarkBoard(186, 0))
    }

    @Test fun previousTabMenuCannotRemoveTheParentAfterSwitchingHome() = withBoard {
        assertTrue(selectMenuItem(star(false)))
        select("stid=22")
        assertTrue(selectMenuItem(star(false)))
        val staleRemove = star(true)
        select("fid=186")
        star(true)
        assertTrue(selectMenuItem(staleRemove))
        vm.refreshBookmarkBoards()
        assertTrue("An old child action must not remove the parent", vm.isBookmarkBoard(186, 0))
        assertTrue(vm.isBookmarkBoard(186, 22))
        assertTrue(selectMenuItem(star(true)))
        assertTrue(vm.isBookmarkBoard(186, 22))
        assertFalse(vm.isBookmarkBoard(186, 0))
    }

    @Test fun childCanBeSavedFirstAndEachStarRemovesOnlyItsOwnBoard() = withBoard {
        select("fid=-18")
        val add = star(false)
        assertEquals(-18, target()?.fid)
        assertTrue(selectMenuItem(add))
        vm.refreshBookmarkBoards()
        val child = vm.bookmarkBoardsLiveData.value.single()
        assertEquals("独立子版", child.name)
        assertEquals("601", child.head)
        assertEquals(-18 to 0, child.fid to child.stid)
        assertFalse(vm.isBookmarkBoard(186, 0))
        star(true)
        select("fid=186")
        assertTrue(selectMenuItem(star(false)))
        select("stid=22")
        assertEquals(186 to 22, requireNotNull(target()).let { it.fid to it.stid })
        assertTrue(selectMenuItem(star(false)))
        select("stid=23")
        assertTrue(selectMenuItem(star(false)))
        select("fid=186")
        assertTrue(selectMenuItem(star(true)))
        select("stid=22")
        assertTrue(selectMenuItem(star(true)))
        star(false)
        vm.refreshBookmarkBoards()
        assertEquals(listOf(-18 to 0, 0 to 23), vm.bookmarkBoardsLiveData.value.map { it.fid to it.stid })
        assertTrue(children.all { it.isChecked })
        assertFalse(SubBoardSubscriptionOperations.hasPending(SubBoardSubscriptionOperations.session(), 186))
    }
}
