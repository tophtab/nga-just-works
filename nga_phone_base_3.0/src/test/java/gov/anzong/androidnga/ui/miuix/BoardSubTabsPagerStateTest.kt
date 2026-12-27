package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * JVM behavior contract for the production pager coordinator, not a second route/data model.
 *
 * BoardSubTabsPagerState():
 *   val scope: Scope? (opaque immutable ownerToken + ordered-key revision)
 *   sync(ownerToken: String, orderedKeys: List<String>, selectedKey: String): Move?
 *   click(scope: Scope, key: String): Move?
 *   drag(scope: Scope): Ticket?
 *   settled(ticket: Ticket, index: Int): Selection?
 *   preview(ticket: Ticket, index: Int): Indicator?
 *   indicatorSettled(indicator: Indicator): Selection?
 * Move exposes index: Int and ticket: Ticket. Selection exposes ownerToken: String and key: String.
 *
 * sync returns a non-business pager alignment on initial/scope/external-selection changes.
 * An identical projection must not cancel an in-flight user interaction. Its initial/align echoes
 * never navigate. click/drag issue distinct tickets; only the latest ticket can commit once.
 * Scope changes include key ORDER and owner epoch, even when all route strings remain identical.
 * Both native pager settlement and actual top-bar animation completion must match the current
 * interaction ticket/index/preview revision. Previews never request or change the business route.
 * The Fragment still rechecks the emitted ownerToken against the real current account and routes.
 */
class BoardSubTabsPagerStateTest {
    private val ownerA = "account-a/epoch-1"
    private val ownerB = "account-b/epoch-2"
    private val home = "fid=8"
    private val child = "fid=123"
    private val other = "stid=555"
    private val keys = listOf(home, child, other)

    private fun initialized(selected: String = home): BoardSubTabsPagerState {
        val state = BoardSubTabsPagerState()
        val initial = requireNotNull(state.sync(ownerA, keys, selected))
        assertEquals(keys.indexOf(selected), initial.index)
        assertNull("The first snapshotFlow echo is alignment, not user navigation", state.settled(initial.ticket, initial.index))
        assertNull(state.indicatorSettled(requireNotNull(state.preview(initial.ticket, initial.index))))
        return state
    }

    private fun assertSelection(owner: String, key: String, selection: BoardSubTabsPagerState.Selection?) {
        val committed = requireNotNull(selection) { "Expected one business selection" }
        assertEquals(owner, committed.ownerToken)
        assertEquals(key, committed.key)
    }

    /** Existing route/scope cases simulate both real completion signals, without a second model. */
    private fun finish(state: BoardSubTabsPagerState, ticket: BoardSubTabsPagerState.Ticket, index: Int): BoardSubTabsPagerState.Selection? {
        val indicator = requireNotNull(state.preview(ticket, index))
        assertNull(state.indicatorSettled(indicator))
        return state.settled(ticket, index)
    }

    @Test fun nonZeroInitialSelectionNeverEchoesTheDefaultPageAsARequest() {
        val state = BoardSubTabsPagerState()
        val alignment = requireNotNull(state.sync(ownerA, keys, other))
        assertEquals(2, alignment.index)
        assertNull(state.settled(alignment.ticket, 0))
        assertNull(state.settled(alignment.ticket, 2))
        assertNull(state.sync(ownerA, keys, other))
    }

    @Test fun clickReturnsOnlyAMotionUntilItsFinalSettledPageAndCommitsOnce() {
        val state = initialized()
        val move = requireNotNull(state.click(requireNotNull(state.scope), other))
        assertEquals(2, move.index)
        assertSelection(ownerA, other, finish(state, move.ticket, 2))
        assertNull("A duplicate idle emission must not reload", state.settled(move.ticket, 2))
    }

    @Test fun clickAnimationCannotCommitAnIntermediatePage() {
        val state = initialized()
        val move = requireNotNull(state.click(requireNotNull(state.scope), other))
        assertNull("Only the clicked target may commit this ticket", state.settled(move.ticket, 1))
        // A canceled/superseded animation must permit a fresh explicit interaction.
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        assertSelection(ownerA, child, finish(state, drag, 1))
        assertNull(state.settled(move.ticket, 2))
    }

    @Test fun rapidClicksSupersedeEarlierTicketsEvenWithTheSameOrderedKeys() {
        val state = initialized()
        val scope = requireNotNull(state.scope)
        val first = requireNotNull(state.click(scope, child))
        val last = requireNotNull(state.click(scope, other))
        assertNotEquals(first.ticket, last.ticket)
        assertNull(state.settled(first.ticket, 1))
        assertSelection(ownerA, other, finish(state, last.ticket, 2))
        assertNull(state.settled(last.ticket, 2))
    }

