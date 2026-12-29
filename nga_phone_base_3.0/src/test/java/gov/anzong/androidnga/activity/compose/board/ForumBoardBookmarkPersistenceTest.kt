package gov.anzong.androidnga.activity.compose.board

import gov.anzong.androidnga.core.board.data.BoardEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ForumBoardBookmarkPersistenceTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun moveBookmarkPreservesRelativeOrder() {
        val boards = listOf("a", "b", "c", "d").map(::board).toMutableList()

        assertTrue(BookmarkOrder.move(boards, from = 0, to = 2))

        assertEquals(listOf("b", "c", "a", "d"), boards.map { it.id })
    }

    @Test
    fun invalidMoveDoesNotMutateOrder() {
        val boards = listOf("a", "b").map(::board).toMutableList()
        val before = boards.map { it.id }

        assertFalse(BookmarkOrder.move(boards, from = -1, to = 1))
        assertFalse(BookmarkOrder.move(boards, from = 0, to = 2))
        assertEquals(before, boards.map { it.id })
    }

    @Test
    fun stableKeyUsesFidAndStidInsteadOfHistoricalId() {
        val first = board("first")
        val sameBoard = board("other-id").apply {
            fid = first.fid
            stid = first.stid
        }
        val sameHistoricalIdButDifferentBoard = board("first").apply {
            fid += 1
        }

        assertEquals(bookmarkStableKey(first), bookmarkStableKey(sameBoard))
        assertFalse(bookmarkStableKey(first) == bookmarkStableKey(sameHistoricalIdButDifferentBoard))
    }

    @Test
    fun failedOlderWriteCannotRestoreOverNewerMutation() {
        val boards = listOf("a", "b").map(::board).toMutableList()
        val candidate = listOf("b", "a").map(::board)
        BookmarkOrder.move(boards, from = 0, to = 1)

        // A newer action adds a board while the older write is in flight.
        boards.add(board("c"))
        assertFalse(BookmarkOrder.restoreIfCurrent(boards, candidate, listOf("a", "b").map(::board)))
        assertEquals(listOf("b", "a", "c"), boards.map { it.id })

        assertTrue(BookmarkOrder.restoreIfCurrent(boards, boards.toList(), listOf("x").map(::board)))
        assertEquals(listOf("x"), boards.map { it.id })
    }

    @Test
    fun onlyJsonArrayIsAnAuthoritativeEmptyList() {
        assertTrue(ForumBoardRepository.decodeBookmarkBoards("[]").isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            ForumBoardRepository.decodeBookmarkBoards("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForumBoardRepository.decodeBookmarkBoards("   ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForumBoardRepository.decodeBookmarkBoards("null")
        }
    }

    @Test
    fun duplicateStableKeysKeepTheirFirstPosition() {
        val first = board("first")
        val duplicate = board("duplicate").apply {
            fid = first.fid
            stid = first.stid
        }
        val last = board("last")

        val restored = ForumBoardRepository.decodeBookmarkBoards(
            ForumBoardRepository.encodeBookmarkBoards(listOf(first, duplicate, last))
        )

        assertEquals(listOf("first", "last"), restored.map { it.id })
    }

    @Test
    fun fileRoundTripRestoresOrderAfterReload() {
        val directory = temporaryFolder.newFolder("bookmarks")
        val source = listOf("first", "second", "third").map(::board)

        ForumBoardRepository.writeBookmarkBoard(directory, source)
        val restored = ForumBoardRepository.readBookmarkBoards(directory)

        assertEquals(source.map { it.id }, restored.map { it.id })
    }

    @Test
    fun corruptFileIsDistinctFromMissingAndExplicitEmpty() {
        val directory = temporaryFolder.newFolder("corrupt-bookmarks")
        val dataFile = directory.resolve("board_bookmark.json")
        assertEquals(BookmarkSource.MISSING, ForumBoardRepository.readBookmarkData(directory).source)
        dataFile.writeText("   ")
        assertEquals(BookmarkSource.UNREADABLE, ForumBoardRepository.readBookmarkData(directory).source)
        assertEquals("   ", dataFile.readText())
        dataFile.writeText("[]")
        val empty = ForumBoardRepository.readBookmarkData(directory)
        assertEquals(BookmarkSource.READABLE, empty.source)
        assertTrue(empty.boards.isEmpty())
    }

    @Test
    fun validBackupRecoversWhenPrimaryIsCorrupt() {
        val directory = temporaryFolder.newFolder("backup-bookmarks")
        val source = listOf("kept", "in", "order").map(::board)
        ForumBoardRepository.writeBookmarkBoard(directory, source)
        val dataFile = directory.resolve("board_bookmark.json")
        val backupFile = directory.resolve("board_bookmark.json.bak")
        check(dataFile.renameTo(backupFile))
        dataFile.writeText("broken")

        val restored = ForumBoardRepository.readBookmarkBoards(directory)

        assertEquals(source.map { it.id }, restored.map { it.id })
        assertTrue(dataFile.exists())
    }

    private fun grouped(rows: String) =
        """{"boards":$rows,"groups":[{"id":"g","name":"游戏"}],"assignments":{}}"""

    @Test fun invalidRowRejectsTheWholeArrayAndGroupBeforeDeduplication() {
        val dir = temporaryFolder.newFolder()
        val file = dir.resolve("board_bookmark.json")
        val badRows = listOf(
            """{"fid":7}""", """{"name":"甲"}""", """{"fid":0,"stid":0,"name":"甲"}""",
            """{"fid":7,"name":null}""", """{"fid":7,"name":true}""", """{"fid":7,"name":" "}""",
            """{"fid":7,"name":"甲","children":[null]}""", """{"fid":false,"fid":7,"name":"甲"}""",
            """{"fid":18446744073709551623,"name":"甲"}""", "null", "[]", "42",
        ) + listOf("null", "true", "{}", "[]", "1.5", "1e2", "4294967303", "-2147483649", "\"2147483648\"", "\"bad\"")
            .map { """{"fid":7,"stid":$it,"name":"甲"}""" }
        badRows.forEach { bad ->
            val rows = """[{"fid":7,"name":"保留"},$bad]"""
            listOf(rows, grouped(rows)).forEach { raw ->
                file.writeText(raw)
                assertEquals(raw, BookmarkSource.UNREADABLE, ForumBoardRepository.readBookmarkData(dir).source)
                assertEquals(raw, file.readText())
            }
        }
    }

    @Test fun onlyFullyValidBackupCanRecoverBadRowsAndPreserveSignedIds() {
        val dir = temporaryFolder.newFolder()
        val file = dir.resolve("board_bookmark.json")
        val temp = dir.resolve("board_bookmark.json.tmp")
        val backup = dir.resolve("board_bookmark.json.bak")
        val missingIds = """[{"name":"甲"},{"name":"乙"}]"""
        val badGroup = grouped("""[{"fid":9,"name":"保留"},{"fid":9}]""")
        val valid = """[{"fid":"-7","name":"甲"},{"stid":-12,"name":"乙"},{"fid":-2147483648,"stid":"2147483647","name":"丙"}]"""
        listOf(valid, grouped(valid)).forEach { raw ->
            file.writeText(missingIds)
            temp.writeText(badGroup)
            assertEquals(BookmarkSource.UNREADABLE, ForumBoardRepository.readBookmarkData(dir).source)
            assertEquals(missingIds, file.readText())
            assertEquals(badGroup, temp.readText())
            backup.writeText(raw)
            val loaded = ForumBoardRepository.readBookmarkData(dir)
            assertEquals(listOf("-7_0", "0_-12", "-2147483648_2147483647"), loaded.boards.map(::bookmarkStableKey))
            assertEquals(listOf("甲", "乙", "丙"), loaded.boards.map { it.name })
            assertEquals(raw, file.readText())
        }
    }

    @Test fun ioFailureOnStagingFileStopsRecoveryBeforeAnOlderBackup() {
        val dir = temporaryFolder.newFolder()
        val main = dir.resolve("board_bookmark.json").apply { writeText("broken") }
        val temp = dir.resolve("board_bookmark.json.tmp").apply { check(mkdir()) }
        val backup = dir.resolve("board_bookmark.json.bak").apply { writeText("[]") }
        assertEquals(BookmarkSource.UNREADABLE, ForumBoardRepository.readBookmarkData(dir).source)
        assertEquals("broken", main.readText())
        assertTrue(temp.isDirectory)
        assertEquals("[]", backup.readText())
        check(temp.delete())
        assertEquals(BookmarkSource.READABLE, ForumBoardRepository.readBookmarkData(dir).source)
        assertEquals("[]", main.readText())
    }

    private fun board(id: String): BoardEntity {
        return BoardEntity().apply {
            this.id = id
            name = id
            fid = id.hashCode().takeIf { it != 0 } ?: 1
            stid = id.reversed().hashCode().takeIf { it != 0 } ?: 1
        }
    }
}
