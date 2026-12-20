package gov.anzong.androidnga.ui.post

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.QuoteSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import androidx.appcompat.widget.AppCompatEditText
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import gov.anzong.androidnga.common.util.NgaImageHost
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/** Anchors inline emoticon bottom to the text baseline independently of line spacing. */
private class ClassicEmoticonSpan(drawable: Drawable) : ImageSpan(drawable, ALIGN_BASELINE) {
    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?,
    ): Int {
        val drawable = drawable
        if (fm != null) {
            paint.getFontMetricsInt(fm)
            fm.ascent = minOf(fm.ascent, -drawable.bounds.height())
            fm.top = minOf(fm.top, fm.ascent)
        }
        return drawable.bounds.width()
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val drawable = drawable
        val checkpoint = canvas.save()
        canvas.translate(x, (y - drawable.bounds.bottom).toFloat())
        drawable.draw(canvas)
        canvas.restoreToCount(checkpoint)
    }
}

private val CLASSIC_NAMED_COLORS = mapOf(
    "skyblue" to Color.parseColor("#4DA6FF"),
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
    "silver" to Color.parseColor("#888888"),
    "gray" to Color.parseColor("#808080"),
)

private class ClassicFormatSpans {
    private val spans = IdentityHashMap<ClassicPostBody.Mark, Any>()

    fun apply(editor: AppCompatEditText, body: ClassicPostBody, accentColor: Int) {
        val text = editor.text ?: return
        val live = HashSet(body.marks())
        val it = spans.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key !in live) {
                text.removeSpan(entry.value)
                it.remove()
            }
        }
        for (mark in body.marks()) {
            if (mark.start == mark.end) {
                spans.remove(mark)?.let { text.removeSpan(it) }
                continue
            }
            val span = spans[mark] ?: createSpan(mark, accentColor)?.also { spans[mark] = it } ?: continue
            val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            if (text.getSpanStart(span) != mark.start || text.getSpanEnd(span) != mark.end) {
                text.setSpan(span, mark.start, mark.end, flags)
            }
        }
    }

    fun clear(text: Editable?) {
        if (text != null) {
            spans.values.forEach { text.removeSpan(it) }
        }
        spans.clear()
    }

    private fun createSpan(mark: ClassicPostBody.Mark, accentColor: Int): Any? = when (mark.kind) {
        "b" -> StyleSpan(Typeface.BOLD)
        "i" -> StyleSpan(Typeface.ITALIC)
        "u" -> UnderlineSpan()
        "del" -> StrikethroughSpan()
        "quote" -> QuoteSpan(accentColor)
        "collapse" -> BackgroundColorSpan((accentColor and 0x00FFFFFF) or 0x22000000)
        "url" -> UnderlineSpan()
        "size" -> {
            val pct = mark.open.substringAfter('=').removeSuffix("]").removeSuffix("%").toIntOrNull()
            pct?.let { RelativeSizeSpan((it / 100f).coerceIn(0.5f, 5f)) }
        }
        "color" -> {
            val value = mark.open.substringAfter('=').removeSuffix("]").lowercase()
            val argb = CLASSIC_NAMED_COLORS[value] ?: runCatching { Color.parseColor(value) }.getOrNull()
            argb?.let { ForegroundColorSpan(it) }
        }
        else -> null
    }
}

/**
 * Classic EditText hosting lossless WYSIWYG <-> Source BBCode editing with inline Coil-loaded
 * emoticons and image previews, synced cleanly with Compose [TextFieldValue].
 */
class ClassicInlineMediaEditText(context: Context) : AppCompatEditText(context) {
    private var adjustingSelection = false
    private var syncingFromCompose = false
    private var changingText = false
    private var visualMode = true
    private var accentColor = Color.parseColor("#128F80")
    private var bodyModel = ClassicPostBody.parse("")
    private var lastSyncedSource: String = ""
    private var mediaGeneration = 0L

