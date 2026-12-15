package sp.phone.ui.fragment.dialog

import android.os.SystemClock
import android.view.KeyEvent
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ai.summary.SummaryController
import sp.phone.ai.summary.SummaryStateFixture
import kotlin.math.abs
import kotlin.math.max

/** Component window checks using touch dispatch and semantics with a local result fixture.
 * Execute only in an authorized disposable test installation; compile alone is not a window pass. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class MiuixAiProfileFloatingInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun longResultScrollsWithoutMovingRetryCopyOutsideTheActualWindow() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val fixture = Fixture()
            val answer = (1..120).joinToString("\n") { "回答 $it，完整内容不省略。" }
            fixture.state.update(SummaryStateFixture.state(SummaryController.Status.SUCCESS, answer, "", ""))
            scenario.onActivity(fixture::attach)
            try {
                await { nodes().any { it.tag() == "ai_summary_copy" } }
                settledActions()
                var originalY = 0f
                onMain {
                    assertEquals(1, roots().count { it !in fixture.originalRoots })
                    val tree = tree()
                    val scroll = tree.nodes.single { it.tag() == "ai_summary_scroll" }
                    val actions = tree.nodes.single { it.tag() == "ai_summary_actions" }
                    val copy = tree.nodes.single { it.tag() == "ai_summary_copy" }
                    val retry = tree.nodes.single { it.tag() == "ai_summary_retry" }
                    assertFalse(tree.nodes.any { it.tag() == "ai_summary_close" })
                    val density = tree.view.resources.displayMetrics.density
                    assertTrue(copy.size.height >= 48f * density - 1f)
                    assertTrue(retry.size.height >= 48f * density - 1f)
                    assertTrue(scroll.size.height > 0)
                    val range = scroll.config[SemanticsProperties.VerticalScrollAxisRange]
                    assertTrue("Actual long content must exceed the bounded body", range.maxValue() > 0f)
                    assertTrue(scroll.boundsInRoot.bottom <= actions.boundsInRoot.top + 1f)
                    assertEquals(answer, tree.nodes.single { it.tag() == "ai_summary_answer" }.label())
                    val windowOrigin = IntArray(2).also(tree.root::getLocationOnScreen)
                    val viewOrigin = IntArray(2).also(tree.view::getLocationOnScreen)
                    val insets = requireNotNull(ViewCompat.getRootWindowInsets(tree.root))
                    val bottomInset = max(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom,
                        insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom +
                            insets.getInsets(WindowInsetsCompat.Type.captionBar()).bottom)
                    val safeBottom = windowOrigin[1] + tree.root.height - bottomInset
                    assertTrue(viewOrigin[1] + actions.boundsInRoot.bottom <= safeBottom)
                    originalY = actions.boundsInRoot.top
                    assertTrue(scroll.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 100000f))
                }
                await { nodes().single { it.tag() == "ai_summary_scroll" }
                    .config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f }
                onMain {
                    val actions = nodes().single { it.tag() == "ai_summary_actions" }
                    assertEquals(originalY, actions.boundsInRoot.top, 1f)
                    click("ai_summary_copy")
                    assertEquals(1, fixture.copies)
                    assertEquals(answer, fixture.copiedText)
                    val window = tree().root
                    window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                    window.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
                    assertTrue(fixture.state.show)
                    assertEquals(0, fixture.dismissals)
                    tapOutsideCard()
                    assertFalse(fixture.state.show)
                    assertEquals(1, fixture.dismissals)
                    assertEquals(0, fixture.finished)
                }
                await { fixture.finished == 1 && fixture.host?.parent == null && nodes().none { it.tag() == "ai_profile_floating_surface" } }
                onMain { assertEquals(fixture.originalRoots, roots().toSet()) }
            } finally { onMain { fixture.cleanup() } }
        }
    }

    @Test fun loadingReasoningAndPartialErrorRespectPermissionsAndDismissOnce() {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val fixture = Fixture()
            fixture.state.update(SummaryStateFixture.state(SummaryController.Status.LOADING, "partial", "private thinking", ""))
            scenario.onActivity(fixture::attach)
            try {
                await { nodes().any { it.tag() == "ai_summary_reasoning_toggle" } }
                settledActions()
                onMain {
                    assertNotNull(nodes().single { it.tag() == "ai_summary_retry" }.config.getOrNull(SemanticsProperties.Disabled))
                    assertNotNull(nodes().single { it.tag() == "ai_summary_copy" }.config.getOrNull(SemanticsProperties.Disabled))
                    fixture.state.copy(Runnable { fail("Loading cannot copy") })
                    fixture.state.retry(Runnable { fail("Loading cannot retry") })
                    click("ai_summary_reasoning_toggle")
                }
                await { nodes().any { it.tag() == "ai_summary_reasoning" } }
                onMain {
                    assertEquals("private thinking", nodes().single { it.tag() == "ai_summary_reasoning" }.label())
                    fixture.state.update(SummaryStateFixture.state(SummaryController.Status.ERROR,
                        "partial answer only", "private thinking", "safe stream error"))
                }
                await { nodes().any { it.tag() == "ai_summary_error" } }
                onMain {
                    assertNull(nodes().single { it.tag() == "ai_summary_copy" }.config.getOrNull(SemanticsProperties.Disabled))
                    click("ai_summary_copy")
                    assertEquals("partial answer only", fixture.copiedText)
                    assertEquals(1, fixture.copies)
                    click("ai_summary_retry")
                    assertEquals(1, fixture.retries)
                    assertFalse(fixture.state.reasoningExpanded)
                    val outside = tree().nodes.first { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Dismiss" }
                    assertTrue(outside.config[SemanticsActions.OnClick].action!!.invoke())
                    assertFalse(fixture.state.show)
                    assertEquals(1, fixture.dismissals)
                    fixture.state.update(SummaryStateFixture.state(SummaryController.Status.SUCCESS, "LATE", "LATE", ""))
                    assertEquals("partial answer only", fixture.state.result?.answer)
                }
                await { fixture.finished == 1 && fixture.host?.parent == null }
                onMain {
                    assertNull(fixture.state.result)
                    fixture.state.finishDismiss(Runnable { fail("Cleanup must not replay") })
                    assertEquals(fixture.originalRoots, roots().toSet())
                }
            } finally { onMain { fixture.cleanup() } }
        }
    }

    private inner class Fixture {
        val state = MiuixAiSummarySurfaceState()
        var copies = 0
        var retries = 0
        var copiedText = ""
        var finished = 0
        var dismissals = 0
        var host: ComposeView? = null
        var originalRoots: Set<View> = emptySet()

        fun attach(activity: ReaderFixtureActivity) {
            originalRoots = roots().toSet()
            activity.initializeViewTreeOwners()
            host = ComposeView(activity).apply {
                isSaveEnabled = false
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeNavigationEventDispatcherOwner(activity)
                setContent {
                    NgaMiuixTheme {
                        MiuixAiSummarySheet("AI查成分 fixture", state,
                            onRetry = { state.retry(Runnable { retries++ }) },
                            onCopy = { state.copy(Runnable { copies++; copiedText = state.result?.copyText.orEmpty() }) },
                            onDismiss = { state.notifyDismissOnce { dismissals++; state.requestDismiss() } },
                            onDismissFinished = { state.finishDismiss(Runnable { finished++; cleanup() }) })
                    }
                }
            }
            (activity.window.decorView as ViewGroup).addView(host,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        fun cleanup() {
            state.requestDismiss()
            host?.let { view -> view.disposeComposition(); (view.parent as? ViewGroup)?.removeView(view) }
        }
    }

    private data class Tree(val root: View, val view: View, val nodes: List<SemanticsNode>)
    private fun roots() = WindowInspector.getGlobalWindowViews().filter { it.isAttachedToWindow }
    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun nodes() = roots().flatMap { root -> descendants(root).filterIsInstance<ViewRootForTest>()
        .flatMap { flatten(it.semanticsOwner.unmergedRootSemanticsNode) } }
    private fun tree(): Tree = roots().flatMap { root -> descendants(root).filterIsInstance<ViewRootForTest>()
        .map { view -> Tree(root, view as View, flatten(view.semanticsOwner.unmergedRootSemanticsNode)) } }
        .single { tree -> tree.nodes.any { it.tag() == "ai_profile_floating_surface" } }
    private fun SemanticsNode.tag() = config.getOrNull(SemanticsProperties.TestTag).orEmpty()
    private fun SemanticsNode.label() = config.getOrNull(SemanticsProperties.Text)?.joinToString("\n") { it.text }.orEmpty()
    private fun click(tag: String) = assertTrue(nodes().single { it.tag() == tag }.config[SemanticsActions.OnClick].action!!.invoke())
    private fun tapOutsideCard() {
        val tree = tree()
        val card = tree.nodes.single { it.tag() == "ai_profile_floating_surface" }.boundsInRoot
        val viewOrigin = IntArray(2).also(tree.view::getLocationOnScreen)
        val rootOrigin = IntArray(2).also(tree.root::getLocationOnScreen)
        val top = requireNotNull(ViewCompat.getRootWindowInsets(tree.root))
            .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).top
        val cardY = viewOrigin[1] - rootOrigin[1] + card.top
        assertTrue("There must be a tappable strip above a long result", cardY > top + 1f)
        val x = viewOrigin[0] - rootOrigin[0] + card.center.x
        val y = (cardY + top) / 2f
        val down = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(tree.root.dispatchTouchEvent(event)) } finally { event.recycle() }
        }
    }

    private fun settledActions() {
        var previous = Float.NaN
        var frames = 0
        await {
            val y = nodes().single { it.tag() == "ai_summary_actions" }.boundsInRoot.top
            frames = if (abs(y - previous) < 0.01f) frames + 1 else 0
            previous = y
            frames >= 4
        }
    }
    private fun await(predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8000
        while (SystemClock.uptimeMillis() < deadline) {
            var done = false
            onMain { done = predicate() }
            if (done) return
            SystemClock.sleep(30)
        }
        throw AssertionError("AI floating component did not reach its expected window/state")
    }
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
}
