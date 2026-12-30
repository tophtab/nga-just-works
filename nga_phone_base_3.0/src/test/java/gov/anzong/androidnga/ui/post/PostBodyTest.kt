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

        val emptyBold = "Hi [b][/b]!"
        assertEquals("Hi [b][/b]!", PostBody.parse(emptyBold, hideEmptyMetadata = false).text())
        val miuixEmpty = PostBody.parse(emptyBold, hideEmptyMetadata = true)
        assertEquals("Hi !", miuixEmpty.text())
        assertEquals(emptyBold, miuixEmpty.source())
    }

    @Test
    fun `measures inline emoticons and responsive format columns matching 6_5_1`() {
        assertEquals(180 to 135, InlineEmoticonSizer.measure(80, 60, "ac/ac0.png", 60, 3f, 900))
        assertEquals(144 to 144, InlineEmoticonSizer.measure(48, 48, "dt/dt0.png", 60, 3f, 900))
        assertEquals(120 to 90, InlineEmoticonSizer.measure(80, 60, "ac/ac0.png", 60, 3f, 120))

        listOf(
            Triple(400f, 1f, 4),
            Triple(300f, 1f, 3),
            Triple(360f, 1.5f, 2),
            Triple(100f, 1f, 1),
        ).forEach { (width, scale, expected) ->
            assertEquals("width=$width scale=$scale", expected, editorFormatColumns(width, scale))
        }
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

    @Test
    fun `keeps collapse and url BBCode tags visible and editable in visual mode`() {
        val raw = "[quote][b]Post by [uid=42]Alice[/uid] (2026-01-01 12:00)[/b]\n" +
            "[collapse=剧透][b]重点[/b] [img]./mon_2026/a.jpg[/img][/collapse]\n" +
            "[url=https://nga.178.com]链接[/url][/quote]"
        val body = PostBody.parse(raw, hideEmptyMetadata = true)
        assertEquals(raw, body.source())
        assertTrue(body.text().contains("[collapse=剧透]"))
        assertTrue(body.text().contains("[/collapse]"))
        assertTrue(body.text().contains("[url=https://nga.178.com]链接[/url]"))
        assertFalse(body.text().contains("[b]重点[/b]"))

        // Deleting inner text inside [collapse] does not destroy the visible collapse tags.
        val simple = PostBody.parse("[collapse=标题]旧内容[/collapse]")
        val innerStart = simple.text().indexOf("旧内容")
        simple.replace(innerStart, 3, "")
        simple.replace(innerStart, 0, "新内容")
        assertEquals("[collapse=标题]新内容[/collapse]", simple.source())
    }

    @Test
    fun `source-mode format wrapping preserves inner selection and places empty cursor inside tags`() {
        // Non-empty selection: wrapping "hello" in "[code]" / "[/code]" keeps "hello" selected.
        assertEquals(6 to 11, InlineMediaEditText.computeWrappedSelectionRange(0, 5, "[code]".length, 18))
        // Chained second format on selected "hello": "[code][b]hello[/b][/code]" keeps inner selection.
        assertEquals(9 to 14, InlineMediaEditText.computeWrappedSelectionRange(6, 11, "[b]".length, 25))
        // Empty selection (cursor): cursor lands between opening and closing tags.
        assertEquals(8 to 8, InlineMediaEditText.computeWrappedSelectionRange(3, 3, "[img]".length, 14))
    }

    @Test
    fun `parses case-insensitive emoticons and drains load queue across synchronous cache hits`() {
        val tokens = InlineMediaSource.parse(
            source = "[s:ac:blink][s:ac:goodjob][S:AC:上][s:ac:中枪][s:dt:roll]",
        )
        assertEquals(5, tokens.size)
        assertEquals("file:///android_asset/ac/ac2.png", tokens[2].resource)
        assertEquals("ac/ac2.png", tokens[2].emoticonAssetPath)
        assertEquals("file:///android_asset/dt/dt01.png", tokens[4].resource)

        // Synchronous completion (Coil memory cache hit) must not leak active slots past maxConcurrent=2.
        val disposed = mutableListOf<String>()
        val loaded = mutableListOf<String>()
        val scheduler = InlineMediaLoadQueue<String>(maxConcurrent = 2) { disposed += it }
        tokens.forEach { assertTrue(scheduler.enqueue(it)) }
        scheduler.pump { token, _, onFinish ->
            loaded += token.source
            onFinish() // fires synchronously before returning the handle
            "handle:${token.start}"
        }
        assertEquals(tokens.map { it.source }, loaded)
        assertEquals(0, scheduler.activeCount())
        assertEquals(0, scheduler.queuedCount())
        assertTrue(disposed.isEmpty())

        // Async completion enforces maxConcurrent, drains remaining tokens, and isolates clear().
        val pendingCallbacks = mutableListOf<Pair<String, () -> Unit>>()
        val asyncLoaded = mutableListOf<String>()
        tokens.forEach { assertTrue(scheduler.enqueue(it)) }
        scheduler.pump { token, _, onFinish ->
            asyncLoaded += token.source
            pendingCallbacks += token.source to onFinish
            "async:${token.start}"
        }
        assertEquals(2, asyncLoaded.size)
        assertEquals(2, scheduler.activeCount())
        assertEquals(3, scheduler.queuedCount())

        // Complete the first two async loads; remaining tokens drain in order.
        pendingCallbacks[0].second()
        assertEquals(3, asyncLoaded.size)
        pendingCallbacks[1].second()
        assertEquals(4, asyncLoaded.size)

        // Clearing disposes active handles and ignores late callbacks from the old generation.
        val staleCallback = pendingCallbacks[2].second
        scheduler.clear()
        assertEquals(0, scheduler.activeCount())
        assertEquals(0, scheduler.queuedCount())
        assertEquals(2, disposed.size)
        staleCallback()
        assertEquals(4, asyncLoaded.size)
    }
}
