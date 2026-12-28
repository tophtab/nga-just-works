package gov.anzong.androidnga.ui.reader

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticleReaderEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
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
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticleNavigation
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.param.TopicListParam
import sp.phone.profile.AuthorLocationRepository
import sp.phone.profile.AuthorLocationService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReplySearchReaderTest {
    @Test fun classic() = openReply(miuix = false, expressive = false)
    @Test fun expressive() = openReply(miuix = false, expressive = true)
    @Test fun miuix() = openReply(miuix = true, expressive = false)

    @Test fun missingFloorOnClassic() = openReply(false, false, missingFloor = true)
    @Test fun missingFloorOnExpressive() = openReply(false, true, missingFloor = true)
    @Test fun missingFloorOnMiuix() = openReply(true, false, missingFloor = true)

    private fun openReply(miuix: Boolean, expressive: Boolean, missingFloor: Boolean = false) {
        ServiceRegistry.register<IThemeManagerService>(object : IThemeManagerService {
            override fun isNightMode() = false
            override fun getThemeIndex() = 2
            override fun getTheme() = 0
            override fun isMiuixStyle() = miuix
            override fun isExpressiveStyle() = expressive
        })
        val topic = ThreadPageInfo().apply { tid = 1001; pid = 1038; subject = "搜索结果" }
        val param = ArticleNavigation.fromSearchResult(topic, TopicListParam().apply { searchPost = 1 })
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val start = (op.page - 1) * 20
            val rows = if (op.key.query.pid != 0) listOf(38) else (start until start + 20).toList()
            Result.success(ThreadData().apply {
                __ROWS = 40; __R__ROWS_PAGE = 20; threadInfo = topic
                rowList = rows.map { i -> ThreadRowInfo().apply {
                    tid = topic.tid; pid = 1000 + i
                lou = if (missingFloor && op.key.query.pid != 0) 0 else i
                author = "用户$i"; authorid = 31; content = "正文 $i"
                } }.toMutableList()
                pagingInfo = ArticlePagingInfo.normal(op.key.query, op.page, this)
                    .withRequest(op.key.owner, op.key.generation)
            })
        })
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            ContextUtils.setApplication(RuntimeEnvironment.getApplication())
            val locations = AuthorLocationService.clientFor(AuthorLocationRepository(
                transport = { _, _, _ -> error("No profile queries") }, clock = { 0L }, elapsedClock = { 0L },
                sessionSource = { null }, completionExecutor = { it.run() },
                scheduler = { _, _ -> error("No scheduled fetches") }, persist = {},
            ))
            val vm = ArticleReaderViewModel(repo, FakeArticleReaderEnvironment(), externalScope = scope,
                locationClient = locations, ioDispatcher = Dispatchers.Unconfined, defaultDispatcher = Dispatchers.Unconfined)
            vm.initialize(param, isMiuixStyle = miuix, showAvatars = false)
            val state = vm.uiState.value
            assertEquals(2, state.currentPage)
            assertEquals(20, (state.pages[2] as ArticlePageState.Content).floors.size)
            val anchor = requireNotNull(state.pendingAnchor)
            val arrivals = mutableListOf<Pair<Long, Boolean>>()
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { activity ->
                MiuixComposeTestWindow(activity.get()).use { window ->
                    window.setContent {
                        ArticleReaderScreen(state, false, null, ArticleReaderCallbacks(
                            onAnchorResolved = { token, reached -> arrivals += token to reached },
                        ))
                    }
                    window.drawFrames(90)
                    assertEquals(listOf(anchor.token to true), arrivals)
                    assertTrue(window.semantics(unmerged = true).any { node ->
                        node.boundsInWindow.height > 0 && node.config.getOrNull(SemanticsProperties.Text)
                            ?.any { it.text.contains("用户38") } == true
                    })
                }
            }
        } finally {
            scope.cancel()
        }
    }
}
