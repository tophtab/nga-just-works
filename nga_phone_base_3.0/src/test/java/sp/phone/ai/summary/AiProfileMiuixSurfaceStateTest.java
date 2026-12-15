package sp.phone.ai.summary;

import static org.junit.Assert.*;
import org.junit.Test;
import sp.phone.ui.fragment.dialog.MiuixAiSummarySurfaceState;

/** The original controller State remains the only copy/result authority. */
public class AiProfileMiuixSurfaceStateTest {
    private static SummaryController.State state(SummaryController.Status status, String answer, String reasoning, String error) {
        return new SummaryController.State(status, answer, reasoning, error);
    }

    @Test public void streamingShowsReasoningButCannotCopyOrStartAnotherRequest() {
        MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
        SummaryController.State loading = state(SummaryController.Status.LOADING, "partial", "thinking", "");
        surface.update(loading);
        assertSame(loading, surface.getResult());
        assertTrue(surface.getLoading());
        assertFalse(surface.getCanCopy());
        assertFalse(surface.getCanRetry());
        int[] actions = {0};
        surface.copy(() -> actions[0]++);
        surface.retry(() -> actions[0]++);
        assertEquals(0, actions[0]);
        surface.toggleReasoning();
        assertTrue(surface.getReasoningExpanded());
    }

    @Test public void successfulAndPartialErrorCopiesUseOnlyControllerAnswer() {
        for (SummaryController.Status status : new SummaryController.Status[]{SummaryController.Status.SUCCESS, SummaryController.Status.ERROR}) {
            MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
            SummaryController.State result = state(status, "answer only", "NOT_COPYABLE_REASONING", "error label");
            surface.update(result);
            assertTrue(surface.getCanCopy());
            assertTrue(surface.getCanRetry());
            int[] copies = {0};
            surface.copy(() -> { copies[0]++; assertEquals("answer only", surface.getResult().getCopyText()); });
            assertEquals(1, copies[0]);
        }
    }

    @Test public void emptyErrorCannotCopyAndRetryCollapsesThinkingWithoutChangingTheResult() {
        MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
        SummaryController.State error = state(SummaryController.Status.ERROR, "", "thinking", "safe error");
        surface.update(error);
        assertFalse(surface.getCanCopy());
        surface.toggleReasoning();
        assertTrue(surface.getReasoningExpanded());
        int[] retries = {0};
        surface.retry(() -> retries[0]++);
        assertEquals(1, retries[0]);
        assertFalse(surface.getReasoningExpanded());
        assertSame(error, surface.getResult());
    }

    @Test public void closingRejectsLateFramesAndActionsButPreservesExitContentUntilFinished() {
        MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
        SummaryController.State visible = state(SummaryController.Status.SUCCESS, "closing answer", "thinking", "");
        surface.update(visible);
        surface.requestDismiss();
        assertFalse(surface.getShow());
        assertSame(visible, surface.getResult());
        surface.update(state(SummaryController.Status.LOADING, "late answer", "late thinking", ""));
        assertSame(visible, surface.getResult());
        int[] actions = {0};
        surface.retry(() -> actions[0]++);
        surface.copy(() -> actions[0]++);
        surface.toggleReasoning();
        assertEquals(0, actions[0]);
        assertFalse(surface.getCanRetry());
        assertFalse(surface.getCanCopy());
        surface.finishDismiss(() -> actions[0]++);
        surface.finishDismiss(() -> actions[0]++);
        assertEquals(1, actions[0]);
        assertNull(surface.getResult());
        assertFalse(surface.getReasoningExpanded());
        surface.update(visible);
        assertNull(surface.getResult());
    }

    @Test public void stopDestroyAndWindowDismissShareOneDismissCallback() {
        MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
        int[] dismissals = {0};
        Runnable dismiss = () -> dismissals[0]++;
        surface.notifyDismissOnce(dismiss);
        surface.notifyDismissOnce(dismiss);
        surface.notifyDismissOnce(dismiss);
        assertEquals(1, dismissals[0]);
    }

    @Test public void outsideThenStopAndDestroyCloseTheSurfaceAndCancelOnceEvenDuringStreaming() {
        for (SummaryController.Status status : new SummaryController.Status[]{
                SummaryController.Status.LOADING, SummaryController.Status.SUCCESS, SummaryController.Status.ERROR}) {
            MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
            SummaryController.State last = state(status, "visible", "reasoning", "");
            surface.update(last);
            int[] calls = {0, 0};
            Runnable owner = () -> {
                assertFalse("Hide before notifying the controller", surface.getShow());
                calls[0]++;
                surface.requestDismiss(); // The controller can synchronously call back into the surface.
                surface.update(state(SummaryController.Status.IDLE, "", "", ""));
            };
            surface.notifyDismissOnce(owner);
            assertFalse(surface.getShow());
            assertSame(last, surface.getResult());
            surface.notifyDismissOnce(owner);
            surface.finishDismiss(() -> calls[1]++);
            surface.notifyDismissOnce(owner);
            surface.finishDismiss(() -> calls[1]++);
            assertArrayEquals(new int[]{1, 1}, calls);
            assertNull(surface.getResult());
        }
    }

    @Test public void initialShowRunsOnceAndFinishedCannotRunBeforeARealClose() {
        MiuixAiSummarySurfaceState surface = new MiuixAiSummarySurfaceState();
        assertTrue(surface.markShown());
        assertFalse(surface.markShown());
        int[] cleanups = {0};
        surface.finishDismiss(() -> cleanups[0]++);
        assertEquals(0, cleanups[0]);
        surface.requestDismiss();
        assertFalse(surface.markShown());
        surface.finishDismiss(() -> cleanups[0]++);
        assertEquals(1, cleanups[0]);
    }
}
