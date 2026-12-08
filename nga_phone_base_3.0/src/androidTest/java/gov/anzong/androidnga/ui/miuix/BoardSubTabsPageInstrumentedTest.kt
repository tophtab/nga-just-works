package gov.anzong.androidnga.ui.miuix

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.navigationevent.setViewTreeNavigationEventDispatcherOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.diagnostics.ReaderFixtureActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import sp.phone.ui.fragment.BoardSubTabs

/**
 * Exercises the actual production topic page, pager and shared tab animation in a local fixture.
 * The callback replaces an in-memory adapter snapshot; no Fragment/account/server is simulated
 * as verified. Compilation does not establish these native tests were executed on a device.
 */
@RunWith(AndroidJUnit4::class)
class BoardSubTabsPageInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun equalWidthTabClickCommitsOnceAndReplacesTheBlankPageWithRealTopicContent() {
        withPage { f ->
            await { f.hasText("主页帖子") && f.hasTab("子页") }
            onMain {
                assertTrue(f.calls.isEmpty())
                assertTrue(f.tab("子页").config[SemanticsActions.OnClick].action!!.invoke())
            }
            await { f.hasText("子页帖子") }
            onMain {
                assertEquals(listOf("fixture-owner" to "fid=123"), f.calls)
                assertFalse(f.hasText("主页帖子"))
                assertTrue(f.tab("子页").config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals("Tapping the committed tab cannot dispatch again", 1, f.calls.size)
                assertTrue(f.tab("主页").config[SemanticsActions.OnClick].action!!.invoke())
            }
            await { f.hasText("主页帖子") }
            onMain { assertEquals(listOf("fixture-owner" to "fid=123", "fixture-owner" to "fid=8"), f.calls) }
        }
    }

