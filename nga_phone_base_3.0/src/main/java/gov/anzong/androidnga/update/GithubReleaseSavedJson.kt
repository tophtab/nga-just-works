package gov.anzong.androidnga.update

import com.alibaba.fastjson2.JSON

/** Store only the latest release's validated, actual versioned asset and release-page URLs. */
internal object GithubReleaseSavedJson {
    fun serialize(release: GithubRelease): String = JSON.toJSONString(mapOf(
        "tag_name" to release.releaseTag,
        "draft" to false,
        "prerelease" to false,
        "html_url" to release.releasePageUrl,
        "published_at" to release.publishedAt.toString(),
        "body" to release.notes,
        "assets" to listOf(mapOf(
            "name" to "NGA-Just-Works-${release.version.tag}.apk",
            "state" to "uploaded",
            "browser_download_url" to release.apkUrl,
            "size" to release.apkSize,
            "digest" to release.apkDigest,
        )),
    ))
}
