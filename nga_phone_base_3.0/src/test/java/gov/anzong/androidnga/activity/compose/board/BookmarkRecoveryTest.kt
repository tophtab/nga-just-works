package gov.anzong.androidnga.activity.compose.board

import android.app.Application
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.ui.fragment.TopicListFragment
import sp.phone.ui.fragment.dialog.BoardSettingsActions
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = BookmarkRecoveryTest.TestApp::class)
class BookmarkRecoveryTest {
    class TestApp : Application() {
        var overrideDir: File? = null
        override fun getFilesDir(): File = overrideDir ?: super.getFilesDir()
    }

    private val app get() = RuntimeEnvironment.getApplication() as TestApp
    private val file get() = app.filesDir.resolve("board_bookmark.json")
    private val key = PreferenceKey.BOOKMARK_BOARD
    private val legacy = """[{"fid":7,"stid":12,"name":"旧收藏","boardHead":"42"}]"""
    private val broken = """{"boards":[{"fid":9,"name":"保留"}],"groups":[{"id":"g"}],"assignments":{}}"""

    @Before fun setUp() {
        ContextUtils.setApplication(app)
        // A failed refresh intentionally keeps the singleton's last good snapshot.
        app.overrideDir = app.cacheDir.resolve("bookmark-recovery").apply { check(mkdir()) }
        ForumBoardViewModel.refreshBookmarkBoards()
    }

    @After fun tearDown() {
        app.overrideDir = null
        PreferenceUtils.edit().remove(key).commit()
        ForumBoardViewModel.refreshBookmarkBoards()
    }

    @Test fun corruptCandidatesAndLegacySurviveEditsAndRestart() {
        val sources = mapOf(file to broken, file.resolveSibling("${file.name}.tmp") to "{",
            file.resolveSibling("${file.name}.bak") to "not json")
        sources.forEach { (path, raw) -> path.writeText(raw) }
        PreferenceUtils.putData(key, legacy)
        val model = ForumBoardModel()
        val groups = model.groupSnapshot()
        val saved = model.updateGroups(groups, requireNotNull(groups.create("新分组")))
        model.addBookmarkBoard("新板块", 10, 0)
        val result = model.persistBookmarkOrderIfCurrent(model.bookmarkSnapshot())
        ForumBoardModel()
        sources.forEach { (path, raw) -> assertArrayEquals(raw.toByteArray(), path.readBytes()) }
        assertEquals(legacy, PreferenceUtils.getData(key, ""))
        assertFalse(saved)
        assertEquals(BookmarkPersistResult.FAILED, result)
        assertTrue(model.bookmarkSnapshot().isEmpty())
        assertEquals(groups, model.groupSnapshot())

        // Only a complete new source can lift the guard and supersede the preference.
        file.resolveSibling("${file.name}.tmp").writeText("""[{"fid":9,"name":"保留","id":"9"}]""")
        model.reloadBookmarkBoard()
        assertFalse(PreferenceUtils.getDefaultPreferences().contains(key))
        assertTrue(model.updateGroups(groups, requireNotNull(groups.create("恢复后"))))
        val restarted = ForumBoardModel()
        assertEquals(9, restarted.bookmarkSnapshot().single().fid)
        assertEquals("恢复后", restarted.groupSnapshot().items.last().name)
    }

    @Test fun failedRefreshRetainsPublishedBoardsAndGroupsUntilBackupRecovery() {
        val vm = ForumBoardViewModel
        vm.refreshBookmarkBoards()
        val one = vm.bookmarkGroups.value
        val two = requireNotNull(one.create("游戏"))
        assertTrue(vm.editGroups(one, two))
        val id = two.items.last().id
        listOf(7, 8).forEach { assertTrue(vm.putInGroup("板块$it", it, 0, null, id)) }
        vm.awaitPendingPersistence()
        val before = file.readBytes()
        val groups = vm.bookmarkGroups.value
        file.writeText(broken)
        vm.refreshBookmarkBoards()
        assertEquals(listOf(7, 8), vm.bookmarkBoardsLiveData.value.map { it.fid })
        assertEquals(groups, vm.bookmarkGroups.value)
        assertFalse(vm.moveBookmark(0, 1, id))
        assertFalse(vm.putInGroup("板块7", 7, 0, null, one.firstId))
        vm.removeBookmarkBoard(7, 0)
        vm.addBookmarkBoard("新板块", 9, 0)
        assertFalse(BoardSettingsActions.clearFavorites())
        assertEquals(2, vm.bookmarkSizeLiveData.value)
        assertEquals(listOf(7, 8), vm.bookmarkBoardsLiveData.value.map { it.fid })
        assertEquals(groups, vm.bookmarkGroups.value)
        assertEquals(broken, file.readText())
        file.resolveSibling("${file.name}.bak").writeBytes(before)
        vm.refreshBookmarkBoards()
        assertArrayEquals(before, file.readBytes())
        vm.removeBookmarkBoard(7, 0)
        vm.refreshBookmarkBoards()
        assertEquals(listOf(8), vm.bookmarkBoardsLiveData.value.map { it.fid })
        assertEquals(id, vm.bookmarkGroups.value.groupOf("8_0"))
    }

