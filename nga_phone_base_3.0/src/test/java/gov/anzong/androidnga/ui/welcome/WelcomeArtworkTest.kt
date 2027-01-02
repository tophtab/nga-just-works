package gov.anzong.androidnga.ui.welcome

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.settings.DarkModeOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w1280dp-h800dp-land-mdpi",
    // Keep this tablet's process-wide theme owner out of the cold-launch sandbox.
    instrumentedPackages = ["gov.anzong.androidnga.ui.welcome.artwork"])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WelcomeArtworkTest : WelcomeTestHost() {
    @Test fun glassPreviewFitsTheArtworkInWideAndNarrowWindows() = withFrames {
        val flow = WelcomeFlow(app)
        val width = mutableStateOf(1280.dp)
        window.setContent { Box { Box(Modifier.width(width.value)) { WelcomeScreen(flow) } } }
        draw()
        click("welcome_primary")
        click("welcome_miuix")
        val description = app.getString(R.string.welcome_glass_example)
        fun artwork() = tags().single {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true
        }
        for (pane in listOf(1280, 360)) for (night in listOf(false, true)) {
            width.value = pane.dp
            flow.draft.mode = if (night) DarkModeOption.DARK else DarkModeOption.LIGHT
            draw()
            val scroller = generateSequence(artwork()) { it.parent }.first { it.config.contains(SemanticsActions.ScrollBy) }
            assertTrue(scroller.config[SemanticsActions.ScrollBy].action!!.invoke(0f, 2000f))
            window.drawFrames(48)
            val node = artwork()
            val size = node.size
            assertTrue("Actual image size at $pane: $size", size.width > 0 && (size.width > 400) == (pane > 400))
            val image = if (night) R.drawable.welcome_night_glass else R.drawable.welcome_day_glass
            val source = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(app.resources, image, source)
            assertEquals("No vertical or horizontal crop at $pane, night=$night, $size",
                size.width * source.outHeight.toFloat() / source.outWidth, size.height.toFloat(), 1f)
            assertEquals("Fully visible above the footer", size.height.toFloat(), node.boundsInWindow.height, 1f)
        }
    }
}
