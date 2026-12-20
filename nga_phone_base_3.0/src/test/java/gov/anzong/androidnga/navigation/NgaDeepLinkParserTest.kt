package gov.anzong.androidnga.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaDeepLinkParserTest {

    @Test
    fun parsesAllSupportedNgaHostsForThreadAndRead() {
        val hosts = listOf(
            "bbs.nga.cn",
            "bbs.ngacn.cc",
            "nga.178.com",
            "ngabbs.com",
            "BBS.NGA.CN",
        )
        for (scheme in listOf("http", "https")) {
            for (host in hosts) {
                val topicRoute = NgaDeepLinkParser.parse("$scheme://$host/thread.php?fid=-7")
                assertEquals(
                    "Failed topic parse for $scheme://$host",
                    NgaRoute.TopicList(fid = -7),
                    topicRoute,
                )

                val articleRoute = NgaDeepLinkParser.parse("$scheme://$host/read.php?tid=41234567")
                assertEquals(
                    "Failed article parse for $scheme://$host",
                    NgaRoute.ArticleReader(tid = 41234567),
                    articleRoute,
                )
            }
        }
    }

    @Test
    fun parsesThreadPhpQueryParameters() {
        val url = "https://bbs.nga.cn/thread.php?fid=7&stid=12345&authorid=42000" +
            "&key=%E9%AD%94%E5%85%BD&favor=1&recommend=1&searchpost=1"

        val route = NgaDeepLinkParser.parse(url)

        assertEquals(
            NgaRoute.TopicList(
                fid = 7,
                stid = 12345,
                authorId = 42000,
                key = "魔兽",
                favor = 1,
                recommend = 1,
                searchPost = 1,
            ),
            route,
        )
    }

    @Test
    fun parsesReadPhpQueryParameters() {
        val url = "https://ngabbs.com/read.php?tid=39999999&pid=712345678&page=3&authorid=10086"

        val route = NgaDeepLinkParser.parse(url)

        assertEquals(
            NgaRoute.ArticleReader(
                tid = 39999999,
                pid = 712345678,
                page = 3,
                authorId = 10086,
            ),
            route,
        )
    }

    @Test
    fun extractsPidFromReadPhpFragmentAnchor() {
        val url = "https://bbs.nga.cn/read.php?tid=123456&page=2#pid999Anchor"

        val route = NgaDeepLinkParser.parse(url)

        assertEquals(
            NgaRoute.ArticleReader(
                tid = 123456,
                pid = 999,
                page = 2,
            ),
            route,
        )
    }

    @Test
    fun parsesNukeUcpProfileLinks() {
        assertEquals(
            NgaRoute.Profile(uid = "123"),
            NgaDeepLinkParser.parse("https://bbs.nga.cn/nuke.php?func=ucp&uid=123"),
        )
        assertEquals(
            NgaRoute.Profile(userName = "NgaUser"),
            NgaDeepLinkParser.parse("https://nga.178.com/nuke.php?func=ucp&username=NgaUser"),
        )
        assertEquals(
            NgaRoute.Profile(selfProfile = true),
            NgaDeepLinkParser.parse("https://bbs.ngacn.cc/nuke.php?func=ucp"),
        )
        assertNull(NgaDeepLinkParser.parse("https://bbs.nga.cn/nuke.php?func=login"))
    }

    @Test
    fun rejectsExternalInvalidAndUnknownUrls() {
        assertNull(NgaDeepLinkParser.parse(null))
        assertNull(NgaDeepLinkParser.parse(""))
        assertNull(NgaDeepLinkParser.parse("not a valid url ://"))
        assertNull(NgaDeepLinkParser.parse("https://example.com/read.php?tid=123"))
        assertNull(NgaDeepLinkParser.parse("https://evilbbs.nga.cn/read.php?tid=123"))
        assertNull(NgaDeepLinkParser.parse("ftp://bbs.nga.cn/read.php?tid=123"))
        assertNull(NgaDeepLinkParser.parse("https://bbs.nga.cn/index.php"))
        assertNull(NgaDeepLinkParser.parse("https://bbs.nga.cn/read.php"))
    }

    @Test
    fun adaptiveSplitPolicyEnforcesExactWidthAndShortSideBoundaries() {
        assertTrue(AdaptiveSplitPolicy.isTwoPaneEligible(widthDp = 840, heightDp = 600))
        assertFalse(AdaptiveSplitPolicy.isTwoPaneEligible(widthDp = 839, heightDp = 600))
        assertFalse(AdaptiveSplitPolicy.isTwoPaneEligible(widthDp = 840, heightDp = 599))
        assertTrue(AdaptiveSplitPolicy.isTwoPaneEligible(widthDp = 1280, heightDp = 800))
        assertFalse(AdaptiveSplitPolicy.isTwoPaneEligible(widthDp = 600, heightDp = 840))
    }
}
