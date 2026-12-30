package gov.anzong.androidnga.activity.compose.drawer

import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real home title/action bounds. Run on both phone and tablet; not executed by offline probes. */
@RunWith(AndroidJUnit4::class)
class MiuixHomeTitleSpacingInstrumentedTest {
    @Test fun nativeAndNarrowHomeTitleFitsSafeAreaWithoutOverlappingActions() {
        for (width in listOf(320.dp, Dp.Infinity)) {
            for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
                assertTitleGeometry("收藏板块", width, 1f, direction)
                assertTitleGeometry("收藏板块", width, 2f, direction)
            }
        }
    }

    @Test fun directSettingsOpensWithoutOverflowAcrossControlStyles() {
        val prefs = PreferenceUtils.getDefaultPreferences()
        val key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE
        val saved = prefs.getString(key, null)
        val count = AtomicInteger()
        try {
            prefs.edit().remove(key).commit()
            ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, { count.incrementAndGet() }, {})
                        }
                    })
                }
                listOf(null, MiuixControls.STANDARD, MiuixControls.GLASS).forEachIndexed { index, style ->
                    if (style != null) prefs.edit().putString(key, style).commit()
                    frames(scenario)
                    scenario.onActivity {
                        val nodes = windowNodes()
                        assertFalse(nodes.any { node -> node.config
                            .getOrNull(SemanticsProperties.ContentDescription)?.contains("更多选项") == true })
                        val settings = nodes.single { node -> node.config
                            .getOrNull(SemanticsProperties.ContentDescription)?.contains("设置") == true }
                        assertTrue(settings.config[SemanticsActions.OnClick].action!!.invoke())
                    }
                    assertEquals(index + 1, count.get())
                }
            }
        } finally {
            prefs.edit().putString(key, saved).commit()
        }
    }

    private fun windowNodes() = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }
        .flatMap(::roots).flatMap { flatten(it.semanticsOwner.rootSemanticsNode) }

    private fun assertTitleGeometry(title: String, width: Dp, fontScale: Float, direction: LayoutDirection) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var host: ComposeView? = null
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                host = ComposeView(activity).apply {
                    setContent {
                        val density = LocalDensity.current
                        CompositionLocalProvider(
                            LocalDensity provides Density(density.density, fontScale),
                            LocalLayoutDirection provides direction,
                        ) {
                            Box(Modifier.widthIn(max = width).fillMaxWidth().fillMaxHeight()
                                .testTag("home_title_spacing_viewport")) {
                                MiuixHomeScreen(ForumBoardViewModel, {}, {}, {}, {}, {})
                            }
                        }
                    }
                }
                activity.setContentView(requireNotNull(host))
            }
            frames(scenario)
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                val view = requireNotNull(host)
                val roots = roots(view)
                assertEquals("One actual Compose home root", 1, roots.size)
                val owner = roots.single()
                val all = flatten(owner.semanticsOwner.rootSemanticsNode)
                val titles = all.filter {
                    it.positionInRoot.y < 100f * view.resources.displayMetrics.density &&
                        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == title } == true
                }
                assertEquals("The native title slot owns one title", 1, titles.size)
                val viewport = all.single {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "home_title_spacing_viewport"
                }
                val titleBounds = bounds(titles.single())
                val viewportBounds = bounds(viewport)
                val insets = requireNotNull(ViewCompat.getRootWindowInsets(view)).getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime(),
                )
                val margin = 24f * view.resources.displayMetrics.density
                assertTrue("Title remains measurable at $width / $fontScale / $direction", titleBounds.width() > 0)
                assertTrue("Title clears horizontal start safe area: $titleBounds",
                    titleBounds.left >= viewportBounds.left + insets.left + margin - 2f)
                assertTrue("Title clears horizontal end safe area: $titleBounds",
                    titleBounds.right <= viewportBounds.right - insets.right - margin + 2f)
                val actions = all.filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
                assertTrue("The actual notification and settings controls are present", actions.size >= 2)
                val bell = bounds(actions.single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("最近被喷") == true
                })
                val gear = bounds(actions.single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("设置") == true
                })
                val (leading, trailing) = if (direction == LayoutDirection.Ltr) bell to gear else gear to bell
                assertTrue("Actions flank the title", leading.right <= titleBounds.left && titleBounds.right <= trailing.left)
                assertEquals("Match start and end gutters", leading.centerX() - viewportBounds.left - insets.left,
                    viewportBounds.right - insets.right - trailing.centerX(), 2f)
                actions.forEach { action ->
                    assertFalse("Title cannot overlap an actual action hit box: ${bounds(action)}",
                        RectF.intersects(titleBounds, bounds(action)))
                }
            }
        }
    }

    private fun bounds(node: SemanticsNode) = RectF(
        node.positionInRoot.x, node.positionInRoot.y,
        node.positionInRoot.x + node.size.width, node.positionInRoot.y + node.size.height,
    )

    private fun roots(view: View): List<ViewRootForTest> = when (view) {
        is ViewRootForTest -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { roots(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)

    private fun frames(scenario: ActivityScenario<ReaderFixtureActivity>) {
        val latch = CountDownLatch(4)
        scenario.onActivity { activity ->
            fun next() {
                activity.window.decorView.postOnAnimation {
                    latch.countDown()
                    if (latch.count > 0) next()
                }
            }
            next()
        }
        assertTrue("Real home frames must be presented", latch.await(5, TimeUnit.SECONDS))
    }
}
