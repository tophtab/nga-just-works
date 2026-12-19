package gov.anzong.androidnga.activity

import android.os.Bundle
import android.view.View
import androidx.viewpager.widget.ViewPager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.base.widget.TabLayoutEx
import gov.anzong.androidnga.ui.miuix.MiuixReaderCallbacks
import gov.anzong.androidnga.ui.miuix.MiuixReaderTabsState
import gov.anzong.androidnga.ui.miuix.miuixReaderShell
import kotlinx.coroutines.Job
import sp.phone.mvp.model.ArticleAsyncRunner
import sp.phone.mvp.model.thread.ArticleAccounts
import sp.phone.mvp.model.thread.ArticleCacheEntry
import sp.phone.mvp.model.thread.ArticleCacheStore
import sp.phone.param.ArticleListParam
import sp.phone.param.ParamKey
import sp.phone.ui.adapter.ArticlePagerAdapter

/** Reads one validated cache entry; its tabs always carry actual stored page numbers. */
class ArticleCacheActivity : BaseActivity() {

    private var mRequestParam: ArticleListParam? = null
    private var mEntry: ArticleCacheEntry? = null
    private var mCacheLoad: Job? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        mRequestParam = intent.getParcelableExtra(ParamKey.KEY_PARAM)
        super.onCreate(savedInstanceState)
        val requestParam = mRequestParam
        if (requestParam == null || !requestParam.loadCache || requestParam.pid != 0 ||
            requestParam.authorId != 0 || requestParam.searchPost != 0
        ) {
            finish()
            return
        }
        val entry = try {
            ArticleCacheEntry.from(requestParam).also { mEntry = it }
        } catch (_: IllegalArgumentException) {
            finish()
            return
        }
        if (!ownerMatches()) {
            finish()
            return
        }
        title = requestParam.title
        mCacheLoad = ArticleAsyncRunner.run(
            { ArticleCacheStore(filesDir).pages(entry, ArticleAccounts.currentOwner()) },
            { pages ->
                if (!isFinishing && !isDestroyed && ownerMatches()) {
                    if (pages.isEmpty()) {
                        failLoad()
                    } else {
                        initViews(pages)
                    }
                }
            },
            {
                if (!isFinishing && !isDestroyed) failLoad()
            },
        )
    }

    private fun ownerMatches(): Boolean {
        val entry = mEntry
        return entry != null && (entry.owner == null || entry.owner == ArticleAccounts.currentOwner())
    }

    private fun failLoad() {
        ToastUtils.error("读取缓存失败！")
        finish()
    }

    private fun initViews(pages: List<Int>) {
        val requestParam = mRequestParam ?: return
        val classic = layoutInflater.inflate(R.layout.fragment_article_tab, null)
        var miuixTabs: MiuixReaderTabsState? = null
        if (isMiuixPage()) {
            miuixTabs = MiuixReaderTabsState()
            val pager = classic.findViewById<ViewPager>(R.id.pager)
            val callbacks = MiuixReaderCallbacks(
                onTabSelected = { index -> pager.setCurrentItem(index, true) },
                onTabReselected = { },
                onTitleClick = null,
                onReply = null,
                onReplyLongPressRepeat = null,
                longPressRepeatMillis = 1L,
            )
            setContentView(
                miuixReaderShell(
                    classic,
                    classic.findViewById(R.id.container),
                    this,
                    miuixTabs,
                    callbacks,
                ),
            )
        } else {
            setContentView(classic)
        }
        val adapter = ArticlePagerAdapter(supportFragmentManager, requestParam)
        val pageNames = pages.map { it.toString() }
        adapter.setPageIndexList(pageNames)
        findViewById<View>(R.id.fab_post).visibility = View.GONE
        val viewPager = findViewById<ViewPager>(R.id.pager)
        viewPager.adapter = adapter
        viewPager.offscreenPageLimit = 2
        val selected = adapter.positionOfPage(requestParam.page)
        viewPager.setCurrentItem(maxOf(0, selected), false)
        val tabLayout = findViewById<TabLayoutEx>(R.id.tabs)
        val count = pages.size
        tabLayout.setTabOnScreenLimit(if (count <= 5) count else 0)
        tabLayout.setUpWithViewPager(viewPager)
        if (miuixTabs != null) {
            miuixTabs.pages = pageNames
            miuixTabs.selected = viewPager.currentItem
            val tabs = miuixTabs
            viewPager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    tabs.selected = position
                }
            })
        }
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    override fun onResume() {
        super.onResume()
        if (mEntry != null && !ownerMatches()) finish()
    }

    override fun onDestroy() {
        mCacheLoad?.cancel()
        super.onDestroy()
    }
}
