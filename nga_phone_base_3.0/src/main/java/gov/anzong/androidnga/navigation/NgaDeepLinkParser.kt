package gov.anzong.androidnga.navigation

import sp.phone.param.ArticleLinkParser
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure JVM deep-link parser mapping NGA forum URLs to typed [NgaRoute] destinations.
 *
 * Uses [java.net.URI] rather than `android.net.Uri` so every route contract can be verified in
 * plain JVM unit tests without Robolectric.
 */
object NgaDeepLinkParser {

    val SUPPORTED_HOSTS: Set<String> = setOf(
        "bbs.nga.cn",
        "bbs.ngacn.cc",
        "nga.178.com",
        "ngabbs.com",
        "nga.donews.com",
    )

    private val SUPPORTED_SCHEMES: Set<String> = setOf("http", "https")

    private val FRAGMENT_PID_REGEX = Regex("""pid=?(\d+)""", RegexOption.IGNORE_CASE)

    fun parse(rawUrl: String?): NgaRoute? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("nga://", ignoreCase = true)) {
            val parsed = ArticleLinkParser.parse(trimmed) ?: return null
            return NgaRoute.ArticleReader(
                tid = parsed.tid,
                pid = parsed.pid,
                page = parsed.page.coerceAtLeast(1),
                authorId = parsed.authorId,
            )
        }

        val uri = try {
            URI(trimmed.replace(" ", "%20"))
        } catch (_: URISyntaxException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme !in SUPPORTED_SCHEMES) return null

        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host !in SUPPORTED_HOSTS) return null

        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val params = parseQuery(uri.rawQuery)

        return when (path) {
            "/thread.php", "thread.php" -> parseTopicList(params)
            "/read.php", "read.php" -> parseArticleReader(params, uri.rawFragment)
            "/nuke.php", "nuke.php" -> parseNuke(params)
            else -> null
        }
    }

    private fun parseTopicList(params: Map<String, String>): NgaRoute.TopicList =
        NgaRoute.TopicList(
            fid = params["fid"]?.toIntOrNull() ?: 0,
            stid = params["stid"]?.toIntOrNull() ?: 0,
            authorId = params["authorid"]?.toIntOrNull() ?: 0,
            key = params["key"].orEmpty(),
            favor = params["favor"]?.toIntOrNull() ?: 0,
            recommend = params["recommend"]?.toIntOrNull() ?: 0,
            searchPost = params["searchpost"]?.toIntOrNull() ?: 0,
        )

    private fun parseArticleReader(
        params: Map<String, String>,
        rawFragment: String? = null
    ): NgaRoute.ArticleReader? {
        val tid = params["tid"]?.toIntOrNull() ?: 0
        val queryPid = params["pid"]?.toIntOrNull() ?: 0
        val pid = if (queryPid != 0) queryPid else extractPidFromFragment(rawFragment)
        if (tid == 0 && pid == 0) return null

        val page = params["page"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val authorId = params["authorid"]?.toIntOrNull() ?: 0
        return NgaRoute.ArticleReader(
            tid = tid,
            pid = pid,
            page = page,
            authorId = authorId,
        )
    }

    private fun parseNuke(params: Map<String, String>): NgaRoute.Profile? {
        if (!params["func"].equals("ucp", ignoreCase = true)) return null
        val uid = params["uid"].orEmpty()
        val userName = params["username"].orEmpty()
        val selfProfile = uid.isEmpty() && userName.isEmpty()
        return NgaRoute.Profile(
            userName = userName,
            uid = uid,
            selfProfile = selfProfile,
        )
    }

    private fun extractPidFromFragment(rawFragment: String?): Int {
        if (rawFragment.isNullOrBlank()) return 0
        val decoded = decodeUrlComponent(rawFragment)
        val match = FRAGMENT_PID_REGEX.find(decoded) ?: return 0
        return match.groupValues[1].toIntOrNull() ?: 0
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (segment in rawQuery.split('&')) {
            if (segment.isEmpty()) continue
            val eqIndex = segment.indexOf('=')
            val rawKey = if (eqIndex >= 0) segment.substring(0, eqIndex) else segment
            val rawValue = if (eqIndex >= 0) segment.substring(eqIndex + 1) else ""
            val key = decodeUrlComponent(rawKey).lowercase(Locale.ROOT)
            if (key.isNotEmpty()) {
                result[key] = decodeUrlComponent(rawValue)
            }
        }
        return result
    }

    private fun decodeUrlComponent(value: String): String = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        value
    }
}
