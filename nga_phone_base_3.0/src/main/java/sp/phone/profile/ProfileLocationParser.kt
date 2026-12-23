package sp.phone.profile

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import java.util.Locale

/** Reads only the latest public profile location from inline `__UCPUSER` without executing JS. */
object ProfileLocationParser {

    internal const val MAX_LOCATION_LENGTH = 80
    internal const val MAX_NESTING = 48
    private const val USER_VARIABLE = "__UCPUSER"

    private val REJECTED_VALUES = setOf("null", "undefined", "unknown", "n/a", "未知", "暂无", "不详", "-", "--")
    private val ALLOWED_PUNCTUATION = setOf(
        '-'.code, '·'.code, '\''.code, '’'.code, '('.code, ')'.code,
        '（'.code, '）'.code, ','.code, '，'.code, '、'.code, '.'.code,
    )
    private val RAW_TEXT_TAGS = setOf(
        "script", "style", "textarea", "title", "xmp", "iframe", "noembed", "noframes", "noscript",
    )
    private val JS_MIME_TYPES = setOf(
        "text/javascript", "application/javascript", "text/ecmascript", "application/ecmascript", "module",
    )
    private val EXPRESSION_KEYWORDS = setOf(
        "return", "throw", "case", "typeof", "void", "delete",
        "new", "yield", "await", "in", "instanceof", "else", "do",
    )

    fun parse(source: String?, requestedUid: Int): ProfileLocationResult {
        if (source.isNullOrBlank() || requestedUid <= 0) return ProfileLocationResult.failure()
        val user = try {
            extractWebUser(source)
        } catch (_: RuntimeException) {
            return ProfileLocationResult.failure()
        }
        // A successful web profile has identified inline data; HTML alone proves nothing.
        if (user == null || user.containsKey("error")) return ProfileLocationResult.rejected()
        if (user.containsKey("uid")) {
            val uid = user["uid"]
            if ((uid !is String && uid !is Number) || requestedUid.toString() != uid.toString()) {
                return ProfileLocationResult.rejected()
            }
        } else {
            val username = user["username"] as? String
            if (username.isNullOrBlank() ||
                !(user.containsKey("posts") || user.containsKey("group") || user.containsKey("regdate"))
            ) {
                return ProfileLocationResult.rejected()
            }
        }

        val raw = user["ipLoc"] ?: return ProfileLocationResult.success(null)
        if (raw !is String) return ProfileLocationResult.failure()
        val location = stripSpaces(raw)
        if (location.isEmpty()) return ProfileLocationResult.success(null)
        return if (isDisplayableLocation(location)) {
            ProfileLocationResult.success(location)
        } else {
            ProfileLocationResult.failure()
        }
    }

    internal fun isDisplayableLocation(location: String?): Boolean {
        if (location.isNullOrEmpty() || location.codePointCount(0, location.length) > MAX_LOCATION_LENGTH) return false
        if (location.lowercase(Locale.ROOT) in REJECTED_VALUES) return false
        var hasLetter = false
        var offset = 0
        while (offset < location.length) {
            val cp = location.codePointAt(offset)
            offset += Character.charCount(cp)
            when {
                Character.isLetter(cp) -> hasLetter = true
                cp == 0x2028 || cp == 0x2029 -> return false
                Character.isSpaceChar(cp) -> Unit
                Character.getType(cp) == Character.NON_SPACING_MARK.toInt() -> Unit
                Character.getType(cp) == Character.COMBINING_SPACING_MARK.toInt() -> Unit
                cp in ALLOWED_PUNCTUATION -> Unit
                else -> return false
            }
        }
        return hasLetter
    }

    private fun stripSpaces(value: String): String {
        var start = 0
        var end = value.length
        while (start < end) {
            val cp = value.codePointAt(start)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break
            start += Character.charCount(cp)
        }
        while (end > start) {
            val cp = value.codePointBefore(end)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break
            end -= Character.charCount(cp)
        }
        return value.substring(start, end)
    }

