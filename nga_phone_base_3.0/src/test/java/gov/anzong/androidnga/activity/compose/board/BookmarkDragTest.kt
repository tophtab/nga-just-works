package gov.anzong.androidnga.activity.compose.board

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.compose.drawer.LocalMiuixHomeContentTopPadding
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomePagerObservationKey
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeScreen
import gov.anzong.androidnga.activity.compose.drawer.NavigationDrawerFragment
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.core.board.data.BoardEntity
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
// Mounting the full home initializes UserManager. Give this fixture a separate Robolectric
// sandbox so it cannot consume the first account load of a later startup test.
@Config(
    sdk = [35], application = Application::class, qualifiers = "w390dp-h800dp-port-mdpi",
    instrumentedPackages = ["gov.anzong.androidnga.activity.compose.board"],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookmarkDragTest {
    private val vm get() = ForumBoardViewModel
    private val app get() = RuntimeEnvironment.getApplication()
    private fun order() = vm.bookmarkBoardsLiveData.value.map { it.fid }
    private fun members(id: String) = vm.bookmarkGroups.value.visible(vm.bookmarkBoardsLiveData.value, id).map { it.fid }
    private fun diskOrder() = ForumBoardRepository.readBookmarkBoards(app.filesDir).map { it.fid }

    private fun withGrid(count: Int = 6, mode: MiuixPagerGesture = MiuixPagerGesture.Default,
                         check: MiuixComposeTestWindow.(FragmentActivity) -> Unit) {
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        val prefs = ContextUtils.getDefaultSharedPreferences()
        val key = PreferenceKey.KEY_MIUIX_PAGER_GESTURE
        val previous = prefs.getString(key, null)
        val saved = ForumBoardRepository.readBookmarkData(app.filesDir)
        try {
            prefs.edit().putString(key, mode.value).commit()
            ForumBoardRepository.writeBookmarkBoard(app.filesDir, List(count) { i ->
                BoardEntity().apply { fid = i + 1; name = "版$fid"; id = fid.toString() }
            })
            vm.refreshBookmarkBoards()
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { it.check(owner.get()) }
            }
        } finally {
            prefs.edit().putString(key, previous).commit()
            ForumBoardRepository.writeBookmarkBoard(app.filesDir, saved.boards, saved.groups)
            vm.refreshBookmarkBoards()
        }
    }

    private fun MiuixComposeTestWindow.bounds(id: Int) = semantics().single {
        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "版$id" } == true
    }.boundsInWindow
    private fun MiuixComposeTestWindow.center(id: Int) = bounds(id).center

    private fun MiuixComposeTestWindow.page() = semantics().mapNotNull {
        it.config.getOrNull(MiuixHomePagerObservationKey)
    }.single().invoke()

    private fun MiuixComposeTestWindow.pointer(): (Int, Offset) -> Unit {
        val down = SystemClock.uptimeMillis()
        return { action, point ->
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
        }
    }

    private fun MiuixComposeTestWindow.drag(
        from: Int, to: Int, framesPerMove: Int = 1, cancel: Boolean = false, hold: Boolean = true,
        beforeRelease: () -> Unit = {},
    ) {
        dragTo(center(from), center(to), framesPerMove, cancel, hold, beforeRelease)
    }

    private fun MiuixComposeTestWindow.dragTo(
        start: Offset, end: Offset, framesPerMove: Int = 1, cancel: Boolean = false, hold: Boolean = true,
        beforeRelease: () -> Unit = {},
    ) {
        val send = pointer()
        send(MotionEvent.ACTION_DOWN, start)
        drawFrames(if (hold) ViewConfiguration.getLongPressTimeout() / 16 + 5 else 1)
        for (step in 1..10) {
            send(MotionEvent.ACTION_MOVE, start + (end - start) * (step / 10f))
            drawFrames(framesPerMove)
        }
        beforeRelease()
        send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, end)
        drawFrames(20)
    }

    private fun MiuixComposeTestWindow.assertSaved(expected: List<Int>) {
        assertEquals(expected, order())
        // The production commit is asynchronous. Observe the saved file before reloading it.
        for (attempt in 1..100) {
            if (diskOrder() == expected) break
            Thread.sleep(10)
            drawFrames(1)
        }
        assertEquals(expected, diskOrder())
        vm.refreshBookmarkBoards()
        assertEquals(expected, order())
    }

    @Test fun homeDragAndCancelKeepThePageUntilAnOrdinarySwipe() {
        for (mode in MiuixPagerGesture.entries) withGrid(mode = mode) {
            setContent { MiuixHomeScreen(vm, {}, {}, {}, {}, {}) }
            drawFrames(28)
            val initial = order()
            val moved = listOf(3, 1, 2, 4, 5, 6)
            drag(3, 1, cancel = true) {
                assertEquals("$mode must keep the long press until release", moved, order())
                assertEquals(initial, diskOrder())
                assertEquals(0f, page().offsetFraction, 0.001f)
                assertFalse(page().isScrollInProgress)
            }
            assertEquals(initial, order())
            assertEquals(initial, diskOrder())
            drag(3, 1)
            assertSaved(moved)
            assertEquals("bookmark", page().settledId)
            drag(2, 3, hold = false)
            drawFrames(80)
            assertEquals("all", page().settledId)
            assertEquals(moved, order())
        }
    }

    @Test fun consecutiveInputBeforeNextDraw() = withGrid {
        setContent { NgaMiuixTheme { ForumBoardBookmarkContent(false, vm, false) } }
        drawFrames(18)
        drag(1, 3, framesPerMove = 0)
        assertSaved(listOf(2, 3, 1, 4, 5, 6))
    }

    @Test fun longListStaysUnderFinger() = withGrid(count = 45) {
        setContent { MiuixHomeScreen(vm, {}, {}, {}, {}, {}) }
        drawFrames(28)
        val destination = center(12)
        drag(1, 12, framesPerMove = 2) {
            assertEquals(destination.y, center(1).y, 2f)
            assertEquals(destination.x, center(1).x, 2f)
        }
        assertEquals(destination.y, center(1).y, 2f)
        assertSaved((2..12).toList() + 1 + (13..45))
    }

    @Test fun miuixDefaultGroupLeavesEightDpBelowTheBar() = withGrid {
        setContent { NgaMiuixTheme {
            CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides 68.dp) {
                ForumBoardBookmarkContent(false, vm, false)
            }
        } }
        drawFrames(18)
        val density = app.resources.displayMetrics.density
        assertEquals(8f, bounds(1).top / density - 68f, 0.6f)
        val original = vm.bookmarkGroups.value
        val grouped = requireNotNull(original.create("游戏"))
        assertTrue(vm.editGroups(original, grouped))
        drawFrames(22)
        assertTrue(bounds(1).top / density > 90f)
        assertTrue(vm.editGroups(grouped, original))
        drawFrames(22)
        assertEquals(8f, bounds(1).top / density - 68f, 0.6f)
    }

    @Test fun groupedGridWithAccountHintReordersOnlyVisibleBoards() = withGrid {
        val one = vm.bookmarkGroups.value
        val two = requireNotNull(one.create("游戏"))
        val hidden = two.items.last().id
        assertTrue(vm.editGroups(one, two.assign("2_0", hidden).assign("4_0", hidden)))
        setContent { NgaMiuixTheme {
            CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides 68.dp) {
                ForumBoardBookmarkContent(true, vm, false)
            }
        } }
        drawFrames(18)
        drag(1, 6)
        assertSaved(listOf(3, 2, 5, 4, 6, 1))
        assertEquals(hidden, vm.bookmarkGroups.value.groupOf("2_0"))
        assertEquals(hidden, vm.bookmarkGroups.value.groupOf("4_0"))
    }

    private fun MiuixComposeTestWindow.showHome(expressive: Boolean) {
        setContent {
            if (expressive) ExpressiveTheme(darkTheme = false, dynamicColor = false) { ForumBoardView(vm) }
            else ClassicTheme(darkTheme = false) { ForumBoardView(vm) }
        }
        drawFrames(26)
    }

    @Test fun classicAndExpressiveTransferOnlyOnDropAndCanFillAnEmptyGroup() {
        for (expressive in listOf(false, true)) withGrid {
            val one = vm.bookmarkGroups.value
            val two = requireNotNull(one.create("游戏"))
            val game = two.items.last().id
            val three = requireNotNull(two.create("空组")).assign("5_0", game).assign("6_0", game)
            val empty = three.items.last().id
            assertTrue(vm.editGroups(one, three))
            showHome(expressive)
            fun header(text: String) = semantics().single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { line -> line.text == text } == true
            }.boundsInWindow.center
            drag(2, 6, cancel = true)
            assertEquals(three, vm.bookmarkGroups.value)
            assertEquals((1..6).toList(), order())
            drag(2, 6) {
                assertEquals(three, vm.bookmarkGroups.value)
                assertEquals(three, ForumBoardRepository.readBookmarkData(app.filesDir).groups)
            }
            vm.refreshBookmarkBoards()
            assertEquals(listOf(1, 3, 4), members(one.firstId))
            assertEquals(listOf(5, 2, 6), members(game))
            drawFrames(12)
            dragTo(center(2), header("空组"))
            vm.refreshBookmarkBoards()
            assertEquals(listOf(2), members(empty))
            assertEquals(listOf(5, 6), members(game))
            drawFrames(12)
            dragTo(center(2), header(one.items.first().name))
            vm.refreshBookmarkBoards()
            assertEquals(listOf(1, 3, 4, 2), members(one.firstId))
            assertTrue(members(empty).isEmpty())
            assertEquals((1..6).toList(), order().sorted())
        }
    }

    private fun splitAt(first: Int): BookmarkGroups {
        val original = vm.bookmarkGroups.value
        val two = requireNotNull(original.create("末尾分组"))
        val split = order().drop(first - 1).fold(two) { groups, id -> groups.assign("${id}_0", two.items.last().id) }
        assertTrue(vm.editGroups(original, split))
        return split
    }

    @Test fun lastEmptyGroupAcceptsTheBlankAreaUntilItHasABoard() {
        for (expressive in listOf(false, true)) withGrid(count = 3) {
            val groups = splitAt(4)
            val last = groups.items.last()
            showHome(expressive)
            val blank = Offset(center(3).x, decor.height - 96f)
            val heading = semantics().single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == last.name } == true
            }.boundsInWindow
            assertTrue(blank.y > heading.bottom + bounds(3).height)
            dragTo(center(3), blank, cancel = true)
            assertEquals(groups, vm.bookmarkGroups.value)
            dragTo(center(3), blank) {
                assertEquals(groups, vm.bookmarkGroups.value)
                assertEquals(groups, ForumBoardRepository.readBookmarkData(app.filesDir).groups)
            }
            vm.refreshBookmarkBoards()
            assertEquals(listOf(3), members(last.id))
            drawFrames(8)
            dragTo(center(2), blank)
            vm.refreshBookmarkBoards()
            assertEquals(listOf(3), members(last.id))
            assertEquals(listOf(1, 2), members(groups.firstId))
        }
    }

    @Test fun lastEmptyGroupHasDropSpaceAfterEdgeScrolling() {
        for (expressive in listOf(false, true)) withGrid(count = 42) {
            val last = splitAt(43).items.last()
            showHome(expressive)
            val send = pointer()
            val from = center(1)
            val bottom = semantics().single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                .boundsInWindow.bottom
            val edge = Offset(from.x, bottom - 20f)
            send(MotionEvent.ACTION_DOWN, from)
            drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 5)
            send(MotionEvent.ACTION_MOVE, edge)
            drawFrames(150)
            val heading = semantics().single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == last.name } == true
            }.boundsInWindow
            assertTrue("Need blank space below $heading at $edge", !heading.isEmpty && edge.y > heading.bottom + 8f)
            send(MotionEvent.ACTION_UP, edge)
            drawFrames(20)
            vm.refreshBookmarkBoards()
            assertEquals(listOf(1), members(last.id))
            assertEquals((1..42).toList(), order().sorted())
        }
    }

    @Test fun directDropsUseTheCardSlotInBothDirectionsAndAppendInTheUnusedLastCell() {
        for (expressive in listOf(false, true)) withGrid(count = 8) {
            val groups = splitAt(5)
            val last = groups.items.last().id
            showHome(expressive)
            drag(4, 5, framesPerMove = 0)
            vm.refreshBookmarkBoards()
            assertEquals(listOf(4, 5, 6, 7, 8), members(last))
            drawFrames(8)
            drag(7, 2)
            vm.refreshBookmarkBoards()
            assertEquals(listOf(1, 7, 2, 3), members(groups.firstId))
            assertEquals(listOf(4, 5, 6, 8), members(last))
            drawFrames(8)
            val emptyCell = Offset(center(6).x, center(8).y)
            val saved = ForumBoardRepository.readBookmarkData(app.filesDir)
            dragTo(center(1), emptyCell, cancel = true)
            assertEquals(saved.boards.map { it.fid }, order())
            assertEquals(saved.groups, ForumBoardRepository.readBookmarkData(app.filesDir).groups)
            assertEquals(saved.groups, vm.bookmarkGroups.value)
            dragTo(center(1), emptyCell) {
                assertEquals(saved.groups, vm.bookmarkGroups.value)
                assertEquals(saved.boards.map { it.fid }, diskOrder())
            }
            vm.refreshBookmarkBoards()
            assertEquals(listOf(4, 5, 6, 8, 1), members(last))
            assertEquals(listOf(7, 2, 3), members(groups.firstId))
        }
    }

    @Test fun homeShowsTheInsertionEdgeAboveTheHeldCardBeforeSaving() {
        for (expressive in listOf(false, true)) withGrid { host ->
            val groups = splitAt(4)
            val drawer = NavigationDrawerFragment()
            host.supportFragmentManager.beginTransaction().add(drawer, "home").commitNow()
            var accent = 0
            val home: @Composable () -> Unit = {
                accent = (if (expressive) MaterialTheme.colorScheme.primary else LocalClassicColors.current.accent).toArgb()
                drawer.NavigationDrawerView()
            }
            setContent {
                if (expressive) ExpressiveTheme(darkTheme = false, dynamicColor = false, content = home)
                else ClassicTheme(darkTheme = false, content = home)
            }
            drawFrames(28)
            val target = center(5)
            val boundary = ((center(4).x + target.x) / 2).toInt()
            drag(1, 5) {
                assertEquals(target.x, center(1).x, 2f)
                assertEquals(target.y, center(1).y, 2f)
                assertEquals(groups, vm.bookmarkGroups.value)
                val frame = capture()
                try {
                    val visible = (boundary - 5..boundary + 5).any { x ->
                        (-10..10).all { frame.getPixel(x, target.y.toInt() + it) == accent }
                    }
                    assertTrue("The lifted card must not obscure the insertion marker", visible)
                } finally { frame.recycle() }
            }
            vm.refreshBookmarkBoards()
            assertEquals(listOf(4, 1, 5, 6), members(groups.items.last().id))
        }
    }

    @Test fun releasingOnACardAfterCrossingTheHeadingUsesTheReleasePosition() {
        for (expressive in listOf(false, true)) withGrid {
            val groups = splitAt(4)
            showHome(expressive)
            val send = pointer()
            val target = bounds(5)
            send(MotionEvent.ACTION_DOWN, center(1))
            drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 5)
            send(MotionEvent.ACTION_MOVE, center(3)) // live preview in the source group
            drawFrames(2)
            assertEquals(listOf(2, 3, 1), members(groups.firstId))
            send(MotionEvent.ACTION_MOVE, Offset(target.center.x, target.top - 12f))
            drawFrames(1)
            assertEquals((1..6).toList(), diskOrder())
            send(MotionEvent.ACTION_UP, Offset(target.center.x, target.top + 12f))
            drawFrames(20)
            vm.refreshBookmarkBoards()
            assertEquals(listOf(4, 1, 5, 6), members(groups.items.last().id))
            assertEquals(listOf(2, 3), members(groups.firstId))
        }
    }

    @Test fun trailingEdgeOfAFullRowAppendsAfterTheLastBoard() {
        for (expressive in listOf(false, true)) withGrid {
            val groups = splitAt(4)
            showHome(expressive)
            val last = bounds(6)
            dragTo(center(1), Offset(last.right - 4f, last.center.y))
            vm.refreshBookmarkBoards()
            assertEquals(listOf(4, 5, 6, 1), members(groups.items.last().id))
            assertEquals(listOf(2, 3), members(groups.firstId))
        }
    }

    @Test fun crossGroupDragKeepsScrollingWhileHeldNearTheEdge() {
        for (expressive in listOf(false, true)) withGrid(count = 42) {
            val two = splitAt(40)
            showHome(expressive)
            val send = pointer()
            val from = center(1)
            val edge = Offset(from.x, decor.height - 18f)
            send(MotionEvent.ACTION_DOWN, from)
            drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 5)
            send(MotionEvent.ACTION_MOVE, edge)
            drawFrames(120)
            val to = center(41)
            send(MotionEvent.ACTION_MOVE, to)
            drawFrames(2)
            assertEquals(to.x, center(1).x, 2f)
            assertEquals(to.y, center(1).y, 2f)
            send(MotionEvent.ACTION_UP, to)
            drawFrames(20)
            vm.refreshBookmarkBoards()
            assertEquals(listOf(40, 1, 41, 42), members(two.items.last().id))
            assertEquals((1..42).toList(), order().sorted())
        }
    }

    @Test fun newClassicSectionBelowTheFoldComesIntoView() = withGrid(count = 48) {
        setContent { ClassicTheme(darkTheme = false) { ForumBoardView(vm) } }
        drawFrames(30)
        fun visible(name: String) = semantics().any { node ->
            !node.boundsInWindow.isEmpty && node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
        }
        assertTrue(visible("版1"))
        assertFalse(visible("版48"))
        val one = vm.bookmarkGroups.value
        assertTrue(vm.editGroups(one, requireNotNull(one.create("新分组"))))
        drawFrames(80)
        assertTrue("The newly created section should be visible even in a long list", visible("新分组"))
    }

    @Test fun classicSectionsReorderInsideTheirOwnSlots() {
        for (expressive in listOf(false, true)) withGrid {
            val one = vm.bookmarkGroups.value
            val two = requireNotNull(one.create("常用"))
            val id = two.items.last().id
            assertTrue(vm.editGroups(one, two.assign("2_0", id).assign("4_0", id)))
            showHome(expressive)
            assertTrue(center(2).y > center(6).y)
            drag(2, 4, cancel = true)
            assertEquals((1..6).toList(), order())
            drag(4, 2)
            assertSaved(listOf(1, 4, 3, 2, 5, 6))
            assertEquals(id, vm.bookmarkGroups.value.groupOf("4_0"))
        }
    }

    @Test fun miuixLiftsReflowsAndSettlesInsteadOfJumping() = withGrid {
        setContent { NgaMiuixTheme { ForumBoardBookmarkContent(false, vm, false) } }
        drawFrames(24)
        val origin = center(1)
        val peer = center(2)
        val end = origin + (peer - origin) * 0.78f
        val normal = bounds(1).width
        val send = pointer()
        send(MotionEvent.ACTION_DOWN, origin)
        drawFrames(ViewConfiguration.getLongPressTimeout() / 16 + 12)
        assertTrue("held tile should lift", bounds(1).width > normal + 1f)
        send(MotionEvent.ACTION_MOVE, end)
        drawFrames(4)
        assertEquals(end.x, center(1).x, 2f)
        assertTrue("neighbor should still be moving", center(2).x in (origin.x + 1f)..(peer.x - 1f))
        send(MotionEvent.ACTION_UP, end)
        drawFrames(4)
        assertTrue("release should settle", center(1).x in (end.x + 0.1f)..(peer.x - 0.1f))
        drawFrames(36)
        assertEquals(peer.x, center(1).x, 1f)
        assertEquals(normal, bounds(1).width, 0.2f)
        assertSaved(listOf(2, 1, 3, 4, 5, 6))
    }

    @Test fun classicAndExpressiveRetainHorizontalReordering() {
        for (expressive in listOf(false, true)) withGrid {
            showHome(expressive)
            drag(3, 1, framesPerMove = 0)
            assertSaved(listOf(3, 1, 2, 4, 5, 6))
        }
    }

    @Test fun longPressDragStartPerformsLongPressHaptic() = withGrid {
        val haptics = mutableListOf<HapticFeedbackType>()
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        setContent {
            NgaMiuixTheme {
                CompositionLocalProvider(LocalHapticFeedback provides recorder) {
                    ForumBoardBookmarkContent(false, vm, false)
                }
            }
        }
        drawFrames(18)
        drag(1, 2, hold = false)
        assertTrue(haptics.isEmpty())
        drag(1, 2, hold = true)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
    }
}
