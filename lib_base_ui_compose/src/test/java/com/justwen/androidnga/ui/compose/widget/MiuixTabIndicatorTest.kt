package com.justwen.androidnga.ui.compose.widget

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test

/** Real Compose runtime/animation owner. No Android View, layout or touch is simulated as a pass. */
class MiuixTabIndicatorTest {
    @Test fun equalWidthLeftOnlyMotionAlwaysCompletesWithoutCompositionReadingLeft() {
        Fixture().use { f ->
            f.frames(30)
            f.completed.clear()
            val ticket = Any()
            f.target(1, 140 to 100, ticket)
            f.frames(30)
            assertEquals("The real indicator must have reached the child", 140, f.indicator.left.value)
            assertEquals(100, f.indicator.width.value)
            assertEquals("A finished left-only animation must release the board route gate", listOf(1 to ticket), f.completed)
        }
    }

    @Test fun widthOnlyMotionHasOneCompletionForTheActualTargetToken() {
        Fixture().use { f ->
            f.frames(30)
            f.completed.clear()
            val ticket = Any()
            f.target(1, 0 to 160, ticket)
            f.frames(30)
            assertEquals(160, f.indicator.width.value)
            assertEquals(listOf(1 to ticket), f.completed)
        }
    }

    @Test fun cancelledOlderAnimationCannotCompleteAReversedTargetOrCallBackTwice() {
        Fixture().use { f ->
            f.frames(30)
            f.completed.clear()
            val first = Any()
            val reverse = Any()
            f.target(1, 140 to 100, first)
            f.frames(2)
            f.target(0, 0 to 100, reverse)
            f.frames(30)
            assertEquals(listOf(0 to reverse), f.completed)
        }
    }

    @Test fun twoBoundsMustFinishBeforeExactlyOneCompletionWithoutCompositionObservingEither() {
        Fixture(observeWidth = false).use { f ->
            f.frames(30)
            f.completed.clear()
            val ticket = Any()
            f.target(2, 280 to 180, ticket)
            f.frames(4)
            assertTrue("The route must not commit while either animation is in progress", f.completed.isEmpty())
            f.frames(30)
            assertEquals(280, f.indicator.left.value)
            assertEquals(180, f.indicator.width.value)
            assertEquals(listOf(2 to ticket), f.completed)
            f.frames(20)
            assertEquals(1, f.completed.size)
        }
    }

    @Test fun newTokenAtUnchangedBoundsCompletesWithoutARequiredAnimation() {
        Fixture().use { f ->
            f.frames(30)
            f.completed.clear()
            val ticket = Any()
            f.target(0, 0 to 100, ticket)
            f.frames(2)
            assertEquals(listOf(0 to ticket), f.completed)
        }
    }

    @Test fun absentMeasurementsCancelTheOldCompletionAndWaitForRealBounds() {
        Fixture().use { f ->
            f.frames(30)
            f.completed.clear()
            val cancelled = Any()
            val measured = Any()
            f.target(1, 140 to 100, cancelled)
            f.frames(2)
            f.target(2, null, measured)
            f.frames(30)
            assertTrue(f.completed.isEmpty())
            f.target(2, 280 to 160, measured)
            f.frames(30)
            assertEquals(listOf(2 to measured), f.completed)
        }
    }

    @Test fun disabledSystemAnimationsStillReleaseTheRouteGateExactlyOnce() {
        Fixture(durationScale = 0f).use { f ->
            f.frames(3)
            f.completed.clear()
            val ticket = Any()
            f.target(1, 140 to 160, ticket)
            f.frames(3)
            assertEquals(140, f.indicator.left.value)
            assertEquals(160, f.indicator.width.value)
            assertEquals(listOf(1 to ticket), f.completed)
        }
    }

    private class Fixture(private val observeWidth: Boolean = true, durationScale: Float = 1f) : AutoCloseable {
        private val clock = BroadcastFrameClock()
        private val motionScale = object : MotionDurationScale { override val scaleFactor = durationScale }
        private val scope = CoroutineScope(Dispatchers.Unconfined + clock + motionScale)
        private val recomposer = Recomposer(scope.coroutineContext)
        private val composition = Composition(UnitApplier(), recomposer)
        private var frame = 0L
        private var selected by mutableStateOf(0)
        private var bounds by mutableStateOf<Pair<Int, Int>?>(0 to 100)
        private var token by mutableStateOf<Any?>(null)
        lateinit var indicator: MiuixTabIndicator
        val completed = mutableListOf<Pair<Int, Any?>>()
        private val onFinished: (Int, Any?) -> Unit = { index, ticket -> completed += index to ticket }

        init {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            composition.setContent {
                indicator = rememberMiuixTabIndicator(selected, bounds, token, onFinished)
                // Match the real row: width is read by composition for its visibility gate,
                // while left is read only in the offset/layout lambda. Equal-width swipes must
                // not rely on a width-triggered recomposition to commit the route.
                if (observeWidth) {
                    @Suppress("UNUSED_VARIABLE") val showIndicator = bounds != null && indicator.width.value > 0
                }
            }
        }

        fun target(index: Int, target: Pair<Int, Int>?, ticket: Any?) {
            selected = index
            bounds = target
            token = ticket
        }

        fun frames(count: Int) {
            repeat(count) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(++frame * 16_000_000L)
                Snapshot.sendApplyNotifications()
            }
        }

        override fun close() {
            composition.dispose()
            recomposer.cancel()
            scope.cancel()
        }
    }

    private class UnitApplier : AbstractApplier<Any>(Any()) {
        override fun insertTopDown(index: Int, instance: Any) = Unit
        override fun insertBottomUp(index: Int, instance: Any) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
