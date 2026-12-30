package gov.anzong.androidnga.ui.post

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Pure BBCode insertion and selection-wrapping helpers for Compose [TextFieldValue].
 */
object BbCodeFormatInserter {

    fun wrapSelection(
        value: TextFieldValue,
        openTag: String,
        closeTag: String,
    ): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(0, text.length)
        return if (start == end) {
            val newText = text.substring(0, start) + openTag + closeTag + text.substring(end)
            val cursor = start + openTag.length
            value.copy(text = newText, selection = TextRange(cursor), composition = null)
        } else {
            val selected = text.substring(start, end)
            val newText = text.substring(0, start) + openTag + selected + closeTag + text.substring(end)
            val innerStart = start + openTag.length
            val innerEnd = innerStart + selected.length
            value.copy(text = newText, selection = TextRange(innerStart, innerEnd), composition = null)
        }
    }

    fun insertAtCursor(
        value: TextFieldValue,
        snippet: String,
    ): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(0, text.length)
        val newText = text.substring(0, start) + snippet + text.substring(end)
        val cursor = start + snippet.length
        return value.copy(text = newText, selection = TextRange(cursor), composition = null)
    }

    fun bold(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[b]", "[/b]")

    fun italic(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[i]", "[/i]")

    fun underline(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[u]", "[/u]")

    fun delete(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[del]", "[/del]")

    fun quote(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[quote]", "[/quote]")

    fun collapse(value: TextFieldValue, title: String? = null): TextFieldValue {
        val cleanTitle = title?.trim()
        val openTag = if (cleanTitle.isNullOrEmpty()) "[collapse]" else "[collapse=$cleanTitle]"
        return wrapSelection(value, openTag, "[/collapse]")
    }

    fun code(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[code]", "[/code]")

    fun color(value: TextFieldValue, colorName: String): TextFieldValue =
        wrapSelection(value, "[color=${colorName.trim()}]", "[/color]")

    fun size(value: TextFieldValue, percent: Int): TextFieldValue =
        wrapSelection(value, "[size=${percent}%]", "[/size]")

    fun url(value: TextFieldValue, href: String, label: String? = null): TextFieldValue {
        val cleanHref = href.trim()
        val cleanLabel = label?.trim()
        return when {
            !cleanLabel.isNullOrEmpty() && cleanHref.isNotEmpty() ->
                insertAtCursor(value, "[url=$cleanHref]$cleanLabel[/url]")
            !cleanLabel.isNullOrEmpty() ->
                insertAtCursor(value, "[url]$cleanLabel[/url]")
            cleanHref.isNotEmpty() && !value.selection.collapsed ->
                wrapSelection(value, "[url=$cleanHref]", "[/url]")
            cleanHref.isNotEmpty() ->
                insertAtCursor(value, "[url]$cleanHref[/url]")
            else ->
                wrapSelection(value, "[url]", "[/url]")
        }
    }

    fun image(value: TextFieldValue, url: String): TextFieldValue {
        val cleanUrl = url.trim()
        return if (cleanUrl.isEmpty()) {
            wrapSelection(value, "[img]", "[/img]")
        } else {
            insertAtCursor(value, "[img]$cleanUrl[/img]")
        }
    }

    fun emoticon(value: TextFieldValue, code: String): TextFieldValue =
        insertAtCursor(value, code)

    fun roll(value: TextFieldValue, expression: String): TextFieldValue {
        val cleanExpression = expression.trim()
        return if (cleanExpression.isEmpty()) {
            wrapSelection(value, "[dice]", "[/dice]")
        } else {
            insertAtCursor(value, "[dice]$cleanExpression[/dice]")
        }
    }

    fun heading(value: TextFieldValue): TextFieldValue = wrapSelection(value, "[h]", "[/h]")

    fun align(value: TextFieldValue, mode: String): TextFieldValue =
        wrapSelection(value, "[align=${mode.trim()}]", "[/align]")
}
