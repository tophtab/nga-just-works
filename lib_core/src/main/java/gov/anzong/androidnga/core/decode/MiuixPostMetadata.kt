package gov.anzong.androidnga.core.decode

import java.io.UnsupportedEncodingException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.regex.Matcher
import java.util.regex.Pattern

/** Presentation of complete NGA metadata headers only; ordinary post text stays in the legacy decoder. */
object MiuixPostMetadata {
    private const val FLAGS = Pattern.CASE_INSENSITIVE
    private const val TARGET = "(?:\\[pid=\\d{1,50}(?:,\\d{1,50},\\d{1,50})?\\](?:Reply|回复)\\[/pid\\]" +
        "|\\[tid=\\d{1,50}\\](?:Topic|主题)\\[/tid\\]|\\[(?:Topic|Reply|主题|回复)\\])"
    private const val TIMESTAMP = "\\d{4}-\\d{2}-\\d{2}(?:[ T]\\d{2}:\\d{2}(?::\\d{2})?)?"
    // Complete UID names are opaque; outside them, quote/bold boundaries must not consume later prose.
    private const val HEADER_TEXT = "(?:(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])" +
        "|(?!(?:\\[/?(?:quote|b)\\]|</?b>|\\[uid=-?\\d{1,50}\\]))[\\s\\S])*?\\(" + TIMESTAMP + "\\)\\s*[:：]?\\s*"
    // Only the contiguous bare-BR/HTML-whitespace prefix after accepted metadata is structural.
    // Attributed/malformed BRs, entities and the first body token stop this scanner permanently.
    private val BARE_HEADER_BREAK = Pattern.compile("<br[\\t\\n\\r\\f ]*/?>", FLAGS)
    private val QUOTE_END = Pattern.compile("\\[/quote\\]", FLAGS)
    private const val METADATA_ONLY_QUOTE = "<div class='quote post-meta-only' >"
    private val METADATA_HEADER = Pattern.compile(
        "(?:(\\[quote\\]\\s*)(?:(" + TARGET + ")\\s*)?\\[b\\](" + HEADER_TEXT + ")\\[/b\\]" +
            "|\\[b\\]((?:Reply\\s+to|回复|回应)\\s*" + HEADER_TEXT + ")\\[/b\\])",
        FLAGS,
    )
    private val HTML_REPLY_HEADER = Pattern.compile(
        "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])" +
            "|<b>((?:Reply\\s+to|回复|回应)\\s*" + TARGET + "\\s*(?:" + HEADER_TEXT + "|[^<]*?))</b>",
        FLAGS,
    )
    private val HEADER = Pattern.compile(
        "\\A(?:(?:Reply\\s+to|回复|回应)\\s*(?<target>" + TARGET + ")\\s*)?" +
            "(?<by>Post\\s*by|发表者|发布者|作者)\\s+(?<author>[\\s\\S]+?)\\s+\\((?<time>" + TIMESTAMP + ")\\)\\s*[:：]?\\s*\\z",
        FLAGS,
    )
    private val UID = Pattern.compile("\\A\\[uid=(-?\\d{1,50})\\]([\\s\\S]*?)\\[/uid\\]\\z", FLAGS)
    private val ZERO_UID = Pattern.compile("0+")
    private val AUTHOR_ENTITY = Pattern.compile("&(amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);")
    private val UNESCAPED_AMP = Pattern.compile("&(?!(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)")
    private val PID = Pattern.compile("\\[pid=(\\d+)(?:,(\\d+),(\\d+))?\\].*", FLAGS)
    private val TID = Pattern.compile("\\[tid=(\\d+)\\].*", FLAGS)
    // Link coordinates must finish at their own opening tag. Wildcards here can
    // cross a PID-only tag and hide every intervening body character in href.
    // UID nickname contents are opaque, just as they are in metadata headers.
    private val POST_LINK = Pattern.compile(
        "(?>\\[uid=-?\\d{1,50}\\][\\s\\S]*?\\[/uid\\])" +
            "|\\[pid=(?<pid>\\d{1,50})(?:,(?<replyTid>\\d{1,50}),(?<page>\\d{1,50}))?\\]" +
            "(?<replyText>[^\\[\\]]*)\\[/pid\\]" +
            "|\\[tid=(?<tid>\\d{1,50})\\](?<topicText>[^\\[\\]]*)\\[/tid\\]",
        FLAGS,
    )
    private val COLLAPSE_TAG = Pattern.compile("\\[collapse(?:=([^\\]]*))?\\]|\\[/collapse\\]", FLAGS)

