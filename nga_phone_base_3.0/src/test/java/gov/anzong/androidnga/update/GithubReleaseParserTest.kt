package gov.anzong.androidnga.update

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** 6.3.8 is the supplied real release; other versions below are explicitly test fixtures. */
class GithubReleaseParserTest {
    @Test fun acceptsTheExactMainRepositoryStableApk() {
        val release = requireNotNull(GithubReleaseParser.parse(fixture()))
        assertEquals("6.3.8", release.version.tag)
        assertEquals("https://github.com/tophtab/nga-just-works/releases/tag/6.3.8", release.releasePageUrl)
        assertEquals("https://github.com/tophtab/nga-just-works/releases/download/6.3.8/NGA-Just-Works-6.3.8.apk", release.apkUrl)
        assertEquals("2026-11-01T10:00:00Z", release.publishedAt.toString())
        assertEquals("测试发布说明\n- 保留纯文本 <b>not HTML</b>", release.notes)
    }
    @Test fun preservesVerifiedAssetMetadataAcrossDialogRecreation() {
        val hash = "sha256:" + "1a".repeat(32)
        val release = requireNotNull(parse { assets(it)[0].apply { put("size", 12345678); put("digest", hash) } })
        val saved = JSON.parseObject(GithubReleaseSavedJson.serialize(release))
        assertEquals(12345678L, assets(saved).single().getLongValue("size"))
        assertEquals(hash, assets(saved).single()["digest"])
        assertNotNull(GithubReleaseParser.parse(saved.toJSONString()))
    }

    @Test fun refusesInvalidIntegrityMetadataRatherThanSilentlyDowngradingIt() {
        for (invalid in listOf(0, -1, 12.5, 512_000_000, "12000")) {
            assertNull(parse { assets(it)[0]["size"] = invalid })
        }
        for (invalid in listOf(1, "sha256:1234", "sha256:" + "xx".repeat(32))) {
            assertNull(parse { assets(it)[0]["digest"] = invalid })
        }
    }

