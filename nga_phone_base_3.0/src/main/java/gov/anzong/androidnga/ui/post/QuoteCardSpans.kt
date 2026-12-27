package gov.anzong.androidnga.ui.post

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.LineBackgroundSpan
import android.text.style.QuoteSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.widget.EditText
import androidx.core.content.ContextCompat
import gov.anzong.androidnga.R
import java.lang.ref.WeakReference
import java.util.IdentityHashMap
import java.util.regex.Pattern
import kotlin.math.roundToInt

/** Rounded reader-style quote surface; each nested quote (1..5) becomes a deeper inset layer. */
internal class QuoteCardSpan(
    editor: EditText,
    private var fillColor: Int,
    private var nestedFillColor: Int,
    private val insetPx: Float,
    private val paddingPx: Float,
    private val radiusPx: Float,
    private var start: Int,
    private var end: Int,
    private var depth: Int,
) : LineBackgroundSpan, LeadingMarginSpan {

    private val editorRef = WeakReference(editor)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun setRange(start: Int, end: Int, depth: Int) {
        this.start = start
        this.end = end
        this.depth = depth
    }

    fun setColors(fillColor: Int, nestedFillColor: Int) {
        this.fillColor = fillColor
        this.nestedFillColor = nestedFillColor
    }

    override fun getLeadingMargin(first: Boolean): Int {
        if (depth <= 1) return paddingPx.roundToInt()
        return (inset(depth) - inset(depth - 1)).roundToInt()
    }

    private fun inset(depth: Int): Float = ((depth - 1).coerceIn(0, 5)) * insetPx

    override fun drawLeadingMargin(
        canvas: Canvas, paint: Paint, x: Int, dir: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, start: Int, end: Int, first: Boolean, layout: Layout?,
    ) = Unit

    override fun drawBackground(
        canvas: Canvas, linePaint: Paint, left: Int, right: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, lineStart: Int, lineEnd: Int, lineNumber: Int,
    ) {
        val editor = editorRef.get() ?: return
        if (bottom <= top || editor.width <= 0 || lineEnd <= start || lineStart >= end) return
        var cardLeft = inset(depth)
        var cardRight = (editor.width - editor.compoundPaddingLeft - editor.compoundPaddingRight).toFloat()
        if (cardRight <= cardLeft) return
        val firstLine = lineStart <= start
        val lastLine = lineEnd >= end
        val layout = editor.layout
        if (layout != null) {
            if (firstLine && start > lineStart) cardLeft = maxOf(cardLeft, layout.getPrimaryHorizontal(start))
            if (lastLine && end < lineEnd && hasVisibleText(text, end, lineEnd) &&
                layout.getLineForOffset(end) == lineNumber
            ) {
                cardRight = minOf(cardRight, layout.getPrimaryHorizontal(end))
            }
        }
        if (cardRight <= cardLeft) return
        val radius = minOf(radiusPx, minOf((cardRight - cardLeft) / 2f, (bottom - top) / 2f))
        val topR = if (firstLine) radius else 0f
        val botR = if (lastLine) radius else 0f
        val corners = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
        path.reset()
        path.addRoundRect(RectF(cardLeft, top.toFloat(), cardRight, bottom.toFloat()), corners, Path.Direction.CW)
        paint.color = if (depth > 1) nestedFillColor else fillColor
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    private fun hasVisibleText(text: CharSequence, start: Int, end: Int): Boolean {
        for (i in start until end) {
            val ch = text[i]
            if (!ch.isWhitespace() && ch != '\u00A0') return true
        }
        return false
    }
}

/** Localized metadata chip drawn without replacing editable/source characters. */
internal class QuoteMetadataChipSpan(
    private val label: String,
    private val textColor: Int,
    private val backgroundColor: Int,
    private val horizontalPadding: Float,
    private val verticalPadding: Float,
    private val radius: Float,
) : ReplacementSpan() {

    private val background = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) {
            val source = paint.fontMetricsInt
            fm.ascent = source.ascent - (verticalPadding * 2).roundToInt()
            fm.descent = source.descent
            fm.top = source.top - (verticalPadding * 2).roundToInt()
            fm.bottom = source.bottom
        }
        return (paint.measureText(label) + horizontalPadding * 2).roundToInt()
    }

    override fun draw(
        canvas: Canvas, text: CharSequence, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint,
    ) {
        val width = paint.measureText(label) + horizontalPadding * 2
        val chipTop = y + paint.ascent() - verticalPadding
        val chipBottom = y + paint.descent() + verticalPadding
        background.color = backgroundColor
        background.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(x, chipTop, x + width, chipBottom), radius, radius, background)
        val oldColor = paint.color
        val oldStyle = paint.style
        paint.color = textColor
        paint.style = Paint.Style.FILL
        canvas.drawText(label, x + horizontalPadding, y.toFloat(), paint)
        paint.color = oldColor
        paint.style = oldStyle
    }
}

