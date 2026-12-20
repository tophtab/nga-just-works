package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.*
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.*

class ReplyRefreshPolicyTest {
    private val query = ArticleQuery(12345, 0, 0, 0)
    private fun page(generation: Long, number: Int) = ThreadData().apply {
        val row = ThreadRowInfo().apply { tid = query.tid; pid = 50000 + number; lou = number * 20 }
        rowList = mutableListOf(row)
        threadInfo = ThreadPageInfo().apply { tid = query.tid }
        pagingInfo = ArticlePagingInfo(query = query, source = ArticleSource.READ_PHP,
            resolvedTid = query.tid, requestedPage = number, effectivePage = number,
            pageSize = 20, totalPages = 12, totalRows = 240,
            pageBasis = ArticlePageBasis.REPORTED, canEstimateFloorPage = true,
            generation = generation)
    }

    @Test fun replyRejectsEveryOldPageAndHandoffWhileKeepingSelectionAndEnvironment() {
        val reader = ArticleReaderSession(query, 4)
        reader.ensureEnvironment("account", false, null, "https://example.invalid", 4)
        val oldKeys = (1..12).map(reader::key)
        assertEquals(2, reader.adopt(reader.key(4), page(reader.state().generation, 4), true))
        val before = reader.state()
        assertTrue(reader.invalidatePagesForReply(query.tid))
        val after = reader.state()
        assertEquals(before.generation + 1, after.generation)
        assertEquals(4, after.currentPage)
        assertEquals(before.source, after.source)
        assertEquals(before.owner, after.owner)
        assertEquals(before.pageSize, after.pageSize)
        assertNull(after.paging)
        assertNull(after.pendingAnchor)
        assertNull(reader.takeHandoff(before.generation, 4))
        for (key in oldKeys) {
            assertFalse(reader.accepts(key))
            assertEquals(0, reader.adopt(key, page(before.generation, key.page), true))
        }
        assertEquals(2, reader.adopt(reader.key(4), page(after.generation, 4), true))
    }

    @Test fun aDifferentThreadOrNonFullQueryDoesNotInvalidateAnything() {
        for (candidate in listOf(query, ArticleQuery(query.tid, 6789, 0, 0),
                ArticleQuery(query.tid, 0, 42, 0), ArticleQuery(query.tid, 0, 0, 1))) {
            val reader = ArticleReaderSession(candidate, 4)
            val before = reader.state()
            val tid = if (candidate == query) query.tid + 1 else query.tid
            assertFalse(reader.invalidatePagesForReply(tid))
            assertSame(before, reader.state())
        }
    }
}
