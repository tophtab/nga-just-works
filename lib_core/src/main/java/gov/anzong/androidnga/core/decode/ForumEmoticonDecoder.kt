package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.common.util.EmoticonUtils
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Renders the same built-in assets that the composer inserts. */
class ForumEmoticonDecoder : IForumDecoder {

    override fun decode(content: String?): String {
        if (content == null) return ""
        val matcher = EMOTICON.matcher(content)
        val result = StringBuffer()
        while (matcher.find()) {
            val category = matcher.group(1)
            val path = EmoticonUtils.resolveAssetPath(category, matcher.group(2)) ?: continue
            val attributes = if (EmoticonUtils.usesConfiguredWidth(path)) {
                " class='emoticon invertFilter'"
            } else {
                ""
            }
            val html = "<img$attributes src='file:///android_asset/$path'>"
            matcher.appendReplacement(result, Matcher.quoteReplacement(html))
        }
        matcher.appendTail(result)
        return result.toString()
    }

    companion object {
        private val EMOTICON = Pattern.compile("\\[s:([^\\[\\]:]*):([^\\[\\]]*)]")
    }
}
