package sp.phone.mvp.presenter;

import static org.junit.Assert.*;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import androidx.lifecycle.Observer;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import sp.phone.param.TopicListParam;

/** Executable request/receipt behavior against the complete fresh-source Presenter. */
public class TopicListPresenterRequestTest {
    private TopicListPresenterBoundary flow;

    @BeforeClass public static void compileCurrentPresenter() throws Exception { TopicListPresenterBoundary.compile(); }
    @Before public void mainThread() throws Exception {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            public void executeOnDiskIO(Runnable runnable) { runnable.run(); }
            public void postToMainThread(Runnable runnable) { runnable.run(); }
            public boolean isMainThread() { return true; }
        });
        flow = new TopicListPresenterBoundary();
    }
    @After public void resetMainThread() { ArchTaskExecutor.getInstance().setDelegate(null); }

    @Test public void titlePullAndBottomEntriesShareOneInFlightOrdinaryRequest() throws Exception {
        TopicListParam param = board(8);
        flow.bind(param);
        flow.load(1, param);
        flow.load(1, param);
        flow.load(1, param);
        flow.append(2, param);
        flow.load(1, param);
        assertEquals("Hidden classic progress must not admit duplicate business requests", 1, flow.requestCount());
    }

    @Test public void newOrdinaryAttemptClearsRetainedFailureBeforeItsBusyEvent() throws Exception {
        TopicListParam param = board(8);
        flow.bind(param);
        flow.load(1, param);
        flow.callback(0).onError("first failure");
        assertEquals("first failure", flow.error().getValue());
        List<String> stale = new ArrayList<>();
        Observer<Boolean> observer = loading -> {
            try {
                if (Boolean.TRUE.equals(loading) && flow.error().getValue() != null) stale.add(flow.error().getValue());
            } catch (Exception error) { throw new AssertionError(error); }
        };
        flow.refreshing().observeForever(observer);
        try {
            flow.load(1, param);
            assertTrue("Refreshing observers must not replay an earlier failure", stale.isEmpty());
            assertNull("A recreated observer must not receive the old failure", flow.error().getValue());
            flow.callback(1).onSuccess(new sp.phone.mvp.model.entity.TopicListInfo());
            assertNull(flow.error().getValue());
        } finally { flow.refreshing().removeObserver(observer); }
    }

    private static TopicListParam board(int fid) {
        TopicListParam param = new TopicListParam();
        param.fid = fid;
        return param;
    }
}
