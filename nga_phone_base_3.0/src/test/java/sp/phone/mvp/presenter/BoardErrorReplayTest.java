package sp.phone.mvp.presenter;

import static org.junit.Assert.*;
import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Runs verbatim current Presenter request/callback methods and Fragment LiveData observers with
 * real LifecycleRegistry/MutableLiveData, destroying and recreating a view owner. Only external
 * requests and Android drawing/adapter operations are recording boundaries. Not device rotation.
 */
public class BoardErrorReplayTest {
    private static Class<?> fixture;
    private Object flow;

    @BeforeClass public static void compileCurrentProductionBoundary() throws Exception {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) root = root.getParent();
        assertNotNull(root);
        String presenter = Files.readString(root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/mvp/presenter/TopicListPresenter.java"));
        String fragment = Files.readString(root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/ui/fragment/TopicSearchFragment.java"));
        String callback = presenter.substring(presenter.indexOf("    private OnHttpCallBack<TopicListInfo> mCallBack ="),
                presenter.indexOf("    private OnHttpCallBack<TopicListInfo> mNextPageCallBack ="));
        String observers = fragment.substring(fragment.indexOf("        mPresenter.getFirstTopicList().observe("),
                fragment.indexOf("        ToolbarUtils.setOnTitleClickListener(", fragment.indexOf("        mPresenter.getFirstTopicList().observe(")));
        String methods = method(presenter, "public void setBoardSwitching(") + method(presenter, "public void setRequestParam(")
                + method(presenter, "public void loadPage(");
        String code = SHELL.replace("/* PRODUCTION_CALLBACK */", callback).replace("/* PRODUCTION_REQUEST_METHODS */", methods)
                .replace("/* PRODUCTION_OBSERVERS */", observers);
        Path scratch = Paths.get(System.getProperty("user.home"), ".hermes", "cache", "scratch");
        Files.createDirectories(scratch);
        Path work = Files.createTempDirectory(scratch, "nga-error-replay-");
        Path source = work.resolve("fixture/BoardReplay.java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, code);
        Path classes = Files.createDirectories(work.resolve("classes"));
        Set<Path> paths = new LinkedHashSet<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) if (!entry.isEmpty()) paths.add(Paths.get(entry));
        for (ClassLoader loader = BoardErrorReplayTest.class.getClassLoader(); loader != null; loader = loader.getParent()) {
            if (loader instanceof URLClassLoader urls) for (URL u : urls.getURLs()) if (u.getProtocol().equals("file")) paths.add(Paths.get(u.toURI()));
        }
        for (Class<?> type : List.of(androidx.lifecycle.MutableLiveData.class, androidx.lifecycle.LifecycleRegistry.class,
                BoardRequestFence.class, sp.phone.param.TopicListParam.class, gov.anzong.androidnga.http.OnHttpCallBack.class, kotlin.Unit.class)) {
            paths.add(Paths.get(type.getProtectionDomain().getCodeSource().getLocation().toURI()));
        }
        List<String> command = new ArrayList<>(List.of(Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-proc:none", "-classpath", String.join(File.pathSeparator, paths.stream().map(Path::toString).toList()),
                "-d", classes.toString(), source.toString()));
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(compilation.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("Boundary compile failure is not behavior RED: " + output, 0, compilation.waitFor());
        fixture = new URLClassLoader(new URL[]{classes.toUri().toURL()}, BoardErrorReplayTest.class.getClassLoader()).loadClass("fixture.BoardReplay");
    }

    private static String method(String source, String declaration) {
        int start = source.indexOf(declaration);
        assertTrue(start >= 0);
        int opening = source.indexOf('{', start), depth = 1, end = opening + 1;
        for (; end < source.length() && depth > 0; end++) {
            if (source.charAt(end) == '{') depth++;
            else if (source.charAt(end) == '}') depth--;
        }
        assertEquals(0, depth);
        return source.substring(start, end) + "\n";
    }

    @Before public void mainThreadBoundary() throws Exception {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            public void executeOnDiskIO(Runnable runnable) { runnable.run(); }
            public void postToMainThread(Runnable runnable) { runnable.run(); }
            public boolean isMainThread() { return true; }
        });
        flow = fixture.getConstructor().newInstance();
    }
    @After public void cleanUp() throws Exception {
        try { invoke("detach"); } finally { ArchTaskExecutor.getInstance().setDelegate(null); }
    }
    private Object invoke(String name) throws Exception { return fixture.getMethod(name).invoke(flow); }
    private int number(String name) throws Exception { return (Integer) invoke(name); }

    @Test public void failedHomeRetrySuccessThenPendingChildAndViewRecreationCannotReplayTheHomeError() throws Exception {
        invoke("enableBoard"); invoke("loadHome"); invoke("attach"); invoke("failCurrent");
        assertEquals(1, number("loaded"));
        invoke("retryHome"); invoke("succeedCurrent"); invoke("loadChild");
        invoke("detach"); invoke("attach");
        assertEquals("Historical LiveData error must not complete a new source on recreated view", 0, number("loaded"));
        assertEquals("Historical errors and null clear markers cannot replay a toast", 0, number("toasts"));
        invoke("succeedCurrent");
        assertEquals(1, number("loaded"));
        assertEquals(1, number("rows"));
    }

    @Test public void retryClearsErrorBeforeRefreshingTrueAndNullClearCannotMarkLoaded() throws Exception {
        invoke("enableBoard"); invoke("loadHome"); invoke("attach"); invoke("failCurrent");
        int completed = number("loaded");
        invoke("watchRefresh"); invoke("retryHome");
        assertEquals("Refresh observers must never see the previous attempt's error", 0, number("staleAtRefresh"));
        assertEquals("Null is a reset, not a terminal receipt", completed, number("loaded"));
    }

