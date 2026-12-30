package gov.anzong.androidnga.activity.compose.board

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.activity.compose.drawer.LocalMiuixHomeContentTopPadding
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomePagerObservationKey
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeScreen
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
    private fun diskOrder() = ForumBoardRepository.readBookmarkBoards(app.filesDir).map { it.fid }

    private fun withGrid(count: Int = 6, mode: MiuixPagerGesture = MiuixPagerGesture.Default,
                         check: MiuixComposeTestWindow.() -> Unit) {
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
                MiuixComposeTestWindow(owner.get()).use { it.check() }
            }
        } finally {
            prefs.edit().putString(key, previous).commit()
            ForumBoardRepository.writeBookmarkBoard(app.filesDir, saved.boards, saved.groups)
            vm.refreshBookmarkBoards()
        }
    }

    private fun MiuixComposeTestWindow.center(id: Int) = semantics().single {
        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "版$id" } == true
    }.boundsInWindow.center

    private fun MiuixComposeTestWindow.page() = semantics().mapNotNull {
        it.config.getOrNull(MiuixHomePagerObservationKey)
    }.single().invoke()

    private fun MiuixComposeTestWindow.drag(
        from: Int, to: Int, framesPerMove: Int = 1, cancel: Boolean = false, hold: Boolean = true,
        beforeRelease: () -> Unit = {},
    ) {
        val start = center(from)
        val end = center(to)
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, point: Offset) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { decor.dispatchTouchEvent(event) } finally { event.recycle() }
        }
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
            setContent { MiuixHomeScreen("收藏板块", emptyList(), vm, emptyList(), {}, {}) }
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
        setContent { MiuixHomeScreen("收藏板块", emptyList(), vm, emptyList(), {}, {}) }
        drawFrames(28)
        val destination = center(12)
        drag(1, 12, framesPerMove = 2) {
            assertEquals(destination.y, center(1).y, 2f)
            assertEquals(destination.x, center(1).x, 2f)
        }
        assertEquals(destination.y, center(1).y, 2f)
        assertSaved((2..12).toList() + 1 + (13..45))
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

    @Test fun classicAndExpressiveRetainHorizontalReordering() {
        for (expressive in listOf(false, true)) withGrid {
            setContent {
                if (expressive) ExpressiveTheme(darkTheme = false, dynamicColor = false) { ForumBoardView(vm) }
                else ClassicTheme(darkTheme = false) { ForumBoardView(vm) }
            }
            drawFrames(26)
            drag(3, 1, framesPerMove = 0)
            assertSaved(listOf(3, 1, 2, 4, 5, 6))
        }
    }
}
