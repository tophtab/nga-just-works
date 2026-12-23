package sp.phone.replycontext

import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.core.ast.PostInline
import gov.anzong.androidnga.core.ast.QuoteHeader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo

class ReplyContextResolverTest {

    @Test
    fun findTarget_detectsBareRepliesAndRejectsQuotedOrSelfReplies() {
        listOf(
            "[b]Reply to [pid=200,100,2]Reply[/pid] Post by [uid=1]Alice[/uid] (2026-01-01 10:00)[/b]\n你好" to
                ReplyContextResolver.Target(100, 200, 2),
            "[quote][b]Reply to [tid=100]Topic[/tid] Post by [uid=1]OP[/uid] (2026-01-01 10:00)[/b][/quote]\n回复主楼" to
                ReplyContextResolver.Target(100, 0, 1),
            "[quote][pid=300,100,1]Reply[/pid][b]Post by [uid=2]Bob[/uid] (2026-01-01 10:00)[/b][/quote]\n回帖" to
                ReplyContextResolver.Target(100, 300, 1),
        ).forEach { (source, expected) ->
            assertEquals(expected, ReplyContextResolver.findTarget(source, childTid = 100, childPid = 999))
        }

        listOf(
            "[quote][b]Reply to [pid=200,100,1]Reply[/pid] Post by [uid=1]Alice[/uid] (2026-01-01 10:00)[/b]\n已有正文[/quote]\n回复",
            "[b]Reply to [pid=999,100,1]Reply[/pid] Post by [uid=1]Self[/uid] (2026-01-01 10:00)[/b]\n自引用",
            "普通回帖无头部",
            "[b]Reply to [pid=200,100,1]Reply[/pid] Post by [uid=1]Alice[/uid] (2026-01-01 10:00)[/b]\n[quote]嵌套[/quote]",
        ).forEach { source ->
            assertNull("Expected null for: $source", ReplyContextResolver.findTarget(source, childTid = 100, childPid = 999))
        }
    }

    @Test
    fun attachToAstBlocks_preservesExistingHeaderAndFallsBackToSourceLabel() {
        val parentRow = postRow(tid = 100, pid = 200, lou = 2, content = "父楼正文")
        val topicRow = postRow(tid = 100, pid = 0, lou = 0, content = "主楼正文")
        val parentReply = ReplyContextResolver.ResolvedParent(
            target = ReplyContextResolver.Target(100, 200, 1),
            parentRow = parentRow,
            attachmentsPrefix = "https://img.nga.cn/attachments",
        )
        val parentTopic = ReplyContextResolver.ResolvedParent(
            target = ReplyContextResolver.Target(100, 0, 1),
            parentRow = topicRow,
            attachmentsPrefix = "https://img.nga.cn/attachments",
        )

        // 1. Existing empty Quote with header keeps its original header.
        val existingHeader = QuoteHeader("Alice", "1", "200", "100", "2026-01-01 10:00", "Reply to ...")
        val withHeader = ReplyContextResolver.attachToAstBlocks(
            blocks = listOf(PostBlock.Quote(existingHeader, emptyList()), PostBlock.Paragraph(listOf(PostInline.Text("回复")))),
            parent = parentReply,
            isDark = false,
            showImages = true,
            ngaHost = "https://bbs.nga.cn/",
            sourceLabel = "原回复",
        )
        val q1 = withHeader.first() as PostBlock.Quote
        assertEquals(existingHeader, q1.header)
        assertEquals(1, q1.children.size)

        // 2. Empty Quote with null header gets fallback "原回复" source label.
        val headerless = ReplyContextResolver.attachToAstBlocks(
            blocks = listOf(PostBlock.Quote(null, emptyList()), PostBlock.Paragraph(listOf(PostInline.Text("回复")))),
            parent = parentReply,
            isDark = false,
            showImages = true,
            ngaHost = "https://bbs.nga.cn/",
            sourceLabel = "原回复",
        )
        val q2 = headerless.first() as PostBlock.Quote
        assertEquals("原回复", q2.header?.rawSummary)
        assertEquals(1, q2.children.size)

        // 3. Bare reply without empty Quote block inserts synthetic Quote with "原帖" after leading Heading.
        val heading = PostBlock.Heading(listOf(PostInline.Text("标题")))
        val childBody = PostBlock.Paragraph(listOf(PostInline.Text("直接回复")))
        val noQuote = ReplyContextResolver.attachToAstBlocks(
            blocks = listOf(heading, childBody),
            parent = parentTopic,
            isDark = false,
            showImages = true,
            ngaHost = "https://bbs.nga.cn/",
            sourceLabel = "原帖",
        )
        assertEquals(3, noQuote.size)
        assertEquals(heading, noQuote[0])
        val q3 = noQuote[1] as PostBlock.Quote
        assertEquals("原帖", q3.header?.rawSummary)
        assertEquals(1, q3.children.size)
        assertEquals(childBody, noQuote[2])
    }

    @Test
    fun resolveForPage_prefersLocalPageThenCacheThenRemoteAndRespectsCacheMode() = runBlocking {
        val localParent = postRow(tid = 100, pid = 200, lou = 1, content = "本地父楼")
        val childLocal = postRow(
            tid = 100, pid = 201, lou = 2,
            content = "[b]Reply to [pid=200,100,1]Reply[/pid] Post by [uid=1]A[/uid] (2026-01-01 10:00)[/b]\n回复本地",
        )
        val childRemote = postRow(
            tid = 100, pid = 202, lou = 3,
            content = "[b]Reply to [pid=300,100,2]Reply[/pid] Post by [uid=2]B[/uid] (2026-01-01 10:01)[/b]\n回复远程",
        )
        val page = ThreadData().apply {
            rowList = mutableListOf(localParent, childLocal, childRemote)
        }
        val remoteParent = postRow(tid = 100, pid = 300, lou = 25, content = "远程父楼")
        var remoteCalls = 0
        val resolved = ReplyContextResolver.resolveForPage(
            currentPage = page,
            loadedPages = emptyList(),
            isCacheMode = false,
            remoteFetch = { param ->
                remoteCalls++
                assertEquals(300, param.pid)
                Result.success(ThreadData().apply { rowList = mutableListOf(remoteParent) })
            },
        )
        assertEquals(1, remoteCalls)
        assertEquals(2, resolved.size)
        assertEquals("本地父楼", resolved[ReplyContextResolver.Target(100, 200)]?.parentRow?.content)
        assertEquals("远程父楼", resolved[ReplyContextResolver.Target(100, 300)]?.parentRow?.content)

        // Cache mode never invokes remoteFetch.
        var cacheModeRemoteCalls = 0
        val cacheResolved = ReplyContextResolver.resolveForPage(
            currentPage = page,
            loadedPages = emptyList(),
            isCacheMode = true,
            remoteFetch = {
                cacheModeRemoteCalls++
                Result.failure(AssertionError("must not fetch remotely in cache mode"))
            },
        )
        assertEquals(0, cacheModeRemoteCalls)
        assertTrue(cacheResolved.containsKey(ReplyContextResolver.Target(100, 200)))
        assertEquals(1, cacheResolved.size)
    }

    private fun postRow(tid: Int, pid: Int, lou: Int, content: String): ThreadRowInfo =
        ThreadRowInfo().apply {
            this.tid = tid
            this.pid = pid
            this.lou = lou
            this.authorid = 0 // avoids Android UserManagerImpl static lookup in JVM test
            this.content = content
        }
}
