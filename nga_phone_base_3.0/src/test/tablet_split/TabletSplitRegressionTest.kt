package gov.anzong.androidnga.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import androidx.window.embedding.EmbeddingAnimationBackground
import androidx.window.embedding.EmbeddingAnimationParams
import androidx.window.embedding.EmbeddingAspectRatio
import androidx.window.embedding.DividerAttributes
import androidx.window.embedding.RuleController
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitPairRule
import androidx.window.embedding.SplitRule
import gov.anzong.androidnga.activity.*
import offline.tablet.Boundary
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Host-only controller/intent/official Window-builder regression, NOT an Android UI test.
 * TabletSplit.kt is compiled whole, unchanged. The runner supplies only platform/state seams;
 * SplitPairRule, SplitPairFilter, SplitAttributes and parent-bounds checks are real Window 1.5.0.
 * Back is a finish/clearTop CONTRACT assertion, not a fabricated Activity back stack.
 */
class TabletSplitRegressionTest {
    @Before fun reset() = Boundary.reset()

    private fun configure(miuix: Boolean, width: Int = 1280, height: Int = 800): Activity {
        Boundary.reset()
        Boundary.miuix = miuix
        Boundary.application.resources.configuration = Configuration().apply {
            screenWidthDp = width
            screenHeightDp = height
            smallestScreenWidthDp = minOf(width, height)
            uiMode = Configuration.UI_MODE_NIGHT_NO
        }
        Boundary.currentBounds = Rect(0, 0, width, height)
        Boundary.maximumBounds = Rect(0, 0, 1280, 800)
        return if (miuix) MiuixMainActivity() else MainActivity()
    }

    private fun rules(): List<SplitPairRule> = RuleController.instance.rules.map { it as SplitPairRule }

    private fun openBoard(source: Activity): TopicListActivity {
        val intent = Intent(source, TopicListActivity::class.java).putExtra("board_request", "fid=7;page=3")
        TabletSplit.preparePageTransition(source, intent)
        return TopicListActivity().apply { this.intent = intent }
    }

    private fun background(attributes: SplitAttributes): Int =
        (attributes.animationParams.animationBackground as EmbeddingAnimationBackground.ColorBackground).color

    @Test fun firstAndRepeatedEntryKeepTheNativeOwnerInBothAppearances() {
        for (miuix in listOf(false, true)) {
            val source = configure(miuix)
            TabletSplit.apply(Boundary.application)
            val registered = rules().toSet()
            val first = openBoard(source)
            assertTrue("launch-time full parent must select native embedding", TabletSplit.ownsPageTransition(first))
            assertFalse("home never becomes its own secondary page", TabletSplit.ownsPageTransition(source))
            assertEquals("fid=7;page=3", first.intent.getStringExtra("board_request"))

            // The system's embedded-state signal is a controlled seam; no rendered pane is claimed.
            Boundary.embedded = true
            Boundary.currentBounds = Rect(0, 0, 640, 800)
            assertTrue("attached secondary stays native even with narrow pane resources", TabletSplit.ownsPageTransition(first))
            TabletSplit.apply(Boundary.application)
            val again = openBoard(source)
            assertTrue(TabletSplit.ownsPageTransition(again))
            assertEquals(registered, rules().toSet())
            assertEquals("re-entry must not register an extra rule set", 1, RuleController.instance.setCalls)
            assertEquals(0, RuleController.instance.clearCalls)
        }
    }

    @Test fun officialFiltersMatchBothRealHomeIdentitiesAndStableLauncherAliases() {
        val expected = setOf(
            MainActivity::class.java.name to TopicListActivity::class.java.name,
            MiuixMainActivity::class.java.name to TopicListActivity::class.java.name,
            "gov.anzong.androidnga.launcher.ClassicLauncher" to TopicListActivity::class.java.name,
            "gov.anzong.androidnga.launcher.MiuixLauncher" to TopicListActivity::class.java.name,
            TopicListActivity::class.java.name to ArticleListActivity::class.java.name,
            RecentNotificationActivity::class.java.name to ArticleListActivity::class.java.name,
            LauncherSubActivity::class.java.name to ArticleListActivity::class.java.name,
            ArticleListActivity::class.java.name to PostActivity::class.java.name,
            ArticleListActivity::class.java.name to ProfileActivity::class.java.name,
            TopicListActivity::class.java.name to PostActivity::class.java.name,
        )
        for (miuix in listOf(false, true)) {
            val source = configure(miuix)
            TabletSplit.apply(Boundary.application)
            val filters = rules().flatMap { it.filters }
            assertEquals(expected, filters.map { it.primaryActivityName.className to it.secondaryActivityName.className }.toSet())
            val target = Intent(source, TopicListActivity::class.java)
            assertEquals(1, filters.count { it.matchesActivityIntentPair(source, target) })
            source.componentName = ComponentName(source.packageName,
                if (miuix) "gov.anzong.androidnga.launcher.MiuixLauncher" else "gov.anzong.androidnga.launcher.ClassicLauncher")
            assertEquals("official alias filter is not a replacement page", 1,
                filters.count { it.matchesActivityIntentPair(source, target) })
        }
    }

