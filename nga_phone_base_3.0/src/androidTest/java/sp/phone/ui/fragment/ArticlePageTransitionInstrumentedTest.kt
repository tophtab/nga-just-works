package sp.phone.ui.fragment

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager.widget.ViewPager
import com.nshmura.recyclertablayout.RecyclerTabLayout
import gov.anzong.androidnga.base.widget.TabLayoutEx
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import gov.anzong.androidnga.ui.miuix.MiuixReaderTabsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.http.bean.ThreadData
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.mvp.model.thread.ArticlePagingInfo
import sp.phone.mvp.model.thread.ArticleQuery
import sp.phone.mvp.model.thread.ArticleReaderState
import sp.phone.mvp.viewmodel.ArticleShareViewModel
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.ui.adapter.ArticlePagerAdapter
import java.util.IdentityHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Real ViewPager/TabLayoutEx callbacks, production ViewModel and production reader-state rendering.
 * Only page bodies are replaced with plain views, so there is no account, cache or network I/O.
 * This is not an end-to-end Compose click, Fragment lifecycle or visual-device test.
 */
@RunWith(AndroidJUnit4::class)
class ArticlePageTransitionInstrumentedTest {
    @Test fun classicNumberClickKeepsScrollingAfterSynchronousReaderMetadataDelivery() = withFixture { f ->
        var injected = false
        var fractionalAfterDelivery = false
        var notifications = 0
        val finished = CountDownLatch(1)
        onMain {
            f.adapter.registerDataSetObserver(object : android.database.DataSetObserver() {
                override fun onChanged() { notifications++ }
            })
            f.pager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    // Selection is emitted while SETTLING. Immediately deliver same-layout page
                    // metadata as a fast foreground read/cache hit can do in the real reader.
                    assertEquals(ViewPager.SCROLL_STATE_SETTLING, f.scrollState)
                    assertEquals(position + 1, f.model.readerSession.state().currentPage)
                    injected = true
                    assertEquals(1, f.adopt(position + 1))
                }
                override fun onPageScrolled(position: Int, offset: Float, pixels: Int) {
                    if (injected && offset > 0f && offset < 1f) fractionalAfterDelivery = true
                }
                override fun onPageScrollStateChanged(state: Int) {
                    if (injected && state == ViewPager.SCROLL_STATE_IDLE) finished.countDown()
                }
            })
            f.clickTab(2)
        }
        assertTrue("Number click must settle normally", finished.await(5, TimeUnit.SECONDS))
        onMain {
            assertTrue("Smooth scrolling must advance after reader-state delivery", fractionalAfterDelivery)
            assertEquals("Same count/generation metadata must not notify the pager adapter", 0, notifications)
            assertEquals(2, f.pager.currentItem)
            assertEquals(3, f.model.readerSession.state().currentPage)
            assertEquals(2, f.tabsState.selected)
            assertEquals(2, f.indicator())
        }
    }

    @Test fun stateRestoreIsImmediateAndDoesNotFeedSelectionBackIntoReader() = withFixture { f ->
        onMain {
            val selectionsBefore = f.userSelections
            f.model.selectPage(3)
            assertEquals(1, f.adopt(3))
            assertEquals("Reader rendering must suppress user-selection feedback", selectionsBefore, f.userSelections)
            assertEquals(2, f.pager.currentItem)
            assertEquals(2, f.tabsState.selected)
            assertEquals(2, f.indicator())
            assertEquals(3, f.model.readerSession.state().currentPage)
        }
        assertEquals("Reader observer must not emit a smooth SETTLING callback", 0, f.settlingCount)
    }

    @Test fun sparseOfflineClassicNumberClickAnimatesAndKeepsActualPageMapping() = withFixture(offline = true) { f ->
        val finished = CountDownLatch(1)
        var fractional = false
        onMain {
            f.pager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageScrolled(position: Int, offset: Float, pixels: Int) {
                    if (offset > 0f && offset < 1f) fractional = true
                }
                override fun onPageScrollStateChanged(state: Int) {
                    if (f.settlingCount > 0 && state == ViewPager.SCROLL_STATE_IDLE) finished.countDown()
                }
            })
            f.clickTab(1)
        }
        assertTrue("Cached page-number click must settle", finished.await(5, TimeUnit.SECONDS))
        onMain {
            assertTrue("Offline classic must have intermediate horizontal scroll offsets", fractional)
            assertEquals(1, f.pager.currentItem)
            assertEquals(7, f.adapter.getActualPage(f.pager.currentItem))
            assertEquals("7", f.adapter.getPageTitle(1).toString())
            assertEquals(1, f.indicator())
            val settlingBefore = f.settlingCount
            var reselected = 0
            f.tabs.setOnTabReselectedListener { reselected++ }
            f.clickTab(1)
            assertEquals(1, reselected)
            assertEquals("Reselect must not restart a page transition", settlingBefore, f.settlingCount)
        }
    }

    @Test fun adapterStillNotifiesForRealPageCountAndGenerationChanges() = withFixture { f ->
        onMain {
            var notifications = 0
            f.adapter.registerDataSetObserver(object : android.database.DataSetObserver() {
                override fun onChanged() { notifications++ }
            })
            f.model.selectPage(2)
            assertEquals(1, f.adopt(2))
            assertEquals(0, notifications)
            assertEquals(1, f.adopt(2, totalPages = 4))
            assertEquals(1, notifications)
            assertEquals(4, f.adapter.count)
            f.model.resetReader(f.param)
            assertEquals(2, notifications)
            assertEquals(1, f.adapter.count)
        }
    }

    private fun withFixture(offline: Boolean = false, test: (Fixture) -> Unit) {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            lateinit var fixture: Fixture
            scenario.onActivity { activity -> fixture = Fixture(activity, offline) }
            val ready = CountDownLatch(1)
            onMain {
                fun isReady() = fixture.pager.width > 0 && fixture.tabs.findViewHolderForAdapterPosition(2) != null
                if (isReady()) {
                    ready.countDown()
                } else {
                    fixture.pager.viewTreeObserver.addOnGlobalLayoutListener(
                        object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                            override fun onGlobalLayout() {
                                if (isReady()) {
                                    fixture.pager.viewTreeObserver.removeOnGlobalLayoutListener(this)
                                    ready.countDown()
                                }
                            }
                        })
                    fixture.pager.requestLayout()
                }
            }
            assertTrue("Pager and tabs must lay out", ready.await(5, TimeUnit.SECONDS))
            test(fixture)
        }
    }

    private fun onMain(block: () -> Unit) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private class Fixture(activity: ReaderFixtureActivity, offline: Boolean) {
        val param = ArticleListParam().apply { tid = 100001; page = 1; loadCache = offline }
        val model = ViewModelProvider(activity)[ArticleShareViewModel::class.java]
        val pager = ViewPager(activity).apply { id = View.generateViewId(); offscreenPageLimit = 2 }
        val tabs = TabLayoutEx(activity)
        val tabsState = MiuixReaderTabsState()
        val adapter = ViewOnlyArticlePagerAdapter(activity.supportFragmentManager, param)
        private val reader = ArticleTabFragment()
        var scrollState = ViewPager.SCROLL_STATE_IDLE
        var settlingCount = 0
        var userSelections = 0

        init {
            model.resetReader(param)
            if (offline) adapter.setPageIndexList(listOf("1", "7", "12"))
            else {
                adopt(1)
                adapter.updateReaderState(model.readerSession.state())
            }
            pager.adapter = adapter
            tabs.setUpWithViewPager(pager)
            tabs.setTabOnScreenLimit(3)
            reader.mViewPager = pager
            reader.mTabLayout = tabs
            setReaderField("mPagerAdapter", adapter)
            setReaderField("mMiuixTabs", tabsState)
            pager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    // Match the user's pager callback and its source-state guard.
                    if (getReaderField("mApplyingState") == true) return
                    userSelections++
                    model.selectPage(adapter.getActualPage(position))
                    tabsState.selected = position
                }
                override fun onPageScrollStateChanged(state: Int) {
                    scrollState = state
                    if (state == ViewPager.SCROLL_STATE_SETTLING) settlingCount++
                }
            })
            if (!offline) {
                val render = ArticleTabFragment::class.java
                    .getDeclaredMethod("renderReaderState", ArticleReaderState::class.java)
                    .apply { isAccessible = true }
                activity.lifecycleScope.launch(Dispatchers.Main.immediate) {
                    model.readerState.collect { state ->
                        if (state != null) render.invoke(reader, state)
                    }
                }
            }
            activity.setContentView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    (56 * resources.displayMetrics.density).toInt()))
                addView(pager, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            })
        }

        fun adopt(page: Int, totalPages: Int = 3): Int {
            val data = ThreadData().apply {
                __ROWS = totalPages * 20
                threadInfo = ThreadPageInfo().apply { setTid(param.tid); setSubject("Page transition fixture") }
                pagingInfo = ArticlePagingInfo.normal(ArticleQuery.from(param), page, this)
            }
            return model.adoptPage(model.readerSession.key(page), data, true)
        }

        fun clickTab(position: Int) {
            val holder = requireNotNull(tabs.findViewHolderForAdapterPosition(position))
            assertTrue(holder.itemView.performClick())
        }

        fun indicator() = (tabs.adapter as RecyclerTabLayout.Adapter<*>).currentIndicatorPosition

        private fun setReaderField(name: String, value: Any) =
            ArticleTabFragment::class.java.getDeclaredField(name).apply { isAccessible = true }.set(reader, value)

        private fun getReaderField(name: String): Any =
            ArticleTabFragment::class.java.getDeclaredField(name).apply { isAccessible = true }.get(reader)
    }

    /** Keep the production count/page/generation/notification logic; do not create real post bodies. */
    private class ViewOnlyArticlePagerAdapter(fm: FragmentManager, param: ArticleListParam) : ArticlePagerAdapter(fm, param) {
        private val views = IdentityHashMap<Any, View>()
        override fun startUpdate(container: ViewGroup) = Unit
        override fun finishUpdate(container: ViewGroup) = Unit
        override fun setPrimaryItem(container: ViewGroup, position: Int, item: Any) = Unit
        override fun instantiateItem(container: ViewGroup, position: Int): Any {
            val item = getItem(position) as ArticleListFragment
            item.mRequestParam = requireNotNull(item.arguments).getParcelable(ParamKey.KEY_PARAM)
            views[item] = TextView(container.context).apply {
                text = "Page ${getActualPage(position)}"
                container.addView(this)
            }
            return item
        }
        override fun isViewFromObject(view: View, item: Any) = views[item] === view
        override fun destroyItem(container: ViewGroup, position: Int, item: Any) {
            views.remove(item)?.let(container::removeView)
        }
    }
}
