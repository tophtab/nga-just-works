package gov.anzong.androidnga.ui.post

import android.app.Application
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.QuoteSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.widget.EditText
import androidx.core.content.ContextCompat
import gov.anzong.androidnga.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuoteCardSpansTest {

    private fun newEditor(body: PostBody): EditText =
        EditText(RuntimeEnvironment.getApplication()).apply {
            setText(body.text())
        }

    private fun quoteCardSpans(editor: EditText): List<QuoteCardSpan> {
        val text = editor.text!!
        return text.getSpans(0, text.length, QuoteCardSpan::class.java)
            .sortedWith(compareBy({ text.getSpanStart(it) }, { text.getSpanEnd(it) }, { spanPriority(text, it) }))
    }

    private fun spanPriority(text: Spanned, span: Any): Int =
        (text.getSpanFlags(span) and Spanned.SPAN_PRIORITY) ushr Spanned.SPAN_PRIORITY_SHIFT

    private fun chipSpans(editor: EditText): List<QuoteMetadataChipSpan> {
        val text = editor.text!!
        return text.getSpans(0, text.length, QuoteMetadataChipSpan::class.java)
            .sortedWith(compareBy({ text.getSpanStart(it) }, { text.getSpanEnd(it) }))
    }

    @Test
    fun nestedQuotesAssignExactDepthsAndPriorities() {
        val raw = "[quote][b]Post by [uid=10]Outer[/uid] (2026-01-01 10:00)[/b]\n" +
            "[quote][b]Post by [uid=20]Mid[/uid] (2026-01-01 10:01)[/b]\n" +
            "[quote][b]Post by [uid=30]Inner[/uid] (2026-01-01 10:02)[/b]\nDeep[/quote][/quote][/quote]"
        val body = PostBody.parse(raw, hideEmptyMetadata = true)
        val editor = newEditor(body)
        PostFormatSpans(miuixQuoteCards = true).apply(editor, body, Color.BLUE)

        val text = editor.text!!
        val cards = quoteCardSpans(editor)
        assertEquals(3, cards.size)
        // Priority is maxOf(1, 255 - depth), so depth 1 -> 254, depth 2 -> 253, depth 3 -> 252.
        val prioritiesByStart = cards.map { text.getSpanStart(it) to spanPriority(text, it) }
        assertEquals(listOf(254, 253, 252), prioritiesByStart.map { it.second })

        // Bold marks used as attribution headers must be suppressed (no plain StyleSpan(BOLD) on the full header).
        val boldSpans = text.getSpans(0, text.length, StyleSpan::class.java).filter { it.style == Typeface.BOLD }
        assertEquals(listOf("Outer", "Mid", "Inner"), boldSpans.map {
            text.substring(text.getSpanStart(it), text.getSpanEnd(it))
        }.sortedBy { text.indexOf(it) })

        // Three "发布者" chips.
        val chips = chipSpans(editor)
        assertEquals(3, chips.size)
    }

    @Test
    fun identicalRangeQuotesPreserveDepthAndNearestQuoteTieBreaking() {
        val raw = "[quote][quote][pid=123,1,1]Reply[/pid] [b]Post by [uid=42]Alice[/uid] (2026-01-01 12:00)[/b]\nBody[/quote][/quote]"
        val body = PostBody.parse(raw, hideEmptyMetadata = true)
        val quotes = body.marks().filter { it.kind == "quote" }
        assertEquals(2, quotes.size)
        assertEquals(quotes[0].start, quotes[1].start)
        assertEquals(quotes[0].end, quotes[1].end)

        val editor = newEditor(body)
        PostFormatSpans(miuixQuoteCards = true).apply(editor, body, Color.BLUE)

        val text = editor.text!!
        val cards = text.getSpans(0, text.length, QuoteCardSpan::class.java)
        assertEquals(2, cards.size)
        // First quote in marks gets depth 1 (priority 254), second identical-range quote gets depth 2 (priority 253).
        val priorities = cards.map { spanPriority(text, it) }.sortedDescending()
        assertEquals(listOf(254, 253), priorities)

        // Both Reply target chip and header-label chip must be produced (nearestQuote resolves to the second identical-range quote consistently for both bold and pid).
        val chips = chipSpans(editor)
        assertEquals(2, chips.size)
        val chipTexts = chips.map { text.substring(text.getSpanStart(it), text.getSpanEnd(it)) }
        assertEquals(listOf("Reply", "Post by"), chipTexts)
    }

    @Test
    fun untitledQuotesWithPidAndTidTargetsRenderTargetChips() {
        val raw = "[quote][pid=555,1,1]Reply[/pid] Untitled reply quote[/quote]\n" +
            "[quote][tid=777]Topic[/tid] Untitled topic quote[/quote]\n" +
            "[quote][pid=0,0,0]Reply[/pid] Unlinked zero pid[/quote]\n" +
            "[quote][tid=-5]Topic[/tid] Unlinked negative tid[/quote]"
        val body = PostBody.parse(raw, hideEmptyMetadata = true)
        val editor = newEditor(body)
        PostFormatSpans(miuixQuoteCards = true).apply(editor, body, Color.BLUE)

        val text = editor.text!!
        val chips = chipSpans(editor)
        assertEquals(4, chips.size)
        assertEquals(listOf("Reply", "Topic", "Reply", "Topic"), chips.map {
            text.substring(text.getSpanStart(it), text.getSpanEnd(it))
        })
        assertEquals(4, quoteCardSpans(editor).size)
    }

    @Test
    fun standaloneBoldHeadersAndRawReplyTopicTagsAreHandled() {
        val raw = "[b][pid=101,1,1]Reply[/pid] Post by [uid=88]Bob[/uid] (2026-02-02 08:30)[/b]\n" +
            "[b]Reply to [Reply][/b]\n" +
            "[quote][Topic] Raw topic inside quote[/quote]\n" +
            "[b]Plain bold outside quote[/b]"
        val body = PostBody.parse(raw, hideEmptyMetadata = true)
        val editor = newEditor(body)
        PostFormatSpans(miuixQuoteCards = true).apply(editor, body, Color.BLUE)

        val text = editor.text!!
        // Standalone attribution header + bare standalone [Reply] bold header + regular [quote] = 3 QuoteCardSpans.
        val cards = quoteCardSpans(editor)
        assertEquals(3, cards.size)

        // Plain bold outside quote remains a regular StyleSpan(BOLD).
        val plainStart = text.indexOf("Plain bold outside quote")
        val plainEnd = plainStart + "Plain bold outside quote".length
        val boldSpans = text.getSpans(plainStart, plainEnd, StyleSpan::class.java)
        assertTrue(boldSpans.any { it.style == Typeface.BOLD && text.getSpanStart(it) == plainStart && text.getSpanEnd(it) == plainEnd })

        // Chips: [pid] Reply, Post by, Reply to [Reply].
        val chips = chipSpans(editor)
        assertEquals(3, chips.size)
        assertEquals(listOf("Reply", "Post by", "Reply to [Reply]"), chips.map {
            text.substring(text.getSpanStart(it), text.getSpanEnd(it))
        })
    }

    @Test
    fun linkedAndUnlinkedUidSpansPreserveFirstMatchBehavior() {
        val raw = "[quote][b]Post by [uid=42]LinkedUser[/uid] (2026-01-01 12:00)[/b][/quote]\n" +
            "[quote][b]Post by [uid=-1]AnonUser[/uid] (2026-01-01 12:01)[/b][/quote]\n" +
            "[quote][b]Post by [uid=000]ZeroUser[/uid] (2026-01-01 12:02)[/b][/quote]\n" +
            "[quote][b]Post by NoUidUser (2026-01-01 12:03)[/b][/quote]"
        val body = PostBody.parse(raw, hideEmptyMetadata = true)
        // Add a second uid mark with the same range as AnonUser (first match is uid=-1 -> unlinked, second is uid=99 -> linked).
        val anonUid = body.marks().first { it.kind == "uid" && it.open == "[uid=-1]" }
        (body.marks() as MutableList<PostBody.Mark>).add(
            PostBody.Mark("[uid=99]", "[/uid]", anonUid.start, anonUid.end),
        )

        val editor = newEditor(body)
        val linkColor = ContextCompat.getColor(editor.context, R.color.miuix_quote_link)
        val authorColor = ContextCompat.getColor(editor.context, R.color.miuix_quote_author)
        PostFormatSpans(miuixQuoteCards = true).apply(editor, body, Color.BLUE)

        val text = editor.text!!
        fun authorColorFor(name: String): Int {
            val start = text.indexOf(name)
            val end = start + name.length
            return text.getSpans(start, end, ForegroundColorSpan::class.java)
                .single { text.getSpanStart(it) == start && text.getSpanEnd(it) == end }
                .foregroundColor
        }

        assertEquals(linkColor, authorColorFor("LinkedUser"))
        assertEquals(authorColor, authorColorFor("AnonUser"))
        assertEquals(authorColor, authorColorFor("ZeroUser"))
        assertEquals(linkColor, authorColorFor("NoUidUser"))
    }

    @Test
    fun classicEditorModeIsUnchanged() {
        val raw = "[quote][b]Post by [uid=42]Alice[/uid] (2026-01-01 12:00)[/b]\nHello[/quote]"
        val body = PostBody.parse(raw, hideEmptyMetadata = false)
        val editor = newEditor(body)
        PostFormatSpans(miuixQuoteCards = false).apply(editor, body, Color.RED)

        val text = editor.text!!
        assertEquals(0, quoteCardSpans(editor).size)
        assertEquals(0, chipSpans(editor).size)
        val classicQuotes = text.getSpans(0, text.length, QuoteSpan::class.java)
        assertEquals(1, classicQuotes.size)
        assertEquals(Color.RED, classicQuotes[0].color)
        val boldSpans = text.getSpans(0, text.length, StyleSpan::class.java).filter { it.style == Typeface.BOLD }
        assertEquals(1, boldSpans.size)
        assertFalse(text.getSpans(0, text.length, RelativeSizeSpan::class.java).isNotEmpty())
    }

    @Test
    fun quoteMarkIndexMatchesNaiveReferenceOnComplexAndAdversarialMarks() {
        val body = buildSyntheticMultiQuotePost(200)
        // Also construct an identical-range + crossing + empty + duplicate-uid mark list.
        val marks = ArrayList(body.marks())
        val firstQuote = marks.first { it.kind == "quote" }
        // Add an identical-range quote after firstQuote.
        marks.add(PostBody.Mark("[quote]", "[/quote]", firstQuote.start, firstQuote.end))
        // Add a crossing bold mark spanning across quote boundary.
        marks.add(PostBody.Mark("[b]", "[/b]", maxOf(0, firstQuote.start - 1), firstQuote.end + 1))

        val index = PostFormatSpans.QuoteMarkIndex.build(marks)

        fun naiveContains(parent: PostBody.Mark, child: PostBody.Mark): Boolean =
            parent.start <= child.start && parent.end >= child.end

        fun naiveQuoteDepth(quote: PostBody.Mark): Int {
            var depth = 1
            var before = true
            for (candidate in marks) {
                if (candidate === quote) {
                    before = false
                    continue
                }
                if (candidate.kind != "quote" || !naiveContains(candidate, quote)) continue
                if (candidate.start < quote.start || candidate.end > quote.end || before) depth++
            }
            return depth
        }

        fun naiveNearestQuote(child: PostBody.Mark): PostBody.Mark? {
            var nearest: PostBody.Mark? = null
            for (quote in marks) {
                if (quote === child || quote.kind != "quote" || !naiveContains(quote, child)) continue
                if (nearest == null || quote.end - quote.start <= nearest.end - nearest.start) nearest = quote
            }
            return nearest
        }

        for (mark in marks) {
            when (mark.kind) {
                "quote" -> assertEquals("quoteDepth mismatch for [${mark.start}, ${mark.end}]", naiveQuoteDepth(mark), index.quoteDepth(mark))
                "b", "pid", "tid" -> assertTrue(
                    "nearestQuote mismatch for ${mark.kind}[${mark.start}, ${mark.end}]",
                    naiveNearestQuote(mark) === index.nearestQuote(mark),
                )
            }
        }
    }

    @Test
    fun benchmarkMultiQuotePosts50_200_500Marks() {
        val palette = PostFormatSpans.Palette(
            fill = Color.LTGRAY,
            nested = Color.GRAY,
            author = Color.DKGRAY,
            link = Color.BLUE,
            chipLink = Color.BLUE,
            time = Color.GRAY,
            density = 2f,
        )
        // Pre-warm JIT so 50-mark timing is not skewed by first-call classloading/JIT compilation.
        run {
            val warmupBody = buildSyntheticMultiQuotePost(50)
            val warmupEditor = newEditor(warmupBody)
            val warmupSpans = PostFormatSpans(miuixQuoteCards = true)
            repeat(20) {
                warmupSpans.apply(warmupEditor, warmupBody, Color.BLUE)
                val marks = warmupBody.marks()
                val idx = PostFormatSpans.QuoteMarkIndex.build(marks)
                PostFormatSpans.collectQuoteMetadata(warmupBody, marks, idx, palette, HashSet(), HashSet(), ArrayList())
            }
        }

        val metadataMediansMs = LinkedHashMap<Int, Double>()
        for (targetMarks in listOf(50, 200, 500)) {
            val body = buildSyntheticMultiQuotePost(targetMarks)
            assertEquals("Expected exact mark count", targetMarks, body.marks().size)
            val editor = newEditor(body)
            val formatSpans = PostFormatSpans(miuixQuoteCards = true)
            val marks = body.marks()

            // Per-dataset warmup
            repeat(5) {
                formatSpans.apply(editor, body, Color.BLUE)
                val idx = PostFormatSpans.QuoteMarkIndex.build(marks)
                PostFormatSpans.collectQuoteMetadata(body, marks, idx, palette, HashSet(), HashSet(), ArrayList())
            }

            val applySamplesNs = LongArray(15)
            val metaSamplesNs = LongArray(15)
            for (i in applySamplesNs.indices) {
                val t0 = System.nanoTime()
                formatSpans.apply(editor, body, Color.BLUE)
                applySamplesNs[i] = System.nanoTime() - t0

                val t1 = System.nanoTime()
                val idx = PostFormatSpans.QuoteMarkIndex.build(marks)
                PostFormatSpans.collectQuoteMetadata(body, marks, idx, palette, HashSet(), HashSet(), ArrayList())
                metaSamplesNs[i] = System.nanoTime() - t1
            }
            applySamplesNs.sort()
            metaSamplesNs.sort()
            val applyMedianMs = applySamplesNs[applySamplesNs.size / 2] / 1_000_000.0
            val metaMedianMs = metaSamplesNs[metaSamplesNs.size / 2] / 1_000_000.0
            metadataMediansMs[targetMarks] = metaMedianMs
            println("BENCHMARK PostFormatSpans.apply marks=$targetMarks median_ms=${"%.3f".format(applyMedianMs)}")
            println("BENCHMARK collectQuoteMetadata+index marks=$targetMarks median_ms=${"%.3f".format(metaMedianMs)}")
        }

        // Regression guard: 500-mark indexed metadata collection must stay well within budget
        // (an O(M^3)/O(M^4) regression on 500 marks would take tens/hundreds of milliseconds).
        val meta500 = metadataMediansMs.getValue(500)
        assertTrue("Expected 500-mark metadata+index median < 25ms, got ${"%.3f".format(meta500)}ms", meta500 < 25.0)
    }

    @Test
    fun highMarkCountRegressionStaysWithinTightBudget() {
        val palette = PostFormatSpans.Palette(
            fill = Color.LTGRAY,
            nested = Color.GRAY,
            author = Color.DKGRAY,
            link = Color.BLUE,
            chipLink = Color.BLUE,
            time = Color.GRAY,
            density = 2f,
        )
        // 1000 marks (20x of 50-mark unit): O(M^4) would be 160,000x slower than 50 marks,
        // whereas O(M log M) completes in just a few milliseconds.
        val body = buildSyntheticMultiQuotePost(1000)
        assertEquals(1000, body.marks().size)
        val marks = body.marks()
        // Warmup
        repeat(3) {
            val idx = PostFormatSpans.QuoteMarkIndex.build(marks)
            PostFormatSpans.collectQuoteMetadata(body, marks, idx, palette, HashSet(), HashSet(), ArrayList())
        }
        val samplesNs = LongArray(7)
        for (i in samplesNs.indices) {
            val t0 = System.nanoTime()
            val idx = PostFormatSpans.QuoteMarkIndex.build(marks)
            PostFormatSpans.collectQuoteMetadata(body, marks, idx, palette, HashSet(), HashSet(), ArrayList())
            for (m in marks) {
                if (m.kind == "quote") idx.quoteDepth(m)
            }
            samplesNs[i] = System.nanoTime() - t0
        }
        samplesNs.sort()
        val medianMs = samplesNs[samplesNs.size / 2] / 1_000_000.0
        println("BENCHMARK regression_1000_marks median_ms=${"%.3f".format(medianMs)}")
        assertTrue("Expected 1000-mark index+metadata+depth median < 50ms, got ${"%.3f".format(medianMs)}ms", medianMs < 50.0)
    }

    companion object {
        /**
         * Builds a synthetic multi-quote post with an exact number of BBCode marks (multiple of 50),
         * combining nested attributed quotes (4 marks each: quote, pid, b, uid) and headerless quotes
         * with pid/tid targets (2 marks each: quote, pid/tid) in nested chains of depth up to 4.
         */
        internal fun buildSyntheticMultiQuotePost(targetMarks: Int): PostBody {
            require(targetMarks % 50 == 0) { "targetMarks must be a multiple of 50" }
            val units = targetMarks / 50
            val sb = StringBuilder()
            var id = 1
            repeat(units) { unit ->
                // Outer headerless quote (1 mark) wrapping nested attributed and headerless quotes,
                // exercising deep nesting, nearestQuote, targetPrefix, and headerless quote scans.
                sb.append("[quote]Wrapper quote $unit:\n")
                fun appendAttributedChain(depth: Int) {
                    repeat(depth) { d ->
                        val uid = if ((id + d) % 5 == 0) -1 else 1000 + id
                        sb.append("[quote][pid=${10000 + id},1,1]Reply[/pid] [b]Post by [uid=$uid]User$id[/uid] (2026-01-01 12:00)[/b]\n")
                        id++
                    }
                    sb.append("Nested body content for unit $unit.\n")
                    repeat(depth) { sb.append("[/quote]") }
                    sb.append('\n')
                }
                // 9 attributed quotes = 36 marks (2 chains of depth 4 + 1 of depth 1)
                appendAttributedChain(4)
                appendAttributedChain(4)
                appendAttributedChain(1)

                // 6 headerless quotes with pid/tid targets = 12 marks
                repeat(6) { h ->
                    val targetTag = if (h % 2 == 0) {
                        "[pid=${20000 + id},1,1]Reply[/pid]"
                    } else {
                        "[tid=${30000 + id}]Topic[/tid]"
                    }
                    sb.append("[quote]$targetTag Headerless quote body $id[/quote]\n")
                    id++
                }
                // 1 bold mark inside outer wrapper = 1 mark -> total 1 + 36 + 12 + 1 = 50 marks
                sb.append("[b]Summary note $unit[/b]\n[/quote]\n")
            }
            return PostBody.parse(sb.toString(), hideEmptyMetadata = true)
        }
    }
}
