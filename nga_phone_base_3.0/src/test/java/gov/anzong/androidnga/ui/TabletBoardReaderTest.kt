package gov.anzong.androidnga.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.window.embedding.EmbeddingBackend
import androidx.window.embedding.EmbeddingBackendDecorator
import androidx.window.embedding.EmbeddingRule
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitController
import androidx.window.embedding.SplitPairRule
import androidx.window.embedding.SplitRule
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.MiuixMainActivity
import gov.anzong.androidnga.activity.ProfileActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModel
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticlePageRepository
import gov.anzong.androidnga.ui.reader.ArticleReaderViewModelTest.FakeArticleReaderEnvironment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.viewmodel.ArticleShareViewModel
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.param.TopicListParam
import sp.phone.ui.fragment.ArticleTabFragment
import sp.phone.ui.fragment.SubBoardBookmarkTest
import sp.phone.ui.fragment.TopicSearchFragment

// Use real Jetpack rules and board intents. Robolectric has no system task organizer.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class,
    instrumentedPackages = ["gov.anzong.androidnga.ui.tabletboardtest"])
class TabletBoardReaderTest {
    class RecordingHost : FragmentActivity() {
        var launched: Intent? = null
        override fun startActivity(intent: Intent) { launched = intent }
    }

    @Test fun boardHeaderThreadStaysInTheBoardTask() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        AppRouter.init(app)
        AppRouter.register(ARouterConstants.ACTIVITY_TOPIC_CONTENT, ArticleListActivity::class.java)
        Robolectric.buildActivity(RecordingHost::class.java).setup().use { host ->
            val board = SubBoardBookmarkTest.Board().apply {
                arguments = Bundle().apply { putParcelable(ParamKey.KEY_PARAM, TopicListParam().apply {
                    fid = 186; title = "测试板块"; boardHead = "601"
                }) }
            }
            host.get().supportFragmentManager.beginTransaction().add(android.R.id.content, board).commitNow()
            // In multi-resume the reader can be the last active window even when the board handles the tap.
            Robolectric.buildActivity(Activity::class.java).setup().use { other ->
                assertSame(other.get(), ContextUtils.getContext())
                assertTrue(board.selectMenuItem(board.actions().single { it.itemId == R.id.menu_board_head }))
                val launch = host.get().launched
                assertNotNull("The board itself must start its header thread", launch)
                assertEquals(601, launch!!.getIntExtra(ParamKey.KEY_TID, 0))
                assertEquals(0, launch.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private fun checkReplacement(first: Intent, next: Intent) {
        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        PreferenceUtils.getDefaultPreferences().edit().putBoolean(PreferenceKey.ENABLE_NOTIFIACTION, false).commit()
        Robolectric.buildActivity(ArticleListActivity::class.java, first).use { owner ->
            val activity = owner.get()
            shadowOf(activity).setIsTaskRoot(false)
            val fm = activity.supportFragmentManager
            fm.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentPreCreated(fm: FragmentManager, f: Fragment, savedInstanceState: Bundle?) {
                    if (f is ArticleTabFragment) ViewModelProvider(f, viewModelFactory {
                        initializer { ArticleReaderViewModel(FakeArticlePageRepository(), FakeArticleReaderEnvironment()) }
                    })[ArticleReaderViewModel::class.java]
                }
            }, false)
            owner.create()
            fm.executePendingTransactions()
            val old = fm.fragments.single()
            val model = ViewModelProvider(activity)[ArticleShareViewModel::class.java]
            assertEquals(101, model.readerSession.state().query.tid)
            model.setRefreshPage(7)
            owner.newIntent(next)
            fm.executePendingTransactions()
            assertFalse(old.isAdded)
            assertNotSame(old, fm.fragments.single())
            assertEquals(102, model.readerSession.state().query.tid)
            assertNull(model.refreshPage.value)
            assertEquals("帖子102", activity.title)
            assertEquals(0, fm.backStackEntryCount)
            activity.onBackPressedDispatcher.onBackPressed()
            assertTrue("Back closes the reader rather than reopening the first thread", activity.isFinishing)
        }
    }

    @Test fun embeddedBoardKeepsTheNextSplitWhenConfigurationReportsOnePane() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        val prefs = PreferenceUtils.getDefaultPreferences()
        val board = Robolectric.buildActivity(TopicListActivity::class.java).get()
        var embedded = true
        var registered = emptySet<EmbeddingRule>()
        EmbeddingBackend.overrideDecorator(object : EmbeddingBackendDecorator {
            override fun decorate(embeddingBackend: EmbeddingBackend) = object : EmbeddingBackend by embeddingBackend {
                override val splitSupportStatus get() = SplitController.SplitSupportStatus.SPLIT_AVAILABLE
                override fun isActivityEmbedded(activity: Activity) = embedded && activity === board
                override fun setRules(rules: Set<EmbeddingRule>) { registered = rules }
                override fun getRules() = registered
            }
        })
        fun config(width: Int) = Configuration(app.resources.configuration).apply {
            screenWidthDp = width; screenHeightDp = 800; smallestScreenWidthDp = minOf(width, 800)
        }
        fun pair(from: String, to: Class<*>) = registered.filterIsInstance<SplitPairRule>().singleOrNull { rule ->
            rule.filters.any { it.primaryActivityName.className == from && it.secondaryActivityName.className == to.name }
        }
        fun open(tid: Int): Intent {
            val row = ThreadPageInfo().apply { this.tid = tid; subject = "帖子$tid" }
            TopicSearchFragment.handleClickEvent(board, row, TopicListParam().apply { fid = 186 })
            val intent = requireNotNull(shadowOf(board).nextStartedActivity)
            assertEquals(ArticleListActivity::class.java.name, intent.component?.className)
            val param = IntentCompat.getParcelableExtra(intent, ParamKey.KEY_PARAM, ArticleListParam::class.java)
            assertEquals(tid, param?.tid)
            assertEquals(0, intent.flags and (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            return intent
        }
        try {
            prefs.edit().putBoolean(PreferenceKey.KEY_TABLET_SPLIT, true).commit()
            TabletSplit.apply(app, config(1280))
            for (home in listOf(MainActivity::class.java.name, MiuixMainActivity::class.java.name,
                "gov.anzong.androidnga.launcher.ClassicLauncher", "gov.anzong.androidnga.launcher.MiuixLauncher")) {
                assertNotNull(pair(home, TopicListActivity::class.java))
                assertNull(pair(home, ArticleListActivity::class.java))
            }
            // The 640dp board is the secondary of an existing 1280dp task, not a portrait phone.
            TabletSplit.apply(app, config(640))
            assertTrue("An already embedded board must keep its native transition", TabletSplit.ownsPageTransition(board))
            val first = open(101)
            val reader = pair(TopicListActivity::class.java.name, ArticleListActivity::class.java)
            assertNotNull("The currently embedded board must become primary for a reader launch", reader)
            assertTrue(reader!!.clearTop)
            assertEquals(SplitRule.FinishBehavior.NEVER, reader.finishPrimaryWithSecondary)
            assertEquals(SplitRule.FinishBehavior.ALWAYS, reader.finishSecondaryWithPrimary)
            assertEquals(SplitAttributes.SplitType.ratio(.5f), reader.defaultSplitAttributes.splitType)
            val next = open(102)
            assertTrue(next.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
            checkReplacement(first, next)
            assertNotNull(pair(ArticleListActivity::class.java.name, ProfileActivity::class.java))
            assertEquals(0, Intent(board, ProfileActivity::class.java).also {
                TabletSplit.preparePageTransition(board, it)
            }.flags)
            embedded = false
            TabletSplit.apply(app, config(640))
            assertEquals(0, open(103).flags and Intent.FLAG_ACTIVITY_SINGLE_TOP)
            assertTrue(registered.isEmpty())
            embedded = true
            prefs.edit().putBoolean(PreferenceKey.KEY_TABLET_SPLIT, false).commit()
            assertEquals(0, open(104).flags and Intent.FLAG_ACTIVITY_SINGLE_TOP)
            assertTrue(registered.isEmpty())
        } finally {
            prefs.edit().remove(PreferenceKey.KEY_TABLET_SPLIT).commit()
            TabletSplit.apply(app, config(640))
            EmbeddingBackend.reset()
        }
    }
}
