package sp.phone.mvp.presenter;

import static org.junit.Assert.*;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.param.TopicListParam;

public class TopicRemovalBoundaryTest {
    private TopicListPresenterBoundary flow;
    private TopicListParam favorite;
    private ThreadPageInfo row;

    @Before public void setUp() throws Exception {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            @Override public void executeOnDiskIO(Runnable runnable) { runnable.run(); }
            @Override public void postToMainThread(Runnable runnable) { runnable.run(); }
            @Override public boolean isMainThread() { return true; }
        });
        flow = new TopicListPresenterBoundary();
        favorite = new TopicListParam();
        favorite.favor = 1;
        row = topic(71);
    }

    @After public void tearDown() { ArchTaskExecutor.getInstance().setDelegate(null); }

    @Test public void favoriteFailureDoesNotPreventLoadingTheNextPage() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        flow.removal(0).onError("favorite failed");
        assertEquals("favorite failed", flow.removalError().getValue());
        assertNull(flow.error().getValue());
        assertNull(flow.removed().getValue());
        assertEquals(List.of(row), flow.first().getValue().getThreadPageList());
        flow.append(2, favorite);
        assertEquals(2, flow.page(1));
        TopicListInfo next = page(topic(72));
        flow.callback(1).onSuccess(next);
        assertSame(next, flow.next().getValue());
    }

    @Test public void cacheFailureDoesNotRemoveTheRowOrBecomeAPageFailure() throws Exception {
        TopicListParam cache = new TopicListParam();
        cache.loadCache = true;
        open(cache, row);
        flow.removeCache(row);
        flow.removal(0).onError("cache failed");
        assertEquals("cache failed", flow.removalError().getValue());
        assertEquals(List.of(row), flow.first().getValue().getThreadPageList());
        assertNull(flow.removed().getValue());
        assertNull(flow.error().getValue());
    }

    @Test public void retryingRemovalClearsOnlyItsOwnFailure() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        flow.removal(0).onError("favorite failed");
        flow.append(2, favorite);
        flow.callback(1).onError("load failed");
        flow.removeFavorite(row);
        assertNull(flow.removalError().getValue());
        assertEquals("load failed", flow.error().getValue());
        flow.removal(1).onSuccess("removed");
        assertSame(row, flow.removed().getValue());
        assertTrue(flow.first().getValue().getThreadPageList().isEmpty());
        assertEquals("load failed", flow.error().getValue());
    }

    @Test public void oldAccountSuccessCannotRemoveTheSameTopicFromTheNewAccount() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        flow.rotateAccount();
        ThreadPageInfo newRow = topic(71);
        open(favorite, newRow);
        flow.removal(0).onSuccess("removed in old account");
        assertEquals(List.of(newRow), flow.first().getValue().getThreadPageList());
        assertNull(flow.removed().getValue());
    }

    @Test public void oldAccountFailureCannotReplaceCurrentRemovalFeedback() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        flow.rotateAccount();
        ThreadPageInfo newRow = topic(71);
        open(favorite, newRow);
        flow.removeFavorite(newRow);
        flow.removal(1).onError("current failure");
        flow.removal(0).onError("old failure");
        assertEquals("current failure", flow.removalError().getValue());
    }

    @Test public void confirmedRemovalFromAnOldBoardCannotRemoveTheSameTopicFromTheNewBoard() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        TopicListParam anotherBoard = new TopicListParam();
        anotherBoard.fid = 88;
        ThreadPageInfo sameTopic = topic(71);
        open(anotherBoard, sameTopic);
        flow.removal(0).onSuccess("removed from old board");
        assertEquals(List.of(sameTopic), flow.first().getValue().getThreadPageList());
        assertNull(flow.removed().getValue());
    }

    @Test public void replacingTheAccountClearsUnconsumedRemovalFeedback() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        flow.removal(0).onError("old failure");
        flow.rotateAccount();
        flow.bind(favorite);
        assertNull(flow.removalError().getValue());
    }

    @Test public void confirmationAfterAnAccountSwitchDoesNotSendARemoval() throws Exception {
        open(favorite, row);
        flow.rotateAccount();
        flow.removeFavorite(row);
        assertEquals(0, flow.removalCount());
    }

    @Test public void sameAccountRefreshDoesNotInvalidateAConfirmedRemoval() throws Exception {
        open(favorite, row);
        flow.removeFavorite(row);
        open(favorite, topic(71));
        flow.removal(0).onSuccess("removed");
        assertTrue(flow.first().getValue().getThreadPageList().isEmpty());
        assertSame(row, flow.removed().getValue());
    }

    private void open(TopicListParam source, ThreadPageInfo topic) throws Exception {
        int request = flow.requestCount();
        flow.load(1, source);
        flow.callback(request).onSuccess(page(topic));
    }

    private static TopicListInfo page(ThreadPageInfo row) {
        TopicListInfo page = new TopicListInfo();
        page.addThreadPage(row);
        return page;
    }

    private static ThreadPageInfo topic(int tid) {
        ThreadPageInfo row = new ThreadPageInfo();
        row.setTid(tid);
        return row;
    }
}
