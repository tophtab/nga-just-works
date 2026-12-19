package sp.phone.profile

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import java.util.Locale

/** Extracts the web UCP page's literal data without executing any JavaScript. */
object ProfileWebUserParser {

    const val MAX_NESTING: Int = 48
    private const val USER_VARIABLE = "__UCPUSER"

    /** Null means no supported inline assignment; malformed identified data throws. */
    @JvmStatic
    fun parse(html: String): JSONObject? {
        var cursor = 0
        var templateDepth = 0
        while (true) {
            cursor = html.indexOf('<', cursor)
            if (cursor < 0) break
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
            if (!Character.isLetter(first) && first != '!' && first != '?') {
                // A less-than sign in page text does not consume the following real tag.
                cursor++
                continue
            }
            var nameEnd = nameStart
            while (nameEnd < html.length && !isTagBoundary(html[nameEnd])) {
                nameEnd++
            }
            val end = tagEnd(html, nameEnd)
            if (end < 0) return null
            val name = html.substring(nameStart, nameEnd).lowercase(Locale.ROOT)
            cursor = end + 1
            if (name == "template") {
                templateDepth = if (closing) maxOf(0, templateDepth - 1) else templateDepth + 1
            }
            if (closing) continue
            if (name == "plaintext") return null
            when (name) {
                "script", "style", "textarea", "title", "xmp", "iframe",
                "noembed", "noframes", "noscript",
                -> {
                    val close = closingTag(html, name, cursor)
                    val scriptEnd = if (close < 0) html.length else close
                    if (name == "script" && templateDepth == 0 &&
                        isInlineJavaScript(html, nameEnd, end)
                    ) {
                        val json = userObject(html, cursor, scriptEnd)
                        if (json != null) {
                            if (close < 0) throw malformedData()
                            val decoded = JSON.parse(
                                json,
                                JSONReader.Feature.AllowUnQuotedFieldNames,
                                JSONReader.Feature.DisableReferenceDetect,
                                JSONReader.Feature.DisableSingleQuote,
                            )
                            if (decoded !is JSONObject) throw malformedData()
                            return decoded
                        }
                    }
                    cursor = scriptEnd
                }
            }
        }
        return null
    }

    private fun tagEnd(source: String, start: Int): Int {
        var quote = 0.toChar()
        for (i in start until source.length) {
            val c = source[i]
            if (quote.code != 0) {
                if (c == quote) quote = 0.toChar()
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
            if (cursor < 0) break
            val afterName = cursor + 2 + name.length
            if (source.regionMatches(cursor + 2, name, 0, name.length, ignoreCase = true) &&
                afterName < source.length && isTagBoundary(source[afterName])
            ) {
                return cursor
            }
            cursor += 2
        }
        return -1
    }

    private fun isTagBoundary(c: Char): Boolean =
        Character.isWhitespace(c) || c == '>' || c == '/'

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
            while (i < end && Character.isWhitespace(html[i])) i++
            var value = ""
            if (i < end && html[i] == '=') {
                i++
                while (i < end && Character.isWhitespace(html[i])) i++
                if (i < end && (html[i] == '"' || html[i] == '\'')) {
                    val quote = html[i++]
                    val valueStart = i
                    while (i < end && html[i] != quote) i++
                    value = html.substring(valueStart, i)
                    i++
                } else {
                    val valueStart = i
                    while (i < end && !Character.isWhitespace(html[i])) i++
                    value = html.substring(valueStart, i)
                }
            }
            if (name.equals("src", ignoreCase = true)) return false
            if (name.equals("type", ignoreCase = true) && value.isNotEmpty() &&
                !value.equals("text/javascript", ignoreCase = true) &&
                !value.equals("application/javascript", ignoreCase = true) &&
                !value.equals("text/ecmascript", ignoreCase = true) &&
                !value.equals("application/ecmascript", ignoreCase = true) &&
                !value.equals("module", ignoreCase = true)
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
            if (c == '"' || c == '\'' || c.code == 0x60) {
                i = if (c.code == 0x60) templateEnd(source, i, end, 1) else quotedEnd(source, i, end)
                statementStart = false
                expressionStart = false
                canEndStatement = true
            } else if (c == '/' && (expressionStart || statementStart)) {
                i = regexEnd(source, i, end)
                statementStart = false
                expressionStart = false
                canEndStatement = true
            } else if (Character.isJavaIdentifierPart(c)) {
                val tokenStart = i++
                while (i < end && Character.isJavaIdentifierPart(source[i])) i++
                val token = source.substring(tokenStart, i)
                if (statementStart && USER_VARIABLE == token) {
                    val equals = skipTrivia(source, i, end)
                    if (equals < end && source[equals] == '=' &&
                        (equals + 1 >= end || (source[equals + 1] != '=' && source[equals + 1] != '>'))
                    ) {
                        val objectStart = skipTrivia(source, equals + 1, end)
                        val objectEnd = objectEnd(source, objectStart, end)
                        val after = skipTrivia(source, objectEnd, end)
                        if (after < end && source[after] != ';' && source[after] != ',') {
                            throw malformedData()
                        }
                        return source.substring(objectStart, objectEnd)
                    }
                }
                statementStart = token == "var" || token == "let" || token == "const"
                expressionStart = statementStart || expressionKeyword(token)
                canEndStatement = !expressionStart
            } else {
                i++
                statementStart = c == ';'
                expressionStart = c != ']' && c != '.'
                canEndStatement = c == ')' || c == ']' || c == '}'
            }
        }
        return null
    }

