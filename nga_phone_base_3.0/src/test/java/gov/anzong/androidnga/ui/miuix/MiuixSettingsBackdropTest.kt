package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.graphics.Color as Pixel
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.MiuixTopBarBlur
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32, 35], application = Application::class, qualifiers = "w390dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixSettingsBackdropTest {
    @Test fun settingsHeaderMixesContentAcrossAnEdgeAndReactsToScrolling() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            MiuixComposeTestWindow(controller.get()).use { window ->
                val flipped = mutableStateOf(false)
                window.setContent {
                    NgaMiuixTheme {
                        MiuixPage(title = "设置", enlargeTitle = true, topBarBlur = MiuixTopBarBlur.Settings) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawRect(if (flipped.value) Color.Blue else Color.Red)
                                drawRect(if (flipped.value) Color.Red else Color.Blue,
                                    Offset(size.width / 2, 0f), Size(size.width / 2, size.height))
                            }
                        }
                    }
                }
                fun sample(): List<Int> {
                    window.drawFrames(18)
                    val image = window.capture()
                    val density = controller.get().resources.displayMetrics.density
                    return try {
                        listOf(-72, -3, 3, 72).map { dx ->
                            image.getPixel(image.width / 2 + (dx * density).toInt(), (35 * density).toInt())
                        }
                    } finally { image.recycle() }
                }
                val pixels = sample()
                flipped.value = true
                val after = sample()
                if (Build.VERSION.SDK_INT < 33) {
                    assertEquals(pixels, after)
                    assertEquals(1, pixels.distinct().size)
                } else {
                    val (left, nearLeft, nearRight, right) = pixels
                    val change = abs(Pixel.red(left) - Pixel.red(after.first()))
                    assertTrue("header too opaque: $change ${pixels.map { it.toUInt().toString(16) }}", change > 80)
                    assertTrue("a tint alone leaves a hard edge", Pixel.blue(nearLeft) > Pixel.blue(left) + 8 &&
                        Pixel.red(nearRight) > Pixel.red(right) + 8)
                }
            }
        }
    }
}
