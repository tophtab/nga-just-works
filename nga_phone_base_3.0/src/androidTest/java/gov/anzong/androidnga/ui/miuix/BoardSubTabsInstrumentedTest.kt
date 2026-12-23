package gov.anzong.androidnga.ui.miuix

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.BoardSubTabs
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import com.justwen.androidnga.ui.compose.classic.ClassicDimens
import com.justwen.androidnga.ui.compose.widget.MiuixTabTrackHeight

/**
 * Controlled production-component fixtures, with no fragment, presenter, fake theme API,
 * account mutation or network. Semantic actions are NOT touchscreen or full board-flow tests.
 * These two sources require parent compilation; no runtime result follows from compilation.
 */
@RunWith(AndroidJUnit4::class)
class BoardSubTabsInstrumentedTest {
    @Test
    fun classicLightAndDarkKeepStableSelectionLongLabelsAndSingleDispatch() {
        for (dark in listOf(false, true)) checkTabs(miuix = false, dark = dark)
    }

    @Test
    fun miuixLightAndDarkKeepStableSelectionLongLabelsAndSingleDispatch() {
        for (dark in listOf(false, true)) checkTabs(miuix = true, dark = dark)
    }

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun checkTabs(miuix: Boolean, dark: Boolean) {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val fixture = Fixture(miuix, dark)
            scenario.onActivity(fixture::attach)
            try {
                await { fixture.selectedIsVisible(2) }
                onMain {
                    val selected = fixture.tab(2)
                    assertEquals("同名子板块", selected.label())
                    val height = if (miuix) MiuixTabTrackHeight.value else ClassicDimens.tabBarHeight.value
                    assertEquals(height * fixture.view.resources.displayMetrics.density, selected.size.height.toFloat(), 1f)
                    assertTrue(fixture.scroll().config[SemanticsProperties.HorizontalScrollAxisRange].maxValue() > 0f)
                    assertTrue(selected.config[SemanticsActions.OnClick].action!!.invoke())
                    assertTrue("Clicking the current route does not dispatch", fixture.calls.isEmpty())
                    // The duplicate title moves, but the stable route remains selected.
                    fixture.tabs = listOf(fixture.tabs[0], fixture.tabs[2], fixture.tabs[1], fixture.tabs[3])
                }
                await { fixture.selectedIsVisible(1) }
                onMain {
                    assertEquals("stid:22", fixture.selectedKey)
                    assertEquals("同名子板块", fixture.tab(1).label())
                    assertTrue("Reordering is not navigation", fixture.calls.isEmpty())
                    assertTrue(fixture.scroll().config[SemanticsActions.ScrollBy].action!!.invoke(100000f, 0f))
                }
                await { fixture.tabOrNull(3)?.let(fixture::isVisible) == true }
                onMain {
                    val target = fixture.tab(3)
                    assertEquals("很长的已启用子板块标题", target.label())
                    val height = if (miuix) MiuixTabTrackHeight.value else ClassicDimens.tabBarHeight.value
                    assertEquals(height * fixture.view.resources.displayMetrics.density, target.size.height.toFloat(), 1f)
                    val layouts = mutableListOf<TextLayoutResult>()
                    val getLayout = flatten(target).mapNotNull {
                        it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action
                    }.single()
                    assertTrue(getLayout.invoke(layouts))
                    assertFalse("Long title is rendered without ellipsis", layouts.single().hasVisualOverflow)
                    assertTrue(target.config[SemanticsActions.OnClick].action!!.invoke())
                    assertEquals(listOf("fid:33"), fixture.calls)
                }
                await { fixture.selectedIsVisible(3) }
                onMain {
                    assertTrue(fixture.tab(3).config[SemanticsActions.OnClick].action!!.invoke())
                    assertEquals("One unselected semantic click dispatches exactly once", listOf("fid:33"), fixture.calls)
                    fixture.tabs = listOf(fixture.tabs.first())
                }
                await { fixture.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "board-tabs-fixture" } }
                onMain { fixture.tabs = emptyList() }
                await { fixture.nodes().none { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab } }
            } finally {
                onMain { fixture.view.disposeComposition() }
            }
        }
    }

    private inner class Fixture(private val miuix: Boolean, private val dark: Boolean) {
        var tabs by mutableStateOf(
            listOf(
                BoardSubTabs.Tab("home-route", "主页", 1, 0, "根板块"),
                BoardSubTabs.Tab("fid:11", "同名子板块", 11, 0, "同名子板块"),
                BoardSubTabs.Tab("stid:22", "同名子板块", 1, 22, "同名子板块"),
                BoardSubTabs.Tab("fid:33", "很长的已启用子板块标题", 33, 0, "很长的已启用子板块标题"),
            ),
        )
        var selectedKey by mutableStateOf("stid:22")
        val calls = mutableListOf<String>()
        lateinit var view: ComposeView

        fun attach(activity: ReaderFixtureActivity) {
            activity.initializeViewTreeOwners()
            view = ComposeView(activity).apply {
                isSaveEnabled = false
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeNavigationEventDispatcherOwner(activity)
                setContent {
                    if (miuix) {
                        // Use the real composition-local provider; override only fixture colours.
                        NgaMiuixTheme { controlledContent() }
                    } else {
                        controlledContent()
                    }
                }
            }
            activity.setContentView(view)
        }

        @Composable
        private fun controlledContent() {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                if (miuix) {
                    val controller = remember(dark) {
                        ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
                    }
                    MiuixTheme(controller = controller) { content() }
                } else {
                    content()
                }
            }
        }

        @Composable
        private fun content() {
            Box(Modifier.width(300.dp)) {
                BoardSubTabsBar(tabs, selectedKey, onSelect = {
                    calls.add(it)
                    selectedKey = it
                }, modifier = Modifier.testTag("board-tabs-fixture"))
            }
        }

        fun nodes(): List<SemanticsNode> = roots(view).flatMap {
            flatten(it.semanticsOwner.unmergedRootSemanticsNode)
        }

        fun tabOrNull(index: Int) = nodes().singleOrNull {
            it.config.getOrNull(SemanticsProperties.Role) == Role.Tab &&
                it.config.getOrNull(SemanticsProperties.CollectionItemInfo)?.columnIndex == index
        }

        fun tab(index: Int) = requireNotNull(tabOrNull(index))
        fun scroll() = nodes().single { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
        fun isVisible(node: SemanticsNode): Boolean {
            val viewport = scroll().boundsInRoot
            val bounds = node.boundsInRoot
            return node.size.width > 0 && node.size.height > 0 &&
                bounds.width >= node.size.width - 1f && bounds.height >= node.size.height - 1f &&
                bounds.left >= viewport.left - 1f && bounds.right <= viewport.right + 1f
        }

        fun selectedIsVisible(index: Int) = tabOrNull(index)?.let {
            it.config.getOrNull(SemanticsProperties.Selected) == true && isVisible(it)
        } == true
    }

    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }

    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun SemanticsNode.label() = flatten(this).flatMap {
        it.config.getOrNull(SemanticsProperties.Text).orEmpty()
    }.joinToString("\n") { it.text }
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8000
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            onMain { ready = predicate() }
            if (ready) return
            SystemClock.sleep(30)
        }
        throw AssertionError("Production board tabs did not reach the expected component state")
    }
}
