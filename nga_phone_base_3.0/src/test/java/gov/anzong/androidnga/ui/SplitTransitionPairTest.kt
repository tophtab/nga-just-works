package gov.anzong.androidnga.ui

import gov.anzong.androidnga.activity.*
import org.junit.Assert.*
import org.junit.Test

class SplitTransitionPairTest {
    @Test fun miuixLaunchTargetKeepsTheSameHomeSplitContract() {
        assertTrue(TabletSplit.matchesTransitionPair(MiuixMainActivity::class.java.name, TopicListActivity::class.java.name))
        assertFalse(TabletSplit.matchesTransitionPair(MiuixMainActivity::class.java.name, ProfileActivity::class.java.name))
        assertFalse(TabletSplit.matchesTransitionPair(MiuixMainActivity::class.java.name, ArticleListActivity::class.java.name))
    }

    @Test fun fullScreenProfileEntryIsNotASecondarySplitLaunch() {
        assertFalse(TabletSplit.matchesTransitionPair(MainActivity::class.java.name, ProfileActivity::class.java.name))
        assertFalse(TabletSplit.matchesTransitionPair(SettingsActivity::class.java.name, ProfileActivity::class.java.name))
        assertFalse(TabletSplit.matchesTransitionPair(MainActivity::class.java.name, ArticleListActivity::class.java.name))
    }
    @Test fun exactlyRegisteredPairsMayGiveNativeEmbeddingTheMotion() {
        assertTrue(TabletSplit.matchesTransitionPair(MainActivity::class.java.name, TopicListActivity::class.java.name))
        assertTrue(TabletSplit.matchesTransitionPair(TopicListActivity::class.java.name, ArticleListActivity::class.java.name))
        assertTrue(TabletSplit.matchesTransitionPair(ArticleListActivity::class.java.name, ProfileActivity::class.java.name))
        assertTrue(TabletSplit.matchesTransitionPair(TopicListActivity::class.java.name, PostActivity::class.java.name))
        assertTrue(TabletSplit.matchesTransitionPair(ArticleListActivity::class.java.name, PostActivity::class.java.name))
        assertFalse(TabletSplit.matchesTransitionPair(ProfileActivity::class.java.name, PostActivity::class.java.name))
    }
}
