package com.justwen.androidnga.base.network.retrofit.converter

import java.nio.charset.Charset

/**
 * Decodes NGA GBK-declared payloads that embed UTF-8 bytes inside `jdata` and `__TJ` JSON values.
 *
 * Without handling these fields at the byte level, a UTF-8 byte in `0x81..0xFE` immediately before
 * `\"` (`0x5C 0x22`) pairs with `0x5C` as a GBK character, swallowing the JSON escape backslash
 * and corrupting the surrounding JSON syntax.
 */
object NgaGbkDecoder {

    private val GBK: Charset = Charset.forName("GBK")
    private val KEY_JDATA = "jdata".toByteArray(Charsets.US_ASCII)
    private val KEY_TJ = "__TJ".toByteArray(Charsets.US_ASCII)

    fun decode(
        bytes: ByteArray,
        decodeGbkSegment: (ByteArray, Int, Int) -> String = ::decodeGbkPermissive,
    ): String {
        if (bytes.isEmpty()) return ""
        if (!containsAscii(bytes, KEY_JDATA) && !containsAscii(bytes, KEY_TJ)) {
            return decodeGbkSegment(bytes, 0, bytes.size)
        }
        val utf8Ranges = findUtf8FieldRanges(bytes)
        if (utf8Ranges.isEmpty()) {
            return decodeGbkSegment(bytes, 0, bytes.size)
        }
        val sb = StringBuilder(bytes.size)
        var cursor = 0
        for (i in utf8Ranges.indices step 2) {
            val start = utf8Ranges[i]
            val end = utf8Ranges[i + 1]
            if (start > cursor) {
                sb.append(decodeGbkSegment(bytes, cursor, start - cursor))
            }
            sb.append(String(bytes, start, end - start, Charsets.UTF_8))
            cursor = end
        }
        if (cursor < bytes.size) {
            sb.append(decodeGbkSegment(bytes, cursor, bytes.size - cursor))
        }
        return sb.toString()
    }

    private fun decodeGbkPermissive(bytes: ByteArray, offset: Int, length: Int): String =
        String(bytes, offset, length, GBK)

    private fun findUtf8FieldRanges(bytes: ByteArray): List<Int> {
        val ranges = ArrayList<Int>(8)
        val n = bytes.size
        var i = 0
        while (i < n) {
            if (bytes[i].toInt() == '"'.code) {
                val end = scanGbkString(bytes, i)
                val keyStart = i + 1
                val keyEnd = end - 1
                val colonPos = skipWhitespace(bytes, end)
                if (
                    colonPos < n &&
                    bytes[colonPos].toInt() == ':'.code &&
                    keyEnd > keyStart &&
                    (matchesAscii(bytes, keyStart, keyEnd, KEY_JDATA) ||
                        matchesAscii(bytes, keyStart, keyEnd, KEY_TJ))
                ) {
                    i = scanUtf8Value(bytes, colonPos + 1, ranges)
                } else {
                    i = end
                }
            } else {
                i++
            }
        }
        return ranges
    }

    private fun scanUtf8Value(bytes: ByteArray, start: Int, ranges: MutableList<Int>): Int {
        val n = bytes.size
        var i = skipWhitespace(bytes, start)
        if (i >= n) return n
        return when (bytes[i].toInt()) {
            '"'.code -> scanUtf8OrGbkString(bytes, i, ranges)
            '{'.code, '['.code -> {
                var depth = 1
                i++
                while (i < n && depth > 0) {
                    when (bytes[i].toInt()) {
                        '"'.code -> i = scanUtf8OrGbkString(bytes, i, ranges)
                        '{'.code, '['.code -> {
                            depth++
                            i++
                        }
                        '}'.code, ']'.code -> {
                            depth--
                            i++
                        }
                        else -> i++
                    }
                }
                i
            }
            else -> i
        }
    }