    /** Normalize the bare HTML reply dialect only; UID nickname contents are opaque. */
    @JvmStatic
    fun normalizeReplyHeader(source: String?): String {
        if (source == null) return ""
        val header = HTML_REPLY_HEADER.matcher(source)
        val normalized = StringBuffer()
        while (header.find()) {
            val group1 = header.group(1) ?: continue // Never reinterpret HTML-looking text inside a UID nickname.
            header.appendReplacement(normalized, Matcher.quoteReplacement("[b]$group1[/b]"))
        }
        header.appendTail(normalized)
        return normalized.toString()
    }

    /** Protect the same complete attributions in classic without changing its quote layout or spacing. */
    @JvmStatic
    internal fun prepareClassic(source: String, host: String?): Prepared {
        val prepared = Prepared(source)
        val safeHost = safeForumHost(host)
        val candidate = METADATA_HEADER.matcher(source)
        val result = StringBuffer()
        while (candidate.find()) {
            val quotePrefix = candidate.group(1)
            val quoted = quotePrefix != null
            val text = candidate.group(if (quoted) 3 else 4)
            val outerTarget = if (quoted) candidate.group(2) else null
            val header = recognizedHeader(text, outerTarget) ?: continue
            val target = outerTarget ?: header.group("target")
            val attribution = header.group("by") + " " + classicAuthor(header.group("author"), safeHost) +
                escapeText(text.substring(header.end("author")))
            val reply = if (target == null) "" else classicTarget(target, safeHost) + " "
            val formatted = "<b>" + (if (isTopic(target)) "Reply to " else "") + reply + attribution + "</b>"
            val html = when {
                quoted -> reply + "<b>" + attribution + "</b>"
                isTopic(target) -> formatted
                else -> "<div class='quote' >" + formatted + "</div>"
            }
            val replacement = (quotePrefix ?: "") + prepared.protect(html)
            candidate.appendReplacement(result, Matcher.quoteReplacement(replacement))
        }
        candidate.appendTail(result)
        prepared.content = result.toString()
        return prepared
    }

    private fun classicAuthor(source: String, host: String?): String {
        val uid = UID.matcher(source)
        val hasUid = uid.matches()
        val bracketed = source.startsWith("[") && source.endsWith("]")
        val name = authorName(
            when {
                hasUid -> uid.group(2)
                bracketed -> source.substring(1, source.length - 1)
                else -> source
            },
        )
        val anonymous = hasUid && (uid.group(1).startsWith("-") || ZERO_UID.matcher(uid.group(1)).matches())
        if (host == null || anonymous || (bracketed && !hasUid)) return displayText(name)
        return classicLink(host + "nuke.php?func=ucp&username=" + encodeUsername(name), name)
    }

    private fun classicTarget(source: String, host: String?): String {
        val pid = PID.matcher(source)
        val tid = TID.matcher(source)
        var path: String? = null
        if (pid.matches()) {
            path = if (pid.group(2) == null) {
                "read.php?pid=" + pid.group(1)
            } else {
                "read.php?searchpost=1&pid=" + pid.group(1) + "&tid=" + pid.group(2)
            }
        } else if (tid.matches()) {
            path = "read.php?tid=" + tid.group(1)
        }
        val label = if (isTopic(source)) "Topic" else "Reply"
        return if (host == null || path == null) "[$label]" else classicLink(host + path, label)
    }

    private fun classicLink(href: String, text: String): String {
        // Keep classic's raw query separators; quote delimiters and nickname BBCode are still escaped.
        return "<a href='" + href.replace("'", "&#39;").replace("\"", "&quot;")
            .replace("<", "&lt;").replace(">", "&gt;") +
            "' style='font-weight: bold;color:#3181f4'>[" + displayText(text) + "]</a>"
    }

