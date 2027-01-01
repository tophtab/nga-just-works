package gov.anzong.androidnga.ui.reader

import gov.anzong.androidnga.core.ast.PostBlock
import gov.anzong.androidnga.testutil.drain
import gov.anzong.androidnga.testutil.runVmTest
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticleReaderEnvironment
import java.util.concurrent.Executor
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.param.ArticleListParam
import sp.phone.vote.InMemoryVoteChoiceStorage
import sp.phone.vote.PostVoteStore

class ArticleEnrichmentRaceTest {
    @Test fun delayedSignatureRebuildKeepsParentResolvedDuringPrefetchVisit() = race(holdSignature = true)

    @Test fun delayedParentParseCannotUndoNewerSignatureRebuild() = race(holdSignature = false)

    private fun race(holdSignature: Boolean) = runVmTest { scope, io ->
        var holdNext = false
        lateinit var held: Runnable
        val parser = Executor { task ->
            if (holdNext) { held = task; holdNext = false } else task.run()
        }.asCoroutineDispatcher()
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val page = ThreadData().apply {
                // Page 2 is already prefetched; selecting it must not start another page parse.
                __ROWS = 60; __R__ROWS_PAGE = 20; rowNum = 1
                rowList = mutableListOf(ThreadRowInfo().apply {
                    tid = 10001; lou = (op.page - 1) * 20; pid = 700000 + op.page
                    authorid = 1000 + op.page; author = "楼友${op.page}"; signature = "签名${op.page}"
                    content = if (op.page == 1) "[flash=video]https://cdn.example.com/parent.mp4[/flash]"
                    else "[b]Reply to [pid=700001,10001,1]Reply[/pid] Post by 楼主 (2026-12-20 10:00)[/b]<br/>回复"
                })
                pagingInfo = ArticlePagingInfo.normal(op.key.query, op.page, this).copy(source = op.source)
                    .withRequest(op.key.owner, op.key.generation)
            }
            Result.success(page)
        })
        val vm = ArticleReaderViewModel(
            repository = repo, environment = FakeArticleReaderEnvironment(), externalScope = scope,
            ioDispatcher = io, defaultDispatcher = parser, voteStore = PostVoteStore(InMemoryVoteChoiceStorage()),
        )
        fun secondPage() = vm.uiState.value.pages.getValue(2) as ArticlePageState.Content
        vm.initialize(ArticleListParam().apply { tid = 10001; page = 1 }, isMiuixStyle = true)
        drain()
        val prefetched = secondPage()
        assertFalse(prefetched.replyContextEnriched)
        assertFalse(prefetched.hasNativeVideo)
        holdNext = true
        if (holdSignature) { vm.updateDisplayPrefs(showSignatures = true); drain() }
        vm.selectPage(2); drain()
        assertTrue(secondPage().replyContextEnriched)
        if (!holdSignature) {
            assertFalse(secondPage().hasNativeVideo)
            vm.updateDisplayPrefs(showSignatures = true); drain()
            assertTrue(secondPage().floors.single().isSignatureVisible)
        }
        // Assert only the completed operation here: signature parsing need not run the held parent parser.
        val first = secondPage()
        if (holdSignature) assertTrue(first.hasNativeVideo)
        held.run(); drain()
        val merged = secondPage().floors.single().document
        if (holdSignature) assertEquals(first.floors.single().document.blocks, merged.blocks)
        else assertEquals(first.floors.single().document.signature, merged.signature)
        fun assertMerged() {
            val content = secondPage()
            assertSame(prefetched.pageData, content.pageData)
            assertTrue(content.replyContextEnriched)
            assertTrue("lost parent video after signature rebuild", content.hasNativeVideo)
            assertTrue(content.floors.single().hasNativeVideo)
            val floor = content.floors.single()
            assertTrue("late parent parse reverted signature", floor.isSignatureVisible)
            assertEquals(merged, floor.document)
            val parent = floor.document.blocks.filterIsInstance<PostBlock.Quote>().single()
            assertEquals("https://cdn.example.com/parent.mp4", parent.children.filterIsInstance<PostBlock.VideoLink>().single().url)
            assertTrue(floor.document.signature.isNotEmpty())
        }
        assertMerged()
        vm.selectPage(1); drain()
        vm.selectPage(2); drain()
        assertMerged()
    }
}
