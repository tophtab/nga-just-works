package gov.anzong.androidnga.ui.notification

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.content.IntentCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.RecentNotificationActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.reader.ArticlePageState
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticleReaderEnvironment
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleQueryKind
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.profile.AuthorLocationRepository
import sp.phone.profile.AuthorLocationService
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.ArticleTabFragment

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w390dp-h844dp-xhdpi",
    instrumentedPackages = ["gov.anzong.androidnga.ui.notification"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecentNotificationNavigationTest {
    @Test fun classic() = openReplies("classic")
    @Test fun expressive() = openReplies("expressive")
    @Test fun miuix() = openReplies("miuix")

    private fun openReplies(style: String) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        PreferenceUtils.getDefaultPreferences().edit().putString(PreferenceKey.KEY_UI_STYLE, style)
            .putBoolean(PreferenceKey.ENABLE_NOTIFIACTION, false).commit()
        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        ThemeManager.getInstance().applySavedAppearance()
        val source = RecentNotificationRepository(
            hostProvider = { "https://example.invalid/" },
            getString = { """window.script_muti_get_var_store={"data":{"0":{"unread":0,"0":[
                {"0":1,"1":42,"2":"甲","5":"主题回复","6":1001,"7":1038,"9":1700000000},
                {"0":2,"1":43,"2":"乙","5":"楼层回复","6":1001,"8":1009,"9":1700000010},
                {"0":7,"1":44,"2":"丙","5":"主题提及","6":1002,"7":0,"9":1700000020},
                {"0":2,"1":45,"2":"丁","5":"仅有回复编号","6":0,"7":1038,"9":1700000030},
                {"0":1,"1":46,"2":"戊","5":"无效通知","6":0,"7":0,"9":1700000040}
            ]}}}""" },
            postUrl = { error("unexpected post") },
        )
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { host ->
            MiuixComposeTestWindow(host.get()).use { window ->
                WindowRecomposerPolicy.withFactory({ window.recomposer }) {
                    Robolectric.buildActivity(RecentNotificationActivity::class.java).use { controller ->
                        val inbox = controller.get()
                        ViewModelProvider(inbox, viewModelFactory {
                            initializer { NotificationViewModel(source, workDispatcher = Dispatchers.Main.immediate,
                                timeFormatter = { "刚刚" }, avatarUrlResolver = { "" }) }
                        })[NotificationViewModel::class.java]
                        controller.setup()
                        window.drawFrames(24)
                        assertEquals(style == "miuix", inbox.isMiuixStyle)
                        assertEquals(style == "expressive", inbox.isExpressiveStyle)
                        click("无效通知")
                        assertNull(shadowOf(inbox).nextStartedActivity)
                        checkLaunch(inbox, "楼层回复", tid = 1001, pid = 1009)
                        checkLaunch(inbox, "主题提及", tid = 1002, pid = 0)
                        checkLaunch(inbox, "仅有回复编号", tid = 0, pid = 1038)
                        val intent = checkLaunch(inbox, "主题回复", tid = 1001, pid = 1038)
                        verifyReader(intent, window)
                        assertFalse(inbox.isFinishing)
                        assertNull(shadowOf(inbox).nextStartedActivity)
                    }
                }
            }
        }
    }

    private fun click(title: String) {
        val row = dialogNodes().map { it.second }.single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }
        val target = generateSequence(row) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
        assertTrue(target.config[SemanticsActions.OnClick].action!!.invoke())
    }

    private fun checkLaunch(inbox: RecentNotificationActivity, title: String, tid: Int, pid: Int): Intent {
        click(title)
        val intent = requireNotNull(shadowOf(inbox).nextStartedActivity) { "Missing launch: $title" }
        assertNull(shadowOf(inbox).nextStartedActivity)
        assertFalse(inbox.isFinishing)
        assertEquals(ArticleListActivity::class.java.name, intent.component?.className)
        assertFalse(intent.hasExtra(ParamKey.KEY_SEARCH_POST))
        assertFalse(intent.hasExtra(ParamKey.KEY_PID))
        val param = requireNotNull(IntentCompat.getParcelableExtra(intent, ParamKey.KEY_PARAM, ArticleListParam::class.java))
        assertEquals(ArticleQueryKind.FULL, ArticleQuery.from(param).kind)
        assertEquals(tid, param.tid)
        assertEquals(pid, param.focusPid)
        assertEquals(1, param.page)
        assertEquals(title, param.title)
        return intent
    }

    private fun verifyReader(intent: Intent, window: MiuixComposeTestWindow) {
        val repo = FakeArticlePageRepository(onLoadScopedPage = { op ->
            val start = (op.page - 1) * 20
            val rows = if (op.key.query.pid != 0) listOf(38) else (start until start + 20).toList()
            Result.success(ThreadData().apply {
                __ROWS = 40; __R__ROWS_PAGE = 20
                threadInfo = ThreadPageInfo().apply { tid = 1001; subject = "主题回复" }
                rowList = rows.map { i -> ThreadRowInfo().apply {
                    tid = 1001; pid = 1000 + i; lou = i
                    author = "用户$i"; authorid = 31; content = "原帖楼层 $i"
                } }.toMutableList()
                pagingInfo = ArticlePagingInfo.normal(op.key.query, op.page, this)
                    .withRequest(op.key.owner, op.key.generation)
            })
        })
        val locations = AuthorLocationService.clientFor(AuthorLocationRepository(
            transport = { _, _, _ -> error("No profile queries") }, clock = { 0L }, elapsedClock = { 0L },
            sessionSource = { null }, completionExecutor = { it.run() },
            scheduler = { _, _ -> error("No scheduled fetches") }, persist = {},
        ))
        Robolectric.buildActivity(ArticleListActivity::class.java, intent).use { reader ->
            val activity = reader.get()
            // Launched from the inbox in the same task, not as a launcher root.
            shadowOf(activity).setIsTaskRoot(false)
            val fm = activity.supportFragmentManager
            fm.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentPreCreated(fm: FragmentManager, f: Fragment, savedInstanceState: Bundle?) {
                    if (f !is ArticleTabFragment) return
                    ViewModelProvider(f, viewModelFactory {
                        initializer { ArticleReaderViewModel(repo, FakeArticleReaderEnvironment(),
                            locationClient = locations, ioDispatcher = Dispatchers.Unconfined, defaultDispatcher = Dispatchers.Unconfined) }
                    })[ArticleReaderViewModel::class.java]
                }
            }, false)
            reader.setup()
            window.drawFrames(90)
            val fragment = requireNotNull(fm.findFragmentById(android.R.id.content))
            assertEquals(ArticleTabFragment::class.java, fragment.javaClass)
            val state = ViewModelProvider(fragment)[ArticleReaderViewModel::class.java].uiState.value
            assertFalse(state.isSingleReplyMode)
            assertEquals(2, state.currentPage)
            assertEquals(20, (state.pages[2] as ArticlePageState.Content).floors.size)
            assertEquals(1038, state.highlightPid)
            assertNull(state.pendingAnchor)
            assertTrue(dialogNodes().any { (_, node) ->
                !node.boundsInWindow.isEmpty && node.config.getOrNull(SemanticsProperties.Text)
                    ?.any { it.text.contains("原帖楼层 38") } == true
            })
            assertNull(shadowOf(activity).nextStartedActivity)
            activity.onBackPressedDispatcher.onBackPressed()
            window.drawFrames(30)
            assertTrue(activity.isFinishing)
        }
    }
}
