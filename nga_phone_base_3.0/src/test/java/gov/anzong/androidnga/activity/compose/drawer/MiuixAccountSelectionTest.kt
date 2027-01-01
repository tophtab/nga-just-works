package gov.anzong.androidnga.activity.compose.drawer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.base.router.ServiceRegistry
import com.justwen.androidnga.base.service.api.IThemeManagerService
import com.justwent.androidnga.bu.UserManager
import com.justwent.androidnga.bu.user.UserManagerFragment
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.db.AppDatabase
import gov.anzong.androidnga.service.ThemeManagerService
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.theme.ThemeManager

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class,
    instrumentedPackages = ["com.justwent.androidnga.bu.user"], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixAccountSelectionTest {
    @Test fun realAccountPageMovesTheOnlyMiuixCheckOnTap() {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        ServiceRegistry.register<IThemeManagerService>(ThemeManagerService())
        val prefs = PreferenceUtils.getDefaultPreferences()
        ThemeManager.getInstance().applyWelcomePreferences("miuix", prefs.edit())
        listOf("风吹麦浪", "夜航灯塔", "晨星").forEachIndexed { i, nick ->
            UserManager.addUserAndSelect((i + 1).toString(), "offline", nick)
        }
        val intent = Intent(app, TemplateComposeActivity::class.java)
            .putExtra("fragment", UserManagerFragment::class.java.name)
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { host ->
            MiuixComposeTestWindow(host.get()).use { clock ->
                WindowRecomposerPolicy.withFactory({ clock.recomposer }) {
                    Robolectric.buildActivity(TemplateComposeActivity::class.java, intent).setup().use { owner ->
                        val activity = owner.get()
                        assertTrue(activity.isMiuixStyle)
                        clock.drawDialogs(32)
                        val rows = assertSelection(activity, 2)
                        val position = rows.first().center
                        val down = SystemClock.uptimeMillis()
                        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, position.x, position.y, 0)
                            event.source = InputDevice.SOURCE_TOUCHSCREEN
                            try { activity.window.decorView.dispatchTouchEvent(event) } finally { event.recycle() }
                            clock.drawDialogs(2)
                        }
                        clock.drawDialogs(32)
                        assertEquals(0, UserManager.getActiveIndex())
                        assertEquals(0, prefs.getInt(PreferenceKey.USER_ACTIVE_INDEX, -1))
                        assertEquals(rows, assertSelection(activity, 0))
                    }
                }
            }
        }
    }

    private fun assertSelection(activity: TemplateComposeActivity, active: Int): List<Rect> {
        val rows = dialogNodes().map { it.second }.filter {
            it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton
        }.sortedBy { it.boundsInWindow.top }
        val view = activity.window.decorView
        val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            var status = -1
            PixelCopy.request(activity.window, frame, { status = it }, Handler(activity.mainLooper))
            shadowOf(activity.mainLooper).idle()
            assertEquals(PixelCopy.SUCCESS, status)
            assertEquals(3, rows.size)
            assertEquals(listOf(active), rows.indices.filter { rows[it].config[SemanticsProperties.Selected] })
            for ((index, row) in rows.withIndex()) {
                assertCheck(frame, row.boundsInWindow, index == active)
            }
        } finally { frame.recycle() }
        return rows.map { it.boundsInWindow }
    }

    private fun assertCheck(frame: Bitmap, row: Rect, selected: Boolean) {
        val left = (row.right - row.height * .8f).toInt()
        val background = frame.getPixel(left, row.center.y.toInt())
        val ink = (left until row.right.toInt()).mapNotNull { x ->
            val bottom = (row.center.y.toInt() - 28..row.center.y.toInt() + 28).lastOrNull { y ->
                val c = frame.getPixel(x, y)
                abs(Color.red(c) - Color.red(background)) + abs(Color.green(c) - Color.green(background)) +
                    abs(Color.blue(c) - Color.blue(background)) > 75
            }
            bottom
        }
        assertEquals("Unselected rows must not draw an empty ring", selected, ink.isNotEmpty())
        if (selected) {
            // A check has a short descending stroke followed by a longer rising one.
            assertTrue(ink.size > 12 && ink.max() > ink.first() + 5 && ink.first() > ink.last() + 5)
        }
    }
}