    /** Decode bare targets without borrowing coordinates/body from a later tag. */
    @JvmStatic
    internal fun preparePostLinks(source: String, prepared: Prepared, host: String?): String {
        val safeHost = safeForumHost(host)
        val link = POST_LINK.matcher(source)
        val result = StringBuffer()
        while (link.find()) {
            val pid = link.group("pid")
            val tid = link.group("tid")
            if (pid == null && tid == null) continue // An opaque UID nickname.
            var text = link.group(if (pid == null) "topicText" else "replyText")
            if (text.isEmpty()) text = if (pid == null) "Topic" else "Reply"
            val replyTid = link.group("replyTid")
            val path = when {
                pid == null -> "read.php?tid=$tid"
                replyTid == null -> "read.php?pid=$pid"
                else -> "read.php?searchpost=1&pid=$pid&tid=$replyTid"
            }
            // Labels are encoded source, unlike semantic row.author values.
            val name = authorName(text)
            val html = if (safeHost == null) "[" + displayText(name) + "]" else classicLink(safeHost + path, name)
            link.appendReplacement(result, Matcher.quoteReplacement(prepared.protect(html)))
        }
        link.appendTail(result)
        return result.toString()
    }

    @JvmStatic
    internal fun prepare(source: String, host: String?): Prepared {
        val prepared = Prepared(source)
        val safeHost = safeForumHost(host)
        // Recognize the containing header first, never a quoted/reply-like header inside its UID name.
        val candidate = METADATA_HEADER.matcher(source)
        val result = StringBuilder(source.length)
        var cursor = 0
        while (candidate.find()) {
            val quotePrefix = candidate.group(1)
            val quoted = quotePrefix != null
            val header = renderHeader(
                candidate.group(if (quoted) 3 else 4),
                if (quoted) candidate.group(2) else null,
                safeHost,
            )
            if (header != null) {
                val boundary = scanStructuralHeaderBreaks(source, candidate.end())
                val quoteEnd = if (quoted) QUOTE_END.matcher(source).region(boundary.end, source.length) else null
                val metadataOnly = quoteEnd != null && quoteEnd.lookingAt()
                var replacement = if (quotePrefix == null) {
                    prepared.protect(METADATA_ONLY_QUOTE + header + "</div>")
                } else if (metadataOnly) {
                    // Element-only-child also matches metadata followed by bare prose; only the
                    // renderer may mark a quote whose next token is its closing quote tag.
                    prepared.protect(
                        METADATA_ONLY_QUOTE +
                            quotePrefix.substring("[quote]".length) + header,
                    )
                } else {
                    quotePrefix + prepared.protect(header)
                }
                replacement += boundary.whitespace
                var end = boundary.end
                if (metadataOnly && quoteEnd != null && isLeadingContentBoundary(source, candidate.start())) {
                    // Only a leading attribution owns the outside separator. A nested quote
                    // after outer prose must not consume that prose's following paragraph BRs.
                    val outside = scanStructuralHeaderBreaks(source, quoteEnd.end())
                    replacement += quoteEnd.group() + outside.whitespace
                    end = outside.end
                }
                result.append(source, cursor, candidate.start()).append(replacement)
                cursor = end
            }
        }
        result.append(source, cursor, source.length)
        prepared.content = prepareCollapses(result.toString(), prepared)
        return prepared
    }

    /** Call only at an accepted metadata boundary; leave all BRs after the first body token intact. */
    @JvmStatic
    fun consumeStructuralHeaderBreak(source: String?): String {
        if (source == null) return ""
        val boundary = scanStructuralHeaderBreaks(source, 0)
        return boundary.whitespace + source.substring(boundary.end)
    }

    /** Miuix comment metadata replaces only a complete leading numeric-PID reply header. */
    @JvmStatic
    fun stripLeadingCommentReplyHeader(source: String?): String {
        if (source == null) return ""
        val candidate = METADATA_HEADER.matcher(source)
        if (!candidate.lookingAt() || candidate.group(1) != null) return source
        val header = recognizedHeader(candidate.group(4), null)
        val target = header?.group("target") ?: return source
        val pid = PID.matcher(target)
        // Keep the legacy comment target scope (PID/TID/floor triplet), not topic headers.
        if (!pid.matches() || pid.group(2) == null) return source
        return consumeStructuralHeaderBreak(source.substring(candidate.end()))
    }

