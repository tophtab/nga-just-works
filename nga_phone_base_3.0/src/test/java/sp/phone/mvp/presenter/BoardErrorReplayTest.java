package sp.phone.mvp.presenter;

import static org.junit.Assert.*;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.Observer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.param.TopicListParam;

/** Current presenter receipts and real Lifecycle/LiveData behavior at Java view boundaries. */
public class BoardErrorReplayTest {
    private static Path root;
    private TopicListPresenterBoundary flow;
    private Owner owner;
    private final List<String> errors = new ArrayList<>();
    private final List<TopicListInfo> firstPages = new ArrayList<>();

    @BeforeClass public static void compileCurrentPresenter() throws Exception {
        root = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) root = root.getParent();
        assertNotNull("Cannot locate current production sources", root);
        TopicListPresenterBoundary.compile();
    }

    @Before public void mainThreadBoundary() throws Exception {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            @Override public void executeOnDiskIO(Runnable runnable) { runnable.run(); }
            @Override public void postToMainThread(Runnable runnable) { runnable.run(); }
            @Override public boolean isMainThread() { return true; }
        });
        flow = new TopicListPresenterBoundary();
        owner = new Owner();
        flow.error().observe(owner, errors::add);
        flow.first().observe(owner, firstPages::add);
    }

    @After public void destroyViewAndResetMainThread() {
        if (owner != null) owner.registry.setCurrentState(Lifecycle.State.DESTROYED);
        ArchTaskExecutor.getInstance().setDelegate(null);
    }

    @Test public void resumeAfterAccountChangeReplacesThePendingPageAndIgnoresLateReceipts() throws Exception {
        TopicListParam home = board(8);
        flow.bind(home);
        owner.registry.addObserver((androidx.lifecycle.LifecycleObserver) flow.presenter);
        owner.registry.setCurrentState(Lifecycle.State.RESUMED);
        assertEquals(1, flow.requestCount());
        flow.callback(0).onSuccess(page(topic(1)));
        flow.append(2, home);
        owner.registry.setCurrentState(Lifecycle.State.STARTED);
        flow.rotateAccount();
        owner.registry.setCurrentState(Lifecycle.State.RESUMED);

        assertEquals("The previous account's append must not keep the new account busy", 3, flow.requestCount());
        assertEquals(1, flow.page(2));
        assertNull(flow.first().getValue());
        assertFalse(flow.appending());
        flow.callback(1).onError("retired account");
        flow.callback(1).onSuccess(page(topic(2)));
        assertTrue(flow.loading());
        assertNull(flow.error().getValue());
        assertNull(flow.next().getValue());
        TopicListInfo fresh = page(topic(3));
        flow.callback(2).onSuccess(fresh);
        assertSame(fresh, flow.first().getValue());
        assertFalse(flow.loading());
        owner.registry.setCurrentState(Lifecycle.State.STARTED);
        owner.registry.setCurrentState(Lifecycle.State.RESUMED);
        assertEquals("Returning without an account change must not refresh", 3, flow.requestCount());
    }

    @Test public void resumingWithAnotherAccountCannotRetryThePreviousFailure() throws Exception {
        TopicListParam home = board(8);
        flow.bind(home);
        owner.registry.addObserver((androidx.lifecycle.LifecycleObserver) flow.presenter);
        owner.registry.setCurrentState(Lifecycle.State.RESUMED);
        flow.callback(0).onSuccess(page(topic(1)));
        flow.append(2, home);
        flow.callback(1).onError("append failed");
        assertEquals(2, flow.failedPage());
        owner.registry.setCurrentState(Lifecycle.State.CREATED);
        flow.rotateAccount();
        flow.retry();
        assertEquals(2, flow.requestCount());
        owner.registry.setCurrentState(Lifecycle.State.RESUMED);
        assertEquals(0, flow.failedPage());
        assertNull(flow.error().getValue());
        assertNull(flow.first().getValue());
        assertEquals(3, flow.requestCount());
        assertEquals(1, flow.page(2));
    }

    @Test public void retryAndViewRecreationDoNotReplayThePreviousFailure() throws Exception {
        TopicListParam home = board(8);
        flow.bind(home);
        flow.load(1, home);
        flow.callback(0).onError("home failure");
        assertEquals(List.of("home failure"), errors.stream().filter(java.util.Objects::nonNull).toList());
        assertEquals(1, flow.failedPage());

        flow.retry();
        assertEquals(0, flow.failedPage());
        assertTrue(flow.loading());
        assertNull(flow.error().getValue());
        flow.callback(0).onError("stale home failure");
        assertNull("a superseded callback cannot restore a prior error", flow.error().getValue());

        owner.registry.setCurrentState(Lifecycle.State.DESTROYED);
        owner = new Owner();
        List<String> recreatedErrors = new ArrayList<>();
        flow.error().observe(owner, recreatedErrors::add);
        flow.first().observe(owner, firstPages::add);
        assertEquals(java.util.Collections.singletonList(null), recreatedErrors);
        assertTrue("the pending retry remains active after its view is recreated", flow.loading());

        TopicListInfo result = page(topic(101));
        flow.callback(1).onSuccess(result);
        assertSame(result, flow.first().getValue());
        assertSame(result, firstPages.get(firstPages.size() - 1));
        assertFalse(flow.loading());
        assertEquals(0, flow.failedPage());
    }

    @Test public void oldBoardFailureCannotChangeTheNewBoardAfterObserverRecreation() throws Exception {
        TopicListParam oldBoard = board(8);
        flow.bind(oldBoard);
        flow.load(1, oldBoard);
        flow.bind(board(88));
        TopicListParam newBoard = board(88);
        flow.load(1, newBoard);

        flow.callback(0).onError("old board failure");
        assertNull(flow.error().getValue());
        assertTrue(flow.loading());
        assertEquals(0, flow.failedPage());

        owner.registry.setCurrentState(Lifecycle.State.DESTROYED);
        owner = new Owner();
        List<String> recreatedErrors = new ArrayList<>();
        flow.error().observe(owner, recreatedErrors::add);
        flow.callback(1).onError("new board failure");
        assertEquals(java.util.Collections.singletonList(null), recreatedErrors.subList(0, 1));
        assertEquals("new board failure", flow.error().getValue());
        assertFalse(flow.loading());
        assertEquals(1, flow.failedPage());
    }

    @Test public void actualKotlinHostBindsViewLifecycleAndRetriesTheFailedPage() throws Exception {
        String host = Files.readString(root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/ui/fragment/TopicListBaseFragment.kt"), StandardCharsets.UTF_8)
                .replaceAll("\\s+", "");
        assertTrue("The retained presenter must bind the restored route", host.contains("topicListPresenter.setRequestParam(mRequestParam)"));
        assertTrue("The new view must observe only while its view lifecycle is active", host.contains("mPresenter.errorMsg.observe(viewLifecycleOwner)"));
        assertTrue("Source invalidation must discard the prior account's rows before the next receipt",
                host.contains("mPresenter.firstTopicList.observe(viewLifecycleOwner){page->if(page==null){mAdapter.clear()}else{"));
        assertTrue("Only an actual page failure should update current load UI", host.contains("if(error!=null&&mPresenter.failedPage>0)renderLoadingState()"));
        assertTrue("Retry must use the presenter’s recorded failed page", host.contains("mPresenter.retryFailedPage()"));
        assertTrue("A pending request must remain single-flight at the real scroll callback", host.contains("if(!mPresenter.isPageLoading&&TopicListLoadUi.canAppend(mAdapter,mPresenter.failedPage)){mPresenter.loadNextPage(mAdapter.nextPage,mRequestParam)}"));
    }

    private static TopicListParam board(int fid) {
        TopicListParam param = new TopicListParam();
        param.fid = fid;
        return param;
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

    private static final class Owner implements LifecycleOwner {
        final LifecycleRegistry registry = new LifecycleRegistry(this);
        Owner() { registry.setCurrentState(Lifecycle.State.STARTED); }
        @Override public Lifecycle getLifecycle() { return registry; }
    }
}
