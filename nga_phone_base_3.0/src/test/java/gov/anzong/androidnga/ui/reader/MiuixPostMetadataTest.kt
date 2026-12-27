package gov.anzong.androidnga.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadRowInfo

class MiuixPostMetadataTest {

    @Test
    fun compactSecondLineUsesTimePostsLocationAndClientIconInOrder() {
        val row = ThreadRowInfo().apply {
            authorid = 42
            postdate = "2026-12-20 10:00"
            postCount = "123"
            fromClientModel = "android"
        }

        val metadata = miuixPostMetadata(row, authorLocation = "北京")

        assertEquals("2026-12-20 10:00 · 123 帖 · 北京", metadata.text)
        assertEquals(resolveClientIconRes("android"), metadata.clientIconRes)
    }

    @Test fun anonymousMetadataDoesNotExposeProfileFields() {
        val row = ThreadRowInfo().apply {
            authorid = 42
            isanonymous = true
            postdate = "12:34"
            postCount = "1843"
        }
        assertEquals("12:34", miuixPostMetadata(row, "北京").text)
    }

    @Test
    fun compactSecondLineDoesNotInventMissingSegments() {
        val row = ThreadRowInfo().apply { postCount = "  " }

        val metadata = miuixPostMetadata(row, authorLocation = null)

        assertEquals("", metadata.text)
        assertEquals(null, metadata.clientIconRes)
    }

    @Test
    fun compactSecondLineKeepsUnknownLocationOutOfTextButRetainsClientIcon() {
        val row = ThreadRowInfo().apply {
            authorid = 42
            postdate = "2026-12-20 10:00"
            fromClientModel = "ios"
        }

        val metadata = miuixPostMetadata(row, authorLocation = "  ")

        assertEquals("2026-12-20 10:00", metadata.text)
        assertEquals(resolveClientIconRes("ios"), metadata.clientIconRes)
        assertFalse(metadata.text.contains("IP"))
        assertTrue(metadata.clientIconRes != null)
    }
}