    @Test fun rejectsMissingWrongOrAmbiguousExactAsset() {
        listOf("NGA-Just-Works.apk", "NGA-Just-Works-6.3.7.apk", "nga-just-works-6.3.8.apk", "NGA-Just-Works-6.3.8.apk.zip").forEach { name ->
            assertNull(parse { assets(it)[0].put("name", name) })
        }
        assertNull(parse { it["assets"] = JSONArray() })
        assertNull(parse { it.remove("assets") })
        assertNull(parse { assets(it).add(JSON.parseObject(assets(it)[0].toJSONString())) })
        assertNull(parse { assets(it)[0]["state"] = "new" })
    }
    @Test fun choosesExactApkRatherThanFirstUnrelatedAsset() {
        val release = parse { assets(it).add(0, JSONObject.of("name", "sources.zip", "browser_download_url", "https://evil.example/source")) }
        assertNotNull(release)
        assertTrue(requireNotNull(release).apkUrl.endsWith("NGA-Just-Works-6.3.8.apk"))
    }
    @Test fun readsVersionedAssetAndActualUrlsWithoutInferringTheVersionFromTheReleaseTag() {
        listOf("v6.3.8", "release-2026.12", "6.3.8+metadata").forEach { tag ->
            val release = requireNotNull(parse {
                it["tag_name"] = tag
                it["html_url"] = "https://github.com/tophtab/nga-just-works/releases/tag/$tag"
                assets(it)[0]["browser_download_url"] = "https://github.com/tophtab/nga-just-works/releases/download/$tag/NGA-Just-Works-6.3.8.apk"
            })
            assertEquals("6.3.8", release.version.tag)
            assertEquals("https://github.com/tophtab/nga-just-works/releases/tag/$tag", release.releasePageUrl)
            assertEquals("https://github.com/tophtab/nga-just-works/releases/download/$tag/NGA-Just-Works-6.3.8.apk", release.apkUrl)
        }
    }
    @Test fun failsClosedWhenLatestReleaseHasMoreThanOneVersionedApk() {
        assertNull(parse {
            assets(it).add(JSONObject.of("name", "NGA-Just-Works-6.3.9.apk", "state", "uploaded",
                "browser_download_url", "https://github.com/tophtab/nga-just-works/releases/download/6.3.8/NGA-Just-Works-6.3.9.apk"))
        })
    }
    @Test fun doesNotTreatUnversionedOrNonCanonicalApksAsUpdateCandidates() {
        listOf("NGA-Just-Works.apk", "NGA-Just-Works-v6.3.8.apk", "NGA-Just-Works-06.3.8.apk", "NGA-Just-Works-6.3.8-debug.11.apk").forEach { name ->
            assertNull(parse {
                assets(it)[0]["name"] = name
                assets(it)[0]["browser_download_url"] = "https://github.com/tophtab/nga-just-works/releases/download/6.3.8/$name"
            })
        }
    }
    @Test fun rejectsForkSchemeAuthorityPathQueryAndFragmentInjection() {
        val expected = "https://github.com/tophtab/nga-just-works/releases/download/6.3.8/NGA-Just-Works-6.3.8.apk"
        listOf(expected.replace("https:", "http:"), expected.replace("tophtab", "fork-owner"), expected.replace("github.com", "github.com.evil.example"), expected.replace("github.com", "evil.example@github.com"), expected.replace("github.com", "github.com:443"), expected + "?download=1", expected + "#fragment", expected.replace("/6.3.8/", "/latest/"), expected.replace("tophtab", "%74ophtab"), expected.replace("/releases/", "/../releases/"), "https://evil.example/payload.apk").forEach { url ->
            assertNull("URL was accepted: $url", parse { assets(it)[0]["browser_download_url"] = url })
        }
        assertNull(parse { it["html_url"] = "https://github.com/fork-owner/nga-just-works/releases/tag/6.3.8" })
        assertNull(parse { it["html_url"] = "https://github.com/tophtab/nga-just-works/releases/latest" })
    }
    @Test fun rejectsUnsafeTagPathsDraftPrereleaseAndWrongFieldTypes() {
        listOf("../6.3.8", "6.3.8/other", "6.3.8?query", "6.3.8#fragment", "6.3.8%2fother", "6.3.8\n").forEach { tag -> assertNull(parse { it["tag_name"] = tag }) }
        listOf("draft", "prerelease").forEach { key ->
            assertNull(parse { it[key] = true })
            assertNull(parse { it[key] = "false" })
            assertNull(parse { it.remove(key) })
        }
        assertNull(parse { it["tag_name"] = 638 })
        assertNull(parse { it["published_at"] = "bad date" })
        assertNull(parse { it.remove("published_at") })
        assertNull(parse { it["body"] = JSONObject.of("url", "https://evil.example") })
        assertNull(parse { assets(it)[0]["browser_download_url"] = 123 })
    }
    @Test fun emptyNotesHaveAnExplicitFallbackAndLongNotesAreBounded() {
        assertEquals("", requireNotNull(parse { it["body"] = null }).notes)
        val release = requireNotNull(parse { it["body"] = "x".repeat(30_000) })
        assertTrue(release.notes.length <= GithubReleaseParser.MAX_NOTES_CHARS + 1)
        assertTrue(release.notes.endsWith("…"))
    }
    @Test fun malformedEnvelopesFailClosed() {
        listOf("", "[]", "null", "{", "{\"assets\":[]}", "x".repeat(GithubReleaseParser.MAX_RESPONSE_BYTES + 1)).forEach { assertNull(GithubReleaseParser.parse(it)) }
    }

    private fun parse(edit: (JSONObject) -> Unit): GithubRelease? {
        val json = JSON.parseObject(fixture())
        edit(json)
        return GithubReleaseParser.parse(json.toJSONString())
    }
    @Suppress("UNCHECKED_CAST")
    private fun assets(json: JSONObject): MutableList<JSONObject> = json["assets"] as MutableList<JSONObject>

    companion object {
        fun fixture(tag: String = "6.3.8") = """{
          "tag_name":"$tag","draft":false,"prerelease":false,
          "html_url":"https://github.com/tophtab/nga-just-works/releases/tag/$tag",
          "published_at":"2026-11-01T10:00:00Z",
          "body":"测试发布说明\n- 保留纯文本 <b>not HTML</b>",
          "assets":[{"name":"NGA-Just-Works-$tag.apk","state":"uploaded",
            "browser_download_url":"https://github.com/tophtab/nga-just-works/releases/download/$tag/NGA-Just-Works-$tag.apk"}]
        }"""
    }
}
