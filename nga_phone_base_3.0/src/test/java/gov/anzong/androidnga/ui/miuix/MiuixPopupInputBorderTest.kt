package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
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
import sp.phone.ui.fragment.dialog.BoardSettingsField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixPopupInputBorderTest {
    @Test fun focusedBoardSettingsPopupFieldUsesPrimaryBorder() {
        val accent = mutableIntStateOf(Color.Unspecified.toArgb())
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
            MiuixComposeTestWindow(owner.get()).use { window ->
                window.addOverlay {
                    NgaMiuixTheme {
                        val primary = MiuixTheme.colorScheme.primary.toArgb()
                        SideEffect { accent.intValue = primary }
                        MiuixPage(title = "输入") { page ->
                            Column(Modifier.fillMaxWidth().padding(page.padding)) {
                                BoardSettingsField(
                                    "123", {}, "版面 ID", "focused_board_settings_field",
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Done,
                                    keyboardActions = KeyboardActions(),
                                )
                            }
                        }
                    }
                }
                window.drawDialogs()
                val rootAndField = dialogNodes().single { (_, node) ->
                    node.config.getOrNull(SemanticsProperties.TestTag) == "focused_board_settings_field"
                }
                val root = rootAndField.first
                val input = rootAndField.second
                val center = input.boundsInRoot.center
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, center.x, center.y, 0)
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    try { root.dispatchTouchEvent(event) } finally { event.recycle() }
                    window.drawFrames(1)
                }
                window.drawDialogs(18)
                val compose = root as ViewRootForTest
                fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
                assertTrue("field must be focused before checking its outline",
                    flatten(compose.semanticsOwner.unmergedRootSemanticsNode).any {
                        it.config.getOrNull(SemanticsProperties.Focused) == true
                    })
                val bitmap = window.capture()
                try {
                    val bounds = input.boundsInWindow
                    val leftMiddle = bounds.left.toInt() + 1
                    val middle = bounds.center.y.toInt()
                    assertEquals("focused popup input should follow the Miuix primary accent",
                        accent.intValue, bitmap.getPixel(leftMiddle, middle))
                } finally { bitmap.recycle() }
            }
        }
    }
}
