package sp.phone.util

import java.nio.charset.Charset

/**
 * Created by Administrator on 13-12-3.
 */
object UriEncoderWithCharset {

    private const val NOT_FOUND = -1
    private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()

    @JvmStatic
    fun encode(s: String?, allow: String?, charset: String?): String? {
        if (s == null) return null

        // Lazily-initialized buffers.
        var encoded: StringBuilder? = null

        val oldLength = s.length

        // This loop alternates between copying over allowed characters and
        // encoding in chunks. This results in fewer method calls and
        // allocations than encoding one character at a time.
        var current = 0
        while (current < oldLength) {
            // Start in "copying" mode where we copy over allowed chars.

            // Find the next character which needs to be encoded.
            var nextToEncode = current
            while (nextToEncode < oldLength && isAllowed(s[nextToEncode], allow)) {
                nextToEncode++
            }

            // If there's nothing more to encode...
            if (nextToEncode == oldLength) {
                return if (current == 0) {
                    // We didn't need to encode anything!
                    s
                } else {
                    // Presumably, we've already done some encoding.
                    encoded!!.append(s, current, oldLength)
                    encoded.toString()
                }
            }

            if (encoded == null) {
                encoded = StringBuilder()
            }

            if (nextToEncode > current) {
                // Append allowed characters leading up to this point.
                encoded.append(s, current, nextToEncode)
            }

            // Switch to "encoding" mode.

            // Find the next allowed character.
            current = nextToEncode
            var nextAllowed = current + 1
            while (nextAllowed < oldLength && !isAllowed(s[nextAllowed], allow)) {
                nextAllowed++
            }

            // Convert the substring to bytes and encode the bytes as
            // '%'-escaped octets.
            var toEncode = s.substring(current, nextAllowed)

            try {
                // getBytes("gbk") will return incorrect value if end with chinese character
                // confirmed by google employee and will be fixed in android 4.4.2
                toEncode = "$toEncode[[[["
                val bytes = toEncode.toByteArray(Charset.forName(charset))
                val bytesLength = bytes.size - 4
                for (i in 0 until bytesLength) {
                    encoded.append('%')
                    encoded.append(HEX_DIGITS[(bytes[i].toInt() and 0xf0) ushr 4])
                    encoded.append(HEX_DIGITS[bytes[i].toInt() and 0xf])
                }
            } catch (e: Exception) {
                throw AssertionError(e)
            }

            current = nextAllowed
        }

        // Encoded could still be null at this point if s is empty.
        return encoded?.toString() ?: s
    }

    private fun isAllowed(c: Char, allow: String?): Boolean =
        c in 'A'..'Z' ||
            c in 'a'..'z' ||
            c in '0'..'9' ||
            "_-!.~'()*".indexOf(c) != NOT_FOUND ||
            (allow != null && allow.indexOf(c) != NOT_FOUND)
}