    @Test fun clickingBackToTheCommittedRouteCancelsThePendingAnimationWithoutReloading() {
        val state = initialized()
        val scope = requireNotNull(state.scope)
        val away = requireNotNull(state.click(scope, other))
        val back = requireNotNull(state.click(scope, home))
        assertEquals(0, back.index)
        assertNull(state.settled(away.ticket, 2))
        assertNull("Returning to the already committed route is not a new request", state.settled(back.ticket, 0))
        val next = requireNotNull(state.click(scope, child))
        assertSelection(ownerA, child, finish(state, next.ticket, 1))
    }

    @Test fun identicalProjectionDuringAnimationAndItsAcknowledgementDoNotFormAFeedbackLoop() {
        val state = initialized()
        val move = requireNotNull(state.click(requireNotNull(state.scope), child))
        assertNull("An unrelated recomposition may republish the old committed projection", state.sync(ownerA, keys.toList(), home))
        assertSelection(ownerA, child, finish(state, move.ticket, 1))
        assertNull("The last old echo is not a new external choice", state.sync(ownerA, keys, home))
        assertNull("The Fragment acknowledgement needs no second animation", state.sync(ownerA, keys, child))
        assertNull(state.settled(move.ticket, 1))
    }

    @Test fun externalSelectionCancelsAnInFlightClickWithoutDispatchingItsAlignment() {
        val state = initialized()
        val pending = requireNotNull(state.click(requireNotNull(state.scope), child))
        val external = requireNotNull(state.sync(ownerA, keys, other))
        assertEquals(2, external.index)
        assertNull(state.settled(pending.ticket, 1))
        assertNull(state.settled(external.ticket, 2))
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 2))
        assertSelection(ownerA, home, finish(state, drag, 0))
    }

    @Test fun anExternalReturnAfterAcknowledgementIsNotMistakenForAnInitialEcho() {
        val state = initialized()
        val move = requireNotNull(state.click(requireNotNull(state.scope), child))
        assertSelection(ownerA, child, finish(state, move.ticket, 1))
        assertNull(state.sync(ownerA, keys, child))
        val externalReturn = requireNotNull(state.sync(ownerA, keys, home))
        assertEquals(0, externalReturn.index)
        assertNull("The authoritative external return already owns the business route", state.settled(externalReturn.ticket, 0))
        val next = requireNotNull(state.click(requireNotNull(state.scope), child))
        assertSelection(ownerA, child, finish(state, next.ticket, 1))
    }

    @Test fun aRealDragCommitsOnlyItsFinalRouteOnce() {
        val state = initialized()
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        assertSelection(ownerA, child, finish(state, drag, 1))
        assertNull(state.settled(drag, 1))
        assertNull(state.sync(ownerA, keys, child))
    }

    @Test fun dragTakeoverRevokesTheProgrammaticClickTicket() {
        val state = initialized()
        val scope = requireNotNull(state.scope)
        val click = requireNotNull(state.click(scope, other))
        val drag = requireNotNull(state.drag(scope, 0))
        assertNull(state.settled(click.ticket, 2))
        assertSelection(ownerA, child, finish(state, drag, 1))
    }

    @Test fun aCanceledDragAndClickingTheCommittedRouteDoNotReload() {
        val state = initialized(child)
        assertNull(state.click(requireNotNull(state.scope), child))
        val canceled = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        assertNull(state.settled(canceled, 1))
        assertNull(state.settled(canceled, 1))
        val next = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        assertSelection(ownerA, other, finish(state, next, 2))
    }

    @Test fun orderedKeyChangesRevokeOldScopesAndNeverInterpretAnOldIndexUsingNewKeys() {
        val state = initialized()
        val oldScope = requireNotNull(state.scope)
        val oldDrag = requireNotNull(state.drag(oldScope, 0))
        val reordered = listOf(home, other, child)
        val alignment = requireNotNull(state.sync(ownerA, reordered, home))
        assertNotEquals(oldScope, state.scope)
        assertNull(state.settled(oldDrag, 1))
        assertNull("A retained old click closure is not upgraded to the latest scope", state.click(oldScope, child))
        assertNull(state.drag(oldScope, 0))
        assertNull(state.settled(alignment.ticket, 0))
        val freshDrag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        assertSelection(ownerA, other, finish(state, freshDrag, 1))
    }

    @Test fun removingThenRestoringTheIdenticalKeysDoesNotReviveAnOldTicket() {
        val state = initialized()
        val originalScope = requireNotNull(state.scope)
        val pending = requireNotNull(state.click(originalScope, child))
        state.sync(ownerA, listOf(home, other), home)
        state.sync(ownerA, keys, home)
        assertNotEquals(originalScope, state.scope)
        assertNull(state.settled(pending.ticket, 1))
        assertNull(state.click(originalScope, child))
        val fresh = requireNotNull(state.click(requireNotNull(state.scope), child))
        assertSelection(ownerA, child, finish(state, fresh.ticket, 1))
    }

    @Test fun anAccountEpochChangeRevokesAValidRouteEvenWhenAllKeysAreIdentical() {
        val state = initialized()
        val oldScope = requireNotNull(state.scope)
        val pending = requireNotNull(state.drag(oldScope, 0))
        val alignment = requireNotNull(state.sync(ownerB, keys, home))
        assertNull(state.settled(pending, 1))
        assertNull(state.click(oldScope, child))
        assertNull(state.settled(alignment.ticket, 0))
        val fresh = requireNotNull(state.click(requireNotNull(state.scope), child))
        assertSelection(ownerB, child, finish(state, fresh.ticket, 1))
    }

    @Test fun returningToTheSameAccountIdentityDoesNotRestoreItsPreviousEpoch() {
        val state = initialized()
        val originalScope = requireNotNull(state.scope)
        val originalDrag = requireNotNull(state.drag(originalScope, 0))
        state.sync(ownerB, keys, home)
        val returnedOwner = "account-a/epoch-3"
        state.sync(returnedOwner, keys, home)
        assertNull(state.settled(originalDrag, 1))
        assertNull(state.click(originalScope, child))
        val fresh = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        assertSelection(returnedOwner, child, finish(state, fresh, 1))
    }

    @Test fun mutableInputCannotRetroactivelyRewriteACapturedScope() {
        val state = BoardSubTabsPagerState()
        val input = keys.toMutableList()
        state.sync(ownerA, input, home)
        val scope = requireNotNull(state.scope)
        input[1] = "fid=999"
        assertNull(state.click(scope, "fid=999"))
        val capturedChild = requireNotNull(state.click(scope, child))
        assertSelection(ownerA, child, finish(state, capturedChild.ticket, 1))
    }

    @Test fun emptyOrHomeOnlyProjectionRevokesInFlightWorkAndCannotStartUserNavigation() {
        for (remaining in listOf(emptyList(), listOf(home))) {
            val state = initialized()
            val oldScope = requireNotNull(state.scope)
            val pending = requireNotNull(state.click(oldScope, child))
            state.sync(ownerA, remaining, home)
            assertNull(state.settled(pending.ticket, 1))
            assertNull(state.click(oldScope, child))
            val singleScope = requireNotNull(state.scope)
            assertNull(state.drag(singleScope, 0))
            assertNull(state.click(singleScope, home))
        }
    }

    @Test fun canceledNativeDragCannotNavigateOrConsumeANewerGesture() {
        val state = initialized()
        val scope = requireNotNull(state.scope)
        val drag = requireNotNull(state.drag(scope, 0))
        val restore = requireNotNull(state.cancel(drag))
        assertEquals(0, restore.index)
        assertNull(state.settled(drag, 1))
        assertNull(state.settled(restore.ticket, 0))
        val next = requireNotNull(state.drag(scope, 0))
        assertNull(state.cancel(drag))
        assertSelection(ownerA, child, finish(state, next, 1))
    }

    @Test fun unknownKeysAndOutOfRangeSettlementNeverFallBackToAnotherRoute() {
        val state = initialized()
        val scope = requireNotNull(state.scope)
        assertNull(state.click(scope, "not-a-route"))
        assertNull(state.settled(requireNotNull(state.drag(scope, 0)), -1))
        assertNull(state.settled(requireNotNull(state.drag(scope, 0)), keys.size))
        val fresh = requireNotNull(state.drag(scope, 0))
        assertSelection(ownerA, child, finish(state, fresh, 1))
    }

    @Test fun clickWaitsForBothPagerAndIndicatorToSettleBeforeCommitting() {
        val state = initialized()
        val move = requireNotNull(state.click(requireNotNull(state.scope), child))
        val indicator = requireNotNull(state.preview(move.ticket, 1))
        assertNull("A click keeps its requested preview while the pager begins at the old page", state.preview(move.ticket, 0))

        assertNull("Pager can settle before the top-bar indicator", state.settled(move.ticket, 1))
        assertSelection(ownerA, child, state.indicatorSettled(indicator))
        assertNull("The same completed transition cannot dispatch twice", state.settled(move.ticket, 1))
        assertNull(state.indicatorSettled(indicator))
    }

    @Test fun indicatorMayFinishFirstAndAStaleIndicatorCannotCompleteANewerTicket() {
        val state = initialized()
        val scope = requireNotNull(state.scope)
        val first = requireNotNull(state.click(scope, child))
        val firstIndicator = requireNotNull(state.preview(first.ticket, 1))
        assertNull(state.indicatorSettled(firstIndicator))
        val latest = requireNotNull(state.click(scope, other))
        val latestIndicator = requireNotNull(state.preview(latest.ticket, 2))
        assertNull("A superseded pager cannot mutate the newer ticket", state.settled(first.ticket, 1))
        assertNull(state.settled(latest.ticket, 2))
        assertNull("A superseded indicator cannot mutate the newer ticket", state.indicatorSettled(firstIndicator))
        assertSelection(ownerA, other, state.indicatorSettled(latestIndicator))
    }

    @Test fun dragPreviewSettlingDoesNotCommitUntilFinalPagerAndIndicatorAgree() {
        val state = initialized()
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        val intermediate = requireNotNull(state.preview(drag, 1))
        assertNull("An intermediate indicator preview is not a route", state.indicatorSettled(intermediate))
        val final = requireNotNull(state.preview(drag, 2))
        assertNull("Pager settles on a different final page", state.settled(drag, 2))
        assertSelection(ownerA, other, state.indicatorSettled(final))
    }

    @Test fun initialPagerIdleEchoCannotConsumeADragTicketBeforeItMoves() {
        val state = initialized()
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 2))
        val initialPreview = requireNotNull(state.preview(drag, 2))

        assertNull(state.indicatorSettled(initialPreview))
        assertNull("Pager idle at the drag origin is not a navigation", state.settled(drag, 2))
        state.moving(drag)
        val destination = requireNotNull(state.preview(drag, 1))
        assertNull(state.settled(drag, 1))
        assertSelection(ownerA, child, state.indicatorSettled(destination))
    }

    @Test fun revisitingAPreviewCannotReuseItsEarlierCompletionOrCallback() {
        val state = initialized()
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        val first = requireNotNull(state.preview(drag, 1))
        assertNull(state.indicatorSettled(first))
        state.preview(drag, 2)
        val returned = requireNotNull(state.preview(drag, 1))
        assertNotEquals(first, returned)
        assertNull(state.settled(drag, 1))
        assertNull("An old animation for the same index is still obsolete", state.indicatorSettled(first))
        assertSelection(ownerA, child, state.indicatorSettled(returned))
    }

    @Test fun newPagerMotionRevokesAnIdleSignalWhileKeepingARealCompletedIndicator() {
        val state = initialized()
        val drag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
        val indicator = requireNotNull(state.preview(drag, 1))
        assertNull(state.settled(drag, 1))
        state.moving(drag)
        assertNull("The pager is no longer idle", state.indicatorSettled(indicator))
        assertSelection(ownerA, child, state.settled(drag, 1))
    }

    @Test fun ownerKeysAndCancellationRevokeBothCompletionSignals() {
        for (change in 0..2) {
            val state = initialized()
            val drag = requireNotNull(state.drag(requireNotNull(state.scope), 0))
            val indicator = requireNotNull(state.preview(drag, 1))
            assertNull(state.settled(drag, 1))
            when (change) {
                0 -> state.sync(ownerB, keys, home)
                1 -> state.sync(ownerA, listOf(home, other, child), home)
                else -> state.cancel(drag)
            }
            assertNull(state.indicatorSettled(indicator))
            assertNull(state.settled(drag, 1))
        }
    }

    @Test fun visualPreviewTracksPagerCurrentPageWithoutServerSelectedKeyOrSettledPage() {
        assertEquals(0, BoardSubTabsPagerState.previewIndex(0, 3))
        assertEquals(1, BoardSubTabsPagerState.previewIndex(1, 3))
        assertEquals(0, BoardSubTabsPagerState.previewIndex(-1, 3))
        assertEquals(2, BoardSubTabsPagerState.previewIndex(3, 3))
        assertEquals(0, BoardSubTabsPagerState.previewIndex(0, 0))
    }

    @Test fun settledPageWithoutTouchStartCanSupersedeAClickAndCommitOnlyOnce() {
        val state = BoardSubTabsPagerState()
        val initial = requireNotNull(state.sync("owner", listOf("A", "B", "C"), "A"))
        val scope = requireNotNull(state.scope)
        val firstIndicator = requireNotNull(state.preview(initial.ticket, 0))
        assertNull(state.indicatorSettled(firstIndicator))
        assertNull(state.settled(initial.ticket, 0))
        assertNull(state.adoptSettledPage(scope, 0))

        val click = requireNotNull(state.click(scope, "B"))
        assertNull(state.adoptSettledPage(scope, 1)) // The in-flight click still owns B.
        val direct = requireNotNull(state.adoptSettledPage(scope, 2))
        assertNull(state.settled(click.ticket, 1))
        val indicator = requireNotNull(state.preview(direct, 2))
        assertNull(state.settled(direct, 2))
        val selection = requireNotNull(state.indicatorSettled(indicator))
        assertEquals("owner", selection.ownerToken)
        assertEquals("C", selection.key)
        assertNull(state.indicatorSettled(indicator))
        assertNull(state.adoptSettledPage(scope, 2))
    }
}