    /** Null means no supported inline assignment; malformed identified data throws. */
    internal fun extractWebUser(html: String): JSONObject? {
        var cursor = 0
        var templateDepth = 0
        while (true) {
            cursor = html.indexOf('<', cursor)
            if (cursor < 0) return null
            if (html.startsWith("<!--", cursor)) {
                val end = html.indexOf("-->", cursor + 4)
                if (end < 0) return null
                cursor = end + 3
                continue
            }
            val closing = html.startsWith("</", cursor)
            val nameStart = cursor + if (closing) 2 else 1
            if (nameStart >= html.length) return null
            val first = html[nameStart]
            if (!first.isLetter() && first != '!' && first != '?') {
                cursor++
                continue
            }
            var nameEnd = nameStart
            while (nameEnd < html.length && !isTagBoundary(html[nameEnd])) nameEnd++
            val end = tagEnd(html, nameEnd)
            if (end < 0) return null
            val name = html.substring(nameStart, nameEnd).lowercase(Locale.ROOT)
            cursor = end + 1
            if (name == "template") {
                templateDepth = if (closing) maxOf(0, templateDepth - 1) else templateDepth + 1
            }
            if (closing) continue
            if (name == "plaintext") return null
            if (name in RAW_TEXT_TAGS) {
                val close = closingTag(html, name, cursor)
                val scriptEnd = if (close < 0) html.length else close
                if (name == "script" && templateDepth == 0 && isInlineJavaScript(html, nameEnd, end)) {
                    val json = userObject(html, cursor, scriptEnd)
                    if (json != null) {
                        if (close < 0) throw malformedData()
                        val decoded = JSON.parse(
                            json,
                            JSONReader.Feature.AllowUnQuotedFieldNames,
                            JSONReader.Feature.DisableReferenceDetect,
                            JSONReader.Feature.DisableSingleQuote,
                        )
                        return decoded as? JSONObject ?: throw malformedData()
                    }
                }
                cursor = scriptEnd
            }
        }
    }

    private fun tagEnd(source: String, start: Int): Int {
        var quote = '\u0000'
        for (i in start until source.length) {
            val c = source[i]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else if (c == '\'' || c == '"') {
                quote = c
            } else if (c == '>') {
                return i
            }
        }
        return -1
    }

    private fun closingTag(source: String, name: String, start: Int): Int {
        var cursor = start
        while (true) {
            cursor = source.indexOf("</", cursor)
            if (cursor < 0) return -1
            val afterName = cursor + 2 + name.length
            if (source.regionMatches(cursor + 2, name, 0, name.length, ignoreCase = true) &&
                afterName < source.length && isTagBoundary(source[afterName])
            ) {
                return cursor
            }
            cursor += 2
        }
    }

    private fun isTagBoundary(c: Char): Boolean = c.isWhitespace() || c == '>' || c == '/'

    private fun isInlineJavaScript(html: String, start: Int, end: Int): Boolean {
        var i = start
        while (i < end) {
            if (isTagBoundary(html[i])) {
                i++
                continue
            }
            val nameStart = i
            while (i < end && !isTagBoundary(html[i]) && html[i] != '=') i++
            val name = html.substring(nameStart, i)
            while (i < end && html[i].isWhitespace()) i++
            var value = ""
            if (i < end && html[i] == '=') {
                i++
                while (i < end && html[i].isWhitespace()) i++
                if (i < end && (html[i] == '"' || html[i] == '\'')) {
                    val quote = html[i++]
                    val valueStart = i
                    while (i < end && html[i] != quote) i++
                    value = html.substring(valueStart, i)
                    i++
                } else {
                    val valueStart = i
                    while (i < end && !html[i].isWhitespace()) i++
                    value = html.substring(valueStart, i)
                }
            }
            if (name.equals("src", ignoreCase = true)) return false
            if (name.equals("type", ignoreCase = true) && value.isNotEmpty() &&
                value.lowercase(Locale.ROOT) !in JS_MIME_TYPES
            ) {
                return false
            }
        }
        return true
    }

    private fun userObject(source: String, start: Int, end: Int): String? {
        var statementStart = true
        var expressionStart = true
        var canEndStatement = false
        var i = start
        while (i < end) {
            val next = skipTrivia(source, i, end)
            if (canEndStatement && hasLineBreak(source, i, next)) statementStart = true
            i = next
            if (i >= end) break
            val c = source[i]
            when {
                c == '"' || c == '\'' || c == '`' -> {
                    i = if (c == '`') templateEnd(source, i, end, 1) else quotedEnd(source, i, end)
                    statementStart = false; expressionStart = false; canEndStatement = true
                }
                c == '/' && (expressionStart || statementStart) -> {
                    i = regexEnd(source, i, end)
                    statementStart = false; expressionStart = false; canEndStatement = true
                }
                Character.isJavaIdentifierPart(c) -> {
                    val tokenStart = i++
                    while (i < end && Character.isJavaIdentifierPart(source[i])) i++
                    val token = source.substring(tokenStart, i)
                    if (statementStart && token == USER_VARIABLE) {
                        val eq = skipTrivia(source, i, end)
                        if (eq < end && source[eq] == '=' &&
                            (eq + 1 >= end || (source[eq + 1] != '=' && source[eq + 1] != '>'))
                        ) {
                            val objStart = skipTrivia(source, eq + 1, end)
                            val objEnd = objectEnd(source, objStart, end)
                            val after = skipTrivia(source, objEnd, end)
                            if (after < end && source[after] != ';' && source[after] != ',') {
                                throw malformedData()
                            }
                            return source.substring(objStart, objEnd)
                        }
                    }
                    statementStart = token == "var" || token == "let" || token == "const"
                    expressionStart = statementStart || token in EXPRESSION_KEYWORDS
                    canEndStatement = !expressionStart
                }
                else -> {
                    i++
                    statementStart = c == ';'
                    expressionStart = c != ']' && c != '.'
                    canEndStatement = c == ')' || c == ']' || c == '}'
                }
            }
        }
        return null
    }

