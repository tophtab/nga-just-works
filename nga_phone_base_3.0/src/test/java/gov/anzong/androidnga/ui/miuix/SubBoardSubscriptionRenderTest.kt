package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.mvp.model.entity.SubBoard
import sp.phone.task.SubBoardSubscriptionState
import sp.phone.ui.fragment.SubBoardListContent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SubBoardSubscriptionRenderTest {
    @Test fun visibleSwitchFollowsPendingSuccessRollbackAndSecondTapWithoutReopening() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        val board = SubBoard().apply { name = "分区"; type = 0; fid = 321; isChecked = false }
        val boards = listOf(board)
        val owner = SubBoardSubscriptionState()
        val revision = mutableIntStateOf(0)
        var pending: SubBoardSubscriptionState.Change? = null
        var submissions = 0
        val toggle: (SubBoard) -> Unit = {
            pending = requireNotNull(owner.begin(it))
            submissions++
            revision.intValue++
        }
        val checked = owner::checkedFor
        val enabled: (SubBoard) -> Boolean = { !owner.isPending(it) }
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { activity ->
            MiuixComposeTestWindow(activity.get()).use { window ->
                window.setContent {
                    NgaMiuixTheme {
                        SubBoardListContent(boards, revision.intValue, true, true, null, 0,
                            itemKey = { 1L }, isChecked = checked, isEnabled = enabled,
                            onBoardClick = { error("Switch must not navigate") }, onToggleSubscription = toggle,
                            onDragStart = { false }, onDragMove = { _, _ -> false }, onDragEnd = {}, onDragCancel = {})
                    }
                }
                window.drawFrames(20)
                fun control() = window.semantics(unmerged = true).single {
                    it.config.getOrNull(SemanticsProperties.ToggleableState) != null
                }
                fun assertSwitch(on: Boolean, busy: Boolean) {
                    window.drawFrames(40)
                    val node = control()
                    assertEquals("revision=${revision.intValue}", if (on) ToggleableState.On else ToggleableState.Off,
                        node.config[SemanticsProperties.ToggleableState])
                    assertEquals(busy, node.config.getOrNull(SemanticsProperties.Disabled) != null)
                }
                fun paint(): Int {
                    val b = control().boundsInWindow
                    val frame = window.capture()
                    val color = frame.getPixel(b.center.x.toInt(), b.center.y.toInt())
                    frame.recycle()
                    return color
                }
                fun tap() {
                    val point = control().boundsInWindow.center
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        try { window.decor.dispatchTouchEvent(event) } finally { event.recycle() }
                        window.drawFrames(2)
                    }
                }
                fun finish(success: Boolean) {
                    assertTrue(owner.complete(board, pending, success))
                    revision.intValue++
                }
                assertSwitch(false, false)
                val off = paint()
                tap()
                assertTrue(owner.checkedFor(board))
                assertSwitch(true, true)
                finish(true)
                assertSwitch(true, false)
                assertNotEquals(off, paint())
                tap()
                assertSwitch(false, true)
                finish(false)
                assertSwitch(true, false)
                tap()
                finish(true)
                assertSwitch(false, false)
                assertEquals(off, paint())
                assertEquals(3, submissions)
            }
        }
    }
}
