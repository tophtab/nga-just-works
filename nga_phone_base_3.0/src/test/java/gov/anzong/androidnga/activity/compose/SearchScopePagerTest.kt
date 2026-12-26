package gov.anzong.androidnga.activity.compose

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.runtime.snapshots.Snapshot
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.SavedStateHandle
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_BOARD
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_TOPIC
import gov.anzong.androidnga.activity.compose.SearchViewModel.Companion.SEARCH_MODE_USER
import gov.anzong.androidnga.base.util.ContextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
class SearchScopePagerTest {
    @Test fun swipeBothWaysPreservesDraftAndIsolatesHistoryAcrossRecreation() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val saved = SavedStateHandle()
        val modes = listOf(SEARCH_MODE_TOPIC, SEARCH_MODE_BOARD, SEARCH_MODE_USER)
        val history = SearchModel()
        modes.forEach { history.putHistory(it, "item-$it") }
        val model = SearchViewModel(saved).apply { edit("draft"); includeContent(true) }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val host = controller.get()
            host.setContent { MiuixSearchPage(model, {}, { error("Swiping must not submit a query") }) }
            fun settle() {
                Snapshot.sendApplyNotifications()
                shadowOf(host.mainLooper).idleFor(Duration.ofMillis(900))
            }
            settle()
            for ((left, index) in listOf(true to 1, true to 2, true to 2, false to 1, false to 0, false to 0)) {
                swipe(host.window.decorView, left)
                settle()
                val mode = modes[index]
                assertEquals(mode, model.state.value.mode)
                val restored = SearchViewModel(saved)
                assertEquals(mode, restored.state.value.mode)
                assertEquals("draft", restored.state.value.text)
                assertTrue(restored.state.value.withContent)
                assertEquals(listOf("item-$mode"), restored.historyFor(mode).value)
            }
            model.clearHistory(SEARCH_MODE_BOARD)
            assertTrue(model.historyFor(SEARCH_MODE_BOARD).value.isEmpty())
            assertEquals(listOf("item-$SEARCH_MODE_TOPIC"), model.historyFor(SEARCH_MODE_TOPIC).value)
        }
    }

    private fun swipe(view: View, left: Boolean) {
        val down = SystemClock.uptimeMillis()
        for (step in 0..15) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                15 -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val x = .85f - .70f * step / 15f
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                view.width * (if (left) x else 1f - x), view.height * .65f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
            Snapshot.sendApplyNotifications()
            shadowOf(view.handler.looper).idleFor(Duration.ofMillis(16))
        }
    }
}