    private fun scanStructuralHeaderBreaks(source: String, start: Int): HeaderBoundary {
        val separator = BARE_HEADER_BREAK.matcher(source)
        val whitespace = StringBuilder()
        var cursor = start
        while (cursor < source.length) {
            val next = source[cursor]
            if (isHtmlWhitespace(next)) {
                whitespace.append(next)
                cursor++
            } else if (separator.region(cursor, source.length).lookingAt()) {
                cursor = separator.end()
            } else {
                break
            }
        }
        return HeaderBoundary(cursor, whitespace.toString())
    }

    private fun isHtmlWhitespace(value: Char): Boolean {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r' || value == '\u000C'
    }

    private fun isLeadingContentBoundary(source: String, end: Int): Boolean {
        for (i in 0 until end) {
            if (!isHtmlWhitespace(source[i])) return false
        }
        return true
    }

    private class HeaderBoundary(val end: Int, val whitespace: String)

    private fun prepareCollapses(source: String, prepared: Prepared): String {
        // Pair only collapse tags, without parsing or changing their body. Unpaired tags retain the legacy fallback.
        val tags = COLLAPSE_TAG.matcher(source)
        val openings = ArrayDeque<Int>()
        val paired = HashSet<Int>()
        while (tags.find()) {
            if (!tags.group().equals("[/collapse]", ignoreCase = true)) {
                openings.push(tags.start())
            } else if (!openings.isEmpty()) {
                paired.add(openings.pop())
                paired.add(tags.start())
            }
        }
        tags.reset()
        val result = StringBuffer()
        while (tags.find()) {
            if (!paired.contains(tags.start())) continue
            val html = if (tags.group().equals("[/collapse]", ignoreCase = true)) {
                "</div></div>"
            } else {
                val title = tags.group(1)
                "<div class='collapse-block'><button type='button' class='attach-show collapse-show' onclick='toggleCollapse(this)'>点击显示内容" +
                    (if (title.isNullOrEmpty()) "" else " : " + escapeText(title)) +
                    "</button><div name='collapse' class='collapse' style='display:none'>"
            }
            tags.appendReplacement(result, Matcher.quoteReplacement(prepared.protect(html)))
        }
        tags.appendTail(result)
        return result.toString()
    }

    private fun recognizedHeader(source: String?, outerTarget: String?): Matcher? {
        if (source == null) return null
        val header = HEADER.matcher(source)
        if (!header.matches() || (outerTarget != null && header.group("target") != null)) return null
        val author = header.group("author")
        if (author.regionMatches(0, "[uid=", 0, 5, ignoreCase = true) && !UID.matcher(author).matches()) return null
        return header
    }

    private fun renderHeader(source: String?, outerTarget: String?, host: String?): String? {
        val header = recognizedHeader(source, outerTarget) ?: return null
        val author = header.group("author")
        val html = StringBuilder("<div class='post-meta'>")
        val replyTarget = header.group("target")
        // PID/Reply targets already supply the single reply chip; Topic still needs its verb.
        if (replyTarget != null && isTopic(replyTarget)) html.append(chip("回复", null))
        val target = outerTarget ?: replyTarget
        if (target != null) html.append(target(target, host))
        html.append(chip("发表者", null))
        html.append(author(author, host))
        html.append("<span class='post-meta-time'>(").append(escapeText(header.group("time"))).append(")</span></div>")
        return html.toString()
    }

    private fun isTopic(source: String?): Boolean {
        return source != null && (TID.matcher(source).matches() || source.equals("[Topic]", ignoreCase = true) || source == "[主题]")
    }

    private fun target(source: String, host: String?): String {
        val pid = PID.matcher(source)
        val tid = TID.matcher(source)
        if (pid.matches()) {
            val path = if (pid.group(2) == null) {
                "read.php?pid=" + pid.group(1)
            } else {
                "read.php?searchpost=1&pid=" + pid.group(1) + "&tid=" + pid.group(2)
            }
            return chip("回复", if (host == null) null else host + path)
        }
        if (tid.matches()) return chip("主题", if (host == null) null else host + "read.php?tid=" + tid.group(1))
        return chip(if (source.equals("[Topic]", ignoreCase = true) || source == "[主题]") "主题" else "回复", null)
    }

