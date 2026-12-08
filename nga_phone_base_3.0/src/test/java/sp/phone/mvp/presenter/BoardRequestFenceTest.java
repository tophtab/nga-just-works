package sp.phone.mvp.presenter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import gov.anzong.androidnga.http.OnHttpCallBack;

/** Real production receipt fence and callbacks, with explicit late-result/error positive controls. */
public class BoardRequestFenceTest {
    @Test public void supersededSuccessAndBothErrorFormsCannotReachTheNewBoard() {
        Object[] owner = {new Object()};
        BoardRequestFence fence = new BoardRequestFence(() -> owner[0]);
        List<String> seen = new ArrayList<>();
        OnHttpCallBack<String> sink = sink(seen);
        OnHttpCallBack<String> a = fence.guard(sink);
        fence.invalidate();
        OnHttpCallBack<String> b = fence.guard(sink);
        a.onSuccess("old"); a.onError("old error"); a.onError("old failure", new Exception("old"));
        assertTrue(seen.isEmpty());
        b.onSuccess("new"); b.onError("new error"); b.onError("new failure", new Exception("new"));
        assertEquals(List.of("new", "new error", "new failure"), seen);
    }

    @Test public void accountRotationAndSameRouteReturnStillRejectAnOldReceipt() {
        Object[] owner = {new Object()};
        BoardRequestFence fence = new BoardRequestFence(() -> owner[0]);
        List<String> seen = new ArrayList<>();
        OnHttpCallBack<String> a = fence.guard(sink(seen));
        owner[0] = new Object();
        a.onSuccess("old account");
        assertTrue(seen.isEmpty());
        OnHttpCallBack<String> b = fence.guard(sink(seen));
        fence.invalidate(); fence.invalidate(); // A -> B -> A remains a new generation.
        b.onSuccess("old same route");
        assertTrue(seen.isEmpty());
        fence.guard(sink(seen)).onSuccess("current");
        assertEquals(List.of("current"), seen);
    }

    @Test public void currentPagesCanShareOneGenerationUntilDeparture() {
        Object owner = new Object();
        BoardRequestFence fence = new BoardRequestFence(() -> owner);
        List<String> seen = new ArrayList<>();
        OnHttpCallBack<String> first = fence.guard(sink(seen));
        OnHttpCallBack<String> next = fence.guard(sink(seen));
        first.onSuccess("first"); next.onSuccess("next");
        assertEquals(List.of("first", "next"), seen);
        fence.invalidate(); next.onSuccess("late append");
        assertEquals(List.of("first", "next"), seen);
    }

    private static OnHttpCallBack<String> sink(List<String> seen) {
        return new OnHttpCallBack<>() {
            public void onSuccess(String value) { seen.add(value); }
            public void onError(String value) { seen.add(value); }
            public void onError(String value, Throwable failure) { seen.add(value); }
        };
    }
}