    private val formatSpans = ClassicFormatSpans()
    private val mediaSpans = ArrayList<ImageSpan>()
    private val pendingRequests = ArrayList<Disposable>()
    private var onStateChange: ((TextFieldValue) -> Unit)? = null
    private var onFocused: (() -> Unit)? = null

    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isVerticalScrollBarEnabled = true
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)

        setEditableFactory(object : Editable.Factory() {
            override fun newEditable(source: CharSequence): Editable = MediaEditable(source)
        })

        setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) onFocused?.invoke()
        }
        setOnClickListener {
            onFocused?.invoke()
        }

        addTextChangedListener(object : TextWatcher {
            private var editStart = 0
            private var editRemoved = 0

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                if (!syncingFromCompose) {
                    changingText = true
                }
                editStart = start
                editRemoved = count
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                if (syncingFromCompose) return
                if (visualMode) {
                    val inserted = s.subSequence(start, start + count).toString()
                    bodyModel.replace(editStart, editRemoved, inserted)
                }
            }

            override fun afterTextChanged(s: Editable) {
                if (syncingFromCompose) return
                changingText = false
                val source = if (visualMode) bodyModel.source() else s.toString()
                lastSyncedSource = source
                if (visualMode) {
                    formatSpans.apply(this@ClassicInlineMediaEditText, bodyModel, accentColor)
                    decorateInlineMedia()
                }
                emitState(source)
            }
        })
    }

    fun setCallbacks(onStateChange: (TextFieldValue) -> Unit, onFocused: () -> Unit) {
        this.onStateChange = onStateChange
        this.onFocused = onFocused
    }

    fun applyColors(textColor: Int, hintColor: Int, accentColor: Int) {
        setTextColor(textColor)
        setHintTextColor(hintColor)
        setLinkTextColor(accentColor)
        if (this.accentColor != accentColor) {
            this.accentColor = accentColor
            if (visualMode) formatSpans.apply(this, bodyModel, accentColor)
        }
    }

    fun syncState(value: TextFieldValue, isVisual: Boolean, hintText: String) {
        if (hint?.toString() != hintText) hint = hintText
        val modeChanged = visualMode != isVisual
        val sourceChanged = value.text != lastSyncedSource
        if (!modeChanged && !sourceChanged) return

        syncingFromCompose = true
        try {
            visualMode = isVisual
            lastSyncedSource = value.text
            clearMediaSpans()
            formatSpans.clear(text)

            if (visualMode) {
                bodyModel = ClassicPostBody.parse(value.text)
                val displayText = bodyModel.text()
                setText(displayText)
                formatSpans.apply(this, bodyModel, accentColor)
                val selStart = bodyModel.toDisplay(value.selection.start).coerceIn(0, displayText.length)
                val selEnd = bodyModel.toDisplay(value.selection.end).coerceIn(0, displayText.length)
                setSelection(selStart, selEnd)
                decorateInlineMedia()
            } else {
                setText(value.text)
                val selStart = value.selection.start.coerceIn(0, value.text.length)
                val selEnd = value.selection.end.coerceIn(0, value.text.length)
                setSelection(selStart, selEnd)
            }
        } finally {
            syncingFromCompose = false
            changingText = false
        }
    }

    fun applyVisualFormat(open: String, close: String): Boolean {
        if (!visualMode) return false
        val kind = close.removePrefix("[/").removeSuffix("]").lowercase()
        if (kind !in VISUAL_MARK_KINDS) return false
        val anchor = selectionStart.coerceAtLeast(0)
        val focus = selectionEnd.coerceAtLeast(0)
        bodyModel.format(anchor, focus, open, close)
        formatSpans.apply(this, bodyModel, accentColor)
        val source = bodyModel.source()
        lastSyncedSource = source
        emitState(source)
        return true
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        val currentText = text
        if (!adjustingSelection && selStart >= 0 && selEnd >= 0 && currentText != null && visualMode) {
            val expanded = ClassicInlineMediaSource.expandSelection(selStart, selEnd, displayedRanges(currentText))
            if (expanded[0] != selStart || expanded[1] != selEnd) {
                adjustingSelection = true
                setSelection(expanded[0], expanded[1])
                adjustingSelection = false
                return
            }
        }
        super.onSelectionChanged(selStart, selEnd)
        if (!syncingFromCompose && !changingText && selStart >= 0 && selEnd >= 0) {
            if (visualMode) bodyModel.moveCursor(selStart, selEnd)
            emitState(if (visualMode) bodyModel.source() else currentText?.toString().orEmpty())
        }
    }

    override fun onDetachedFromWindow() {
        clearMediaSpans()
        super.onDetachedFromWindow()
    }

    private fun emitState(source: String) {
        val selStart = selectionStart.coerceAtLeast(0)
        val selEnd = selectionEnd.coerceAtLeast(0)
        val sourceRange = if (visualMode) {
            val s = bodyModel.toSource(selStart, right = selStart <= selEnd).coerceIn(0, source.length)
            val e = bodyModel.toSource(selEnd, right = selEnd <= selStart).coerceIn(0, source.length)
            TextRange(s, e)
        } else {
            TextRange(selStart.coerceIn(0, source.length), selEnd.coerceIn(0, source.length))
        }
        onStateChange?.invoke(TextFieldValue(text = source, selection = sourceRange))
    }

    private fun decorateInlineMedia() {
        val editable = text ?: return
        clearMediaSpans()
        val generation = ++mediaGeneration
        val snapshot = editable.toString()
        val tokens = ClassicInlineMediaSource.parse(snapshot, NgaImageHost.attachmentsPrefix())
        if (tokens.isEmpty()) return

        val emoticonPx = (textSize * 1.6f).roundToInt().coerceAtLeast(36)
        val maxImageWidthPx = (width - totalPaddingLeft - totalPaddingRight).takeIf { it > 0 }
            ?: (resources.displayMetrics.widthPixels - (48 * resources.displayMetrics.density).roundToInt()).coerceAtLeast(240)
        val maxImageHeightPx = (200 * resources.displayMetrics.density).roundToInt()

        for (token in tokens) {
            val request = ImageRequest.Builder(context)
                .data(token.resource)
                .apply {
                    if (!token.isImage) size(emoticonPx, emoticonPx)
                    else size(maxImageWidthPx, maxImageHeightPx)
                }
                .target { drawable ->
                    if (generation != mediaGeneration) return@target
                    val current = text ?: return@target
                    if (token.end > current.length || current.subSequence(token.start, token.end).toString() != token.source) {
                        return@target
                    }
                    val targetDrawable = drawable.mutate()
                    val iw = targetDrawable.intrinsicWidth.coerceAtLeast(1)
                    val ih = targetDrawable.intrinsicHeight.coerceAtLeast(1)
                    if (!token.isImage) {
                        val h = emoticonPx
                        val w = (iw.toFloat() / ih * h).roundToInt().coerceAtLeast(1)
                        targetDrawable.setBounds(0, 0, w, h)
                    } else {
                        val scale = minOf(maxImageWidthPx.toFloat() / iw, maxImageHeightPx.toFloat() / ih, 1f)
                        targetDrawable.setBounds(0, 0, (iw * scale).roundToInt().coerceAtLeast(1), (ih * scale).roundToInt().coerceAtLeast(1))
                    }
                    val span: ImageSpan = if (!token.isImage) ClassicEmoticonSpan(targetDrawable) else ImageSpan(targetDrawable, ImageSpan.ALIGN_BOTTOM)
                    mediaSpans.add(span)
                    current.setSpan(span, token.start, token.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    invalidate()
                }
                .build()
            pendingRequests.add(context.imageLoader.enqueue(request))
        }
    }

    private fun clearMediaSpans() {
        mediaGeneration++
        pendingRequests.forEach { it.dispose() }
        pendingRequests.clear()
        val editable = text
        if (editable != null) {
            mediaSpans.forEach { editable.removeSpan(it) }
        }
        mediaSpans.clear()
    }

    private class MediaEditable(source: CharSequence) : SpannableStringBuilder(source) {
        override fun replace(start: Int, end: Int, tb: CharSequence, tbstart: Int, tbend: Int): SpannableStringBuilder {
            val expanded = ClassicInlineMediaSource.expandSelection(start, end, displayedRanges(this))
            return super.replace(expanded[0], expanded[1], tb, tbstart, tbend)
        }
    }

    companion object {
        private val VISUAL_MARK_KINDS = setOf("b", "i", "u", "del", "quote", "collapse", "color", "size")

        private fun displayedRanges(spanned: Spanned): List<IntRange> =
            spanned.getSpans(0, spanned.length, ImageSpan::class.java)
                .map { spanned.getSpanStart(it)..spanned.getSpanEnd(it) }
                .filter { it.first >= 0 && it.last > it.first }
                .sortedBy { it.first }
    }
}
