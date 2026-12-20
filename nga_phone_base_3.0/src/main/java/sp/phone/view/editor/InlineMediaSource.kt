package sp.phone.view.editor

import gov.anzong.androidnga.common.util.EmoticonUtils
import gov.anzong.androidnga.common.util.NgaImageHost
import java.net.URI
import java.net.URISyntaxException
import java.util.regex.Pattern
import kotlin.math.max
import kotlin.math.min

/** Source offsets are UTF-16 editor offsets. Parsing never rewrites the document. */
object InlineMediaSource {
    private val TOKEN: Pattern = Pattern.compile(
        "\\[s:([^:\\[\\]\\s]+):([^\\[\\]\\r\\n]+)]|\\[img]([^\\[\\]]+)\\[/img]",
        Pattern.CASE_INSENSITIVE,
    )

    class Token(
        @JvmField val start: Int,
        @JvmField val end: Int,
        @JvmField val source: String,
        @JvmField val resource: String,
        @JvmField val image: Boolean,
    )

    @JvmStatic
    fun parse(source: String, attachmentsPrefix: String?): List<Token> {
        val result = ArrayList<Token>()
        val matcher = TOKEN.matcher(source)
        while (matcher.find()) {
            val imageGroup = matcher.group(3)
            val image = imageGroup != null
            val resource = if (image) {
                imageUrl(imageGroup.trim(), attachmentsPrefix)
            } else {
                val asset = EmoticonUtils.resolveAssetPath(matcher.group(1), matcher.group(2))
                asset?.let { "file:///android_asset/$it" }
            }
            if (resource != null) {
                result.add(Token(matcher.start(), matcher.end(), matcher.group(), resource, image))
            }
        }
        return result
    }

    @JvmStatic
    fun imageUrl(value: String, prefix: String?): String? {
        var normalized = if (value.startsWith("./")) (prefix ?: "") + value.substring(1) else value
        normalized = NgaImageHost.normalizeLegacyHosts(normalized, prefix) ?: return null
        return try {
            val uri = URI(normalized)
            val scheme = uri.scheme
            if (!(scheme.equals("https", ignoreCase = true) || scheme.equals("http", ignoreCase = true)) ||
                uri.host == null || uri.rawUserInfo != null ||
                uri.rawFragment != null || normalized.indexOf('|') >= 0
            ) {
                null
            } else {
                normalized
            }
        } catch (_: URISyntaxException) {
            null
        }
    }

    /** Expand only displayed media, not unknown, loading or failed source text. */
    @JvmStatic
    fun expand(start: Int, end: Int, displayedRanges: List<IntArray>): IntArray {
        var low = min(start, end)
        var high = max(start, end)
        for (range in displayedRanges) {
            if (low < range[1] && high > range[0]) {
                low = min(low, range[0])
                high = max(high, range[1])
            }
        }
        return if (start <= end) intArrayOf(low, high) else intArrayOf(high, low)
    }

    /** An async delivery belongs to one exact source revision and view lifetime. */
    class Revision {
        private var generation: Long = 0
        private var closed: Boolean = false

        fun changed(): Long = ++generation

        fun current(): Long = generation

        fun close() {
            closed = true
            generation++
        }

        fun accepts(expected: Long, token: Token, source: CharSequence): Boolean {
            return !closed && generation == expected && token.end <= source.length &&
                token.source.contentEquals(source.subSequence(token.start, token.end))
        }
    }
}