internal val NGA_NAMED_COLORS = mapOf(
    "skyblue" to Color.parseColor("#87CEEB"),
    "royalblue" to Color.parseColor("#4169E1"),
    "blue" to Color.parseColor("#0000FF"),
    "darkblue" to Color.parseColor("#00008B"),
    "orange" to Color.parseColor("#FFA500"),
    "orangered" to Color.parseColor("#FF4500"),
    "crimson" to Color.parseColor("#DC143C"),
    "red" to Color.parseColor("#FF0000"),
    "firebrick" to Color.parseColor("#B22222"),
    "darkred" to Color.parseColor("#8B0000"),
    "green" to Color.parseColor("#008000"),
    "limegreen" to Color.parseColor("#32CD32"),
    "seagreen" to Color.parseColor("#2E8B57"),
    "teal" to Color.parseColor("#008080"),
    "deeppink" to Color.parseColor("#FF1493"),
    "tomato" to Color.parseColor("#FF6347"),
    "coral" to Color.parseColor("#FF7F50"),
    "purple" to Color.parseColor("#800080"),
    "indigo" to Color.parseColor("#4B0082"),
    "burlywood" to Color.parseColor("#DEB887"),
    "sandybrown" to Color.parseColor("#F4A460"),
    "sienna" to Color.parseColor("#A0522D"),
    "chocolate" to Color.parseColor("#D2691E"),
    "silver" to Color.parseColor("#C0C0C0"),
    "gray" to Color.parseColor("#808080"),
)

/** Owns formatting & quote-card spans; never touches text, selection, IME markers or ImageSpans. */
internal class PostFormatSpans(private val miuixQuoteCards: Boolean) {

    private val spans = IdentityHashMap<PostBody.Mark, Any>()
    private val metadataSpans = HashMap<String, Any>()
    private var previousPalette: Palette? = null

