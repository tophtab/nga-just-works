package sp.phone.ui.fragment

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies smooth page transitions and immediate cache/distant jumps in the pure Compose
 * dual-appearance ArticleReaderScreen, ArticleTabFragment, and ArticleCacheActivity.
 */
class ArticlePageTransitionContractTest {
    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) {
        it.parentFile
    }.first { File(it, "nga_phone_base_3.0").isDirectory }

    private fun appSource(path: String) =
        File(root, "nga_phone_base_3.0/src/main/java/$path").readText()

    @Test
    fun onlineAndOfflineComposePagerAnimatesAdjacentAndSnapsDistantJumps() {
        val screen = appSource("gov/anzong/androidnga/ui/reader/ArticleReaderScreen.kt")
        assertTrue(
            "Adjacent page selections should animate smoothly",
            screen.contains("pagerState.animateScrollToPage(targetIndex)"),
        )
        assertTrue(
            "Distant jumps should snap cleanly without multi-page jank",
            screen.contains("pagerState.scrollToPage(targetIndex)"),
        )
        assertTrue(
            "User swipes must synchronize settledPage back to callbacks.onPageSelected",
            screen.contains("snapshotFlow { pagerState.settledPage }"),
        )
    }

    @Test
    fun onlineAndOfflineReadersShareArticleReaderComposeHost() {
        val online = appSource("sp/phone/ui/fragment/ArticleTabFragment.kt")
        assertTrue(
            "Online reader must mount articleReaderComposeView",
            online.contains("articleReaderComposeView("),
        )
        assertTrue(
            "Online reader must forward page selection to ArticleReaderViewModel",
            online.contains("readerViewModel.selectPage("),
        )

        val offline = appSource("gov/anzong/androidnga/activity/ArticleCacheActivity.kt")
        assertTrue(
            "Offline cache reader must initialize sparse cached pages on ArticleReaderViewModel",
            offline.contains("viewModel.initializeCached("),
        )
        assertTrue(
            "Offline cache reader must mount articleReaderComposeView",
            offline.contains("articleReaderComposeView("),
        )
    }

    @Test
    fun sharedClassicTabClickIsSmooth() {
        val source = File(
            root,
            "lib_base_common/src/main/java/gov/anzong/androidnga/base/widget/TabLayoutEx.kt",
        ).readText()
        val click = source.substringAfter("setOnClickListener {").substringBefore("onBindViewHolder(")
        assertTrue(
            "Classic TabLayoutEx click path remains smooth",
            click.contains("setCurrentItem(pos, true)"),
        )
        assertTrue(
            "Reselect keeps its separate scroll-to-top action",
            click.contains("mOnTabReselectedListener?.onTabReselected(pos)"),
        )
    }
}
