package gov.anzong.androidnga.update

import java.time.Instant

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import java.time.format.DateTimeParseException

/** Only the parser supplies the actual, main-repository URLs returned for a versioned APK asset. */
class GithubRelease internal constructor(
    val version: GithubStableVersion,
    val publishedAt: Instant,
    val notes: String,
    val releaseTag: String,
    val releasePageUrl: String,
    val apkUrl: String,
    val apkSize: Long? = null,
    val apkDigest: String? = null,
) {
    companion object {
        const val MAX_APK_BYTES = 256L * 1024 * 1024
        const val MAIN_REPOSITORY = "https://github.com/tophtab/nga-just-works"
        const val LATEST_ENDPOINT = "https://api.github.com/repos/tophtab/nga-just-works/releases/latest"
    }
}

object GithubReleaseParser {
    const val MAX_RESPONSE_BYTES = 262144
    const val MAX_NOTES_CHARS = 24000
    private val RELEASE_TAG = Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,127}")
    private val VERSIONED_APK = Regex("NGA-Just-Works-(.+)\\.apk")

    fun parse(json: String): GithubRelease? {
        if (json.length > MAX_RESPONSE_BYTES) return null
        return try {
            val root = JSON.parse(json) as? JSONObject ?: return null
            if (root["draft"] != false || root["prerelease"] != false) return null
            val tag = root["tag_name"] as? String ?: return null
            if (!RELEASE_TAG.matches(tag) || tag.contains("..")) return null
            val publishedAt = Instant.parse(root["published_at"] as? String ?: return null)
            val rawNotes = root["body"]
            if (rawNotes != null && rawNotes !is String) return null
            val notes = boundedNotes(rawNotes as? String ?: "")
            val assets = root["assets"] as? JSONArray ?: return null
            // The latest release's uploaded asset is authoritative, not the release's tag spelling.
            val candidates = assets.filterIsInstance<JSONObject>().mapNotNull { asset ->
                val name = asset["name"] as? String ?: return@mapNotNull null
                val label = VERSIONED_APK.matchEntire(name)?.groupValues?.get(1) ?: return@mapNotNull null
                val version = GithubStableVersion.parse(label) ?: return@mapNotNull null
                asset to version
            }
            val (apk, version) = candidates.singleOrNull() ?: return null
            if (apk["state"] != "uploaded") return null
            val pageUrl = root["html_url"] as? String ?: return null
            val downloadUrl = apk["browser_download_url"] as? String ?: return null
            // Validate exact source fields; do not manufacture an unlisted download URL.
            // Equality rejects alternate hosts/owners, credentials, ports, query/fragment,
            // encoded paths, traversal, or an asset belonging to a different release.
            if (pageUrl != "${GithubRelease.MAIN_REPOSITORY}/releases/tag/$tag") return null
            if (downloadUrl != "${GithubRelease.MAIN_REPOSITORY}/releases/download/$tag/${apk["name"]}") return null
            val size = when (val raw = apk["size"]) {
                null -> null
                is Int -> raw.toLong()
                is Long -> raw
                else -> return null
            }
            if (size != null && size !in 1..GithubRelease.MAX_APK_BYTES) return null
            val digest = apk["digest"]
            if (digest != null && (digest !is String || !Regex("sha256:[0-9a-f]{64}").matches(digest))) return null
            GithubRelease(version, publishedAt, notes, tag, pageUrl, downloadUrl, size, digest as String?)
        } catch (_: DateTimeParseException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    internal fun boundedNotes(notes: String): String {
        if (notes.length <= MAX_NOTES_CHARS) return notes
        var end = MAX_NOTES_CHARS
        if (notes[end - 1].isHighSurrogate()) end--
        return notes.substring(0, end) + "…"
    }
}