    private fun malformedName() = """[{"fid":9,"name":"X"}]""".encodeToByteArray().apply {
        this[indexOf('X'.code.toByte())] = 0xFF.toByte()
    }

    @Test fun invalidUtf8RecoversFromValidBackup() {
        file.writeBytes(malformedName())
        file.resolveSibling("${file.name}.bak").writeText(legacy)
        assertEquals("旧收藏", ForumBoardModel().bookmarkSnapshot().single().name)
        assertEquals(legacy, file.readText())
    }

    @Test fun invalidUtf8WithoutBackupProtectsLegacyAndLocksEdits() {
        val damaged = malformedName()
        file.writeBytes(damaged)
        PreferenceUtils.putData(key, legacy)
        val model = ForumBoardModel()
        assertEquals(legacy, PreferenceUtils.getData(key, ""))
        assertNull(model.removeAllBookmarkBoard())
        assertArrayEquals(damaged, file.readBytes())
    }

    @Test fun validUtf8ReplacementCharacterRemainsAValidName() {
        val raw = """[{"fid":9,"name":"${'\uFFFD'}"}]"""
        file.writeText(raw)
        file.resolveSibling("${file.name}.bak").writeText(legacy)
        assertEquals("\uFFFD", ForumBoardModel().bookmarkSnapshot().single().name)
        assertEquals(raw, file.readText())
    }

    @Test fun missingIdsCannotRetireLegacyOrAuthorizeAnEdit() {
        val raw = """[{"name":"甲"},{"name":"乙"}]"""
        file.writeText(raw)
        PreferenceUtils.putData(key, legacy)
        val model = ForumBoardModel()
        assertEquals(legacy, PreferenceUtils.getData(key, ""))
        assertNull(model.removeAllBookmarkBoard())
        assertEquals(raw, file.readText())
    }

    @Test fun unavailableFilesDirKeepsVisibleSnapshotLockedUntilSuccessfulReload() {
        val vm = ForumBoardViewModel
        val originalDir = app.filesDir
        val one = vm.bookmarkGroups.value
        val two = requireNotNull(one.create("保留"))
        assertTrue(vm.editGroups(one, two))
        assertTrue(vm.putInGroup("甲", -7, 0, null, two.items.last().id))
        vm.awaitPendingPersistence()
        val before = file.readBytes()
        val groups = vm.bookmarkGroups.value
        app.overrideDir = File.createTempFile("blocked", ".file", app.cacheDir)
        vm.refreshBookmarkBoards()
        app.overrideDir = originalDir
        assertEquals(listOf(-7), vm.bookmarkBoardsLiveData.value.map { it.fid })
        assertEquals(groups, vm.bookmarkGroups.value)
        assertFalse(BoardSettingsActions.clearFavorites())
        vm.addBookmarkBoard("乙", 8, 0)
        assertArrayEquals(before, file.readBytes())
        vm.refreshBookmarkBoards()
        vm.addBookmarkBoard("乙", 8, 0)
        vm.awaitPendingPersistence()
        assertEquals(listOf(-7, 8), ForumBoardModel().bookmarkSnapshot().map { it.fid })
    }

    @Test fun unreadablePrimaryNeverPromotesStaleFilesOrClearsLegacy() {
        val model = ForumBoardModel()
        model.addBookmarkBoard("当前", 9, 0)
        val saved = file.resolveSibling("saved")
        check(file.renameTo(saved) && file.mkdir())
        val stale = listOf("tmp", "bak").map { file.resolveSibling("${file.name}.$it") }
        stale.forEach { it.writeText(legacy) }
        PreferenceUtils.putData(key, legacy)
        model.reloadBookmarkBoard()
        assertTrue(file.isDirectory)
        stale.forEach { assertEquals(legacy, it.readText()) }
        assertEquals(legacy, PreferenceUtils.getData(key, ""))
        assertTrue(model.isBookmarkBoard(9, 0))
        check(file.delete() && saved.renameTo(file))
        assertNull(model.removeAllBookmarkBoard())
        model.reloadBookmarkBoard()
        assertFalse(PreferenceUtils.getDefaultPreferences().contains(key))
        assertEquals(2, model.addBookmarkBoard("新增", 10, 0))
        assertEquals(listOf(9, 10), ForumBoardModel().bookmarkSnapshot().map { it.fid })
    }

