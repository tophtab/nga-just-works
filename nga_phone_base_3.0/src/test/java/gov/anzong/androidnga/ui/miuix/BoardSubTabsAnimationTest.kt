package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.ui.fragment.BoardSubTabs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardSubTabsAnimationTest {
    private val hardware = listOf(
        BoardSubTabs.Tab("fid=1", "主页", 1, 0, null),
        BoardSubTabs.Tab("fid=2", "技术讨论", 2, 0, null),
        BoardSubTabs.Tab("stid=3", "软硬件系统问题", 2, 3, null),
    )

    private val short = hardware.take(2) + BoardSubTabs.Tab("stid=3", "问答", 2, 3, null)

    private fun MiuixComposeTestWindow.touch(start: Float, end: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        val steps = if (start == end) 1 else 15
        for (step in 0..steps) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                steps -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val x = start + (end - start) * step / steps
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
            drawFrames(1)
        }
    }

    @Test fun committedChildHasAVisiblePillEvenOnTheLightGlassTrack() = withBoard { state, routes ->
        val child = tabs()[1].boundsInWindow
        fun shade(): Int {
            val bitmap = capture()
            val pixel = bitmap.getPixel(child.center.x.toInt(), child.top.toInt() + 6)
            bitmap.recycle()
            return android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)
        }
        val idle = shade()
        touch(child.center.x, child.center.x, child.center.y)
        drawFrames(50)
        assertEquals(listOf(state.boardOwnerToken to hardware[1].key), routes)
        assertEquals(state.boardSelectedKey, hardware[1].key)
        assertTrue(tabs()[1].config[SemanticsProperties.Selected])
        val picked = shade()
        assertEquals(child.left, indicatorLeft(), 1f)
        assertTrue("The selected slot must repaint: $idle -> $picked", picked != idle)
        val home = tabs().first().boundsInWindow
        touch(home.center.x, home.center.x, home.center.y)
        drawFrames(50)
        assertEquals(idle, shade())
        assertEquals(listOf(hardware[1].key, hardware.first().key), routes.map { it.second })
    }

    @Test fun shortGlassTabsAcknowledgeTheTicketOnlyAfterMotionFinishes() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val selected = mutableStateOf(short.first().key)
            val capture = mutableStateOf(true)
            val ready = mutableListOf<Pair<Int, Any?>>()
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = true) {
                        MiuixPage(title = "", captureContentForBlur = capture.value, topBarExtra = {
                            BoardSubTabsBar(
                                tabs = short,
                                selectedKey = selected.value,
                                onSelect = { selected.value = it },
                                animationToken = selected.value,
                                onSelectionReady = { index, token -> ready += index to token },
                            )
                        }) {}
                    }
                }
                window.drawFrames(20)
                ready.clear()
                val target = window.tabs().last().boundsInWindow
                window.touch(target.center.x, target.center.x, target.center.y)
                window.drawFrames(2)
                val before = window.indicatorLeft()
                capture.value = false
                window.drawFrames(2)
                assertEquals(short.last().key, selected.value)
                assertTrue("A frame is not an animation completion: $ready", ready.isEmpty())
                val middle = window.indicatorLeft()
                assertTrue("Losing the backdrop must not reset motion: $before -> $middle", middle > before && middle < target.left)
                capture.value = true
                window.drawFrames(24)
                assertEquals(target.left, window.indicatorLeft(), 1f)
                assertEquals(listOf(short.lastIndex to short.last().key), ready)
            }
        }
    }

    @Test fun aLongerLabelDuringGlassMotionKeepsTheSameTrackAndCommitsOnce() = withBoard(short) { state, routes ->
        val target = tabs().last().boundsInWindow
        val firstId = tabs().first().id
        touch(target.center.x, target.center.x, target.center.y)
        drawFrames(2)
        val before = indicatorLeft()
        state.boardTabs = hardware // same route identities, newly published full title
        drawFrames(2)
        assertEquals("Changing labels must not replace the active strip", firstId, tabs().first().id)
        val after = indicatorLeft()
        assertTrue("In flight after relabel: $before -> $after -> $target", after > before && after < target.left)
        assertTrue(routes.isEmpty())
        drawFrames(48)
        assertEquals(target.left, indicatorLeft(), 1f)
        assertEquals(listOf(state.boardOwnerToken to short.last().key), routes)
        assertTrue(semantics().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "已切换:${short.last().key}" } == true
        })
    }

    @Test fun draggingTheGlassStripAndSwipingContentBackEachCommitOnce() = withBoard(short) { state, routes ->
        val first = tabs().first().boundsInWindow.center
        val second = tabs()[1].boundsInWindow.center
        touch(first.x, second.x, first.y)
        drawFrames(48)
        assertEquals(listOf(state.boardOwnerToken to short[1].key), routes)
        touch(second.x, second.x, second.y)
        touch(decor.width * .15f, decor.width * .85f, decor.height * .65f)
        drawFrames(48)
        assertEquals(listOf(short[1].key, short.first().key), routes.map { it.second })
        assertTrue(tabs().first().config[SemanticsProperties.Selected])
    }

    @Test fun extraLongCategoriesStillScrollInsteadOfCompressingEveryLabel() {
        val extra = BoardSubTabs.Tab("fid=4", "很长的已启用子板块标题", 4, 0, null)
        withBoard(hardware + extra) { state, routes ->
            val scrollable = semantics(unmerged = true).any {
                (it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f &&
                    it.boundsInWindow.top == tabs().first().boundsInWindow.top
            }
            assertTrue("A long strip should keep its own scroll viewport", scrollable)
            val last = tabs().single { it.config.getOrNull(SemanticsProperties.CollectionItemInfo)?.columnIndex == 3 }
            assertTrue(last.config[SemanticsActions.OnClick].action!!.invoke())
            drawFrames(48)
            assertEquals(listOf(state.boardOwnerToken to extra.key), routes)
            val selected = tabs().single { it.config[SemanticsProperties.Selected] }
            assertEquals(selected.size.width.toFloat(), selected.boundsInWindow.width, 1f)
        }
    }

    @Test fun supersedingAShortTabClickCannotCommitTheEarlierTicket() = withBoard(short) { state, routes ->
        assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(5)
        assertTrue(tabs()[1].config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(48)
        assertEquals(listOf(state.boardOwnerToken to short[1].key), routes)
        assertTrue(tabs()[1].config[SemanticsProperties.Selected])
    }

    private fun withBoard(
        tabs: List<BoardSubTabs.Tab> = hardware,
        direction: LayoutDirection = LayoutDirection.Ltr,
        check: MiuixComposeTestWindow.(MiuixTopicListState, List<Pair<String, String>>) -> Unit,
    ) {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val routes = mutableListOf<Pair<String, String>>()
            val state = MiuixTopicListState().apply {
                initialLoading = false
                hasNextPage = false
                localEmptyText = "暂无条目"
                boardTabs = tabs
                boardSelectedKey = tabs.first().key
                boardOwnerToken = "hardware-account/session-1"
            }
            val callbacks = MiuixTopicListCallbacks(
                onRefresh = null,
                onLoadNextPage = {},
                onClick = {},
                onBoardTabSelected = { owner, key ->
                    routes += owner to key
                    state.boardSelectedKey = key
                    state.localEmptyText = "已切换:$key"
                },
            )
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme(glassControls = true) {
                        CompositionLocalProvider(LocalLayoutDirection provides direction) {
                            MiuixTopicListPage(controller.get(), state, callbacks)
                        }
                    }
                }
                window.drawFrames(20)
                window.check(state, routes)
            }
        }
    }

    private fun MiuixComposeTestWindow.indicatorLeft() = semantics(unmerged = true).single {
        it.config.getOrNull(SemanticsProperties.TestTag) == "miuix-tab-indicator"
    }.boundsInWindow.left

    private fun MiuixComposeTestWindow.tabs() = semantics(unmerged = true).filter {
        it.config.getOrNull(SemanticsProperties.Role) == Role.Tab
    }.sortedBy { it.boundsInWindow.left }

    private fun MiuixComposeTestWindow.assertHardwareSlots() {
        val bounds = tabs().map { it.boundsInWindow }
        assertEquals(3, bounds.size)
        val widths = bounds.map { it.width }
        assertTrue("Hardware sub-boards should have equal hit areas: $bounds", widths.max() - widths.min() <= 1f)
        assertEquals("The track must use the available width", decor.width - 15f, bounds.last().right, 1f)
        val title = hardware.last().title
        val text = semantics(unmerged = true).single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == title } == true
        }
        val results = mutableListOf<TextLayoutResult>()
        assertTrue(text.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
        val layout = results.single()
        assertTrue("Title should fit without clipping or ellipsis: $title", !layout.hasVisualOverflow && !layout.isLineEllipsized(0))
    }

    @Test fun equalSlotIndicatorFollowsTheSelectedTabInRtl() = withBoard(short, LayoutDirection.Rtl) { state, routes ->
        val start = tabs().last().boundsInWindow
        val end = tabs().first().boundsInWindow
        assertEquals(start.left, indicatorLeft(), 1f)
        touch(start.center.x, end.center.x, start.center.y)
        drawFrames(48)
        assertEquals(end.left, indicatorLeft(), 1f)
        assertEquals(listOf(state.boardOwnerToken to short.last().key), routes)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun narrowHardwareTabsFitTheCompleteTitle() = withBoard { _, _ ->
        assertHardwareSlots()
        assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(48)
        assertHardwareSlots()
    }

    @Test fun hardwareTabsUseEqualSlotsAndKeepTheFullLabelWhenSelected() = withBoard { state, routes ->
        assertHardwareSlots()
        assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(48)
        assertHardwareSlots()
        assertEquals(listOf(state.boardOwnerToken to hardware.last().key), routes)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-mdpi")
    fun compactHardwareTabsFitWithoutShrinkingTheOtherHitAreas() = withBoard { _, _ ->
        assertHardwareSlots()
        assertTrue(tabs().last().config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(48)
        assertHardwareSlots()
    }

    @Test fun clickingASubBoardMovesTheSelectedTrackAcrossRenderedFrames() = withBoard { state, routes ->
        val start = indicatorLeft()
        val before = capture()
        val targetTab = tabs().last()
        val target = targetTab.boundsInWindow.left
        assertTrue("target tab must be to the right of the current tab", target > start)
        assertTrue(targetTab.config[SemanticsActions.OnClick].action!!.invoke())
        drawFrames(5)
        val middle = indicatorLeft()
        assertTrue("indicator must start moving after click: $start -> $middle -> $target", middle > start)
        assertTrue("indicator must remain in flight before finishing: $start -> $middle -> $target", middle < target)
        assertTrue("Do not route before the animation settles", routes.isEmpty())
        // Sample the moving pill above the text, outside both resting positions.
        val x = (middle + targetTab.boundsInWindow.width / 2).toInt()
        val y = targetTab.boundsInWindow.top.toInt() + 5
        val during = capture().getPixel(x, y)
        assertTrue("Motion must change the painted track, not just semantics", before.getPixel(x, y) != during)
        drawFrames(48)
        assertTrue("The painted pill must leave its intermediate position", capture().getPixel(x, y) != during)
        assertEquals("indicator must finish on the selected tab", target, indicatorLeft(), 1f)
        assertEquals(listOf(state.boardOwnerToken to hardware.last().key), routes)
    }
}
