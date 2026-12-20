package sp.phone.profile

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.Objects

/** An immutable request identity. It is never serialized or included in diagnostics. */
class ProfileSession private constructor(
    @JvmField val origin: String,
    @JvmField val accountUid: String,
    @JvmField val cookie: String,
    @JvmField val userAgent: String,
) {

    override fun equals(other: Any?): Boolean {
        if (other !is ProfileSession) {
            return false
        }
        return origin == other.origin &&
            accountUid == other.accountUid &&
            cookie == other.cookie &&
            userAgent == other.userAgent
    }

    override fun hashCode(): Int = Objects.hash(origin, accountUid, cookie, userAgent)

    override fun toString(): String = "ProfileSession(redacted)"

    companion object {
        private val HOSTS = setOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "ngabbs.com")

        @JvmStatic
        fun create(
            origin: String?,
            uid: String?,
            cid: String?,
            userAgent: String?,
        ): ProfileSession? {
            val normalized = normalizeOrigin(origin)
            if (normalized == null || !isHeaderText(userAgent, 1024)) {
                return null
            }
            if (uid == null && cid == null) {
                return ProfileSession(normalized, "0", "", userAgent!!)
            }
            if (!isUid(uid, false) || cid == null || cid.isEmpty() || cid.length > 512) {
                return null
            }
            for (i in 0 until cid.length) {
                val c = cid[i]
                if (c.code <= 0x20 || c.code >= 0x7f || c == ';' || c == ',' || c == '"' || c == '\\') {
                    return null
                }
            }
            return ProfileSession(
                normalized,
                uid!!,
                "ngaPassportUid=$uid; ngaPassportCid=$cid",
                userAgent!!,
            )
        }

        @JvmStatic
        fun normalizeOrigin(value: String?): String? {
            if (value == null) {
                return null
            }
            return try {
                val uri = URI(value)
                val host = uri.host
                val rawPath = uri.rawPath
                if (!"https".equals(uri.scheme, ignoreCase = true) ||
                    host == null ||
                    !HOSTS.contains(host.lowercase(Locale.ROOT)) ||
                    uri.rawUserInfo != null ||
                    (uri.port != -1 && uri.port != 443) ||
                    uri.rawQuery != null ||
                    uri.rawFragment != null ||
                    !(rawPath != null && (rawPath.isEmpty() || rawPath == "/"))
                ) {
                    null
                } else {
                    "https://${host.lowercase(Locale.ROOT)}"
                }
            } catch (_: URISyntaxException) {
                null
            }
        }

        @JvmStatic
        fun isUid(uid: String?, guestAllowed: Boolean): Boolean {
            if (guestAllowed && uid == "0") {
                return true
            }
            if (uid == null || uid.isEmpty() || uid.length > 10 || uid[0] == '0') {
                return false
            }
            for (i in 0 until uid.length) {
                if (uid[i] < '0' || uid[i] > '9') {
                    return false
                }
            }
            return try {
                uid.toLong() <= Int.MAX_VALUE
            } catch (_: NumberFormatException) {
                false
            }
        }

        private fun isHeaderText(value: String?, bound: Int): Boolean {
            if (value == null || value.isEmpty() || value.length > bound) {
                return false
            }
            for (i in 0 until value.length) {
                if (value[i].code < 0x20 || value[i].code >= 0x7f) {
                    return false
                }
            }
            return true
        }
    }
}