    private fun author(source: String, host: String?): String {
        val uid = UID.matcher(source)
        var name = authorName(source)
        var href: String? = null
        if (uid.matches()) {
            name = authorName(uid.group(2))
            val id = uid.group(1)
            if (host != null && !id.startsWith("-") && !ZERO_UID.matcher(id).matches()) {
                href = host + "nuke.php?func=ucp&uid=" + id
            }
        } else if (source.startsWith("[") && source.endsWith("]")) {
            name = authorName(source.substring(1, source.length - 1))
        } else if (host != null) {
            // Charset overload is newer than the application's minimum Android API.
            href = host + "nuke.php?func=ucp&username=" + encodeUsername(name)
        }
        return element("post-meta-author", name, href)
    }

    /** Decode one entity layer in a recognized nickname, not in the post body or its identifiers. */
    private fun authorName(source: String): String {
        val entities = AUTHOR_ENTITY.matcher(source)
        val name = StringBuffer()
        while (entities.find()) {
            val entity = entities.group(1)
            val value = when (entity) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                else -> try {
                    val codePoint = if (entity.startsWith("#x")) {
                        entity.substring(2).toInt(16)
                    } else {
                        entity.substring(1).toInt(10)
                    }
                    if (Character.isValidCodePoint(codePoint) && codePoint != 0 &&
                        (codePoint < Character.MIN_SURROGATE.code || codePoint > Character.MAX_SURROGATE.code)
                    ) {
                        String(Character.toChars(codePoint))
                    } else {
                        entities.group()
                    }
                } catch (_: NumberFormatException) {
                    entities.group()
                }
            }
            entities.appendReplacement(name, Matcher.quoteReplacement(value))
        }
        entities.appendTail(name)
        return name.toString()
    }

    private fun encodeUsername(name: String): String {
        return try {
            URLEncoder.encode(name, StandardCharsets.UTF_8.name())
        } catch (impossible: UnsupportedEncodingException) {
            throw IllegalStateException(impossible)
        }
    }

    private fun chip(text: String, href: String?): String {
        return element("post-meta-label", text, href)
    }

    private fun element(cssClass: String, text: String, href: String?): String {
        // Later image/album/emoticon decoders must not interpret a username's literal BBCode as post media.
        // Text is semantic here: escape every ampersand so entity-looking literal text is not decoded again.
        val display = displayText(text)
        return if (href == null) {
            "<span class='$cssClass'>$display</span>"
        } else {
            "<a class='$cssClass' href='${escapeText(href)}'>$display</a>"
        }
    }

    private fun displayText(text: String): String {
        return escapeText(text.replace("&", "&amp;")).replace("[", "&#91;").replace("]", "&#93;")
    }

    private fun safeForumHost(host: String?): String? {
        if (host == null) return null
        return try {
            val uri = URI.create(host)
            if (!("https".equals(uri.scheme, ignoreCase = true) || "http".equals(uri.scheme, ignoreCase = true)) ||
                uri.host == null || uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null
            ) return null
            if (host.endsWith("/")) host else "$host/"
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Escape text and quoted attributes once, including literal replacement metacharacters. */
    @JvmStatic
    fun escapeText(text: String?): String {
        if (text == null) return ""
        return UNESCAPED_AMP.matcher(text).replaceAll("&amp;")
            .replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;")
    }

    /** Generated HTML is opaque to all subsequent legacy BBCode and entity replacement passes. */
    internal class Prepared(source: String) {
        @JvmField
        var content: String = ""
        private val prefix: String
        private val fragments: MutableList<String> = ArrayList()

        init {
            var candidate = "\uE000miuix-metadata:"
            while (source.contains(candidate)) candidate += ":"
            prefix = candidate
        }

        fun protect(html: String): String {
            val token = prefix + fragments.size + "\uE001"
            fragments.add(html)
            return token
        }

        fun restore(html: String): String {
            // Match only the original input. Inserted fragments may contain token-looking
            // nickname text and must never become input to another replacement pass.
            val tokens = Pattern.compile(Pattern.quote(prefix) + "([0-9]+)\uE001").matcher(html)
            val restored = StringBuffer()
            while (tokens.find()) {
                var replacement = tokens.group()
                try {
                    val index = tokens.group(1).toInt()
                    if (index < fragments.size) replacement = fragments[index]
                } catch (_: NumberFormatException) {
                    // Unknown/oversized literal tokens are text, not fragment references.
                }
                tokens.appendReplacement(restored, Matcher.quoteReplacement(replacement))
            }
            tokens.appendTail(restored)
            return restored.toString()
        }
    }
}
