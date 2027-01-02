package sp.phone.ui.fragment.dialog

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.window.DialogWindowProvider
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.ui.miuix.MiuixComposeTestWindow
import gov.anzong.androidnga.ui.miuix.dialogNodes
import gov.anzong.androidnga.ui.miuix.drawDialogs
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
import sp.phone.ai.summary.SummaryController

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AiLoadingRingTest {
    @Test fun summaryHasAMovingBlueArcOnlyWhileLoading() {
        ContextUtils.setApplication(RuntimeEnvironment.getApplication())
        for (dark in listOf(false, true)) {
            Robolectric.buildActivity(FragmentActivity::class.java).setup().use { owner ->
                MiuixComposeTestWindow(owner.get()).use { host ->
                    val state = MiuixAiSummarySurfaceState()
                    state.update(SummaryController.State(SummaryController.Status.LOADING, "", "", ""))
                    host.setContent {
                        NgaMiuixTheme(glassControls = dark, previewDark = dark) {
                            MiuixAiSummarySheet("AI 总结", state, {}, {}, {}, {})
                        }
                    }
                    fun indicators() = dialogNodes().filter { (_, node) ->
                        node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) == ProgressBarRangeInfo.Indeterminate
                    }
                    host.drawDialogs()
                    assertEquals("Expose one indeterminate ring", 1, indicators().size)
                    val (root, indicator) = indicators().single()
                    val window = generateSequence(root) { it.parent as? View }
                        .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window ?: owner.get().window
                    val area = indicator.boundsInWindow
                    fun bluePixels(): Set<Pair<Int, Int>> {
                        val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
                        return try {
                            var status = -1
                            PixelCopy.request(window, bitmap, { status = it }, Handler(Looper.getMainLooper()))
                            shadowOf(Looper.getMainLooper()).idle()
                            assertEquals(PixelCopy.SUCCESS, status)
                            buildSet {
                                for (y in area.top.toInt() until area.bottom.toInt()) {
                                    for (x in area.left.toInt() until area.right.toInt()) {
                                        val c = bitmap.getPixel(x, y)
                                        if (Color.blue(c) - Color.red(c) > 100 && Color.blue(c) > Color.green(c)) add(x to y)
                                    }
                                }
                            }
                        } finally { bitmap.recycle() }
                    }
                    val first = bluePixels()
                    host.drawDialogs(12)
                    val second = bluePixels()
                    assertTrue("dark=$dark, blue samples: ${first.size} / ${second.size}", first.size > 5 && second.size > 5)
                    assertTrue("Arc must advance", (first - second).size + (second - first).size > 5)
                    state.update(SummaryController.State(SummaryController.Status.SUCCESS, "总结", "", ""))
                    host.drawDialogs(6)
                    assertTrue(indicators().isEmpty())
                }
            }
        }
    }
}