    @Test fun malformedGroupFieldsCannotBecomeAuthoritativeThroughJsonCoercion() {
        val malformed = """{"boards":[{"fid":9,"name":"保留"}],"groups":[{"id":"g","name":42}],"assignments":{}}"""
        file.writeText(malformed)
        PreferenceUtils.putData(key, legacy)
        val model = ForumBoardModel()
        model.addBookmarkBoard("新增", 10, 0)
        assertEquals(malformed, file.readText())
        assertEquals(legacy, PreferenceUtils.getData(key, ""))
    }

    // ContextUtils switches to the resumed Activity. Keep its storage in the isolated test directory.
    class RecoveryHost : FragmentActivity() {
        override fun getFilesDir(): File = application.filesDir
    }

    class OfflineBoard : TopicListFragment() {
        override fun initialLoadOnViewCreated() = false
        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
            View(requireContext())
    }

    @Suppress("DEPRECATION")
    @Test fun blockedAddAndRemovalKeepTheCurrentMenuActionVisible() {
        val vm = ForumBoardViewModel
        AppDatabase.init(app)
        Robolectric.buildActivity(RecoveryHost::class.java).setup().use { owner ->
            assertEquals(app.filesDir, ContextUtils.getContext().filesDir)
            val fragment = OfflineBoard().apply {
                arguments = Bundle().apply {
                    putParcelable(ParamKey.KEY_PARAM, TopicListParam().apply { fid = 10; title = "板块" })
                }
            }
            owner.get().supportFragmentManager.beginTransaction().add(android.R.id.content, fragment).commitNow()
            val popup = PopupMenu(owner.get(), fragment.requireView())
            owner.get().onCreatePanelMenu(Window.FEATURE_OPTIONS_PANEL, popup.menu)
            file.writeText(broken)
            vm.refreshBookmarkBoards()
            owner.get().onPreparePanel(Window.FEATURE_OPTIONS_PANEL, null, popup.menu)
            val add = popup.menu.findItem(R.id.menu_add_bookmark)
            val remove = popup.menu.findItem(R.id.menu_remove_bookmark)
            assertTrue(add.isVisible)
            assertTrue(owner.get().onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, add))
            assertTrue(add.isVisible)
            assertFalse(remove.isVisible)
            assertFalse(vm.isBookmarkBoard(10, 0))
            assertEquals(broken, file.readText())
            file.writeText("[]")
            vm.refreshBookmarkBoards()
            assertTrue(owner.get().onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, add))
            assertFalse(add.isVisible)
            assertTrue(remove.isVisible)
            assertTrue(vm.isBookmarkBoard(10, 0))
            file.writeText(broken)
            vm.refreshBookmarkBoards()
            assertTrue(owner.get().onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, remove))
            assertTrue(remove.isVisible)
            assertFalse(add.isVisible)
            assertTrue(vm.isBookmarkBoard(10, 0))
            assertEquals(broken, file.readText())
        }
    }

    @Test fun damagedPrimaryIsNotAnEmptyCollectionEvenWithoutLegacy() {
        file.writeText(broken)
        ForumBoardViewModel.refreshBookmarkBoards()
        assertFalse(BoardSettingsActions.clearFavorites())
        ForumBoardViewModel.addBookmarkBoard("新增", 10, 0)
        assertFalse(ForumBoardViewModel.isBookmarkBoard(10, 0))
        assertEquals(broken, file.readText())
    }

    @Test fun failedLegacyWriteRequiresReloadEvenAfterDirectoryBecomesWritable() {
        PreferenceUtils.putData(key, legacy)
        val directory = app.filesDir
        app.overrideDir = File.createTempFile("blocked", ".file", app.cacheDir)
        val model = ForumBoardModel()
        app.overrideDir = directory
        model.addBookmarkBoard("新板块", 10, 0)
        assertFalse(file.exists())
        assertEquals(legacy, PreferenceUtils.getData(key, ""))
        model.reloadBookmarkBoard()
        assertEquals("42", model.bookmarkSnapshot().single().head)
        assertFalse(PreferenceUtils.getDefaultPreferences().contains(key))
        model.addBookmarkBoard("新板块", 10, 0)
        assertEquals(listOf("7_12", "10_0"), ForumBoardModel().bookmarkSnapshot().map(::bookmarkStableKey))
    }

    @Test fun malformedLegacyCannotBeReplacedByOrdinaryEdits() {
        val badRows = listOf("""{"fid":7}""", """{"stid":2,"name":" "}""", """{"fid":7,"name":42}""",
            """{"name":"错","fid":4294967303}""", """{"name":"错","fid":true}""", """{"name":"错","stid":1.5}""")
        for (raw in listOf("", "broken", "[null]", "[{}]") + badRows.map { """[{"fid":7,"name":"甲"},$it]""" }) {
            PreferenceUtils.putData(key, raw)
            val model = ForumBoardModel()
            val groups = model.groupSnapshot()
            assertFalse(model.updateGroups(groups, requireNotNull(groups.create("新分组"))))
            assertFalse(file.exists())
            assertEquals(raw, PreferenceUtils.getData(key, "missing"))
        }
    }

    @Test fun oldSingleIdsAndHeadsSurviveMigrationAndInvalidAddsCannotBreakReload() {
        PreferenceUtils.putData(key, """[{"fid":"-7","name":"甲","boardKey":{},"boardHead":"头"},{"stid":-12,"name":"乙"}]""")
        val model = ForumBoardModel()
        assertFalse(PreferenceUtils.getDefaultPreferences().contains(key))
        val before = file.readText()
        model.addBookmarkBoard(" ", 9, 0)
        assertEquals(before, file.readText())
        val reloaded = ForumBoardModel().bookmarkSnapshot()
        assertEquals(listOf("-7_0", "0_-12"), reloaded.map(::bookmarkStableKey))
        assertEquals(listOf("甲", "乙"), reloaded.map { it.name })
        assertEquals("头", reloaded.first().head)
    }

    @Test fun explicitEmptyLegacyIsMigratedAndEmptyFileRemainsAuthoritative() {
        PreferenceUtils.putData(key, "[]")
        ForumBoardModel()
        assertEquals("[]", file.readText())
        assertFalse(PreferenceUtils.getDefaultPreferences().contains(key))
        PreferenceUtils.putData(key, legacy)
        val model = ForumBoardModel()
        assertTrue(model.bookmarkSnapshot().isEmpty())
        assertFalse(PreferenceUtils.getDefaultPreferences().contains(key))
        model.addBookmarkBoard("新增", 10, 0)
        assertTrue(ForumBoardModel().isBookmarkBoard(10, 0))
    }

    @Test fun previousVersionBookmarksWithEmptyNameNumericFieldsAndBomSurviveUpgradeAndAllowAdding() {
        val raw = "\uFEFF" + """[
            {"fid":-7,"stid":0,"id":-7,"name":"","head":3593852,"type":0},
            {"fid":485,"stid":0,"id":"485","name":"篮球","type":0},
            {"name":"旧子版","boardKey":{"fid":0,"stid":123},"boardHead":99}
        ]"""
        file.writeText(raw)
        val model = ForumBoardModel()
        assertEquals(listOf("-7_0", "485_0", "0_123"), model.bookmarkSnapshot().map(::bookmarkStableKey))
        assertEquals(listOf("-7", "篮球", "旧子版"), model.bookmarkSnapshot().map { it.name })
        assertEquals(listOf("3593852", null, "99"), model.bookmarkSnapshot().map { it.head })

        assertEquals(4, model.addBookmarkBoard("新收藏", 10, 0))
        val reloaded = ForumBoardModel().bookmarkSnapshot()
        assertEquals(listOf("-7_0", "485_0", "0_123", "10_0"), reloaded.map(::bookmarkStableKey))
    }

    @Suppress("DEPRECATION")
    @Test fun addingBookmarkWithBlankTitleInTopicListFallsBackToNonBlankName() {
        val vm = ForumBoardViewModel
        file.writeText("[]")
        vm.refreshBookmarkBoards()
        AppDatabase.init(app)
        Robolectric.buildActivity(RecoveryHost::class.java).setup().use { owner ->
            val fragment = OfflineBoard().apply {
                arguments = Bundle().apply {
                    putParcelable(ParamKey.KEY_PARAM, TopicListParam().apply { fid = 54321; title = "" })
                }
            }
            owner.get().supportFragmentManager.beginTransaction().add(android.R.id.content, fragment).commitNow()
            val popup = PopupMenu(owner.get(), fragment.requireView())
            owner.get().onCreatePanelMenu(Window.FEATURE_OPTIONS_PANEL, popup.menu)
            owner.get().onPreparePanel(Window.FEATURE_OPTIONS_PANEL, null, popup.menu)
            val add = popup.menu.findItem(R.id.menu_add_bookmark)
            assertTrue(add.isVisible)
            assertTrue(owner.get().onMenuItemSelected(Window.FEATURE_OPTIONS_PANEL, add))
            assertTrue(vm.isBookmarkBoard(54321, 0))
            vm.awaitPendingPersistence()
            assertEquals("54321", ForumBoardModel().bookmarkSnapshot().single().name)
        }
    }
}