    @Test fun editorActionsUseTheSameActivityAndNativeSplitPolicyInBothAppearances() {
        for (miuix in listOf(false, true)) {
            configure(miuix)
            TabletSplit.apply(Boundary.application)
            val source = ArticleListActivity()
            for (action in listOf("reply", "quote", "new", "modify")) {
                val target = Intent(source, PostActivity::class.java).putExtra("action", action)
                TabletSplit.preparePageTransition(source, target)
                assertEquals(action, target.getStringExtra("action"))
                assertEquals(null, target.action)
                assertTrue("$miuix $action", rules().flatMap { it.filters }
                    .any { it.matchesActivityIntentPair(source, target) })
                val editor = PostActivity().apply { intent = target }
                assertTrue(TabletSplit.ownsPageTransition(editor))
                Boundary.embedded = true
                assertTrue(TabletSplit.ownsPageTransition(editor))
                Boundary.embedded = false
            }
        }
    }

    @Test fun fixedEqualWidthAndNativeAnimationAttributesHoldAtEveryExtension() {
        val create = TabletSplit::class.java.getDeclaredMethod("splitAttributes", Int::class.javaPrimitiveType)
        create.isAccessible = true
        for (extension in listOf(0, 4, 5, 6, 7, 8)) {
            for (miuix in listOf(false, true)) {
                for (night in listOf(false, true)) {
                    configure(miuix)
                    Boundary.extension = extension
                    Boundary.application.resources.configuration.uiMode =
                        if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                    TabletSplit.apply(Boundary.application)
                    val attributes = create.invoke(TabletSplit, Boundary.color(miuix, night)) as SplitAttributes
                    assertEquals(SplitAttributes.SplitType.ratio(0.5f), attributes.splitType)
                    assertEquals(SplitAttributes.LayoutDirection.LOCALE, attributes.layoutDirection)
                    assertEquals(DividerAttributes.NO_DIVIDER, attributes.dividerAttributes)
                    assertFalse(attributes.dividerAttributes is DividerAttributes.DraggableDividerAttributes)
                    val animation = attributes.animationParams
                    assertEquals(EmbeddingAnimationParams.AnimationSpec.DEFAULT, animation.openAnimation)
                    assertEquals(EmbeddingAnimationParams.AnimationSpec.DEFAULT, animation.closeAnimation)
                    assertEquals(EmbeddingAnimationParams.AnimationSpec.DEFAULT, animation.changeAnimation)
                    if (extension >= 5) assertEquals(Boundary.color(miuix, night), background(attributes))
                    else assertEquals(EmbeddingAnimationBackground.DEFAULT, animation.animationBackground)
                    for (rule in rules()) assertEquals(attributes, rule.defaultSplitAttributes)
                }
            }
        }
    }

    @Test fun repeatedSecondaryAndBackRetainTheRegisteredFinishContract() {
        for (miuix in listOf(false, true)) {
            configure(miuix)
            TabletSplit.apply(Boundary.application)
            for (rule in rules()) {
                assertTrue("re-opening secondary replaces rather than stacks", rule.clearTop)
                assertEquals("Back on right must not close the left Activity", SplitRule.FinishBehavior.NEVER,
                    rule.finishPrimaryWithSecondary)
                assertEquals("closing left must finish its right Activity", SplitRule.FinishBehavior.ALWAYS,
                    rule.finishSecondaryWithPrimary)
                assertEquals(SplitAttributes.SplitType.ratio(0.5f), rule.defaultSplitAttributes.splitType)
            }
        }
    }

    @Test fun narrowWindowClearsRulesAndRestoringWideWindowRestoresTheSamePairs() {
        for (miuix in listOf(false, true)) {
            val source = configure(miuix)
            TabletSplit.apply(Boundary.application)
            val original = rules().toSet()
            val board = openBoard(source)
            val request = board.intent.getStringExtra("board_request")
            Boundary.embedded = true
            val narrow = Configuration(Boundary.application.resources.configuration).apply { screenWidthDp = 500 }
            TabletSplit.apply(Boundary.application, narrow)
            assertTrue(RuleController.instance.rules.isEmpty())
            assertFalse("off signature releases native ownership even before system detach", TabletSplit.ownsPageTransition(board))
            TabletSplit.apply(Boundary.application, narrow)
            assertEquals(1, RuleController.instance.clearCalls)
            assertEquals(1, RuleController.instance.setCalls)

            Boundary.currentBounds = Rect(0, 0, 1280, 800)
            TabletSplit.apply(Boundary.application)
            assertEquals(original, rules().toSet())
            assertEquals(2, RuleController.instance.setCalls)
            assertTrue(TabletSplit.ownsPageTransition(board))
            assertEquals("resize does not rewrite an existing navigation Intent", request, board.intent.getStringExtra("board_request"))
            TabletSplit.apply(Boundary.application)
            assertEquals(2, RuleController.instance.setCalls)
        }
    }

