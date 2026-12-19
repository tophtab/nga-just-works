package sp.phone.ui.fragment

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Checks the Android action boundary, not rendered animation. Real scroll/observer callbacks
 * are covered by ArticlePageTransitionInstrumentedTest, which requires an authorized device.
 */
class ArticlePageTransitionContractTest {
    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) {
        it.parentFile
    }.first { File(it, "nga_phone_base_3.0").isDirectory }

    private fun appSource(path: String) =
        File(root, "nga_phone_base_3.0/src/main/java/$path").readText()

    private fun firstPageCallback(source: String) = source
        .substringAfter("new MiuixReaderCallbacks(")
        .substringBefore("return Unit.INSTANCE;")

    @Test fun onlineMiuixUserPageSelectionIsSmooth() {
        val callback = firstPageCallback(appSource("sp/phone/ui/fragment/ArticleTabFragment.java"))
        assertTrue("Online Miuix page clicks must animate", callback.contains("setCurrentItem(index, true)"))
    }

    @Test fun offlineMiuixUserPageSelectionIsSmooth() {
        val offline = appSource("gov/anzong/androidnga/activity/ArticleCacheActivity.kt")
        val callback = offline
            .substringAfter("MiuixReaderCallbacks(")
            .substringBefore("onTabReselected")
        assertTrue("Offline Miuix page clicks must animate", callback.contains("setCurrentItem(index, true)"))
    }

    @Test fun sharedClassicTabClickIsSmooth() {
        val source = File(root,
            "lib_base_common/src/main/java/gov/anzong/androidnga/base/widget/TabLayoutEx.kt").readText()
        val click = source.substringAfter("setOnClickListener {").substringBefore("onBindViewHolder(")
        assertTrue("Online and offline classic tabs share the smooth click path",
            click.contains("setCurrentItem(pos, true)"))
        assertTrue("Reselect still has its separate scroll-to-top action",
            click.contains("mOnTabReselectedListener?.onTabReselected(pos)"))
    }

    @Test fun readerObserverAndCacheRestoreRemainImmediate() {
        val fragment = appSource("sp/phone/ui/fragment/ArticleTabFragment.java")
        val online = fragment
            .substringAfter("private void renderReaderState(")
            .substringBefore("private void publishPrefetchPages(")
        assertTrue("Observer updates must not animate", online.contains("mTabLayout.setCurrentItem(selected, false)"))
        assertTrue("State synchronization must not feed selection back into the reader",
            online.indexOf("mApplyingState = true") < online.indexOf("setCurrentItem(selected, false)") &&
                online.indexOf("mApplyingState = false") > online.indexOf("setCurrentItem(selected, false)"))
        val pagerCallback = fragment
            .substringAfter("public void onPageSelected(int position)")
            .substringBefore("@Override")
        assertTrue("User-driven ViewPager selection must synchronously update the selected reader page",
            pagerCallback.contains("getActivityViewModel().selectPage(mCurrentPage)"))
        assertTrue("Only user selection updates the Miuix tab highlight",
            pagerCallback.contains("publishMiuixTabs()"))
        assertTrue("Reader state for the page already selected by the pager must not cancel its smooth scroll",
            online.contains("selected >= 0 && selected != mViewPager.getCurrentItem()"))
        val offline = appSource("gov/anzong/androidnga/activity/ArticleCacheActivity.kt")
        assertTrue("Cached launch-page restoration must remain immediate",
            offline.contains("viewPager.setCurrentItem(maxOf(0, selected), false)"))
        assertTrue("Cached Miuix selection must track the animated ViewPager callback",
            offline.contains("tabs.selected = position"))
    }
}
