package gov.anzong.androidnga.ui.post

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostBodyTest {

    @Test
    fun `round-trips nested BBCode and preserves cursor offsets across visual and source`() {
        val raw = "[quote][b]Post by [uid=42]Alice[/uid] (2026-01-01 12:00)[/b]\nHi [color=red]world[/color][/quote]\nTail"
        val body = PostBody.parse(raw)
        assertEquals(raw, body.source())
        assertTrue(body.text().contains("Alice"))
        assertTrue(body.text().contains("Hi world"))

        val tailDisplayIdx = body.text().indexOf("Tail")
        val tailSourceIdx = body.toSource(tailDisplayIdx, right = false)
        assertEquals(raw.indexOf("Tail"), tailSourceIdx)
        assertEquals(tailDisplayIdx, body.toDisplay(tailSourceIdx))

        body.replace(tailDisplayIdx, 4, "Edited")
        assertTrue(body.source().endsWith("\nEdited"))
    }

    @Test
    fun `hideEmptyMetadata projects empty metadata atoms cleanly for Miuix without losing source`() {
        val raw = "[quote][pid=99,1,1]Reply[/pid] Post by [uid=42][/uid] (2026-01-01 12:00)[/quote]"
        val classic = PostBody.parse(raw, hideEmptyMetadata = false)
        assertTrue(classic.text().contains("[uid=42][/uid]"))
        assertEquals(raw, classic.source())

        val miuix = PostBody.parse(raw, hideEmptyMetadata = true)
        assertFalse(miuix.text().contains("[uid=42]"))
        assertEquals(raw, miuix.source())
    }

    @Test
    fun `formats selection and resolves inline media tokens including local previews`() {
        val body = PostBody.parse("Hello world")
        body.format(0, 5, "[b]", "[/b]")
        assertEquals("[b]Hello[/b] world", body.source())

        val source = body.source()
        assertEquals("Hello", source.substring(body.toSource(0, right = true), body.toSource(5, right = false)))

        val typing = PostBody.parse("Hi ")
        typing.format(3, 3, "[i]", "[/i]")
        typing.replace(3, 0, "NGA")
        assertEquals("Hi [i]NGA[/i]", typing.source())

        body.format(0, 5, "[b]", "[/b]")
        assertEquals("Hello world", body.source())

        val tokens = InlineMediaSource.parse(
            source = "Hi [s:ac:喘] [img]./mon_2026/a.jpg[/img] [img]./mon_2026/b.jpg[/img]",
            attachmentsPrefix = "https://img.nga.cn/attachments",
            localPreviews = mapOf("./mon_2026/b.jpg" to "content://media/picker/42"),
        )
        assertEquals(3, tokens.size)
        assertTrue(tokens[0].resource.startsWith("file:///android_asset/ac/"))
        assertEquals("https://img.nga.cn/attachments/mon_2026/a.jpg", tokens[1].resource)
        assertFalse(tokens[1].isLocalPreview)
        assertEquals("content://media/picker/42", tokens[2].resource)
        assertTrue(tokens[2].isLocalPreview)

        val expanded = InlineMediaSource.expandSelection(4, 5, listOf(3..10))
        assertArrayEquals(intArrayOf(3, 10), expanded)
    }
}
