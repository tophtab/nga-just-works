package gov.anzong.androidnga.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleBottomPullRefreshTest {

    private fun createState(
        enabled: () -> Boolean = { true },
        isExternalRefreshing: () -> Boolean = { false },
        canScrollForward: () -> Boolean = { false },
        onRefresh: () -> Unit = {},
    ): BottomPullRefreshState = BottomPullRefreshState(
        triggerThresholdPx = 100f,
        maxOffsetPx = 160f,
        refreshingOffsetPx = 80f,
        scope = CoroutineScope(Dispatchers.Unconfined),
        enabledProvider = enabled,
        isExternalRefreshingProvider = isExternalRefreshing,
        canScrollForwardProvider = canScrollForward,
        onTriggerRefresh = onRefresh,
        animateOffset = { _, to, onUpdate ->
            onUpdate(to)
            CompletableDeferred(Unit)
        },
    )

    @Test
    fun eligibilityRequiresOnlineNonSingleLastPageWithFloors() {
        data class Case(
            val cache: Boolean = false,
            val singleReply: Boolean = false,
            val singlePid: Boolean = false,
            val lastPage: Boolean = true,
            val hasFloors: Boolean = true,
            val expected: Boolean,
        )
        listOf(
            Case(expected = true),
            Case(cache = true, expected = false),
            Case(singleReply = true, expected = false),
            Case(singlePid = true, expected = false),
            Case(lastPage = false, expected = false),
            Case(hasFloors = false, expected = false),
        ).forEach { c ->
            assertEquals(
                c.expected,
                canBottomPullRefresh(c.cache, c.singleReply, c.singlePid, c.lastPage, c.hasFloors),
            )
        }
    }

    @Test
    fun rubberBandCurveIsLinearToThresholdAndBoundedAbove() {
        assertEquals(0f, computeBottomPullOffset(0f, 100f, 160f), 0.001f)
        assertEquals(0f, computeBottomPullOffset(-50f, 100f, 160f), 0.001f)
        assertEquals(55f, computeBottomPullOffset(100f, 100f, 160f, 0.55f), 0.001f)
        assertEquals(100f, computeBottomPullOffset(100f / 0.55f, 100f, 160f, 0.55f), 0.01f)
        val over = computeBottomPullOffset(500f, 100f, 160f, 0.55f)
        assertTrue(over > 100f && over < 160f)
    }

    @Test
    fun pullingPastThresholdTriggersRefreshAndSettlesWhenCompleted() = runBlocking {
        var refreshCount = 0
        val state = createState(onRefresh = { refreshCount++ })
        val conn = state.nestedScrollConnection

        val first = conn.onPostScroll(Offset.Zero, Offset(0f, -100f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, -100f), first)
        assertEquals(BottomPullPhase.Pulling, state.phase)
        assertTrue(state.progress in 0.5f..0.6f)

        conn.onPostScroll(Offset.Zero, Offset(0f, -120f), NestedScrollSource.UserInput)
        assertEquals(BottomPullPhase.ThresholdReached, state.phase)
        assertEquals(1f, state.progress, 0.001f)

        val consumedVelocity = conn.onPreFling(Velocity(0f, -600f))
        assertEquals(Velocity(0f, -600f), consumedVelocity)
        assertEquals(1, refreshCount)
        assertEquals(BottomPullPhase.Refreshing, state.phase)
        assertEquals(80f, state.offsetPx, 0.001f)

        // Additional pulls while refreshing are ignored and do not re-trigger.
        assertEquals(Offset.Zero, conn.onPostScroll(Offset.Zero, Offset(0f, -100f), NestedScrollSource.UserInput))
        assertEquals(1, refreshCount)

        state.onRefreshingChanged(false)
        assertEquals(BottomPullPhase.Idle, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)
    }

    @Test
    fun unwindingBelowThresholdCancelsWithoutTriggeringRefresh() = runBlocking {
        var refreshCount = 0
        val state = createState(onRefresh = { refreshCount++ })
        val conn = state.nestedScrollConnection

        conn.onPostScroll(Offset.Zero, Offset(0f, -220f), NestedScrollSource.UserInput)
        assertEquals(BottomPullPhase.ThresholdReached, state.phase)

        // Drag back down partially so pull drops below threshold.
        val consumedDown = conn.onPreScroll(Offset(0f, 150f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, 150f), consumedDown)
        assertEquals(BottomPullPhase.Pulling, state.phase)

        conn.onPreFling(Velocity(0f, 200f))
        assertEquals(0, refreshCount)
        assertEquals(BottomPullPhase.Idle, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)

        // Full unwind consumes only the remaining pull distance and leaves the rest to the list.
        conn.onPostScroll(Offset.Zero, Offset(0f, -60f), NestedScrollSource.UserInput)
        val fullUnwind = conn.onPreScroll(Offset(0f, 100f), NestedScrollSource.UserInput)
        assertEquals(Offset(0f, 60f), fullUnwind)
        assertEquals(BottomPullPhase.Idle, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)
    }

    @Test
    fun ignoresFlingsMidListDisabledAndExternalRefresh() = runBlocking {
        var enabled = true
        var externalRefreshing = false
        var canScrollForward = false
        var refreshCount = 0
        val state = createState(
            enabled = { enabled },
            isExternalRefreshing = { externalRefreshing },
            canScrollForward = { canScrollForward },
            onRefresh = { refreshCount++ },
        )
        val conn = state.nestedScrollConnection

        // Fling hitting the bottom must never engage bottom pull.
        assertEquals(Offset.Zero, conn.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.SideEffect))
        assertEquals(BottomPullPhase.Idle, state.phase)

        // Mid-list (canScrollForward == true) must not engage.
        canScrollForward = true
        assertEquals(Offset.Zero, conn.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.UserInput))
        canScrollForward = false

        // Top refresh already running must block bottom pull.
        externalRefreshing = true
        assertEquals(Offset.Zero, conn.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.UserInput))
        externalRefreshing = false

        // Disabled (non-last page) must not engage, and disabling mid-pull resets offset.
        enabled = false
        assertEquals(Offset.Zero, conn.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.UserInput))
        enabled = true
        conn.onPostScroll(Offset.Zero, Offset(0f, -100f), NestedScrollSource.UserInput)
        assertTrue(state.offsetPx > 0f)
        enabled = false
        state.onEnabledChanged(false)
        assertEquals(BottomPullPhase.Idle, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)
        assertEquals(0, refreshCount)
    }

    @Test
    fun trackerDistinguishesBottomRefreshSpilloverAndSyncFailure() {
        val tracker = BottomRefreshTracker()

        // Top-initiated refresh leaves bottom tracker inactive.
        assertNull(tracker.onRefreshState(isRefreshing = true, totalPages = 3, floorCount = 20))
        assertFalse(tracker.active)

        // Normal bottom refresh adding replies on the same page produces no spillover notice.
        tracker.markTriggered(totalPages = 3, floorCount = 15)
        assertTrue(tracker.active)
        assertNull(tracker.onRefreshState(isRefreshing = true, totalPages = 3, floorCount = 15))
        assertNull(tracker.onRefreshState(isRefreshing = false, totalPages = 3, floorCount = 18))
        assertFalse(tracker.active)

        // Full last page spillover to a new page reports the new total page count.
        tracker.markTriggered(totalPages = 3, floorCount = 20)
        assertNull(tracker.onRefreshState(isRefreshing = true, totalPages = 3, floorCount = 20))
        assertEquals(4, tracker.onRefreshState(isRefreshing = false, totalPages = 4, floorCount = 20))
        assertFalse(tracker.active)

        // Sync failure / no-op that never entered refreshing state clears cleanly via safety cancel.
        tracker.markTriggered(totalPages = 4, floorCount = 10)
        assertTrue(tracker.cancelIfNeverStarted())
        assertFalse(tracker.active)
        assertFalse(tracker.cancelIfNeverStarted())
    }
}