    private fun hasLineBreak(source: String, start: Int, end: Int): Boolean {
        for (i in start until end) if (isLineBreak(source[i])) return true
        return false
    }

    private fun isLineBreak(c: Char): Boolean = c == '\n' || c == '\r' || c == '\u2028' || c == '\u2029'

    private fun skipTrivia(source: String, start: Int, end: Int): Int {
        var i = start
        while (i < end) {
            when {
                source[i].isWhitespace() -> i++
                source.startsWith("/*", i) -> {
                    val close = source.indexOf("*/", i + 2)
                    i = if (close < 0 || close >= end) end else close + 2
                }
                source.startsWith("//", i) || source.startsWith("<!--", i) || source.startsWith("-->", i) -> {
                    while (i < end && !isLineBreak(source[i])) i++
                }
                else -> break
            }
        }
        return i
    }

    private fun quotedEnd(source: String, start: Int, end: Int): Int {
        val quote = source[start]
        var i = start + 1
        while (i < end) {
            val c = source[i]
            if (c == '\\') i += 2
            else if (c == quote) return i + 1
            else i++
        }
        return end
    }

    private fun templateEnd(source: String, start: Int, end: Int, nesting: Int): Int {
        var braces = 0
        var expressionStart = true
        var i = start + 1
        while (i < end) {
            if (braces != 0) {
                i = skipTrivia(source, i, end)
                if (i >= end) break
            }
            val c = source[i]
            if (braces == 0) {
                when {
                    c == '\\' -> i += 2
                    c == '`' -> return i + 1
                    c == '$' && i + 1 < end && source[i + 1] == '{' -> {
                        braces = 1; expressionStart = true; i += 2
                    }
                    else -> i++
                }
            } else {
                when {
                    c == '"' || c == '\'' -> {
                        i = quotedEnd(source, i, end); expressionStart = false
                    }
                    c == '`' -> {
                        if (nesting + braces >= MAX_NESTING) return end
                        i = templateEnd(source, i, end, nesting + braces); expressionStart = false
                    }
                    c == '/' && expressionStart -> {
                        i = regexEnd(source, i, end); expressionStart = false
                    }
                    Character.isJavaIdentifierPart(c) -> {
                        val tokenStart = i++
                        while (i < end && Character.isJavaIdentifierPart(source[i])) i++
                        expressionStart = source.substring(tokenStart, i) in EXPRESSION_KEYWORDS
                    }
                    else -> {
                        if (c == '{') braces++
                        if (c == '}') braces--
                        if (nesting + braces > MAX_NESTING) return end
                        expressionStart = c != ']' && c != '.' && c != '}'
                        i++
                    }
                }
            }
        }
        return end
    }

    private fun regexEnd(source: String, start: Int, end: Int): Int {
        var charClass = false
        var i = start + 1
        while (i < end) {
            val c = source[i]
            when {
                c == '\\' -> i += 2
                isLineBreak(c) -> return i
                c == '[' -> { charClass = true; i++ }
                c == ']' -> { charClass = false; i++ }
                c == '/' && !charClass -> return i + 1
                else -> i++
            }
        }
        return end
    }

    private fun objectEnd(source: String, start: Int, end: Int): Int {
        if (start >= end || source[start] != '{') throw malformedData()
        val expected = CharArray(MAX_NESTING)
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until end) {
            val c = source[i]
            if (inString) {
                if (c.code < 0x20) throw malformedData()
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{', '[' -> {
                        if (depth == MAX_NESTING) throw malformedData()
                        expected[depth++] = if (c == '{') '}' else ']'
                    }
                    '}', ']' -> {
                        if (depth == 0 || expected[--depth] != c) throw malformedData()
                        if (depth == 0) return i + 1
                    }
                    '\'', '/', '`' -> throw malformedData()
                }
            }
        }
        throw malformedData()
    }

    private fun malformedData() = IllegalArgumentException("Malformed web profile data")
}
