package gov.anzong.androidnga.ui.post

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.widget.AppCompatEditText
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import coil.imageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Size
import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import sp.phone.common.PhoneConfiguration
import kotlin.math.roundToInt

/** Matches 6.5.1 InlineEmoticonSize: configured CSS width for AC/scalable packs, intrinsic px width otherwise. */
internal object InlineEmoticonSizer {
    fun measure(
        sourceWidth: Int,
        sourceHeight: Int,
        assetPath: String?,
        configuredWidthDp: Int,
        density: Float,
        availableWidthPx: Int,
    ): Pair<Int, Int> {
        val sw = sourceWidth.coerceAtLeast(1)
        val sh = sourceHeight.coerceAtLeast(1)
        val maxW = availableWidthPx.coerceAtLeast(1)
        val cssWidth = if (EmoticonUtils.usesConfiguredWidth(assetPath)) configuredWidthDp else sw
        val w = (cssWidth * density).roundToInt().coerceIn(1, maxW)
        val h = (sh.toFloat() * w / sw).roundToInt().coerceAtLeast(1)
        return w to h
    }
}

/** Anchors inline emoticon bottom to the text baseline independently of line spacing. */
private class InlineEmoticonSpan(drawable: Drawable) : ImageSpan(drawable, ALIGN_BASELINE) {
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

/**
 * Bounded concurrent load scheduler for inline editor media.
 * Handles synchronous cache-hit completions (e.g. Coil Dispatchers.Main.immediate) without leaking
 * active slots or recursing deeply, and isolates callbacks across generation resets.
 */
internal class InlineMediaLoadQueue<H>(
    private val maxConcurrent: Int,
    private val disposeHandle: (H) -> Unit,
) {
    private data class QueuedLoad(
        val token: InlineMediaToken,
        val generation: Long,
    )

    var generation: Long = 0L
        private set

    private val queue = ArrayDeque<QueuedLoad>()
    private val activeHandles = ArrayList<H>()
    private val pendingKeys = HashSet<String>()
    private var pumping = false

    fun pruneQueued(validTokens: Map<Long, InlineMediaToken>, packRange: (Int, Int) -> Long) {
        if (queue.isEmpty()) return
        val it = queue.iterator()
        while (it.hasNext()) {
            val t = it.next().token
            val matched = validTokens[packRange(t.start, t.end)]
            if (matched == null || matched.source != t.source || matched.resource != t.resource) {
                it.remove()
                pendingKeys.remove(pendingKey(t))
            }
        }
    }

    fun enqueue(token: InlineMediaToken): Boolean {
        val key = pendingKey(token)
        if (!pendingKeys.add(key)) return false
        queue.addLast(QueuedLoad(token, generation))
        return true
    }

    fun pump(startLoad: (token: InlineMediaToken, loadGeneration: Long, onFinish: () -> Unit) -> H?) {
        if (pumping) return
        pumping = true
        try {
            while (activeHandles.size < maxConcurrent && queue.isNotEmpty()) {
                val next = queue.removeFirst()
                val key = pendingKey(next.token)
                if (next.generation != generation) {
                    pendingKeys.remove(key)
                    continue
                }
                var handleRef: H? = null
                var finished = false
                val onFinish: () -> Unit = {
                    if (!finished) {
                        finished = true
                        if (next.generation == generation) {
                            handleRef?.let { activeHandles.remove(it) }
                            pendingKeys.remove(key)
                            if (!pumping) {
                                pump(startLoad)
                            }
                        }
                    }
                }
                val handle = startLoad(next.token, next.generation, onFinish)
                if (handle != null) {
                    if (!finished && next.generation == generation) {
                        handleRef = handle
                        activeHandles.add(handle)
                    } else if (!finished) {
                        disposeHandle(handle)
                    }
                } else if (!finished) {
                    onFinish()
                }
            }
        } finally {
            pumping = false
        }
    }

    fun clear() {
        generation++
        queue.clear()
        pendingKeys.clear()
        val toDispose = ArrayList(activeHandles)
        activeHandles.clear()
        toDispose.forEach(disposeHandle)
    }

    internal fun activeCount(): Int = activeHandles.size

    internal fun queuedCount(): Int = queue.size

    private fun pendingKey(token: InlineMediaToken): String =
        "${token.start}:${token.end}:${token.resource}"
}

/**
 * Shared Classic + Miuix EditText hosting lossless WYSIWYG <-> Source BBCode editing with
 * nested quote cards, localized metadata chips, and incremental Coil-loaded inline media.
 */
class InlineMediaEditText(
    context: Context,
    private val miuixQuoteCards: Boolean = false,
) : AppCompatEditText(context) {

    private data class BoundMediaSpan(
        val span: ImageSpan,
        val source: String,
        val resource: String,
    )

    private var adjustingSelection = false
    private var syncingFromCompose = false
    private var changingText = false
    private var suppressFocusClose = false
    private var hasSyncedOnce = false
    private var capturedSelStart = 0
    private var capturedSelEnd = 0
    private var visualMode = true
    private var isDark = false
    private var accentColor = Color.parseColor("#128F80")
    private var bodyModel = PostBody.parse("", hideEmptyMetadata = miuixQuoteCards)
    private var lastSyncedSource: String = ""
    private var localPreviews: Map<String, String> = emptyMap()

    private val formatSpans = PostFormatSpans(miuixQuoteCards)
    private val boundSpans = ArrayList<BoundMediaSpan>()
    private val mediaLoadQueue = InlineMediaLoadQueue<Disposable>(MAX_CONCURRENT_LOADS) { it.dispose() }
    private val failedResources = HashSet<String>()
    private var onStateChange: ((TextFieldValue) -> Unit)? = null
    private var onFocused: (() -> Unit)? = null

    init {
        background = null
        gravity = Gravity.TOP or Gravity.START
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (miuixQuoteCards) 16f else 18f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isVerticalScrollBarEnabled = true
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)

        setEditableFactory(object : Editable.Factory() {
            override fun newEditable(source: CharSequence): Editable = MediaEditable(source)
        })

        setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && !suppressFocusClose) onFocused?.invoke()
        }
        setOnClickListener {
            showSoftInputOnFocus = true
            onFocused?.invoke()
        }

        addTextChangedListener(object : TextWatcher {
            private var editStart = 0
            private var editRemoved = 0

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                if (!syncingFromCompose) changingText = true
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
                    formatSpans.apply(this@InlineMediaEditText, bodyModel, accentColor)
                }
                decorateInlineMedia()
                emitState(source)
            }
        })
    }

    fun setCallbacks(onStateChange: (TextFieldValue) -> Unit, onFocused: () -> Unit) {
        this.onStateChange = onStateChange
        this.onFocused = onFocused
    }

    fun setSuppressImeOnFocus(suppress: Boolean) {
        if (showSoftInputOnFocus == !suppress) return
        showSoftInputOnFocus = !suppress
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            showSoftInputOnFocus = true
            onFocused?.invoke()
        }
        return super.onTouchEvent(event)
    }

    fun applyColors(textColor: Int, hintColor: Int, accentColor: Int, isDark: Boolean = false) {
        setTextColor(textColor)
        setHintTextColor(hintColor)
        setLinkTextColor(accentColor)
        val themeChanged = this.isDark != isDark
        val accentChanged = this.accentColor != accentColor
        this.isDark = isDark
        this.accentColor = accentColor
        if (visualMode && (accentChanged || themeChanged)) {
            formatSpans.apply(this, bodyModel, accentColor)
        }
    }

    fun updateLocalPreviews(previews: Map<String, String>) {
        if (localPreviews == previews) return
        localPreviews = previews
        failedResources.clear()
        decorateInlineMedia()
    }

    fun captureSelection() {
        val len = text?.length ?: 0
        if (selectionStart >= 0 && selectionEnd >= 0) {
            capturedSelStart = selectionStart.coerceIn(0, len)
            capturedSelEnd = selectionEnd.coerceIn(0, len)
        }
    }

    private fun ensureFocusedAndResolveSelection(editable: Editable): Pair<Int, Int> {
        val len = editable.length
        val hasValidSel = selectionStart >= 0 && selectionEnd >= 0
        val rawStart = if (hasFocus() && hasValidSel) selectionStart else if (capturedSelStart in 0..len) capturedSelStart else selectionStart
        val rawEnd = if (hasFocus() && hasValidSel) selectionEnd else if (capturedSelEnd in 0..len) capturedSelEnd else selectionEnd
        val start = rawStart.coerceIn(0, len)
        val end = rawEnd.coerceIn(0, len)
        if (!hasFocus()) {
            suppressFocusClose = true
            try {
                requestFocus()
            } finally {
                suppressFocusClose = false
            }
        }
        val from = minOf(start, end)
        val to = maxOf(start, end)
        if (selectionStart != from || selectionEnd != to) {
            setSelection(from, to)
        }
        return from to to
    }

    fun insertTextAtSelection(snippet: String) {
        if (snippet.isEmpty()) return
        val editable = text ?: return
        val (from, to) = ensureFocusedAndResolveSelection(editable)
        editable.replace(from, to, snippet)
        val newCursor = (from + snippet.length).coerceIn(0, editable.length)
        setSelection(newCursor, newCursor)
        capturedSelStart = newCursor
        capturedSelEnd = newCursor
    }

    fun syncState(value: TextFieldValue, isVisual: Boolean, hintText: String) {
        if (hint?.toString() != hintText) hint = hintText
        val modeChanged = visualMode != isVisual
        val sourceChanged = value.text != lastSyncedSource
        if (hasSyncedOnce && !modeChanged && !sourceChanged) return

        syncingFromCompose = true
        try {
            hasSyncedOnce = true
            visualMode = isVisual
            lastSyncedSource = value.text
            if (modeChanged) clearMediaSpans()
            formatSpans.clear(text)

            if (visualMode) {
                bodyModel = PostBody.parse(value.text, hideEmptyMetadata = miuixQuoteCards)
                val displayText = bodyModel.text()
                replaceEditableMinimally(displayText)
                formatSpans.apply(this, bodyModel, accentColor)
                val selStart = bodyModel.toDisplay(value.selection.start).coerceIn(0, displayText.length)
                val selEnd = bodyModel.toDisplay(value.selection.end).coerceIn(0, displayText.length)
                setSelection(selStart, selEnd)
                capturedSelStart = selStart
                capturedSelEnd = selEnd
                decorateInlineMedia()
            } else {
                replaceEditableMinimally(value.text)
                val selStart = value.selection.start.coerceIn(0, value.text.length)
                val selEnd = value.selection.end.coerceIn(0, value.text.length)
                setSelection(selStart, selEnd)
                capturedSelStart = selStart
                capturedSelEnd = selEnd
                decorateInlineMedia()
            }
        } finally {
            syncingFromCompose = false
            changingText = false
        }
    }

    private fun replaceEditableMinimally(target: String) {
        val editable = text
        if (editable == null) {
            setText(target)
            return
        }
        val current = editable.toString()
        if (current == target) return
        var prefix = 0
        val minLen = minOf(current.length, target.length)
        while (prefix < minLen && current[prefix] == target[prefix]) prefix++
        var curEnd = current.length
        var tgtEnd = target.length
        while (curEnd > prefix && tgtEnd > prefix && current[curEnd - 1] == target[tgtEnd - 1]) {
            curEnd--
            tgtEnd--
        }
        editable.replace(prefix, curEnd, target, prefix, tgtEnd)
    }

    fun applyFormatInPlace(open: String, close: String): Boolean {
        val editable = text ?: return false
        val (from, to) = ensureFocusedAndResolveSelection(editable)
        val kind = close.removePrefix("[/").removeSuffix("]").lowercase()
        if (visualMode && kind in VISUAL_MARK_KINDS) {
            bodyModel.format(from, to, open, close)
            formatSpans.apply(this, bodyModel, accentColor)
            val source = bodyModel.source()
            lastSyncedSource = source
            capturedSelStart = from
            capturedSelEnd = to
            emitState(source)
            return true
        }
        val selected = editable.subSequence(from, to).toString()
        val replacement = "$open$selected$close"
        editable.replace(from, to, replacement)
        val (selStart, selEnd) = computeWrappedSelectionRange(from, to, open.length, editable.length)
        setSelection(selStart, selEnd)
        capturedSelStart = selStart
        capturedSelEnd = selEnd
        return true
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        val currentText = text
        if (!adjustingSelection && selStart >= 0 && selEnd >= 0 && currentText != null) {
            val expanded = InlineMediaSource.expandSelection(selStart, selEnd, displayedRanges(currentText))
            if (expanded[0] != selStart || expanded[1] != selEnd) {
                adjustingSelection = true
                setSelection(expanded[0], expanded[1])
                adjustingSelection = false
                return
            }
        }
        super.onSelectionChanged(selStart, selEnd)
        if (!syncingFromCompose && !changingText && selStart >= 0 && selEnd >= 0) {
            capturedSelStart = selStart
            capturedSelEnd = selEnd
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
        val snapshot = editable.toString()
        val tokens = InlineMediaSource.parse(snapshot, NgaImageHost.attachmentsPrefix(), localPreviews)

        // Retain existing valid ImageSpans in-place without flashing.
        val tokenByRange = HashMap<Long, InlineMediaToken>(tokens.size)
        for (token in tokens) {
            tokenByRange[packRange(token.start, token.end)] = token
        }

        val retainedRanges = HashSet<Long>()
        val it = boundSpans.iterator()
        while (it.hasNext()) {
            val bound = it.next()
            val start = editable.getSpanStart(bound.span)
            val end = editable.getSpanEnd(bound.span)
            val key = if (start >= 0 && end > start) packRange(start, end) else -1L
            val matched = if (key >= 0L) tokenByRange[key] else null
            if (matched != null && matched.source == bound.source && matched.resource == bound.resource) {
                retainedRanges.add(key)
            } else {
                editable.removeSpan(bound.span)
                it.remove()
            }
        }

        // Prune queued loads whose ranges no longer match the current text.
        mediaLoadQueue.pruneQueued(tokenByRange, ::packRange)

        if (tokens.isEmpty()) return
        val imageLoadEnabled = PhoneConfiguration.getInstance().isImageLoadEnabled()
        for (token in tokens) {
            val key = packRange(token.start, token.end)
            if (key in retainedRanges) continue
            if (token.isImage && !token.isLocalPreview && !imageLoadEnabled) continue
            if (token.resource in failedResources) continue
            mediaLoadQueue.enqueue(token)
        }
        pumpLoadQueue()
    }

    private fun pumpLoadQueue() {
        mediaLoadQueue.pump { token, loadGeneration, onFinish ->
            val maxImageWidthPx = (width - totalPaddingLeft - totalPaddingRight).takeIf { it > 0 }
                ?: (resources.displayMetrics.widthPixels - (48 * resources.displayMetrics.density).roundToInt()).coerceAtLeast(240)
            val maxImageHeightPx = (200 * resources.displayMetrics.density).roundToInt()

            val request = ImageRequest.Builder(context)
                .data(token.resource)
                .apply {
                    if (!token.isImage) size(Size.ORIGINAL)
                    else size(maxImageWidthPx, maxImageHeightPx)
                }
                .listener(
                    onCancel = { onFinish() },
                )
                .target(
                    onSuccess = { drawable ->
                        if (loadGeneration == mediaLoadQueue.generation) {
                            attachLoadedDrawable(token, drawable, maxImageWidthPx, maxImageHeightPx)
                        }
                        onFinish()
                    },
                    onError = {
                        if (loadGeneration == mediaLoadQueue.generation) {
                            failedResources.add(token.resource)
                        }
                        onFinish()
                    },
                )
                .build()
            context.imageLoader.enqueue(request)
        }
    }

    private fun attachLoadedDrawable(
        token: InlineMediaToken,
        drawable: Drawable,
        maxImageWidthPx: Int,
        maxImageHeightPx: Int,
    ) {
        val current = text ?: return
        if (token.end > current.length || current.subSequence(token.start, token.end).toString() != token.source) {
            return
        }
        val existingIt = boundSpans.iterator()
        while (existingIt.hasNext()) {
            val existing = existingIt.next()
            if (current.getSpanStart(existing.span) == token.start && current.getSpanEnd(existing.span) == token.end) {
                current.removeSpan(existing.span)
                existingIt.remove()
            }
        }
        val targetDrawable = drawable.mutate()
        val iw = targetDrawable.intrinsicWidth.coerceAtLeast(1)
        val ih = targetDrawable.intrinsicHeight.coerceAtLeast(1)
        if (!token.isImage) {
            val (w, h) = InlineEmoticonSizer.measure(
                sourceWidth = iw,
                sourceHeight = ih,
                assetPath = token.emoticonAssetPath,
                configuredWidthDp = PhoneConfiguration.getInstance().emoticonSize,
                density = resources.displayMetrics.density,
                availableWidthPx = maxImageWidthPx,
            )
            targetDrawable.setBounds(0, 0, w, h)
        } else {
            val scale = minOf(maxImageWidthPx.toFloat() / iw, maxImageHeightPx.toFloat() / ih, 1f)
            targetDrawable.setBounds(0, 0, (iw * scale).roundToInt().coerceAtLeast(1), (ih * scale).roundToInt().coerceAtLeast(1))
        }
        val span: ImageSpan = if (!token.isImage) InlineEmoticonSpan(targetDrawable) else ImageSpan(targetDrawable, ImageSpan.ALIGN_BOTTOM)
        boundSpans.add(BoundMediaSpan(span, token.source, token.resource))
        current.setSpan(span, token.start, token.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        requestLayout()
        invalidate()
    }

    private fun clearMediaSpans() {
        mediaLoadQueue.clear()
        failedResources.clear()
        val editable = text
        if (editable != null) {
            boundSpans.forEach { editable.removeSpan(it.span) }
        }
        boundSpans.clear()
    }

    private inner class MediaEditable(source: CharSequence) : SpannableStringBuilder(source) {
        override fun replace(start: Int, end: Int, tb: CharSequence, tbstart: Int, tbend: Int): SpannableStringBuilder {
            if (syncingFromCompose) {
                return super.replace(start, end, tb, tbstart, tbend)
            }
            val expanded = InlineMediaSource.expandSelection(start, end, displayedRanges(this))
            return super.replace(expanded[0], expanded[1], tb, tbstart, tbend)
        }
    }

    companion object {
        private const val MAX_CONCURRENT_LOADS = 2
        private val VISUAL_MARK_KINDS = setOf("b", "i", "u", "del", "quote", "collapse", "color", "size", "url")

        internal fun computeWrappedSelectionRange(
            from: Int,
            to: Int,
            openLength: Int,
            maxLength: Int,
        ): Pair<Int, Int> {
            val safeMax = maxLength.coerceAtLeast(0)
            val start = (from + openLength).coerceIn(0, safeMax)
            val end = (to + openLength).coerceIn(start, safeMax)
            return start to end
        }

        private fun packRange(start: Int, end: Int): Long = (start.toLong() shl 32) or (end.toLong() and 0xFFFFFFFFL)

        private fun displayedRanges(spanned: Spanned): List<IntRange> =
            spanned.getSpans(0, spanned.length, ImageSpan::class.java)
                .map { spanned.getSpanStart(it)..spanned.getSpanEnd(it) }
                .filter { it.first >= 0 && it.last > it.first }
                .sortedBy { it.first }
    }
}
