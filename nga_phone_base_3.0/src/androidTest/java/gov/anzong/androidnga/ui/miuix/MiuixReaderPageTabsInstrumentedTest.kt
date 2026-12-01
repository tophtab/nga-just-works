package gov.anzong.androidnga.ui.miuix

import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Real production TabRow measurement/motion; needs the main agent's authorized Android device. */
@RunWith(AndroidJUnit4::class)
class MiuixReaderPageTabsInstrumentedTest {
    @Test fun clicksHaveIntermediateIndicatorFramesAndEqualSyncDoesNotCancel() = verify(false)
    @Test fun rtlMovesTowardTheActualSelectedTab() = verify(true)

    private fun verify(rtl: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val state = MiuixReaderTabsState().apply { pages = listOf("1", "2", "3", "4", "5", "6", "7", "8") }
        val clicks = AtomicInteger()
        val wide = mutableStateOf(true)
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            lateinit var host: ComposeView
            scenario.onActivity { activity ->
                host = ComposeView(activity).apply {
                    setContent {
                        CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            NgaMiuixTheme {
                                MiuixReaderPageTabs(
                                    selection = state.pagination,
                                    onTabSelected = { index ->
                                        state.selectFromUser(index)
                                        clicks.incrementAndGet()
                                        // Native ViewPager/reader observer's immediate equal-value echo.
                                        state.pages = state.pages.toList()
                                        state.selected = index
                                    },
                                    modifier = Modifier.width(if (wide.value) 1000.dp else 280.dp),
                                )
                            }
                        }
                    }
                }
                activity.setContentView(host)
            }
            await {
                nodes(host).any { it.config.getOrNull(SemanticsProperties.TestTag) == "reader-page-indicator" && it.size.width > 0 } &&
                    pageTab(host, "2") != null
            }
            val start = center(host)
            var target = 0f
            instrumentation.runOnMainSync {
                target = bounds(requireNotNull(pageTab(host, "2"))).centerX()
                click(requireNotNull(pageTab(host, "2")))
                assertTrue("The synchronous echo must retain click motion", state.pagination.animate)
            }
            val frames = mutableListOf<Float>()
            val deadline = SystemClock.uptimeMillis() + 400
            while (SystemClock.uptimeMillis() < deadline) {
                frames += center(host)
                SystemClock.sleep(8)
            }
            val low = minOf(start, target)
            val high = maxOf(start, target)
            assertTrue("Actual selected background must move, not jump", frames.any { it > low + 2f && it < high - 2f })
            assertEquals("Indicator lands on the real selected tab", target, center(host), 2f)
            assertEquals(1, clicks.get())

            // Two targets before the first animation settles. No completion may write back page 3.
            instrumentation.runOnMainSync {
                click(requireNotNull(pageTab(host, "3")))
                click(requireNotNull(pageTab(host, "1")))
            }
            await { abs(center(host) - tabCenter(host, "1")) < 2f }
            SystemClock.sleep(300)
            assertEquals(0, state.selected)
            assertEquals(tabCenter(host, "1"), center(host), 2f)
            assertEquals(3, clicks.get())

            // A source/restore publication replaces the old animation owner and never clicks.
            instrumentation.runOnMainSync {
                click(requireNotNull(pageTab(host, "2")))
                state.selected = 2
            }
            await { abs(center(host) - tabCenter(host, "3")) < 2f }
            SystemClock.sleep(300)
            assertFalse(state.pagination.animate)
            assertEquals(2, state.selected)
            assertEquals(4, clicks.get())

            // Narrowing and a far state-driven target center immediately (no extra pager call).
            instrumentation.runOnMainSync { wide.value = false; state.selected = 7 }
            await { pageTab(host, "8") != null && abs(center(host) - tabCenter(host, "8")) < 2f }
            assertEquals(4, clicks.get())
            assertFalse(state.pagination.animate)
        }
    }

    private fun center(host: ComposeView): Float = indicator(host).centerX()

    private fun indicator(host: ComposeView): RectF = onMain {
        bounds(nodes(host).single { it.config.getOrNull(SemanticsProperties.TestTag) == "reader-page-indicator" })
    }

    private fun tabCenter(host: ComposeView, label: String): Float = onMain {
        bounds(requireNotNull(pageTab(host, label))).centerX()
    }

    private fun pageTab(host: ComposeView, label: String): SemanticsNode? {
        val text = nodes(host).firstOrNull { it.config.getOrNull(SemanticsProperties.Text)?.any { value -> value.text == label } == true }
        return generateSequence(text) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null }
    }

    private fun click(node: SemanticsNode) {
        assertTrue(requireNotNull(node.config.getOrNull(SemanticsActions.OnClick)?.action).invoke())
    }

    private fun bounds(node: SemanticsNode): RectF = node.positionOnScreen.let {
        RectF(it.x, it.y, it.x + node.size.width, it.y + node.size.height)
    }

    private fun nodes(host: View): List<SemanticsNode> {
        fun roots(view: View): List<ViewRootForTest> = buildList {
            if (view is ViewRootForTest) add(view)
            if (view is ViewGroup) (0 until view.childCount).forEach { addAll(roots(view.getChildAt(it))) }
        }
        fun descendants(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::descendants)
        return roots(host).flatMap { descendants(it.semanticsOwner.unmergedRootSemanticsNode) }
    }

    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        var value: T? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { value = block() }
        return requireNotNull(value)
    }

    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 3000
        while (SystemClock.uptimeMillis() < deadline) {
            if (onMain(predicate)) return
            SystemClock.sleep(16)
        }
        fail("Production tab/indicator did not reach its measured target")
    }
}
