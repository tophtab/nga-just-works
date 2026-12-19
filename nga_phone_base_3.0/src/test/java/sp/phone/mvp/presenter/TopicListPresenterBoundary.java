package sp.phone.mvp.presenter;

import static org.junit.Assert.*;

import androidx.lifecycle.MutableLiveData;
import gov.anzong.androidnga.http.OnHttpCallBack;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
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
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.entity.TopicListInfo;
import sp.phone.param.TopicListParam;

/**
 * Compiles the complete current Presenter and fence, not a copied reducer. Only the model's
 * transport and the existing account-session provider are recording JVM boundaries. LiveData,
 * ViewModel, request DTOs and all Presenter methods remain production code. No Android drawing.
 */
final class TopicListPresenterBoundary {
    private static URLClassLoader loader;
    private static Class<?> presenterType;
    private static Class<?> modelType;
    private static Class<?> sessionType;
    final Object presenter;

    static synchronized void compile() throws Exception {
        if (presenterType != null) return;
        Path root = Paths.get("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main"))) root = root.getParent();
        assertNotNull("Cannot locate current production sources", root);
        Path work = Files.createTempDirectory(Files.createDirectories(root.resolve(".temp/w06")), "presenter-");
        Path model = write(work, "sp/phone/mvp/model/TopicListModel.java", MODEL);
        Path session = write(work, "sp/phone/task/SubBoardSubscriptionOperations.java", SESSION);
        Path toast = write(work, "gov/anzong/androidnga/base/util/ToastUtils.java", TOAST);
        Path classes = Files.createDirectories(work.resolve("classes"));
        Set<Path> paths = new LinkedHashSet<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.isEmpty()) paths.add(Paths.get(entry));
        }
        for (ClassLoader current = TopicListPresenterBoundary.class.getClassLoader(); current != null; current = current.getParent()) {
            if (current instanceof URLClassLoader urls) {
                for (URL url : urls.getURLs()) if (url.getProtocol().equals("file")) paths.add(Paths.get(url.toURI()));
            }
        }
        for (String name : List.of("sp.phone.mvp.presenter.TopicListPresenter", "sp.phone.param.TopicListParam",
                "gov.anzong.androidnga.base.util.ContextUtils", "gov.anzong.androidnga.activity.compose.board.ForumBoardViewModel",
                "androidx.lifecycle.MutableLiveData", "androidx.lifecycle.ViewModel", "androidx.fragment.app.Fragment",
                "gov.anzong.androidnga.http.OnHttpCallBack",
                "com.justwen.androidnga.base.router.RouteRequest", "kotlin.Unit")) {
            Class<?> type = Class.forName(name, false, TopicListPresenterBoundary.class.getClassLoader());
            if (type.getProtectionDomain().getCodeSource() != null) {
                paths.add(Paths.get(type.getProtectionDomain().getCodeSource().getLocation().toURI()));
            }
        }
        List<String> command = new ArrayList<>(List.of(Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-proc:none", "-sourcepath", work.toString(), "-classpath",
                String.join(File.pathSeparator, paths.stream().map(Path::toString).toList()), "-d", classes.toString(),
                root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/mvp/presenter/TopicListPresenter.java").toString(),
                root.resolve("nga_phone_base_3.0/src/main/java/sp/phone/mvp/presenter/BoardRequestFence.java").toString(),
                model.toString(), session.toString(), toast.toString()));
        Files.writeString(work.resolve("command.txt"), String.join("\n", command));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = process.waitFor();
        Files.writeString(work.resolve("compile.log"), output + "\nexit=" + exit + "\n");
        assertEquals("Boundary compile failure is not behavior RED: " + output, 0, exit);
        loader = new URLClassLoader(new URL[]{classes.toUri().toURL()}, TopicListPresenterBoundary.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                synchronized (this) {
                    if (name.startsWith("sp.phone.mvp.presenter.TopicListPresenter")
                            || name.startsWith("sp.phone.mvp.presenter.BoardRequestFence")
                            || name.startsWith("sp.phone.mvp.model.TopicListModel")
                            || name.startsWith("sp.phone.task.SubBoardSubscriptionOperations")
                            || name.equals("gov.anzong.androidnga.base.util.ToastUtils")) {
                        Class<?> found = findLoadedClass(name);
                        if (found == null) found = findClass(name);
                        if (resolve) resolveClass(found);
                        return found;
                    }
                    return super.loadClass(name, resolve);
                }
            }
        };
        presenterType = loader.loadClass("sp.phone.mvp.presenter.TopicListPresenter");
        modelType = loader.loadClass("sp.phone.mvp.model.TopicListModel");
        sessionType = loader.loadClass("sp.phone.task.SubBoardSubscriptionOperations");
    }

    private static Path write(Path root, String name, String code) throws Exception {
        Path file = root.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, code);
        return file;
    }

    TopicListPresenterBoundary() throws Exception {
        compile();
        modelType.getMethod("reset").invoke(null);
        sessionType.getMethod("reset").invoke(null);
        presenter = presenterType.getConstructor().newInstance();
    }

    Object call(String name, Class<?>[] parameters, Object... values) throws Exception {
        try {
            return presenterType.getMethod(name, parameters).invoke(presenter, values);
        } catch (NoSuchMethodException missing) {
            throw new AssertionError("Presenter is missing required public API " + name, missing);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            if (failure.getCause() instanceof Exception error) throw error;
            throw failure;
        }
    }

    Object call(String name) throws Exception { return call(name, new Class<?>[0]); }
    void bind(TopicListParam param) throws Exception { call("setRequestParam", new Class<?>[]{TopicListParam.class}, param); }
    void enableBoard() throws Exception { call("setBoardSwitching", new Class<?>[]{boolean.class}, true); }
    void load(int page, TopicListParam param) throws Exception {
        call("loadPage", new Class<?>[]{int.class, TopicListParam.class}, page, param);
    }
    void append(int page, TopicListParam param) throws Exception {
        call("loadNextPage", new Class<?>[]{int.class, TopicListParam.class}, page, param);
    }
    void retry() throws Exception { call("retryFailedPage"); }
    boolean loading() throws Exception { return (Boolean) call("isPageLoading"); }
    boolean appending() throws Exception { return (Boolean) call("isAppending"); }
    int failedPage() throws Exception { return (Integer) call("getFailedPage"); }
    int requestCount() throws Exception { return (Integer) modelType.getMethod("requestCount").invoke(null); }
    int page(int index) throws Exception { return (Integer) modelType.getMethod("page", int.class).invoke(null, index); }
    String kind(int index) throws Exception { return (String) modelType.getMethod("kind", int.class).invoke(null, index); }
    TopicListParam param(int index) throws Exception {
        return (TopicListParam) modelType.getMethod("param", int.class).invoke(null, index);
    }
    @SuppressWarnings("unchecked") OnHttpCallBack<TopicListInfo> callback(int index) throws Exception {
        return (OnHttpCallBack<TopicListInfo>) modelType.getMethod("callback", int.class).invoke(null, index);
    }
    void removeFavorite(ThreadPageInfo row) throws Exception {
        call("removeTopic", new Class<?>[]{ThreadPageInfo.class, int.class}, row, 0);
    }
    void removeCache(ThreadPageInfo row) throws Exception {
        call("removeCacheTopic", new Class<?>[]{ThreadPageInfo.class}, row);
    }
    int removalCount() throws Exception { return (Integer) modelType.getMethod("removalCount").invoke(null); }
    @SuppressWarnings("unchecked") OnHttpCallBack<String> removal(int index) throws Exception {
        return (OnHttpCallBack<String>) modelType.getMethod("removal", int.class).invoke(null, index);
    }
    @SuppressWarnings("unchecked") MutableLiveData<String> removalError() throws Exception {
        return (MutableLiveData<String>) call("getRemovalError");
    }
    @SuppressWarnings("unchecked") MutableLiveData<ThreadPageInfo> removed() throws Exception {
        return (MutableLiveData<ThreadPageInfo>) call("getRemovedTopic");
    }
    void rotateAccount() throws Exception { sessionType.getMethod("rotate").invoke(null); }
    void accountReady(boolean ready) throws Exception { sessionType.getMethod("ready", boolean.class).invoke(null, ready); }
    void throwOnNextRequest() throws Exception { modelType.getMethod("throwNext").invoke(null); }
    @SuppressWarnings("unchecked") MutableLiveData<String> error() throws Exception {
        return (MutableLiveData<String>) call("getErrorMsg");
    }
    @SuppressWarnings("unchecked") MutableLiveData<Boolean> refreshing() throws Exception {
        return (MutableLiveData<Boolean>) call("isRefreshing");
    }
    @SuppressWarnings("unchecked") MutableLiveData<TopicListInfo> first() throws Exception {
        return (MutableLiveData<TopicListInfo>) call("getFirstTopicList");
    }
    @SuppressWarnings("unchecked") MutableLiveData<TopicListInfo> next() throws Exception {
        return (MutableLiveData<TopicListInfo>) call("getNextTopicList");
    }

    private static final String MODEL = """
        package sp.phone.mvp.model;
        import java.util.*;
        import gov.anzong.androidnga.http.OnHttpCallBack;
        import sp.phone.mvp.model.entity.*;
        import sp.phone.param.TopicListParam;
        public class TopicListModel {
            private record Request(int page, TopicListParam param, String kind, OnHttpCallBack<TopicListInfo> callback) {}
            private static final List<Request> requests = new ArrayList<>();
            private static final List<OnHttpCallBack<String>> removals = new ArrayList<>();
            private static boolean shouldThrow;
            public TopicListModel() {}
            public static void reset() { requests.clear(); removals.clear(); shouldThrow = false; }
            public static int requestCount() { return requests.size(); }
            public static int page(int index) { return requests.get(index).page(); }
            public static String kind(int index) { return requests.get(index).kind(); }
            public static TopicListParam param(int index) { return requests.get(index).param(); }
            public static OnHttpCallBack<TopicListInfo> callback(int index) { return requests.get(index).callback(); }
            public static void throwNext() { shouldThrow = true; }
            private void record(int page, TopicListParam param, String kind, OnHttpCallBack<TopicListInfo> callback) {
                if (shouldThrow) { shouldThrow = false; throw new IllegalStateException("transport setup failed"); }
                requests.add(new Request(page, param, kind, callback));
            }
            public void loadTopicList(int page, TopicListParam param, OnHttpCallBack<TopicListInfo> callback) {
                record(page, param, "network", callback);
            }
            public void loadTwentyFourList(TopicListParam param, OnHttpCallBack<TopicListInfo> callback, int count) {
                record(1, param, "hot", callback);
            }
            public void loadCache(OnHttpCallBack<TopicListInfo> callback) { record(1, null, "cache", callback); }
            public static int removalCount() { return removals.size(); }
            public static OnHttpCallBack<String> removal(int index) { return removals.get(index); }
            public void removeTopic(ThreadPageInfo info, OnHttpCallBack<String> callback) { removals.add(callback); }
            public void removeCacheTopic(ThreadPageInfo info, OnHttpCallBack<String> callback) { removals.add(callback); }
            public void importCacheArchive(android.content.Context context, android.net.Uri uri, Runnable onSuccess, Runnable onError) {}
            public void detach() {}
        }
        """;

    private static final String SESSION = """
        package sp.phone.task;
        public final class SubBoardSubscriptionOperations {
            public static final class Session {}
            private static Session current = new Session();
            private static boolean ready = true;
            public static Session session() { return current; }
            public static boolean isCurrent(Session session) { return ready && session == current; }
            public static void reset() { current = new Session(); ready = true; }
            public static void rotate() { current = new Session(); }
            public static void ready(boolean value) { ready = value; }
        }
        """;

    private static final String TOAST = """
        package gov.anzong.androidnga.base.util;
        public final class ToastUtils {
            public static void show(CharSequence text) {}
            public static void showToast(CharSequence text) {}
            public static void success(CharSequence text) {}
            public static void error(CharSequence text) {}
            public static void warn(CharSequence text) {}
        }
        """;
}
