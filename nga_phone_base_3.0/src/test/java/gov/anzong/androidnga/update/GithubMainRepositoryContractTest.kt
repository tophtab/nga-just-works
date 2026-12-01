package gov.anzong.androidnga.update

import org.junit.Assert.*
import org.junit.Test

/** Main-repository pinning contract; this is a fixture test, not a live GitHub request. */
class GithubMainRepositoryContractTest {
    @Test fun mainRepositoryLatestReleaseContract() {
        assertEquals("https://api.github.com/repos/tophtab/nga-just-works/releases/latest", GithubRelease.LATEST_ENDPOINT)
        assertEquals("https://github.com/tophtab/nga-just-works", GithubRelease.MAIN_REPOSITORY)
        assertEquals("6.3.8", requireNotNull(GithubStableVersion.parse("6.3.8")).tag) // supplied release fixture
        val release = requireNotNull(GithubReleaseParser.parse(GithubReleaseParserTest.fixture()))
        assertEquals("https://github.com/tophtab/nga-just-works/releases/download/6.3.8/NGA-Just-Works-6.3.8.apk", release.apkUrl)
    }
}
