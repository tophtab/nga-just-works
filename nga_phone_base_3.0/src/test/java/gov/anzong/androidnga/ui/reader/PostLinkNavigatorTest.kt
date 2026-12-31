package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.core.ast.LinkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostLinkNavigatorTest {

    private val ngaHost = "https://bbs.nga.cn"

    @Test
    fun normalizeUrlHandlesSchemesRelativePathsAndBlanks() {
        listOf("", "   ", "\t\n").forEach { blank ->
            assertNull(blank, PostLinkNavigator.normalizeUrl(blank, ngaHost))
        }
        listOf(
            "http://example.com/a" to "http://example.com/a",
            "https://bbs.nga.cn/read.php?tid=1" to "https://bbs.nga.cn/read.php?tid=1",
            "HTTP://EXAMPLE.COM/UPPER" to "HTTP://EXAMPLE.COM/UPPER",
            "nga://openType=2?tid=123" to "nga://openType=2?tid=123",
            "MARKET://details?id=foo" to "MARKET://details?id=foo",
            "  //img.nga.178.com/pic.png  " to "https://img.nga.178.com/pic.png",
            "/read.php?tid=42" to "https://bbs.nga.cn/read.php?tid=42",
            "example.com/path" to "https://example.com/path",
        ).forEach { (raw, expected) ->
            assertEquals(raw, expected, PostLinkNavigator.normalizeUrl(raw, "$ngaHost/"))
        }
    }

    @Test
    fun resolveLinkDispatchesArticlesThreadsProfilesImagesAndExternal() {
        val article = PostLinkNavigator.resolveLink("/read.php?tid=12345&page=2", LinkKind.Web, ngaHost)
        assertTrue(article is PostLinkTarget.Article)
        assertEquals(12345, (article as PostLinkTarget.Article).param.tid)
        assertEquals(2, article.param.page)

        val ngaScheme = PostLinkNavigator.resolveLink("nga://openType=5?pid=999", LinkKind.Web, ngaHost)
        assertTrue(ngaScheme is PostLinkTarget.Article)
        assertEquals(999, (ngaScheme as PostLinkTarget.Article).param.pid)

        assertEquals(
            PostLinkTarget.ThreadList("https://bbs.nga.cn/thread.php?fid=-7"),
            PostLinkNavigator.resolveLink("https://bbs.nga.cn/thread.php?fid=-7", LinkKind.Web, ngaHost),
        )

        assertEquals(
            PostLinkTarget.UserProfile("42", null),
            PostLinkNavigator.resolveLink("https://bbs.nga.cn/nuke.php?func=ucp&uid=42", LinkKind.Web, ngaHost),
        )

        assertEquals(
            PostLinkTarget.UserProfile(null, "测试用户"),
            PostLinkNavigator.resolveLink("https://example.com/user?username=%E6%B5%8B%E8%AF%95%E7%94%A8%E6%88%B7#top", LinkKind.User, ngaHost),
        )

        assertEquals(
            PostLinkTarget.Image("https://img.nga.178.com/attachments/a.webp?size=1#frag"),
            PostLinkNavigator.resolveLink("//img.nga.178.com/attachments/a.webp?size=1#frag", LinkKind.Web, ngaHost),
        )

        assertEquals(
            PostLinkTarget.External("https://example.com/docs"),
            PostLinkNavigator.resolveLink("example.com/docs", LinkKind.Web, ngaHost),
        )

        assertNull(PostLinkNavigator.resolveLink("   ", LinkKind.Web, ngaHost))
    }

    @Test
    fun resolveUserProfileFiltersInvalidUidsAndPrefersUid() {
        assertEquals(UserProfileTarget.ByUid("100"), PostLinkNavigator.resolveUserProfile(" 100 ", "Alice"))
        assertEquals(UserProfileTarget.ByUsername("Alice"), PostLinkNavigator.resolveUserProfile("0", " Alice "))
        assertEquals(UserProfileTarget.ByUsername("Bob"), PostLinkNavigator.resolveUserProfile("-1", "Bob"))
        assertEquals(UserProfileTarget.ByUsername("Carol"), PostLinkNavigator.resolveUserProfile(null, "Carol"))
        listOf(null to null, "" to "", "0" to "  ", "-1" to null).forEach { (uid, name) ->
            assertNull("$uid/$name", PostLinkNavigator.resolveUserProfile(uid, name))
        }
    }

    @Test
    fun parseQuoteTargetValidatesPositiveIds() {
        assertEquals(123 to 456, PostLinkNavigator.parseQuoteTarget(" 123 ", " 456 "))
        assertEquals(123 to 0, PostLinkNavigator.parseQuoteTarget("123", null))
        assertEquals(0 to 456, PostLinkNavigator.parseQuoteTarget("abc", "456"))
        listOf(null to null, "0" to "0", "-5" to "-1", "abc" to "").forEach { (pid, tid) ->
            assertNull("$pid/$tid", PostLinkNavigator.parseQuoteTarget(pid, tid))
        }
    }

    @Test
    fun formatShareBodyMatchesExpectedTemplates() {
        assertEquals(
            "《帖子标题》 [3楼] - 艾泽拉斯国家地理论坛，地址：https://bbs.nga.cn/read.php?pid=10 (分享自 NGA Just Works)",
            ArticleReaderHostActions.formatShareBody("https://bbs.nga.cn/read.php?pid=10", "帖子标题", "3楼"),
        )
        assertEquals(
            "《帖子标题》 - 艾泽拉斯国家地理论坛，地址：https://bbs.nga.cn/read.php?tid=1 (分享自 NGA Just Works)",
            ArticleReaderHostActions.formatShareBody("https://bbs.nga.cn/read.php?tid=1", "帖子标题"),
        )
        assertEquals(
            "https://bbs.nga.cn/read.php?tid=1 (分享自 NGA Just Works)",
            ArticleReaderHostActions.formatShareBody("https://bbs.nga.cn/read.php?tid=1", "  "),
        )
    }
}
