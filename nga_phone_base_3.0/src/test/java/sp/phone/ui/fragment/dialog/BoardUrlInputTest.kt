package sp.phone.ui.fragment.dialog

import org.junit.Assert.*
import org.junit.Test

class BoardUrlInputTest {
    @Test fun boardUrlsAcceptSignedIdsAndPreserveCollectionPriority() {
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.BOARD, "thread.php?fid=-7"),
            BoardUrlInput.parse("https://bbs.nga.cn/thread.php?fid=-7&page=2"))
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.BOARD, "thread.php?stid=23"),
            BoardUrlInput.parse("https://nga.178.com/thread.php?fid=7&stid=23"))
    }

    @Test fun topicAndReplyUrlsKeepBothIdentifiersInTheEstablishedOrder() {
        val expected = BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?pid=22&tid=11")
        assertEquals(expected, BoardUrlInput.parse("https://bbs.nga.cn/read.php?tid=11&pid=22"))
        assertEquals(expected, BoardUrlInput.parse("https://bbs.nga.cn/read.php?pid=22&tid=11"))
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?tid=11"),
            BoardUrlInput.parse("https://bbs.nga.cn/read.php?tid=11"))
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?pid=22"),
            BoardUrlInput.parse("read.php?pid=22"))
    }

    @Test fun acceptsSharedBbCodeAndCaseInsensitiveParameters() {
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?tid=11"),
            BoardUrlInput.parse("分享 [url=https://bbs.nga.cn/READ.PHP?TID=11]标题[/url]"))
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?pid=22&tid=11"),
            BoardUrlInput.parse("https://bbs.nga.cn/read.php?tid=11&amp;pid=22#last"))
    }

    @Test fun conflictingDuplicatesAndInvalidCompanionIdsDoNotNavigate() {
        assertNull(BoardUrlInput.parse("thread.php?fid=7&fid=8"))
        assertNull(BoardUrlInput.parse("read.php?tid=11&pid=0"))
        assertNull(BoardUrlInput.parse("thread.php?fid=-7&stid=bad"))
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?tid=11"),
            BoardUrlInput.parse("read.php?tid=11&tid=11&__note=fixture"))
    }

    @Test fun signedCollectionAndFullIntegerBoundsRemainExact() {
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.BOARD, "thread.php?stid=-2147483648"),
            BoardUrlInput.parse("thread.php?stid=-2147483648"))
        assertEquals(BoardUrlInput.Target(BoardUrlInput.Destination.TOPIC, "read.php?tid=2147483647"),
            BoardUrlInput.parse("read.php?tid=2147483647"))
        assertNull(BoardUrlInput.parse("read.php?tid=2147483648"))
    }

    @Test fun invalidOrMissingIdentifiersNeverProduceANavigation() {
        for (input in listOf("", "https://bbs.nga.cn/thread.php", "thread.php?fid=",
            "thread.php?fid=abc", "thread.php?fid=2147483648", "thread.php?fid=0",
            "read.php?tid=-1", "read.php?tid=0", "read.php?pid=oops", "read.php?uid=1",
            "https://example.test/?redirect=read.php?tid=1")) {
            assertNull(input, BoardUrlInput.parse(input))
        }
    }
}
