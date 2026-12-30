package gov.anzong.androidnga.activity.compose.board

import gov.anzong.androidnga.core.board.data.BoardEntity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookmarkGroupFlowTest {
    @get:Rule val tmp = TemporaryFolder()
    private val boards = listOf(7 to 0, 7 to 21, 7 to 22, 8 to 0).map { (f, s) ->
        BoardEntity().apply { fid = f; stid = s; id = "${f}_$s"; name = id }
    }

    @Test fun oldArrayUpgradesAndEmptyGroupsSurviveReloadAndBackupRecovery() {
        val dir = tmp.newFolder()
        val file = dir.resolve("board_bookmark.json")
        file.writeText(ForumBoardRepository.encodeBookmarkBoards(boards))
        val old = ForumBoardRepository.readBookmarkData(dir)
        assertEquals(boards, old.boards)
        assertEquals(boards, old.groups.visible(boards, old.groups.firstId))
        val extra = requireNotNull(old.groups.create("  动漫  "))
        val selected = extra.items.last().id
        val assigned = extra.assign("7_21", selected)
        val groups = requireNotNull(assigned.create("空组"))
        ForumBoardRepository.writeBookmarkBoard(dir, old.boards, groups)
        assertTrue(file.renameTo(dir.resolve("board_bookmark.json.bak")))
        file.writeText("broken")
        val loaded = ForumBoardRepository.readBookmarkData(dir)
        assertEquals(groups, loaded.groups)
        assertEquals(boards, loaded.boards)
        assertEquals(listOf(boards[1]), loaded.groups.visible(loaded.boards, selected))
        assertEquals(listOf(boards[0], boards[2], boards[3]), loaded.groups.visible(loaded.boards, groups.firstId))
        assertEquals(boards, ForumBoardRepository.readBookmarkBoards(dir))
        assertEquals(BookmarkSource.READABLE, loaded.source)
        assertEquals(listOf("动漫", "空组"), loaded.groups.items.drop(1).map { it.name })
        ForumBoardRepository.writeBookmarkBoard(dir, emptyList(), groups)
        val cleared = ForumBoardRepository.readBookmarkData(dir)
        assertEquals(groups.items, cleared.groups.items)
        assertEquals(groups.firstId, cleared.groups.groupOf("7_21"))
    }

    @Test fun renameDeleteAndMovePreserveMembershipWithoutLeakingOtherGroupSlots() {
        val start = BookmarkGroups()
        assertNull(start.create("   "))
        assertNull(start.delete(start.firstId))
        val two = requireNotNull(start.create("游戏"))
        val custom = two.items.last().id
        assertNull(two.create(" 游戏 "))
        assertNull(two.rename(two.firstId, "游戏"))
        val split = two.assign("7_0", custom).assign("7_22", custom)
        val renamed = requireNotNull(split.rename(custom, "电脑"))
        assertEquals(custom, renamed.groupOf("7_0"))
        val list = boards.toMutableList()
        assertFalse(renamed.move(list, custom, 0, 2))
        assertTrue(renamed.move(list, custom, 0, 1))
        assertEquals(listOf(boards[2], boards[1], boards[0], boards[3]), list)
        assertTrue(renamed.move(list, null, 2, 0))
        assertEquals(listOf(boards[0], boards[2], boards[1], boards[3]), list)
        assertEquals(boards, requireNotNull(renamed.delete(custom)).visible(boards, start.firstId))
        assertEquals(boards, requireNotNull(renamed.delete(start.firstId)).visible(boards, custom))
        assertEquals(listOf(boards[2]), renamed.assign("7_0", two.firstId).visible(boards, custom))
    }
}
