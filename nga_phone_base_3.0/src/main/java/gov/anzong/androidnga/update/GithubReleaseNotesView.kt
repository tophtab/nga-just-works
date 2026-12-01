package gov.anzong.androidnga.update

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BulletSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.widget.TextView
import kotlin.math.roundToInt

/** A small native heading/list renderer. No HTML, LinkMovementMethod, URLSpan or WebView. */
internal fun TextView.setGithubReleaseNotes(notes: String) {
    val formatted = SpannableStringBuilder()
    val lines = GithubReleaseNotes.parse(notes)
    lines.forEachIndexed { index, line ->
        val start = formatted.length
        formatted.append(line.text)
        if (index != lines.lastIndex) formatted.append('\n')
        val end = formatted.length
        if (end > start) {
            when (line.kind) {
                GithubReleaseNoteKind.HEADING -> {
                    formatted.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    formatted.setSpan(RelativeSizeSpan(1.1f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                GithubReleaseNoteKind.BULLET -> formatted.setSpan(
                    BulletSpan((8 * resources.displayMetrics.density).roundToInt(), currentTextColor,
                        (2 * resources.displayMetrics.density).roundToInt()), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                GithubReleaseNoteKind.TEXT -> Unit
            }
        }
    }
    text = formatted
}
