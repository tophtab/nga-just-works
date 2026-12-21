package sp.phone.param

import java.io.UnsupportedEncodingException
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/** Converts supported external links to THREAD.PAGE identities, never to a remote URL. */
object ArticleLinkParser {

    private val DIGITS_REGEX = Regex("[0-9]+")

    fun isNgaHost(host: String?): Boolean =
        host.equals("nga.178.com", ignoreCase = true) ||
            host.equals("bbs.ngacn.cc", ignoreCase = true) ||
            host.equals("bbs.nga.cn", ignoreCase = true) ||
            host.equals("ngabbs.com", ignoreCase = true)

    fun parse(link: String?): ArticleListParam? {
        if (link == null) return null
        return try {
            val uri = URI(link)
            val custom = "nga" == uri.scheme
            val type = uri.rawAuthority
            if (custom) {
                if (!(type == "openType=2" || type == "openType=5") ||
                    uri.rawPath != "" ||
                    uri.rawFragment != null
                ) {
                    return null
                }
            } else {
                val scheme = uri.scheme
                val host = uri.host
                if (!(scheme == "https" || scheme == "http") ||
                    !(host == "nga.178.com" || host == "bbs.ngacn.cc" ||
                        host == "bbs.nga.cn" || host == "ngabbs.com") ||
                    uri.rawUserInfo != null ||
                    (uri.port != -1 && uri.port != if (scheme == "https") 443 else 80) ||
                    uri.rawPath != "/read.php"
                ) {
                    return null
                }
            }
            val fields = HashMap<String, String>()
            val query = uri.rawQuery ?: return null
            for (part in query.split("&")) {
                if (part.isEmpty()) continue
                val equals = part.indexOf('=')
                val key = decode(if (equals < 0) part else part.substring(0, equals))
                if (!(key == "tid" || key == "pid" || key == "page" ||
                        (!custom && (key == "authorid" || key == "searchpost")))
                ) {
                    continue
                }
                if (equals < 0) return null
                val value = decode(part.substring(equals + 1))
                val previous = fields.put(key, value)
                if (previous != null && previous != value) return null
            }
            val param = ArticleListParam()
            param.tid = number(fields, "tid", 0, false)
            param.pid = number(fields, "pid", 0, false)
            param.page = number(fields, "page", 1, true)
            if (custom) {
                if ((type == "openType=2" && param.tid <= 0) ||
                    (type == "openType=5" && param.pid <= 0)
                ) {
                    return null
                }
            } else {
                param.authorId = number(fields, "authorid", 0, false)
                param.searchPost = number(fields, "searchpost", 0, false)
                if (param.tid <= 0 && param.pid <= 0) return null
            }
            param
        } catch (_: URISyntaxException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun decode(value: String): String {
        return try {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (impossible: UnsupportedEncodingException) {
            throw IllegalStateException(impossible)
        }
    }

    private fun number(fields: Map<String, String>, key: String, fallback: Int, positive: Boolean): Int {
        val value = fields[key] ?: return fallback
        if (!value.matches(DIGITS_REGEX)) throw IllegalArgumentException()
        val number = value.toInt()
        if (positive && number == 0) throw IllegalArgumentException()
        return number
    }
}