    fun apply(editor: EditText, body: PostBody, accentColor: Int) {
        val text = editor.text ?: return
        val marks = body.marks()
        val live = HashSet(marks)
        val it = spans.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key !in live) {
                text.removeSpan(entry.value)
                it.remove()
            }
        }

        val palette = if (miuixQuoteCards) Palette(editor) else null
        if (palette != null && previousPalette != null && palette != previousPalette) {
            metadataSpans.values.forEach { text.removeSpan(it) }
            metadataSpans.clear()
        }
        previousPalette = palette

        val metadataHeaders = HashSet<PostBody.Mark>()
        val standaloneHeaders = HashSet<PostBody.Mark>()
        val decorations = ArrayList<Decoration>()
        if (palette != null) collectQuoteMetadata(body, marks, palette, metadataHeaders, standaloneHeaders, decorations)
        syncMetadataSpans(text, decorations)

        for (mark in marks) {
            val card = miuixQuoteCards && (mark.kind == "quote" || mark in standaloneHeaders)
            val suppressBold = mark in metadataHeaders && mark !in standaloneHeaders
            var span = spans[mark]
            if (mark.start == mark.end || suppressBold || (span != null && (span is QuoteCardSpan) != card)) {
                if (span != null) {
                    text.removeSpan(span)
                    spans.remove(mark)
                    span = null
                }
                if (mark.start == mark.end || suppressBold) continue
            }
            val depth = if (card && mark.kind == "quote") quoteDepth(mark, marks) else 1
            if (span == null) {
                span = if (card && palette != null) {
                    QuoteCardSpan(
                        editor, palette.fill, palette.nested,
                        9f * palette.density, 10f * palette.density, 16f * palette.density,
                        mark.start, mark.end, depth,
                    )
                } else {
                    makeSpan(mark, accentColor)
                } ?: continue
                spans[mark] = span
            }
            var flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            if (span is QuoteCardSpan && palette != null) {
                span.setRange(mark.start, mark.end, depth)
                span.setColors(palette.fill, palette.nested)
                flags = flags or (maxOf(1, 255 - depth) shl Spanned.SPAN_PRIORITY_SHIFT)
            }
            if (text.getSpanStart(span) != mark.start || text.getSpanEnd(span) != mark.end ||
                text.getSpanFlags(span) != flags
            ) {
                text.setSpan(span, mark.start, mark.end, flags)
            }
        }
        if (miuixQuoteCards) editor.invalidate()
    }

    fun clear(text: Editable?) {
        if (text != null) {
            spans.values.forEach { text.removeSpan(it) }
            metadataSpans.values.forEach { text.removeSpan(it) }
        }
        spans.clear()
        metadataSpans.clear()
    }

    private fun syncMetadataSpans(text: Editable, decorations: List<Decoration>) {
        val live = HashMap<String, Decoration>()
        for (d in decorations) {
            if (d.end <= d.start) continue
            live["${d.key}:${d.start}:${d.end}"] = d
        }
        val it = metadataSpans.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key !in live) {
                text.removeSpan(entry.value)
                it.remove()
            }
        }
        for ((key, decoration) in live) {
            val span = metadataSpans.getOrPut(key) { decoration.span }
            if (text.getSpanStart(span) != decoration.start || text.getSpanEnd(span) != decoration.end) {
                text.setSpan(span, decoration.start, decoration.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private data class Target(val start: Int, val end: Int, val topic: Boolean, val linked: Boolean, val backedByTarget: Boolean)
    private data class Decoration(val key: String, val start: Int, val end: Int, val span: Any)
    private data class Palette(val fill: Int, val nested: Int, val author: Int, val link: Int, val chipLink: Int, val time: Int, val density: Float) {
        constructor(editor: EditText) : this(
            fill = ContextCompat.getColor(editor.context, R.color.miuix_quote),
            nested = ContextCompat.getColor(editor.context, R.color.miuix_quote_nested),
            author = ContextCompat.getColor(editor.context, R.color.miuix_quote_author),
            link = ContextCompat.getColor(editor.context, R.color.miuix_quote_link),
            chipLink = ContextCompat.getColor(editor.context, R.color.miuix_quote_chip_link),
            time = ContextCompat.getColor(editor.context, R.color.miuix_quote_meta),
            density = editor.resources.displayMetrics.density,
        )
    }

    companion object {
        private val ATTRIBUTION = Pattern.compile(
            "(Post\\s*by|发表者|发布者|作者)\\s+([\\s\\S]*?)\\s*\\((\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?)\\)\\s*[:：]?\\s*\\z",
            Pattern.CASE_INSENSITIVE,
        )
        private val REPLY_PREFIX = Pattern.compile("\\s*(?:(?:Reply(?:\\s+to)?|回复|回应)\\s*)?", Pattern.CASE_INSENSITIVE)
        private val RAW_TARGET = Pattern.compile("\\s*(?:(?:Reply\\s+to|回复|回应)\\s*)?(\\[(Reply|Topic|回复|主题)])\\s*", Pattern.CASE_INSENSITIVE)

        private fun collectQuoteMetadata(
            body: PostBody,
            marks: List<PostBody.Mark>,
            palette: Palette,
            metadataHeaders: MutableSet<PostBody.Mark>,
            standaloneHeaders: MutableSet<PostBody.Mark>,
            out: MutableList<Decoration>,
        ) {
            val value = body.text()
            val quotesWithHeader = HashSet<PostBody.Mark>()
            for (bold in marks) {
                if (bold.kind != "b" || bold.start == bold.end) continue
                val owner = nearestQuote(bold, marks)
                val begin = owner?.start ?: bold.start
                val header = ATTRIBUTION.matcher(value).region(bold.start, bold.end)
                if (!header.find() || header.end() != bold.end) {
                    val bare = targetPrefix(value, begin, bold.end, owner, marks)
                    if (bare != null && bare.backedByTarget) {
                        metadataHeaders.add(bold)
                        if (owner == null) standaloneHeaders.add(bold) else quotesWithHeader.add(owner)
                        out.add(Decoration("header-size", bold.start, bold.end, RelativeSizeSpan(0.85f)))
                        addTarget(out, bare, bold.start, palette)
                    }
                    continue
                }
                val target = targetPrefix(value, begin, header.start(1), owner, marks)
                if (target == null && value.substring(begin, header.start(1)).trim().isNotEmpty()) continue
                if (owner == null && target == null) continue
                metadataHeaders.add(bold)
                if (owner == null) standaloneHeaders.add(bold) else quotesWithHeader.add(owner)
                out.add(Decoration("header-size", bold.start, bold.end, RelativeSizeSpan(0.85f)))
                addChip(out, "header-label", "发布者", header.start(1), header.end(1), Color.BLACK, palette)
                val authorStart = header.start(2)
                val authorEnd = header.end(2)
                if (authorEnd > authorStart) {
                    var linked = true
                    for (uid in marks) {
                        if (uid.kind != "uid" || uid.start != authorStart || uid.end != authorEnd) continue
                        val id = argument(uid)
                        linked = !id.startsWith("-") && !id.matches(Regex("0+"))
                        break
                    }
                    out.add(Decoration("author-$linked", authorStart, authorEnd, ForegroundColorSpan(if (linked) palette.link else palette.author)))
                    out.add(Decoration("author-bold", authorStart, authorEnd, StyleSpan(Typeface.BOLD)))
                }
                val timeStart = header.start(3) - 1
                val timeEnd = header.end(3) + 1
                out.add(Decoration("post-meta-time", timeStart, timeEnd, ForegroundColorSpan(palette.time)))
                out.add(Decoration("time-size", timeStart, timeEnd, RelativeSizeSpan(0.9f)))
                if (target != null) addTarget(out, target, bold.start, palette)
            }
            for (quote in marks) {
                if (quote.kind != "quote" || quote in quotesWithHeader) continue
                for (candidate in marks) {
                    if ((candidate.kind != "pid" && candidate.kind != "tid") ||
                        !contains(quote, candidate) || nearestQuote(candidate, marks) != quote
                    ) continue
                    val target = targetPrefix(value, quote.start, candidate.end, quote, marks)
                    if (target != null && target.backedByTarget) {
                        addTarget(out, target, target.end, palette)
                        break
                    }
                }
            }
        }

        private fun addTarget(out: MutableList<Decoration>, target: Target, headerStart: Int, palette: Palette) {
            addChip(
                out, "target-${target.topic}-${target.linked}",
                if (target.topic) "主题" else "回复", target.start, target.end,
                if (target.linked) palette.chipLink else Color.BLACK, palette,
            )
            if (target.start < headerStart) {
                out.add(Decoration("target-size", target.start, minOf(target.end, headerStart), RelativeSizeSpan(0.85f)))
            }
        }

        private fun addChip(out: MutableList<Decoration>, key: String, label: String, start: Int, end: Int, color: Int, palette: Palette) {
            if (end <= start) return
            out.add(Decoration(key, start, end, QuoteMetadataChipSpan(label, color, Color.WHITE, 6f * palette.density, palette.density, 6f * palette.density)))
        }

        private fun targetPrefix(value: String, begin: Int, end: Int, owner: PostBody.Mark?, marks: List<PostBody.Mark>): Target? {
            for (candidate in marks) {
                if ((candidate.kind != "pid" && candidate.kind != "tid") ||
                    candidate.start < begin || candidate.end > end || candidate.start == candidate.end ||
                    nearestQuote(candidate, marks) != owner
                ) continue
                val caption = value.substring(candidate.start, candidate.end).trim()
                val topic = candidate.kind == "tid"
                val matchesCaption = if (topic) caption.equals("Topic", true) || caption == "主题"
                else caption.equals("Reply", true) || caption == "回复"
                if (!matchesCaption) continue
                if (!REPLY_PREFIX.matcher(value.substring(begin, candidate.start)).matches() ||
                    value.substring(candidate.end, end).trim().isNotEmpty()
                ) continue
                val id = argument(candidate)
                val start = firstNonSpace(value, begin, candidate.start)
                return Target(start, candidate.end, topic, !id.startsWith("-") && !id.matches(Regex("0+(?:,.*)?")), true)
            }
            val raw = RAW_TARGET.matcher(value).region(begin, end)
            if (raw.matches()) {
                val kind = raw.group(2).orEmpty()
                return Target(firstNonSpace(value, begin, raw.start(1)), raw.end(1), kind.equals("Topic", true) || kind == "主题", false, true)
            }
            if (REPLY_PREFIX.matcher(value.substring(begin, end)).matches()) {
                val start = firstNonSpace(value, begin, end)
                var finish = end
                while (finish > start && value[finish - 1].isWhitespace()) finish--
                if (finish > start) return Target(start, finish, false, false, false)
            }
            return null
        }

        private fun firstNonSpace(value: String, start: Int, end: Int): Int {
            var i = start
            while (i < end && value[i].isWhitespace()) i++
            return i
        }

        private fun nearestQuote(child: PostBody.Mark, marks: List<PostBody.Mark>): PostBody.Mark? {
            var nearest: PostBody.Mark? = null
            for (quote in marks) {
                if (quote === child || quote.kind != "quote" || !contains(quote, child)) continue
                if (nearest == null || quote.end - quote.start <= nearest.end - nearest.start) nearest = quote
            }
            return nearest
        }

        private fun contains(parent: PostBody.Mark, child: PostBody.Mark): Boolean =
            parent.start <= child.start && parent.end >= child.end

        private fun quoteDepth(quote: PostBody.Mark, marks: List<PostBody.Mark>): Int {
            var depth = 1
            var before = true
            for (candidate in marks) {
                if (candidate === quote) { before = false; continue }
                if (candidate.kind != "quote" || !contains(candidate, quote)) continue
                if (candidate.start < quote.start || candidate.end > quote.end || before) depth++
            }
            return depth
        }

        private fun makeSpan(mark: PostBody.Mark, accentColor: Int): Any? = when (mark.kind) {
            "b" -> StyleSpan(Typeface.BOLD)
            "i" -> StyleSpan(Typeface.ITALIC)
            "u" -> UnderlineSpan()
            "del" -> StrikethroughSpan()
            "quote" -> QuoteSpan(accentColor)
            "collapse" -> BackgroundColorSpan((accentColor and 0x00FFFFFF) or 0x22000000)
            "url" -> UnderlineSpan()
            "size" -> argument(mark).removeSuffix("%").toIntOrNull()?.let { RelativeSizeSpan((it / 100f).coerceIn(0.5f, 5f)) }
            "color" -> {
                val value = argument(mark).lowercase()
                val argb = NGA_NAMED_COLORS[value] ?: runCatching { Color.parseColor(value) }.getOrNull()
                argb?.let { ForegroundColorSpan(it) }
            }
            else -> null
        }

        private fun argument(mark: PostBody.Mark): String {
            val eq = mark.open.indexOf('=')
            return if (eq < 0 || eq + 1 >= mark.open.length) "" else mark.open.substring(eq + 1, mark.open.length - 1)
        }
    }
}