    @Test fun productionEligibilityMatchesTheOfficialParentBoundsAtExactEdgesAndDensities() {
        configure(false)
        TabletSplit.apply(Boundary.application)
        val check = SplitRule::class.java.getDeclaredMethod("checkParentBounds\$window_release", Float::class.javaPrimitiveType, Rect::class.java)
        check.isAccessible = true
        val dimensions = listOf(
            393 to 852, 852 to 393, 800 to 1280, 1024 to 1366, 900 to 900,
            1280 to 800, 1000 to 700, 840 to 600, 839 to 600, 840 to 599,
        )
        for (rule in rules()) {
            assertEquals(840, rule.minWidthDp)
            assertEquals(600, rule.minSmallestWidthDp)
            assertEquals(EmbeddingAspectRatio.ALWAYS_DISALLOW, rule.maxAspectRatioInPortrait)
            assertEquals(EmbeddingAspectRatio.ALWAYS_ALLOW, rule.maxAspectRatioInLandscape)
            for ((width, height) in dimensions) for (density in listOf(1f, 2f, 3f)) {
                val official = check.invoke(rule, density, Rect(0, 0, (width * density).toInt(), (height * density).toInt())) as Boolean
                assertEquals("${width}x$height dp @ $density must use the registered framework bounds",
                    official, TabletSplit.canSplit(width, height))
            }
        }
    }

    @Test fun tabletIdentityUsesMaximumMetricsButCannotEnableANarrowCurrentParent() {
        val source = configure(true, 500, 800)
        source.resources.configuration.smallestScreenWidthDp = 400
        assertTrue("device identity remains tablet-sized inside a pane", TabletSplit.isTabletDevice(source))
        TabletSplit.apply(Boundary.application)
        assertEquals(0, RuleController.instance.setCalls)
        assertEquals(1, RuleController.instance.clearCalls)
        assertFalse(TabletSplit.ownsPageTransition(openBoard(source)))
        Boundary.maximumBounds = Rect(0, 0, 393, 852)
        assertFalse("identity is not cached after fold/display change", TabletSplit.isTabletDevice(source))
    }

    @Test fun disabledSplitAndUnsupportedEmbeddingDoNotAcquireNativeOwnership() {
        for (miuix in listOf(false, true)) {
            val source = configure(miuix)
            Boundary.enabled = false
            TabletSplit.apply(Boundary.application)
            assertTrue(RuleController.instance.rules.isEmpty())
            assertEquals(0, RuleController.instance.setCalls)
            assertFalse(TabletSplit.ownsPageTransition(openBoard(source)))
            configure(miuix)
            Boundary.supported = false
            TabletSplit.apply(Boundary.application)
            assertEquals(0, RuleController.instance.setCalls)
            assertEquals(0, RuleController.instance.clearCalls)
            assertFalse(TabletSplit.ownsPageTransition(openBoard(source)))
        }
    }

    @Test fun fullScreenAndExternalLaunchesDoNotBorrowARegisteredSplitTransition() {
        for (miuix in listOf(false, true)) {
            val source = configure(miuix)
            TabletSplit.apply(Boundary.application)
            val profileIntent = Intent(source, ProfileActivity::class.java)
            TabletSplit.preparePageTransition(source, profileIntent)
            assertFalse(TabletSplit.ownsPageTransition(ProfileActivity().apply { intent = profileIntent }))
            val external = Intent().apply { component = ComponentName("external.browser", "external.browser.Main") }
            TabletSplit.preparePageTransition(source, external)
            assertTrue("external Intents are untouched", external.extras.isEmpty())
            val implicit = Intent()
            TabletSplit.preparePageTransition(source, implicit)
            assertTrue("implicit Intents are untouched", implicit.extras.isEmpty())
        }
    }

    @Test fun appearanceAndNightChangesRecolorOnlyOnceUsingTheRealResourcePalette() {
        configure(false)
        TabletSplit.apply(Boundary.application)
        assertEquals(Boundary.color(false, false), background(rules().first().defaultSplitAttributes))
        Boundary.miuix = true
        TabletSplit.apply(Boundary.application)
        assertEquals(Boundary.color(true, false), background(rules().first().defaultSplitAttributes))
        val night = Configuration(Boundary.application.resources.configuration).apply { uiMode = Configuration.UI_MODE_NIGHT_YES }
        TabletSplit.apply(Boundary.application, night)
        assertEquals(Boundary.color(true, true), background(rules().first().defaultSplitAttributes))
        TabletSplit.apply(Boundary.application, night)
        assertEquals(3, RuleController.instance.setCalls)
        Boundary.followSystemNight = false
        Boundary.forcedNight = false
        TabletSplit.apply(Boundary.application, night)
        assertEquals(Boundary.color(true, false), background(rules().first().defaultSplitAttributes))
        assertEquals(4, RuleController.instance.setCalls)
    }
}
