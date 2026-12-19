package sp.phone.profile

import com.alibaba.fastjson2.JSONObject
import java.util.Locale

/** Reads only the latest public profile location; never a historical floor location. */
object ProfileLocationParser {

    const val MAX_LOCATION_LENGTH: Int = 80

    @JvmStatic
    fun parse(source: String?, requestedUid: Int): ProfileLocationResult {
        if (source == null || source.trim().isEmpty() || requestedUid <= 0) {
            return ProfileLocationResult.failure()
        }
        val user: JSONObject? = try {
            ProfileWebUserParser.parse(source)
        } catch (_: RuntimeException) {
            return ProfileLocationResult.failure()
        }
        // A successful web profile has identified inline data; HTML alone proves nothing.
        if (user == null || user.containsKey("error")) {
            return ProfileLocationResult.rejected()
        }
        if (user.containsKey("uid")) {
            val uid = user["uid"]
            if ((uid !is String && uid !is Number) ||
                requestedUid.toString() != uid.toString()
            ) {
                return ProfileLocationResult.rejected()
            }
        } else {
            val username = user["username"]
            if (username !is String || username.trim().isEmpty() ||
                !(user.containsKey("posts") || user.containsKey("group") || user.containsKey("regdate"))
            ) {
                return ProfileLocationResult.rejected()
            }
        }

        val raw = user["ipLoc"] ?: return ProfileLocationResult.success(null)
        if (raw !is String) {
            return ProfileLocationResult.failure()
        }
        val location = stripSpaces(raw)
        if (location.isEmpty()) {
            return ProfileLocationResult.success(null)
        }
        return if (isDisplayableLocation(location)) {
            ProfileLocationResult.success(location)
        } else {
            ProfileLocationResult.failure()
        }
    }

    @JvmStatic
    fun isDisplayableLocation(location: String?): Boolean {
        if (location == null || location.isEmpty() ||
            location.codePointCount(0, location.length) > MAX_LOCATION_LENGTH
        ) {
            return false
        }
        when (location.lowercase(Locale.ROOT)) {
            "null", "undefined", "unknown", "n/a", "未知", "暂无", "不详", "-", "--" -> return false
        }
        var hasLetter = false
        var offset = 0
        while (offset < location.length) {
            val cp = location.codePointAt(offset)
            offset += Character.charCount(cp)
            if (Character.isLetter(cp)) {
                hasLetter = true
            } else if (cp == 0x2028 || cp == 0x2029) {
                return false
            } else if (!Character.isSpaceChar(cp) &&
                Character.getType(cp) != Character.NON_SPACING_MARK.toInt() &&
                Character.getType(cp) != Character.COMBINING_SPACING_MARK.toInt() &&
                cp != '-'.code && cp != '·'.code && cp != '\''.code && cp != '’'.code &&
                cp != '('.code && cp != ')'.code && cp != '（'.code && cp != '）'.code &&
                cp != ','.code && cp != '，'.code && cp != '、'.code && cp != '.'.code
            ) {
                // Also excludes raw IPv4/IPv6, HTML/entities, URLs and controls.
                return false
            }
        }
        return hasLetter
    }

    private fun stripSpaces(value: String): String {
        var start = 0
        var end = value.length
        while (start < end) {
            val cp = value.codePointAt(start)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) {
                break
            }
            start += Character.charCount(cp)
        }
        while (end > start) {
            val cp = value.codePointBefore(end)
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) {
                break
            }
            end -= Character.charCount(cp)
        }
        return value.substring(start, end)
    }
}