    private fun scanUtf8OrGbkString(bytes: ByteArray, start: Int, ranges: MutableList<Int>): Int {
        val n = bytes.size
        var i = start + 1
        var hasNonAscii = false
        var valid3Or4ByteUtf8 = 0
        var invalidUtf8Bytes = 0

        while (i < n) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b == '"'.code -> {
                    val end = i + 1
                    if (!hasNonAscii) return end
                    if (invalidUtf8Bytes == 0 || valid3Or4ByteUtf8 > 0) {
                        ranges.add(start)
                        ranges.add(end)
                        return end
                    }
                    return scanGbkString(bytes, start)
                }
                b == '\\'.code -> {
                    if (i + 1 >= n) return n
                    i += 2
                }
                b < 0x80 -> i++
                else -> {
                    hasNonAscii = true
                    val len = utf8SequenceLength(bytes, i)
                    if (len > 0) {
                        if (len >= 3) valid3Or4ByteUtf8++
                        i += len
                    } else {
                        invalidUtf8Bytes++
                        i++
                    }
                }
            }
        }
        return n
    }

    private fun scanGbkString(bytes: ByteArray, start: Int): Int {
        val n = bytes.size
        var i = start + 1
        while (i < n) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b == '"'.code -> return i + 1
                b == '\\'.code -> i = (i + 2).coerceAtMost(n)
                b in 0x81..0xFE && i + 1 < n -> {
                    val next = bytes[i + 1].toInt() and 0xFF
                    i += if (next in 0x40..0xFE && next != 0x7F) 2 else 1
                }
                else -> i++
            }
        }
        return n
    }

    private fun utf8SequenceLength(bytes: ByteArray, index: Int): Int {
        val n = bytes.size
        val b0 = bytes[index].toInt() and 0xFF
        return when {
            b0 in 0xC2..0xDF -> {
                if (index + 1 < n && isUtf8Continuation(bytes[index + 1])) 2 else 0
            }
            b0 in 0xE0..0xEF -> {
                if (index + 2 >= n) return 0
                val b1 = bytes[index + 1].toInt() and 0xFF
                val validB1 = when (b0) {
                    0xE0 -> b1 in 0xA0..0xBF
                    0xED -> b1 in 0x80..0x9F
                    else -> b1 in 0x80..0xBF
                }
                if (validB1 && isUtf8Continuation(bytes[index + 2])) 3 else 0
            }
            b0 in 0xF0..0xF4 -> {
                if (index + 3 >= n) return 0
                val b1 = bytes[index + 1].toInt() and 0xFF
                val validB1 = when (b0) {
                    0xF0 -> b1 in 0x90..0xBF
                    0xF4 -> b1 in 0x80..0x8F
                    else -> b1 in 0x80..0xBF
                }
                if (
                    validB1 &&
                    isUtf8Continuation(bytes[index + 2]) &&
                    isUtf8Continuation(bytes[index + 3])
                ) {
                    4
                } else {
                    0
                }
            }
            else -> 0
        }
    }

    private fun isUtf8Continuation(byte: Byte): Boolean = (byte.toInt() and 0xC0) == 0x80

    private fun skipWhitespace(bytes: ByteArray, start: Int): Int {
        var i = start
        val n = bytes.size
        while (i < n) {
            when (bytes[i].toInt()) {
                ' '.code, '\t'.code, '\r'.code, '\n'.code -> i++
                else -> return i
            }
        }
        return n
    }

    private fun matchesAscii(bytes: ByteArray, start: Int, end: Int, target: ByteArray): Boolean {
        if (end - start != target.size) return false
        for (j in target.indices) {
            if (bytes[start + j] != target[j]) return false
        }
        return true
    }

    private fun containsAscii(bytes: ByteArray, pattern: ByteArray): Boolean {
        val limit = bytes.size - pattern.size
        if (limit < 0) return false
        val first = pattern[0]
        var i = 0
        while (i <= limit) {
            if (bytes[i] == first && matchesAscii(bytes, i, i + pattern.size, pattern)) {
                return true
            }
            i++
        }
        return false
    }
}
