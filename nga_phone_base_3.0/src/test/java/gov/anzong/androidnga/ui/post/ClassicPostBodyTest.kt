package gov.anzong.androidnga.ui.post

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicPostBodyTest {

    @Test
    fun `round-trips nested BBCode and preserves cursor offsets across visual and source`() {
        val raw = "[quote][b]Post by [uid=42]Alice[/uid] (2026-01-01 12:00)[/b]\nHi [color=red]world[/color][/quote]\nTail"
        val body = ClassicPostBody.parse(raw)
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
    fun `formats selection and expands inline media spans atomically`() {
        val body = ClassicPostBody.parse("Hello world")
        body.format(0, 5, "[b]", "[/b]")
        assertEquals("[b]Hello[/b] world", body.source())

        // Non-empty selection inside [b]Hello[/b] maps start with right=true and end with right=false -> "Hello".
        val source = body.source()
        assertEquals("Hello", source.substring(body.toSource(0, right = true), body.toSource(5, right = false)))

        // Collapsed format activates typing style for subsequent inserted text.
        val typing = ClassicPostBody.parse("Hi ")
        typing.format(3, 3, "[i]", "[/i]")
        typing.replace(3, 0, "NGA")
        assertEquals("Hi [i]NGA[/i]", typing.source())

        body.format(0, 5, "[b]", "[/b]")
        assertEquals("Hello world", body.source())

        val tokens = ClassicInlineMediaSource.parse(
            "Hi [s:ac:喘] [img]./mon_2026/a.jpg[/img]",
            "https://img.nga.cn/attachments",
        )
        assertEquals(2, tokens.size)
        assertTrue(tokens[0].resource.startsWith("file:///android_asset/ac/"))
        assertEquals("https://img.nga.cn/attachments/mon_2026/a.jpg", tokens[1].resource)

        val expanded = ClassicInlineMediaSource.expandSelection(4, 5, listOf(3..10))
        assertArrayEquals(intArrayOf(3, 10), expanded)
    }
}
