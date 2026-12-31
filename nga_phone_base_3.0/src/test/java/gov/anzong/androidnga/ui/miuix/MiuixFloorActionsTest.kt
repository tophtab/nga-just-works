package gov.anzong.androidnga.ui.miuix

import android.app.Application
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.core.ast.PostDocument
import gov.anzong.androidnga.ui.reader.ArticleFloorCard
import gov.anzong.androidnga.ui.reader.ArticleFloorItem
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderCallbacks
import gov.anzong.androidnga.ui.reader.ArticleReaderScreen
import gov.anzong.androidnga.ui.reader.ArticleReaderUiState
import gov.anzong.androidnga.ui.reader.BookmarkCommand
import gov.anzong.androidnga.ui.reader.ClassicArticleFloorItem
import gov.anzong.androidnga.ui.reader.ReaderBookmark
import gov.anzong.androidnga.ui.reader.body.rememberClassicPostBodyTokens
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowKind
import sp.phone.mvp.model.thread.ArticleRowPresentation

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixFloorActionsTest {
    private fun floor(id: Int) = ArticleFloorItem(
        ThreadRowInfo().apply {
            pid = id; tid = 103; lou = 1; authorid = 42; content = "正文"
            presentation = ArticleRowPresentation(ArticleRowKind.POST, true, true, true, true, false)
        },
        1, id, 103, "作者", "42", false, false, "10:30", "#1", 3,
        deviceSummary = "", avatarUrl = null, document = PostDocument(emptyList()),
        allImageUrls = emptyList(), isSignatureVisible = false, isPinned = false, hasAlterInfo = false,
    )

    private fun withCard(
        callbacks: ArticleReaderCallbacks,
        glass: Boolean = false,
        check: MiuixComposeTestWindow.((ArticleFloorItem) -> Unit) -> Unit,
    ) {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val item = mutableStateOf(floor(109))
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = glass) {
                        MiuixPage("楼层", largeTitle = false) { page ->
                            ArticleFloorCard(item.value, rememberMiuixPostBodyTokens(16f, false),
                                showImages = false, showAvatars = false, showAttachments = false, showSignature = false,
                                isHighlighted = false, isCacheMode = false, isSingleReplyMode = false,
                                isCurrentUser = false, callbacks = callbacks, modifier = Modifier.padding(page.padding))
                        }
                    }
                }
                window.drawFrames(20)
                window.check { item.value = it }
            }
        }
    }

    private fun MiuixComposeTestWindow.action(label: String) = semantics().single {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
    }

    @Test fun scrollingSharesOneLocationSubscriptionAndKeepsPagesAndAnonymousAuthorsSeparate() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val floors = List(24) { index ->
            floor(100 + index).copy(lou = index + 1, isAnonymous = index == 1).also {
                it.row.authorid = 42 + index
            }
        }
        for (miuix in listOf(true, false)) {
            val locations = MutableStateFlow(mapOf(1 to mapOf(42 to "北京", 43 to "匿名地址"), 2 to mapOf(42 to "上海")))
            val state = ArticleReaderUiState(
                tid = 103, isMiuixStyle = miuix, currentPage = 1, pageNumbers = listOf(1),
                pages = mapOf(1 to ArticlePageState.Content(1, ThreadData(), floors)),
            )
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { window ->
                    window.setContent {
                        ArticleReaderScreen(state, false, null, ArticleReaderCallbacks(), authorLocationsFlow = locations)
                    }
                    window.drawFrames(18)
                    fun shows(text: String) = window.semantics(true).any { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { text in it.text } == true
                    }
                    assertTrue(shows("北京") && !shows("上海") && !shows("匿名地址"))
                    assertEquals(1, locations.subscriptionCount.value)
                    locations.value = mapOf(1 to mapOf(42 to "广东", 54 to "江苏"))
                    window.drawFrames(6)
                    assertTrue(shows("广东") && !shows("北京"))
                    val list = window.semantics(true).single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                    assertTrue(list.config[SemanticsActions.ScrollToIndex].action!!.invoke(12))
                    window.drawFrames(18)
                    assertTrue(shows("江苏") && !shows("广东"))
                    assertEquals(1, locations.subscriptionCount.value)
                }
            }
            assertEquals(0, locations.subscriptionCount.value)
        }
    }

    @Test fun idleVotesAndScoresKeepNoAnimationLayersAcrossUpdatesAndReuse() {
        val votes = mutableListOf<Pair<Int, Boolean>>()
        withCard(ArticleReaderCallbacks(onVoteFloor = { pid, up -> votes += pid to up })) { bind ->
            fun checkIdle(score: String) {
                val row = requireNotNull(action("赞同").layoutInfo.parentInfo)
                for (label in listOf("赞同", "反对", score)) {
                    val node = semantics(true).single {
                        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
                            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true
                    }
                    val path = generateSequence(node.layoutInfo) { it.parentInfo }.takeWhile { it !== row }
                    val layers = path.sumOf { child -> child.getModifierInfo().count { it.extra != null } }
                    assertEquals("Idle $label should not retain animation layers", 0, layers)
                }
            }
            checkIdle("3")
            assertTrue(action("赞同").config[SemanticsActions.OnClick].action!!.invoke())
            bind(floor(109).copy(score = 4, voteState = 1))
            drawFrames(6)
            assertTrue(action("反对").config[SemanticsActions.OnClick].action!!.invoke())
            bind(floor(109).copy(score = 2, voteState = -1))
            drawFrames(60)
            checkIdle("2")
            bind(floor(111).copy(score = 5, voteState = 1))
            drawFrames(3)
            checkIdle("5")
            assertTrue(action("赞同").config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(listOf(109 to true, 109 to false, 111 to true), votes)
        }
    }

    @Test fun onlyAnOpenMenuObservesBookmarksAndDispatchesForTheCurrentFloor() {
        for (glass in listOf(false, true)) {
            var reads = 0
            val sent = mutableListOf<Pair<Int, BookmarkCommand>>()
            val bookmark = mutableStateOf(ReaderBookmark(pages = emptyMap()))
            val callbacks = ArticleReaderCallbacks(
                bookmarkState = { reads++; bookmark.value },
                onBookmarkFloor = { floor, command -> sent += floor.pid to command },
            )
            withCard(callbacks, glass) { bind ->
                bind(floor(110))
                drawFrames(5)
                assertEquals("Closed menus must not read bookmark state as floors enter", 0, reads)
                assertTrue(action("更多操作").config[SemanticsActions.OnClick].action!!.invoke())
                drawDialogs()
                assertTrue(reads > 0)
                bookmark.value = ReaderBookmark(pages = mapOf(110 to 1))
                drawDialogs(10)
                val label = decor.context.getString(R.string.reader_bookmark_remove)
                val option = dialogNodes().map { it.second }.single { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
                }
                assertTrue(option.config[SemanticsActions.OnClick].action!!.invoke())
                drawDialogs()
                assertEquals(listOf(110 to BookmarkCommand.Remove), sent)
            }
        }
    }

    @Test fun classicAndExpressiveFloorsDeferOverflowActionsUntilMenuOpens() {
        for (expressive in listOf(false, true)) {
            ContextUtils.setApplication(RuntimeEnvironment.getApplication())
            var reads = 0
            var opens = 0
            val sent = mutableListOf<Pair<Int, BookmarkCommand>>()
            val bookmark = mutableStateOf(ReaderBookmark(pages = emptyMap()))
            val callbacks = ArticleReaderCallbacks(
                bookmarkState = { reads++; bookmark.value },
                onOverflowOpen = { opens++ },
                onBookmarkFloor = { floor, command -> sent += floor.pid to command },
            )
            val item = mutableStateOf(floor(109))
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { window ->
                    window.setContent {
                        val content: @androidx.compose.runtime.Composable () -> Unit = {
                            ClassicArticleFloorItem(
                                index = 0, floor = item.value, tokens = rememberClassicPostBodyTokens(16f, false),
                                showImages = false, showAvatars = false, showAttachments = false, showSignatures = false,
                                useSolidBackground = false, isHighlighted = false, isCacheMode = false,
                                isSingleReplyMode = false, isCurrentUser = false, callbacks = callbacks,
                            )
                        }
                        if (expressive) ExpressiveTheme(previewDark = false) { content() }
                        else ClassicTheme(darkTheme = false, previewIndex = 2) { content() }
                    }
                    window.drawFrames(20)
                    item.value = floor(110)
                    window.drawFrames(5)
                    assertEquals("Closed classic/expressive menus must not read bookmark state", 0, reads)
                    assertEquals(0, opens)

                    assertTrue(window.action("更多").config[SemanticsActions.OnClick].action!!.invoke())
                    window.drawDialogs(10)
                    assertEquals(1, opens)
                    assertTrue(reads > 0)
                    val addLabel = window.decor.context.getString(R.string.reader_bookmark_add)
                    assertTrue(dialogNodes().any { (_, n) ->
                        n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == addLabel } == true
                    })

                    bookmark.value = ReaderBookmark(pages = mapOf(110 to 1))
                    window.drawDialogs(10)
                    val removeLabel = window.decor.context.getString(R.string.reader_bookmark_remove)
                    val option = dialogNodes().map { it.second }.single { n ->
                        n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == removeLabel } == true
                    }
                    assertTrue(option.config[SemanticsActions.OnClick].action!!.invoke())
                    window.drawDialogs(10)
                    assertEquals(listOf(110 to BookmarkCommand.Remove), sent)
                }
            }
        }
    }
}
