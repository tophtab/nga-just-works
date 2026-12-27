package gov.anzong.androidnga.ui.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MiuixPostFavoriteBehaviorTest {
    private val first = """{"data":{"__ROWS":2,"__T__ROWS_PAGE":1,"__T":{"0":{"tid":77,"__P":{"pid":42}}}}}"""
    private val second = """{"data":{"__ROWS":2,"__T__ROWS_PAGE":1,"__T":[{"tid":77,"__P":[]}]}}"""

    @Test fun threadAndIndividualReplyMembershipAreDistinctAndLaterPagesCount() = runBlocking {
        val pages = mutableListOf<Int>()
        assertEquals(mapOf(42 to 1, 0 to 2), findThreadBookmark(77) { page ->
            pages += page
            if (page == 1) first else second
        })
        assertEquals(listOf(1, 2), pages)
        assertEquals(emptyMap<Int, Int>(), findThreadBookmark(99) { if (it == 1) first else second })
        assertEquals(emptyMap<Int, Int>(), findThreadBookmark(77) { """{"error":{"0":"没有符合条件的结果"}}""" })
        assertEquals(emptyMap<Int, Int>(), findThreadBookmark(77) { """{"data":{"__T":[]}}""" })
    }

    @Test fun failedOrLoopingPaginationNeverProvesAbsence() = runBlocking {
        for (invalid in listOf(first, "", "<html>login</html>", """{"error":{"0":"需要登录"}}""")) {
            val result = runCatching { findThreadBookmark(77) { if (it == 1) first else invalid } }
            assertTrue(result.isFailure)
        }
    }

    @Test fun missingPagesAndErrorBodiesMustNotBeTakenAsNotFavorited() = runBlocking {
        for (invalid in listOf(
            """{"data":{"__T":[]},"error":{"0":"请重新登录"}}""",
            """{"data":{"__T":[],"__ROWS":3,"__T__ROWS_PAGE":1}}""",
            """{"data":{"__T":{"0":null},"__ROWS":1,"__T__ROWS_PAGE":1}}""",
        )) {
            assertTrue(runCatching { findThreadBookmark(77) { invalid } }.isFailure)
        }
    }

    @Test fun floorCommandsUseTheObservedPostAndNeverTreatUnknownAsAdd() {
        val index = ReaderBookmark(pages = mapOf(0 to 4, 22 to 3))
        assertEquals(BookmarkCommand.Remove, index.command(22))
        assertEquals(BookmarkCommand.Add, index.command(23))
        assertEquals(BookmarkCommand.Remove, index.command(0))
        assertEquals(BookmarkCommand.Retry, ReaderBookmark(failed = true).command(0))
        assertEquals(BookmarkCommand.Loading, ReaderBookmark().command(0))
        assertFalse(index.copy(pending = true).enabled)
        assertFalse(ReaderBookmark(needsLogin = true).enabled)
    }

    @Test fun theReplyIdIsCarriedIntoBothWireOperations() {
        assertEquals("43", bookmarkFields(100, 43, null)["pid"])
        assertFalse(bookmarkFields(100, 0, null).containsKey("pid"))
        val remove = bookmarkFields(100, 43, 3)
        assertEquals("100_43", remove["tidarray"])
        assertEquals("3", remove["page"])
        assertEquals("100", bookmarkFields(100, 0, 2)["tidarray"])
    }

    @Test fun lookupIncludesLiteralTidFallbackAndDeletedRowsWithoutReadingDisplayFilters() = runBlocking {
        val response = """window.script_muti_get_var_store={"data":{"__ROWS":3,"__T__ROWS_PAGE":35,
            "__T":{"0":{"error":"找不到主题"},"2":{"tid":77,"__P":[]},"4":{"tid":77,"__P":{"pid":37}}}}};"""
        assertEquals(mapOf(0 to 1, 37 to 1), findThreadBookmark(77) { response })
    }

    @Test fun mutationsRequireAPositiveAcknowledgement() {
        for (text in listOf("收藏成功", "操作成功")) {
            assertEquals(text, bookmarkReceipt("""{"data":{"0":"$text"}}"""))
        }
        for (response in listOf("", "<html>操作成功</html>", "{}", """{"data":{"0":"操作失败"}}""",
            """{"error":{"0":"需要登录"},"data":{"0":"操作成功"}}""")) {
            assertTrue(runCatching { bookmarkReceipt(response) }.isFailure)
        }
    }
}