    @Test public void retainedPresenterReinitializationClearsErrorBeforeNewObserversRegister() throws Exception {
        invoke("enableBoard"); invoke("loadHome"); invoke("failCurrent");
        invoke("enableBoard"); invoke("attach");
        assertEquals(0, number("loaded"));
        assertEquals(0, number("toasts"));
    }

    @Test public void actualCurrentFailureStillCompletesWhileOldGenerationFailureIsRejected() throws Exception {
        invoke("enableBoard"); invoke("loadHome"); invoke("rememberOld"); invoke("loadChild"); invoke("attach");
        invoke("failOld");
        assertEquals(0, number("loaded"));
        invoke("failCurrent");
        assertEquals(1, number("loaded"));
        assertEquals(1, number("toasts"));
    }

    @Test public void nonBoardRequestsKeepTheirOriginalRetainedErrorContract() throws Exception {
        invoke("loadHome"); invoke("failCurrent"); invoke("loadChild");
        assertEquals("current failure", invoke("error"));
    }

    private static final String SHELL = """
        package fixture;
        import androidx.lifecycle.*;
        import gov.anzong.androidnga.http.OnHttpCallBack;
        import sp.phone.mvp.model.entity.TopicListInfo;
        import sp.phone.param.TopicListParam;
        import sp.phone.mvp.presenter.BoardRequestFence;
        public final class BoardReplay {
            private boolean mBoardSwitching;
            private final Object account = new Object();
            private final BoardRequestFence mBoardFence = new BoardRequestFence(() -> account);
            private final MutableLiveData<TopicListInfo> mFirstTopicList = new MutableLiveData<>();
            private final MutableLiveData<TopicListInfo> mNextTopicList = new MutableLiveData<>();
            private final MutableLiveData<String> mErrorMsg = new MutableLiveData<>();
            private final MutableLiveData<Boolean> mRefreshingState = new MutableLiveData<>(false);
            private TopicListParam mRequestParam;
            private final Model mBaseModel = new Model();
            private final TopicListInfo twentyFourList = new TopicListInfo();
            private int twentyFourPageCount = 5, pageQueriedCounter;
            private OnHttpCallBack<TopicListInfo> mTwentyFourCallBack;
            /* PRODUCTION_CALLBACK */
            /* PRODUCTION_REQUEST_METHODS */
            private final BoardReplay mPresenter = this;
            private Owner owner;
            private Ui mMiuix = new Ui();
            private int toastCount, rowCount, staleRefreshes;
            public MutableLiveData<TopicListInfo> getFirstTopicList() { return mFirstTopicList; }
            public MutableLiveData<TopicListInfo> getNextTopicList() { return mNextTopicList; }
            public MutableLiveData<String> getErrorMsg() { return mErrorMsg; }
            public MutableLiveData<Boolean> isRefreshing() { return mRefreshingState; }
            private LifecycleOwner getViewLifecycleOwner() { return owner; }
            public void attach() {
                owner = new Owner(); owner.registry.setCurrentState(Lifecycle.State.STARTED);
                mMiuix = new Ui(); toastCount = 0; rowCount = 0;
                /* PRODUCTION_OBSERVERS */
            }
            public void detach() { if (owner != null) { owner.registry.setCurrentState(Lifecycle.State.DESTROYED); owner = null; } }
            public void enableBoard() { setBoardSwitching(true); }
            private TopicListParam param(int id) { TopicListParam p = new TopicListParam(); p.fid = id; return p; }
            public void loadHome() { TopicListParam p = param(8); setRequestParam(p); loadPage(1, p); }
            public void retryHome() { loadPage(1, mRequestParam); }
            public void loadChild() { TopicListParam p = param(123); setRequestParam(p); loadPage(1, p); }
            public void failCurrent() { mBaseModel.current.onError("current failure"); }
            public void succeedCurrent() { mBaseModel.current.onSuccess(new TopicListInfo()); }
            private OnHttpCallBack<TopicListInfo> old;
            public void rememberOld() { old = mBaseModel.current; }
            public void failOld() { old.onError("old failure"); }
            public void watchRefresh() { mRefreshingState.observeForever(value -> { if (Boolean.TRUE.equals(value) && mErrorMsg.getValue() != null) staleRefreshes++; }); }
            public int staleAtRefresh() { return staleRefreshes; }
            public String error() { return mErrorMsg.getValue(); }
            public int loaded() { return mMiuix.completions; }
            public int toasts() { return toastCount; }
            public int rows() { return rowCount; }
            private void scrollTo(int index) { }
            private void clearData() { rowCount = 0; }
            private void setData(TopicListInfo value) { rowCount++; }
            private void showToast(String message) { toastCount++; }
            private void setNextPageEnabled(boolean value) { }
            private void setRefreshing(boolean value) { }
            private void hideLoadingView() { }
            private static final class Owner implements LifecycleOwner {
                final LifecycleRegistry registry = new LifecycleRegistry(this);
                public Lifecycle getLifecycle() { return registry; }
            }
            private static final class Ui {
                int completions;
                void markLoaded() { completions++; }
                void setRefreshing(boolean value) { }
            }
            private static final class Model {
                OnHttpCallBack<TopicListInfo> current;
                void loadTopicList(int page, TopicListParam p, OnHttpCallBack<TopicListInfo> callback) { current = callback; }
                void loadTwentyFourList(TopicListParam p, OnHttpCallBack<TopicListInfo> callback, int count) { throw new AssertionError("out of scope"); }
            }
        }
        """;
}
