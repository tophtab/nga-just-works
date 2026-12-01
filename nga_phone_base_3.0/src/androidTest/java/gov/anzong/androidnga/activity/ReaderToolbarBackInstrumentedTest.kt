package gov.anzong.androidnga.activity

import android.graphics.Matrix
import android.view.animation.AnimationUtils
import android.view.animation.Transformation
import androidx.activity.OnBackPressedCallback
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import gov.anzong.androidnga.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Device-only integration checks. JVM policy tests cannot establish rendered WSA motion. */
@RunWith(AndroidJUnit4::class)
class ReaderToolbarBackInstrumentedTest {
    @Test fun toolbarUsesTheActualDispatcherBeforeFinishing() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                var calls = 0
                var consume = true
                activity.onBackPressedDispatcher.addCallback(activity, object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        calls++
                        if (!consume) activity.finish()
                    }
                })
                activity.navigateBackFromReaderToolbar()
                assertEquals(1, calls)
                assertFalse("Consumed page back must not finish", activity.isFinishing)
                consume = false
                activity.navigateBackFromReaderToolbar()
                assertEquals(2, calls)
                assertTrue("An unconsumed toolbar back must finish before close is applied", activity.isFinishing)
                activity.navigateBackFromReaderToolbar()
                assertEquals("A finishing activity must not dispatch a second close", 2, calls)
            }
        }
    }

    @Test fun actualMiuixCloseAnimationMovesRightNotDown() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val close = AnimationUtils.loadAnimation(context, R.anim.miuix_close_exit)
        close.initialize(1000, 600, 1000, 600)
        close.startTime = 0L
        val transformation = Transformation()
        assertTrue(close.getTransformation(250L, transformation))
        val matrix = FloatArray(9)
        transformation.matrix.getValues(matrix)
        assertTrue("Closing page must move right: ${matrix.toList()}", matrix[Matrix.MTRANS_X] > 0f)
        assertEquals("Closing page must not move down", 0f, matrix[Matrix.MTRANS_Y], 0.01f)
        assertEquals("Page stays opaque", 1f, transformation.alpha, 0.01f)
    }
}
