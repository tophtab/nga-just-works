package gov.anzong.androidnga.update

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeTopBar
import com.justwen.androidnga.ui.compose.miuix.MiuixFloatingDialog
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.miuixMenuBackdrop
import com.justwen.androidnga.ui.compose.miuix.rememberMiuixChromeSurface
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GithubUpdateGlassHostTest {
    @Test fun floatingUpdateTracksTheSameWindowPageEvenWhenRestoredFirst() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val page = mutableStateOf(false)
            var source: Any? = null
            var sampled: Any? = null
            var overlayComposed = false
            MiuixComposeTestWindow(controller.get()).use { window ->
                window.setContent {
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
                window.addOverlay {
                    NgaMiuixTheme(glassControls = true) {
                        MiuixFloatingDialog(show = true, onDismissRequest = {}, onDismissFinished = {}) {
                            val scene = miuixMenuBackdrop
                            SideEffect {
                                overlayComposed = true
                                sampled = scene
                            }
                            Box(Modifier.size(72.dp))
                        }
                    }
                }
                window.drawFrames(24)
                assertTrue(overlayComposed)
                assertNull(sampled)
                page.value = true
                window.drawFrames(16)
                assertNotNull(source)
                assertSame(source, sampled)
                page.value = false
                window.drawFrames(16)
                assertNull("A disposed page must not be retained by the update dialog", sampled)
            }
        }
    }
}
