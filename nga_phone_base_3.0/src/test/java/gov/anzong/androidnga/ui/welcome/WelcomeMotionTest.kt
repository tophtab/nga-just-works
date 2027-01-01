package gov.anzong.androidnga.ui.welcome

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import gov.anzong.androidnga.R
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.miuix.drawDialogs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
// Launching the real drawer initializes process-wide account and theme owners.
// Use a distinct Robolectric sandbox, like the board rendering tests.
@Config(sdk = [35], application = Application::class,
    instrumentedPackages = ["gov.anzong.androidnga.ui.welcome"], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WelcomeMotionTest : WelcomeTestHost() {
    private fun offsets(): Map<Int, Float> = tags().mapNotNull { node ->
        val page = node.config.getOrNull(SemanticsProperties.TestTag)
            ?.removePrefix("welcome_page_")?.toIntOrNull() ?: return@mapNotNull null
        page to node.positionInRoot.x
    }.toMap()

    private fun verifyMove(from: Int, to: Int, style: String, action: () -> Unit) {
        val origin = offsets().getValue(from)
        val width = window.decor.width.toFloat()
        action()
        val frames = List(46) { window.drawDialogs(1); offsets() }
        val moving = frames.filter { it.keys == setOf(from, to) }
        assertTrue("$style $from→$to changed without motion: ${frames.take(6)}", moving.size >= 3)
        val top = maxOf(from, to)
        val under = minOf(from, to)
        val points = moving.map { (it.getValue(top) - origin) / width }
        assertTrue("$style $points", points.any { it > .03f })
        assertTrue("$style $from→$to $moving width=$width origin=$origin",
            if (to > from) points.first() > points.last() else points.first() < points.last())
        when (style) {
            "miuix" -> {
                val middle = moving.first { (it.getValue(top) - origin) / width in 0.3f..0.7f }
                assertEquals((middle.getValue(top) - origin - width) / 4, middle.getValue(under) - origin, 2f)
            }
            "classic" -> assertTrue(moving.any { it.getValue(under) - origin < -.4f * width })
            "expressive" -> assertTrue("Short spring expected: $points", points.max() < .5f)
        }
        assertEquals(mapOf(to to origin), frames.last())
    }

    @Test fun unselectedMovesWithMiuixEvenOnUpgradeWithoutPreference() = withFrames {
        prefs.edit().putInt(PreferenceKey.PREVIOUS_VERSION_CODE, 70014000).apply()
        launch().use { owner ->
            verifyMove(0, 1, "miuix") { tap("welcome_primary") }
            verifyMove(1, 0, "miuix") { owner.get().onBackPressedDispatcher.onBackPressed() }
            assertFalse(prefs.contains(PreferenceKey.KEY_UI_STYLE))
        }
    }

    @Test fun classic() = navigate("classic")
    @Test fun miuix() = navigate("miuix")
    @Test fun expressive() = navigate("expressive")

    private fun navigate(style: String) = withFrames {
        launch().use { owner ->
            verifyMove(0, 1, "miuix") { tap("welcome_primary") }
            click("welcome_$style")
            verifyMove(1, 2, style) { tap("welcome_primary") }
            verifyMove(2, 3, style) { tap("welcome_primary") }
            verifyMove(3, 2, style) { tap(owner.get().getString(R.string.welcome_back)) }
            verifyMove(2, 1, style) { owner.get().onBackPressedDispatcher.onBackPressed() }
            verifyMove(1, 0, style) { tap(owner.get().getString(R.string.welcome_back)) }
            assertFalse(prefs.contains(PreferenceKey.KEY_UI_STYLE))
        }
    }

    @Test fun immediateBackDoesNotLeaveTwoPagesOrAdvanceTheDraft() = withFrames {
        launch().use { owner ->
            tap("welcome_primary")
            window.drawDialogs(6)
            assertEquals(setOf(0, 1), offsets().keys)
            assertTrue(tags().none { it.config.getOrNull(SemanticsProperties.TestTag) == "welcome_primary" })
            owner.get().onBackPressedDispatcher.onBackPressed()
            window.drawDialogs(55)
            assertEquals(setOf(0), offsets().keys)
            assertFalse(owner.get().isFinishing)
            click("welcome_primary")
            assertEquals(setOf(1), offsets().keys)
            click("welcome_classic")
            verifyMove(1, 2, "classic") { tap("welcome_primary") }
            verifyMove(2, 1, "classic") { tap(owner.get().getString(R.string.welcome_back)) }
            click("welcome_expressive")
            verifyMove(1, 2, "expressive") { tap("welcome_primary") }
        }
    }

    @Test fun disabledAnimationsKeepBackAndDraftSelectionUsable() = withFrames(motionScale = 0f) {
        launch().use { owner ->
            tap("welcome_primary")
            window.drawDialogs(5)
            assertEquals(setOf(1), offsets().keys)
            click("welcome_expressive")
            tap("welcome_primary")
            window.drawDialogs(5)
            assertEquals(setOf(2), offsets().keys)
            owner.get().onBackPressedDispatcher.onBackPressed()
            window.drawDialogs(5)
            assertEquals(setOf(1), offsets().keys)
            assertTrue(tags().single { it.config.getOrNull(SemanticsProperties.TestTag) == "welcome_expressive" }
                .config[SemanticsProperties.Selected])
        }
    }

    @Test fun consecutiveReturnsKeepTheLeavingPageAboveTheDimmedLayer() = withFrames {
        var step by mutableIntStateOf(0)
        val palette = listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow)
        window.setContent {
            WelcomePages(step, "miuix") { page, _ ->
                Box(Modifier.fillMaxSize().background(palette[page]).testTag("welcome_page_$page"))
            }
        }
        window.drawFrames(8)
        val width = window.decor.width
        for (target in listOf(1, 2, 3, 2, 1, 0)) {
            val front = maxOf(step, target)
            step = target
            var sampled = false
            repeat(42) {
                window.drawFrames(1)
                val x = offsets()[front] ?: return@repeat
                if (!sampled && x / width in 0.35f..0.62f) {
                    val frame = window.capture()
                    try {
                        assertEquals("Foreground covered at step $front → $target", palette[front].toArgb(),
                            frame.getPixel(width * 3 / 4, frame.height / 2))
                    } finally { frame.recycle() }
                    sampled = true
                }
            }
            assertTrue("Missing intermediate frame for step $target", sampled)
        }
    }

    @Test fun expressiveSpringKeepsTheBackdropUntilTheIncomingPageIsOpaque() = withFrames {
        var step by mutableIntStateOf(0)
        window.setContent {
            Box(Modifier.fillMaxSize().background(Color.Magenta)) {
                WelcomePages(step, "expressive") { page, _ ->
                    Box(Modifier.fillMaxSize().background(if (page == 0) Color.Green else Color.Blue))
                }
            }
        }
        window.drawFrames(8)
        step = 1
        repeat(24) { index ->
            window.drawFrames(1)
            val frame = window.capture()
            try {
                val exposed = listOf(3, frame.width / 2, frame.width - 4).maxOf { x ->
                    android.graphics.Color.red(frame.getPixel(x, frame.height / 2))
                }
                assertTrue("Background visible on frame $index (red=$exposed)", exposed <= 2)
            } finally { frame.recycle() }
        }
    }
}
