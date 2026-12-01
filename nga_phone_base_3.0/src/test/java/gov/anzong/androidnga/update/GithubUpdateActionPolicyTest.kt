package gov.anzong.androidnga.update

import org.junit.Assert.*
import org.junit.Test

class GithubUpdateActionPolicyTest {
    private val release = requireNotNull(GithubReleaseParser.parse(GithubReleaseParserTest.fixture()))

    @Test fun onlyExactValidatedReleaseAndVersionedApkLinksCanBeOpened() {
        assertTrue(isAllowedGithubUpdateUrl(release, release.apkUrl))
        assertTrue(isAllowedGithubUpdateUrl(release, release.releasePageUrl))
        listOf(
            "http://github.com/tophtab/nga-just-works/releases/download/6.3.8/NGA-Just-Works-6.3.8.apk",
            release.apkUrl + "?download=1",
            "https://github.com/fork/nga-just-works/releases/download/6.3.8/NGA-Just-Works-6.3.8.apk",
            "https://github.com.evil.example/tophtab/nga-just-works/releases/tag/6.3.8",
            "https://github.com/tophtab/nga-just-works/releases/tag/latest",
            "https://evil.example/payload.apk",
        ).forEach { assertFalse("Unexpected allowed link: $it", isAllowedGithubUpdateUrl(release, it)) }
    }
}
