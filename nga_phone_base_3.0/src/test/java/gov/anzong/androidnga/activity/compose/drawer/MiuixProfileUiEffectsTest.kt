package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test

/** Real Compose runtime, measuring the exact production UI publication side-effect boundary. */
class MiuixProfileUiEffectsTest {
    @Test fun unrelatedFrameRecompositionsCannotRepeatPublicationOrAvatarCacheWork() {
        Fixture().use { f ->
            f.frames(2)
            val first = f.publications
            assertEquals(1, first)
            repeat(60) { f.recompose() }
            assertEquals("Sixty unrelated frame recompositions must not re-read account/action/avatar state", first, f.publications)
            assertEquals(1, f.cacheUpdates)
        }
    }

    @Test fun actualStateChangePublishesOnceAndUsesTheLatestCallback() {
        Fixture().use { f ->
            f.frames(2)
            repeat(10) { f.recompose() }
            f.profile = f.profile.copy(loading = true)
            f.frames(2)
            assertEquals(2, f.publications)
            assertEquals(10, f.callbackPulse)
            f.frames(5)
            assertEquals(2, f.publications)
        }
    }

    @Test fun hiddenStoppedAndDisposedPagesDoNotPublishButReactivationDoes() {
        val f = Fixture()
        try {
            f.frames(2)
            f.active = false; f.frames(2)
            repeat(10) { f.recompose() }
            f.profile = f.profile.copy(loading = true); f.frames(2)
            assertEquals(1, f.publications)
            f.active = true; f.frames(2)
            assertEquals(2, f.publications)
            f.started = false; f.frames(2)
            repeat(10) { f.recompose() }
            assertEquals(2, f.publications)
            f.started = true; f.frames(2)
            assertEquals(3, f.publications)
        } finally { f.close() }
        assertEquals(3, f.publications)
    }

    private class Fixture : AutoCloseable {
        private val clock = BroadcastFrameClock()
        private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        private val recomposer = Recomposer(scope.coroutineContext)
        private val composition = Composition(UnitApplier(), recomposer)
        private var frame = 0L
        private var unrelated by mutableStateOf(0)
        var profile by mutableStateOf(MiuixMyProfileState())
        var active by mutableStateOf(true)
        var started by mutableStateOf(true)
        var publications = 0
        var cacheUpdates = 0
        var callbackPulse = -1

        init {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            composition.setContent {
                val pulse = unrelated
                // New callback identity deliberately prevents compiler skipping from hiding
                // repeated parent recompositions. Production effect keys must still dedupe.
                MiuixProfileActionEffects(profile, active, started,
                    { callbackPulse = pulse; publications++ }, { cacheUpdates++ })
            }
        }

        fun frames(count: Int) {
            repeat(count) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(++frame * 16_000_000L)
                Snapshot.sendApplyNotifications()
            }
        }
        fun recompose() { unrelated++; frames(1) }
        override fun close() { composition.dispose(); recomposer.cancel(); scope.cancel() }
    }

    private class UnitApplier : AbstractApplier<Any>(Any()) {
        override fun insertTopDown(index: Int, instance: Any) = Unit
        override fun insertBottomUp(index: Int, instance: Any) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