    @Test fun horizontalContentSwipeSettlesTheActualHeaderAndShowsTheChildWithoutRepeatedLoads() {
        withPage { f ->
            await { f.hasText("主页帖子") && f.hasTab("子页") }
            val rect = FloatArray(4)
            onMain {
                val xy = IntArray(2)
                f.view.getLocationOnScreen(xy)
                assertTrue(f.view.width > 0 && f.view.height > 0)
                rect[0] = xy[0] + f.view.width * .85f
                rect[1] = xy[0] + f.view.width * .15f
                rect[2] = xy[1] + f.view.height * .65f
            }
            val down = SystemClock.uptimeMillis()
            fun inject(action: Int, x: Float) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, rect[2], 0)
                try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
            }
            inject(MotionEvent.ACTION_DOWN, rect[0])
            for (step in 1..18) {
                SystemClock.sleep(12) // Only the timestamped test pointer stream, never production routing.
                inject(MotionEvent.ACTION_MOVE, rect[0] + (rect[1] - rect[0]) * step / 18f)
            }
            inject(MotionEvent.ACTION_UP, rect[1])
            await { f.hasText("子页帖子") }
            onMain {
                assertEquals(listOf("fixture-owner" to "fid=123"), f.calls)
                assertTrue(f.tab("子页").config[SemanticsProperties.Selected])
                assertFalse(f.hasText("主页帖子"))
            }
        }
    }

    @Test fun lateTabsAndExternalChildSelectionAlignWithoutDispatchingAnotherRoute() {
        withPage(emptyTabs = true) { f ->
            await { f.hasText("主页帖子") }
            onMain {
                Snapshot.withMutableSnapshot {
                    f.state.boardTabs = f.tabs
                    f.state.boardSelectedKey = "fid=123"
                    f.state.rows = listOf(f.row("child", "子页帖子"))
                }
            }
            await { f.hasText("子页帖子") && f.hasTab("子页") }
            onMain { assertTrue("External alignment never generates a business load", f.calls.isEmpty()) }
        }
    }

    @Test fun delayedBoardReceiptShowsOnlyCenteredLoadingEvenIfRefreshingFalseArrivesFirst() {
        withPage(deferReceipt = true) { f ->
            await { f.hasText("主页帖子") && f.hasTab("子页") }
            onMain { assertTrue(f.tab("子页").config[SemanticsActions.OnClick].action!!.invoke()) }
            await { f.tagged("topic-source-loading").size == 1 }
            onMain {
                assertTrue(f.tagged("topic-pull-refresh").isEmpty())
                assertFalse(f.hasText("暂无内容"))
                assertFalse(f.hasText("重试"))
                assertFalse(f.hasText("主页帖子"))
                f.state.refreshing = false // A request flag alone cannot end source replacement.
            }
            await { f.tagged("topic-source-loading").size == 1 }
            onMain {
                assertFalse(f.hasText("暂无内容"))
                assertFalse(f.hasText("重试"))
                Snapshot.withMutableSnapshot {
                    f.state.rows = listOf(f.row("received", "子页帖子"))
                    f.state.initialLoading = false
                }
            }
            await { f.hasText("子页帖子") && f.tagged("topic-pull-refresh").size == 1 }
            onMain {
                assertTrue(f.tagged("topic-source-loading").isEmpty())
                assertEquals(listOf("fixture-owner" to "fid=123"), f.calls)
                f.state.refreshing = true // Normal manual refresh still renders its wrapper.
            }
            await { f.hasText("子页帖子") && f.tagged("topic-pull-refresh").size == 1 }
        }
    }

    @Test fun realTerminalEmptyOrFailedReceiptRestoresRetryRatherThanSpinningForever() {
        withPage(deferReceipt = true) { f ->
            await { f.hasTab("子页") }
            onMain { assertTrue(f.tab("子页").config[SemanticsActions.OnClick].action!!.invoke()) }
            await { f.tagged("topic-source-loading").size == 1 }
            onMain {
                assertFalse(f.hasText("重试"))
                Snapshot.withMutableSnapshot {
                    f.state.refreshing = false
                    f.state.initialLoading = false
                }
            }
            await { f.hasText("重试") && f.tagged("topic-source-loading").isEmpty() }
            onMain { assertEquals(1, f.calls.size) }
        }
    }

    private fun withPage(emptyTabs: Boolean = false, deferReceipt: Boolean = false, block: (Fixture) -> Unit) {
        ActivityScenario.launch(ReaderFixtureActivity::class.java).use { scenario ->
            val fixture = Fixture(emptyTabs, deferReceipt)
            scenario.onActivity(fixture::attach)
            try { block(fixture) } finally { onMain { fixture.view.disposeComposition() } }
        }
    }

    private inner class Fixture(emptyTabs: Boolean, private val deferReceipt: Boolean) {
        val tabs = listOf(
            BoardSubTabs.Tab("fid=8", "主页", 8, 0, "Parent"),
            BoardSubTabs.Tab("fid=123", "子页", 123, 0, "Child"),
        )
        val calls = mutableListOf<Pair<String, String>>()
        val state = MiuixTopicListState().apply {
            boardOwnerToken = "fixture-owner"
            boardTabs = if (emptyTabs) emptyList() else tabs
            boardSelectedKey = "fid=8"
            rows = listOf(row("home", "主页帖子"))
            initialLoading = false
            hasNextPage = false
        }
        lateinit var view: ComposeView

        fun row(key: String, title: String) = MiuixTopicRow(Any(), key, title, "作者", null, "0")

        fun attach(activity: ReaderFixtureActivity) {
            activity.initializeViewTreeOwners()
            view = miuixTopicListView(null, activity, state, MiuixTopicListCallbacks(
                onRefresh = {},
                onLoadNextPage = {},
                onClick = {},
                onBoardTabSelected = { owner, key ->
                    assertEquals("fixture-owner", owner)
                    calls += owner to key
                    Snapshot.withMutableSnapshot {
                        state.boardSelectedKey = key
                        state.initialLoading = deferReceipt
                        state.refreshing = deferReceipt
                        state.rows = if (deferReceipt) emptyList() else listOf(row(key, if (key == "fid=8") "主页帖子" else "子页帖子"))
                    }
                },
            )) as ComposeView
            view.isSaveEnabled = false
            view.setViewTreeNavigationEventDispatcherOwner(activity)
            activity.setContentView(view)
        }

        fun nodes(): List<SemanticsNode> = roots(view).flatMap { flatten(it.semanticsOwner.unmergedRootSemanticsNode) }
        fun tagged(tag: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun hasText(text: String) = nodes().any { nodeText(it).contains(text) }
        fun hasTab(label: String) = nodes().any { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab && nodeText(it).contains(label) }
        fun tab(label: String) = nodes().single { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab && nodeText(it).contains(label) }
        private fun nodeText(node: SemanticsNode) = flatten(node).flatMap {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text }
        }.joinToString(" ")
    }

    private fun roots(view: View): List<ViewRootForTest> = buildList {
        if (view is ViewRootForTest) add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(roots(view.getChildAt(index)))
    }
    private fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 6_000
        while (SystemClock.uptimeMillis() < deadline) {
            var passed = false
            onMain { passed = condition() }
            if (passed) return
            SystemClock.sleep(16)
        }
        throw AssertionError("Actual topic page did not settle onto its committed content")
    }
}
