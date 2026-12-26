package gov.anzong.androidnga.update

import android.app.Application
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeTopBar
import com.justwen.androidnga.ui.compose.miuix.MiuixFloatingDialog
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixMenuBackdrop
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GithubUpdateGlassHostTest {
    @Test fun floatingUpdateTracksTheSameWindowPageEvenWhenRestoredFirst() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val page = mutableStateOf(false)
            var source: Any? = null
            var sampled: Any? = null
            fun draw() {
                // Dispatch the page and dialog snapshots, which have independent recomposers.
                repeat(3) {
                    Snapshot.sendApplyNotifications()
                    shadowOf(activity.mainLooper).idleFor(Duration.ofMillis(300))
                }
            }
            activity.setContentView(ComposeView(activity).apply {
                setContent {
                    NgaMiuixTheme(glassControls = true) {
                        if (page.value) {
                            val chrome = rememberMiuixChromeSurface()
                            Box(Modifier.fillMaxSize().then(chrome.contentModifier).background(Color.Red))
                            MiuixChromeTopBar(chrome) {
                                val scene = miuixMenuBackdrop
                                SideEffect { source = scene }
                            }
                        }
                    }
                }
            })
            val overlay = ComposeView(activity).apply {
                setContent {
                    NgaMiuixTheme(glassControls = true) {
                        MiuixFloatingDialog(show = true, onDismissRequest = {}, onDismissFinished = {}) {
                            val scene = miuixMenuBackdrop
                            SideEffect { sampled = scene }
                            Box(Modifier.size(72.dp))
                        }
                    }
                }
            }
            (activity.window.decorView as ViewGroup).addView(overlay, -1, -1)
            draw()
            assertNull(sampled)
            page.value = true
            draw()
            assertNotNull(source)
            assertSame(source, sampled)
            page.value = false
            draw()
            assertNull("A disposed page must not be retained by the update dialog", sampled)
        }
    }
}
