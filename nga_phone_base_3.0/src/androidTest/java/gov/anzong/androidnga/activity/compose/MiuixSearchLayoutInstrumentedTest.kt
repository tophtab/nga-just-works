package gov.anzong.androidnga.activity.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Measures and taps the real MiuixSearchPage under the requested viewport/font-scale pair. */
@RunWith(AndroidJUnit4::class)
class MiuixSearchLayoutInstrumentedTest {
    @Test fun searchScopeIsFullyRenderedAtNormalFontScale() = verifySearch(360, 1f)
    @Test fun searchScopeFitsACompactWindowAtLargeFontScale() = verifySearch(360, 2f)
    @Test fun scrollableSearchScopeRemainsUsableAtTripleFontScale() = verifySearch(360, 3f)

    private fun verifySearch(widthDp: Int, fontScale: Float) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            var host: ComposeView? = null
            var densityScale = 1f
            var model: SearchViewModel? = null
            scenario.onActivity { activity ->
                host = ComposeView(activity).apply {
                    setContent {
                        val density = LocalDensity.current
                        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                            NgaMiuixTheme {
                                densityScale = LocalDensity.current.density
                                val viewModel = androidx.compose.runtime.remember {
                                    SearchViewModel(androidx.lifecycle.SavedStateHandle())
                                }
                                model = viewModel
                                Box {
                                    Box(Modifier.width(widthDp.dp).fillMaxSize()) {
                                        MiuixSearchPage(viewModel, onBack = {}, onSearch = {})
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(host)
            }
            val root = requireNotNull(host)
            fun nodes(): List<SemanticsNode> = buildList {
                fun visit(view: android.view.View) {
                    if (view is ViewRootForTest) addAll(flatten(view.semanticsOwner.unmergedRootSemanticsNode))
                    if (view is android.view.ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
                }
                visit(root)
            }
            val deadline = android.os.SystemClock.uptimeMillis() + 5_000
            var topic: SemanticsNode? = null
            while (topic == null && android.os.SystemClock.uptimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    topic = nodes().firstOrNull { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "主题" } == true
                    }
                }
                if (topic == null) android.os.SystemClock.sleep(20)
            }
            val selectedTopic = requireNotNull(topic) { "Production search topic scope was not composed" }
            val selectedAction = clickable(selectedTopic)
            assertEquals("The home scope control stays a tab", Role.Tab, selectedAction.config.getOrNull(SemanticsProperties.Role))
            assertTrue("The home scope keeps its full header height", selectedAction.size.height >= 33 * densityScale)
            assertEquals("Topic starts selected", true, selectedAction.config.getOrNull(SemanticsProperties.Selected))
            val textLayout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            assertTrue(selectedTopic.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(textLayout))
            assertFalse("The selected label is not ellipsized", textLayout.single().isLineEllipsized(0))
            assertTrue("Page owns a usable vertical scroll surface", nodes().any {
                it.config.getOrNull(SemanticsActions.ScrollBy) != null
            })
            for ((label, mode) in listOf(
                "板块" to SearchViewModel.SEARCH_MODE_BOARD,
                "用户" to SearchViewModel.SEARCH_MODE_USER,
                "主题" to SearchViewModel.SEARCH_MODE_TOPIC,
            )) {
                val tab = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
                val action = clickable(tab)
                assertEquals(Role.Tab, action.config.getOrNull(SemanticsProperties.Role))
                instrumentation.runOnMainSync {
                    assertTrue(requireNotNull(action.config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
                }
                instrumentation.waitForIdleSync()
                assertEquals(mode, requireNotNull(model).state.value.mode)
                val selected = nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == label } == true }
                assertEquals(true, clickable(selected).config.getOrNull(SemanticsProperties.Selected))
            }
        }
    }

    private fun clickable(start: SemanticsNode): SemanticsNode =
        generateSequence(start) { it.parent }.first { it.config.getOrNull(SemanticsActions.OnClick) != null }

    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
}