    private fun expressionKeyword(token: String): Boolean =
        token == "return" || token == "throw" || token == "case" ||
            token == "typeof" || token == "void" || token == "delete" ||
            token == "new" || token == "yield" || token == "await" ||
            token == "in" || token == "instanceof" ||
            token == "else" || token == "do"

    private fun hasLineBreak(source: String, start: Int, end: Int): Boolean {
        for (i in start until end) {
            if (isLineBreak(source[i])) return true
        }
        return false
    }

    private fun isLineBreak(c: Char): Boolean =
        c == '\n' || c == '\r' || c.code == 0x2028 || c.code == 0x2029

    private fun skipTrivia(source: String, start: Int, end: Int): Int {
        var i = start
        while (i < end) {
            if (Character.isWhitespace(source[i])) {
                i++
            } else if (source.startsWith("/*", i)) {
                val close = source.indexOf("*/", i + 2)
                i = if (close < 0 || close >= end) end else close + 2
            } else if (source.startsWith("//", i) || source.startsWith("<!--", i) ||
                source.startsWith("-->", i)
            ) {
                while (i < end && !isLineBreak(source[i])) i++
            } else {
                break
            }
        }
        return i
    }

    private fun quotedEnd(source: String, start: Int, end: Int): Int {
        val quote = source[start]
        var i = start + 1
        while (i < end) {
            val c = source[i]
            if (c == '\\') {
                i++
            } else if (c == quote) {
                return i + 1
            }
            i++
        }
        return end
    }

    /** Interpolations can contain nested templates; none of their text is profile data. */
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
                if (c == '\\') {
                    i++
                } else if (c.code == 0x60) {
                    return i + 1
                } else if (c == '$' && i + 1 < end && source[i + 1] == '{') {
                    braces = 1
                    expressionStart = true
                    i++
                }
            } else if (c == '"' || c == '\'') {
                i = quotedEnd(source, i, end) - 1
                expressionStart = false
            } else if (c.code == 0x60) {
                if (nesting + braces >= MAX_NESTING) return end
                i = templateEnd(source, i, end, nesting + braces) - 1
                expressionStart = false
            } else if (c == '/' && expressionStart) {
                i = regexEnd(source, i, end) - 1
                expressionStart = false
            } else if (Character.isJavaIdentifierPart(c)) {
                val tokenStart = i++
                while (i < end && Character.isJavaIdentifierPart(source[i])) i++
                expressionStart = expressionKeyword(source.substring(tokenStart, i))
                i--
            } else {
                if (c == '{') braces++
                if (c == '}') braces--
                if (nesting + braces > MAX_NESTING) return end
                expressionStart = c != ']' && c != '.' && c != '}'
            }
            i++
        }
        return end
    }

    private fun regexEnd(source: String, start: Int, end: Int): Int {
        var characterClass = false
        var i = start + 1
        while (i < end) {
            val c = source[i]
            if (c == '\\') {
                i++
            } else if (isLineBreak(c)) {
                return i
            } else if (c == '[') {
                characterClass = true
            } else if (c == ']') {
                characterClass = false
            } else if (c == '/' && !characterClass) {
                return i + 1
            }
            i++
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
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else if (c == '"') {
                inString = true
            } else if (c == '{' || c == '[') {
                if (depth == MAX_NESTING) throw malformedData()
                expected[depth++] = if (c == '{') '}' else ']'
            } else if (c == '}' || c == ']') {
                if (depth == 0 || expected[--depth] != c) throw malformedData()
                if (depth == 0) return i + 1
            } else if (c == '\'' || c == '/' || c.code == 0x60) {
                throw malformedData()
            }
        }
        throw malformedData()
    }

    private fun malformedData(): IllegalArgumentException =
        IllegalArgumentException("Malformed web profile data")
}
