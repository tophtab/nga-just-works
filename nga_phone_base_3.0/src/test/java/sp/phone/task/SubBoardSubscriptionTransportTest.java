package sp.phone.task;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Actual task -> operation-local client -> real OkHttp request, with no sockets.
 * Android preferences/resources/account acquisition/logging are controlled boundaries.
 * Domains come verbatim from arrays.xml; the shared helper's real preference listener still
 * executes for the read-only policy comparison. Only the mutation gets the new transport.
 * A final application interceptor records then throws read time out before DNS. This is local
 * fault injection, not evidence of bytes sent or a claim about the user's online root cause.
 * Client policy is asserted independently. Snapshot tokens below are synthetic test data only.
 */
public class SubBoardSubscriptionTransportTest {
    private static URLClassLoader loader;
    private static Class<?> fixture;
    private static Path temporary;
    private static String[] domains;

    @BeforeClass
    public static void compileRealTransportBoundary() throws Exception {
        Path root = projectRoot();
        domains = domainPresets(root);
        Path scratch = Paths.get(System.getProperty("user.home"), ".hermes", "cache", "scratch");
        Files.createDirectories(scratch);
        temporary = Files.createTempDirectory(scratch, "nga-subscription-transport-");
        Path classes = Files.createDirectories(temporary.resolve("classes"));
        Set<Path> locations = runtimeLocations();
        String classpath = String.join(File.pathSeparator,
                locations.stream().map(Path::toString).toList());
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-proc:none", "-classpath", classpath,
                "-d", classes.toString()));
        Map<String, String> sources = frameworkBoundary();
        sources.put("fixture/SubscriptionTransport.java", FIXTURE);
        for (Map.Entry<String, String> entry : sources.entrySet()) {
            Path source = temporary.resolve(entry.getKey());
            Files.createDirectories(source.getParent());
            Files.writeString(source, entry.getValue());
            command.add(source.toString());
        }
        for (String source : List.of(
                "nga_phone_base_3.0/src/main/java/sp/phone/mvp/model/entity/Board.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/mvp/model/entity/SubBoard.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/task/SubBoardSubscriptionAction.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/task/SubBoardSubscriptionState.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/task/SubBoardSubscriptionOperations.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/task/SubscribeSubBoardTask.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/task/SubBoardSubscriptionClient.java",
                "nga_phone_base_3.0/src/main/java/sp/phone/rxjava/BaseSubscriber.java",
                "lib_base_common/src/main/java/gov/anzong/androidnga/common/util/ForumUtils.java",
                "lib_base_network/src/main/java/com/justwen/androidnga/base/network/retrofit/RetrofitHelper.java",
                "lib_base_network/src/main/java/com/justwen/androidnga/base/network/retrofit/RetrofitService.java",
                "lib_base_network/src/main/java/com/justwen/androidnga/base/network/retrofit/converter/JsonStringConvertFactory.java")) {
            command.add(root.resolve(source).toString());
        }
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String diagnostics = new String(compilation.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("Boundary compile failure is NOT behavior RED: " + diagnostics,
                0, compilation.waitFor());
        List<URL> urls = new ArrayList<>();
        urls.add(classes.toUri().toURL());
        for (Path location : locations) urls.add(location.toUri().toURL());
        // Separate singleton/preferences/Rx plugins from the older UI flow and other module tests.
        loader = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
        fixture = loader.loadClass("fixture.SubscriptionTransport");
    }

    @AfterClass
    public static void removeBoundary() throws Exception {
        if (loader != null) loader.close();
        if (temporary != null) try (var files = Files.walk(temporary)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }

    @Test
    public void unsubscribeFollowsFirstSelectedHttpsBaseInActualRequest() throws Exception {
        assertSelectedOrigin(1);
    }

    @Test
    public void unsubscribeFollowsSecondSelectedHttpsBaseInActualRequest() throws Exception {
        assertSelectedOrigin(4);
    }

    @Test
    public void actualPostRetainsQueryAndReversedTypeOneAction() throws Exception {
        for (int index : new int[]{1, 4}) for (int type : new int[]{0, 1, 2}) {
            for (boolean target : new boolean[]{false, true}) {
                Map<String, Object> result = probe(index, type, target);
                assertEquals(evidence(result), "POST", result.get("method"));
                assertEquals(evidence(result), "/nuke.php", result.get("path"));
                String action = type == 1 ? (target ? "del" : "add") : (target ? "add" : "del");
                assertEquals(evidence(result), "__lib=user_option&__act=set&raw=3&type=" + type
                        + "&__output=8&fid=8&" + action + "=" + (type == 1 ? "777" : "123"),
                        result.get("encodedQuery"));
                assertEquals("fields stay in the query, not a new form body: " + evidence(result),
                        0L, result.get("bodyBytes"));
                assertTrue("all internal replays must be blocked",bool(result,"oneShotBody"));
                assertEquals("Nga_Official", result.get("officialIdentity"));
                assertTrue("the compatibility browser UA must be present", bool(result, "hasUserAgent"));
                assertNoSocket(result);
            }
        }
    }

    @Test
    public void readTimeoutNeverReportsSuccessOrRepeatsMutation() throws Exception {
        for (int index : new int[]{1, 4}) for (int type : new int[]{0, 1}) {
            for (boolean target : new boolean[]{false, true}) {
                Map<String, Object> result = probe(index, type, target);
                assertEquals(evidence(result), 1, result.get("recordedRequests"));
                assertEquals(evidence(result), 1, result.get("callStarts"));
                assertEquals(evidence(result), 1, result.get("errors"));
                assertEquals("timeout must not invoke the saved-state success callback", 0, result.get("successes"));
                assertFalse("failure releases the real pending owner", bool(result, "pending"));
                assertEquals("the last confirmed bean value is retained", !target, result.get("checked"));
                assertNoSocket(result);
            }
        }
    }

    @Test
    public void readTimeoutReportsUnknownOutcomeInsteadOfBareTransportError() throws Exception {
        for (int type : new int[]{0, 1}) {
            Map<String, Object> result = probe(1, type, false);
            assertEquals(0, result.get("successes"));
            assertEquals(1, result.get("errors"));
            String error = (String) result.get("error");
            assertTrue("a possible-send write must surface UnknownOutcome/结果未知, not imply rejection; actual=" + error,
                    error != null && error.contains("结果未知"));
            assertNoSocket(result);
        }
    }

    @Test
    public void mutationClientDisablesAutomaticConnectionRetry() throws Exception {
        Map<String, Object> result = probe(1, 0, false);
        assertFalse("one interceptor invocation does not prove no retry; production client policy: " + evidence(result),
                bool(result, "retryOnConnectionFailure"));
        assertNoSocket(result);
    }

    @Test
    public void mutationClientDisablesAutomaticRedirects() throws Exception {
        Map<String, Object> result = probe(4, 1, false);
        assertFalse("each redirect is a new authenticated boundary; followRedirects="
                        + result.get("followRedirects") + ", followSslRedirects=" + result.get("followSslRedirects"),
                bool(result, "followRedirects") || bool(result, "followSslRedirects"));
        assertNoSocket(result);
    }

    @Test
    public void mutationClientDoesNotExpandSharedTimeouts() throws Exception {
        Map<String, Object> result = probe(1, 0, false);
        for (String timeout : new String[]{"connectTimeoutMillis", "readTimeoutMillis", "writeTimeoutMillis"}) {
            assertEquals("do not hide this failure by expanding " + timeout,
                    result.get("shared." + timeout), result.get(timeout));
        }
        assertNoSocket(result);
    }

    @Test
    public void migrationDoesNotChangeSharedClientRetryOrRedirectPolicy() throws Exception {
        Map<String, Object> result = probe(1, 0, false);
        assertTrue("scope is this mutation, not a global Retrofit migration", bool(result, "shared.retryOnConnectionFailure"));
        assertTrue(bool(result, "shared.followRedirects"));
        assertTrue(bool(result, "shared.followSslRedirects"));
        assertNoSocket(result);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void actualTaskCapturesOriginAccountAndUserAgentBeforeScheduling() throws Exception {
        Map<String,Object> result=(Map<String,Object>)fixture.getMethod("snapshot",String[].class).invoke(null,(Object)domains);
        assertEquals("bbs.nga.cn",result.get("host"));
        assertTrue(bool(result,"cookieSnapshot"));
        assertTrue(bool(result,"userAgentSnapshot"));
        assertEquals(1,result.get("accountReads"));
        assertEquals(1,result.get("recordedRequests"));
        assertNoSocket(result);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void actualTaskRejectsIllegalOriginBeforeCreatingAnyCall() throws Exception {
        for (String origin:new String[]{"http://bbs.nga.cn","https://bbs.nga.cn.evil.invalid","https://nga.178.com\""}) {
            Map<String,Object> result=(Map<String,Object>)fixture.getMethod("invalidOrigin",String[].class,String.class).invoke(null,domains,origin);
            assertEquals(0,result.get("recordedRequests"));
            assertEquals(0,result.get("callStarts"));
            assertEquals(0,result.get("successes"));
            assertEquals(1,result.get("errors"));
            assertTrue(((String)result.get("error")).contains("请求未发送"));
            assertFalse(bool(result,"pending"));
            assertNoSocket(result);
        }
    }

    @Test
    public void actualMutationClientInheritsNoSharedLoggingOrCredentialHooks() throws Exception {
        Map<String,Object> result=probe(1,0,false);
        assertTrue(bool(result,"noCookies"));
        assertTrue(bool(result,"noAuthenticator"));
        assertEquals(0,result.get("interceptors"));
        assertNoSocket(result);
    }

    private static void assertSelectedOrigin(int index) throws Exception {
        for (int type : new int[]{0, 1}) {
            Map<String, Object> result = probe(index, type, false);
            assertEquals(evidence(result), "https", result.get("scheme"));
            assertEquals(evidence(result), URI.create(domains[index]).getHost(), result.get("host"));
            assertNoSocket(result);
        }
    }

    private static void assertNoSocket(Map<String, Object> result) {
        assertEquals("the recorder must short-circuit before DNS", 0, result.get("dnsLookups"));
        assertEquals("the fixture forbids connecting even if its recorder is accidentally removed", 0, result.get("connectStarts"));
        assertEquals("the fixture must never create a socket", 0, result.get("socketCreations"));
    }

    private static String evidence(Map<String, Object> result) {
        return "selected=" + result.get("selectedBase") + ", actualRequest=" + result.get("method") + " " + result.get("url");
    }

    private static boolean bool(Map<String, Object> result, String key) {
        return (Boolean) result.get(key);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> probe(int index, int type, boolean target) throws Exception {
        try {
            return (Map<String, Object>) fixture.getMethod("run", String[].class, int.class, int.class, boolean.class)
                    .invoke(null, domains, index, type, target);
        } catch (InvocationTargetException failure) {
            throw new AssertionError("Transport fixture failure is NOT behavior RED", failure.getCause());
        }
    }

    private static String[] domainPresets(Path root) throws Exception {
        String xml = Files.readString(root.resolve("lib_base_common/src/main/res/values/arrays.xml"));
        Matcher array = Pattern.compile("(?s)<string-array\\s+name=\"nga_domain\">(.*?)</string-array>").matcher(xml);
        if (!array.find()) throw new AssertionError("Missing production nga_domain presets");
        Matcher item = Pattern.compile("<item>(.*?)</item>").matcher(array.group(1));
        List<String> values = new ArrayList<>();
        while (item.find()) values.add(item.group(1)); // Preserve even malformed preset tokens verbatim.
        assertTrue("the selected HTTPS fixtures are indices 1 and 4", values.size() > 4);
        return values.toArray(new String[0]);
    }

    private static Path projectRoot() {
        Path current = Paths.get("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("nga_phone_base_3.0/src/main/java/sp/phone/task/SubscribeSubBoardTask.java"))) return current;
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate the app module from " + Paths.get("").toAbsolutePath());
    }

    private static Set<Path> runtimeLocations() throws Exception {
        Set<Path> locations = new LinkedHashSet<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            if (!entry.isEmpty()) locations.add(Paths.get(entry));
        }
        for (ClassLoader current = SubBoardSubscriptionTransportTest.class.getClassLoader(); current != null; current = current.getParent()) {
            if (current instanceof URLClassLoader urls) {
                for (URL url : urls.getURLs()) if ("file".equals(url.getProtocol())) locations.add(Paths.get(url.toURI()));
            }
        }
        for (String name : List.of(
                "com.alibaba.fastjson2.JSON", "io.reactivex.Observable",
                "io.reactivex.android.schedulers.AndroidSchedulers", "org.reactivestreams.Subscription",
                "com.trello.rxlifecycle2.LifecycleProvider", "com.trello.rxlifecycle2.android.FragmentEvent",
                "retrofit2.Retrofit", "retrofit2.adapter.rxjava2.RxJava2CallAdapterFactory",
                "okhttp3.OkHttpClient", "okio.Buffer", "kotlin.Unit", "org.apache.commons.io.IOUtils",
                "gov.anzong.androidnga.common.base.JavaBean", "gov.anzong.androidnga.http.OnHttpCallBack",
                "gov.anzong.androidnga.base.util.StringUtils", "gov.anzong.androidnga.common.PreferenceKey",
                "com.justwen.androidnga.base.network.retrofit.RetrofitServiceKt")) {
            Class<?> type = Class.forName(name, false, SubBoardSubscriptionTransportTest.class.getClassLoader());
            var source = type.getProtectionDomain().getCodeSource();
            if (source != null) locations.add(Paths.get(source.getLocation().toURI()));
        }
        return locations;
    }

    private static Map<String, String> frameworkBoundary() {
        Map<String, String> s = new LinkedHashMap<>();
        s.put("android/content/SharedPreferences.java", """
                package android.content;
                public interface SharedPreferences {
                    String getString(String key,String fallback);
                    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
                    interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences preferences,String key); }
                }
                """);
        s.put("android/content/Context.java", """
                package android.content;
                public class Context {
                    public static final int MODE_PRIVATE=0;
                    public final Preferences preferences=new Preferences();
                    public SharedPreferences getSharedPreferences(String name,int mode) { return preferences; }
                    public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
                    public static class Preferences implements SharedPreferences {
                        private String index="1";
                        private final java.util.List<OnSharedPreferenceChangeListener> listeners=new java.util.ArrayList<>();
                        public String getString(String key,String fallback) {
                            return key.equals(gov.anzong.androidnga.common.PreferenceKey.KEY_NGA_DOMAIN) ? index : fallback;
                        }
                        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { listeners.add(listener); }
                        public void select(int value) {
                            index=String.valueOf(value);
                            for (var listener:listeners) listener.onSharedPreferenceChanged(this,gov.anzong.androidnga.common.PreferenceKey.KEY_NGA_DOMAIN);
                        }
                    }
                }
                """);
        s.put("android/content/res/Resources.java", "package android.content.res; public class Resources { public String[] getStringArray(int id) { return gov.anzong.androidnga.base.util.ContextUtils.domains.clone(); } }");
        s.put("gov/anzong/androidnga/base/util/ContextUtils.java", """
                package gov.anzong.androidnga.base.util;
                public class ContextUtils {
                    private static final android.content.Context CONTEXT=new android.content.Context();
                    public static String[] domains;
                    public static android.content.Context getContext() { return CONTEXT; }
                    public static void selectDomain(int index) { CONTEXT.preferences.select(index); }
                }
                """);
        s.put("gov/anzong/androidnga/base/util/PreferenceUtils.java", "package gov.anzong.androidnga.base.util; public class PreferenceUtils { public static void putData(String key,Object value) {} }");
        s.put("android/webkit/WebSettings.java", "package android.webkit; public class WebSettings { public static String getDefaultUserAgent(android.content.Context context) { return \"SubscriptionTransportFixture\"; } }");
        s.put("android/text/TextUtils.java", "package android.text; public class TextUtils { public static boolean isEmpty(CharSequence value) { return value==null || value.length()==0; } }");
        s.put("android/os/Parcelable.java", "package android.os; public interface Parcelable { int describeContents(); void writeToParcel(Parcel p,int f); interface Creator<T> { T createFromParcel(Parcel p); T[] newArray(int size); } }");
        s.put("android/os/Parcel.java", """
                package android.os;
                public class Parcel {
                    public static Parcel obtain() { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public void setDataPosition(int value) { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public void recycle() {}
                    public int readInt() { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public byte readByte() { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public String readString() { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public <T> T readParcelable(ClassLoader loader) { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public void writeInt(int value) { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public void writeByte(byte value) { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public void writeString(String value) { throw new AssertionError("No parcel I/O in transport fixture"); }
                    public void writeParcelable(Parcelable value,int flags) { throw new AssertionError("No parcel I/O in transport fixture"); }
                }
                """);
        s.put("android/preference/PreferenceManager.java", "package android.preference; public class PreferenceManager { public static String getDefaultSharedPreferencesName(android.content.Context context) { return \"subscription-transport-preferences\"; } }");
        s.put("androidx/annotation/Nullable.java", "package androidx.annotation; public @interface Nullable {}");
        s.put("gov/anzong/androidnga/common/R.java", "package gov.anzong.androidnga.common; public final class R { public static final class array { public static final int nga_domain=1,nga_domain_no_http=2; } }");
        s.put("gov/anzong/androidnga/base/logger/Logger.java", "package gov.anzong.androidnga.base.logger; public class Logger { public static void d(Object value) {} }");
        s.put("gov/anzong/androidnga/common/util/NLog.java", "package gov.anzong.androidnga.common.util; public class NLog { public static void e(String value) {} }");
        s.put("sp/phone/common/User.java", "package sp.phone.common; public class User { private final String uid,cid; public User(String uid,String cid) { this.uid=uid;this.cid=cid; } public String getUserId() { return uid; } public String getCid() { return cid; } }");
        s.put("sp/phone/common/UserManagerImpl.java", "package sp.phone.common; public class UserManagerImpl { private static final UserManagerImpl INSTANCE=new UserManagerImpl(); public static User active; public static int reads; public static UserManagerImpl getInstance() { return INSTANCE; } public User getActiveUser() { reads++;return active; } public int getUserSize() { return active==null?0:1; } }");
        s.put("android/os/Looper.java", "package android.os; public class Looper { public static Looper getMainLooper() { return new Looper(); } }");
        s.put("android/os/Handler.java", "package android.os; public class Handler { public Handler(Looper looper) {} public boolean post(Runnable runnable) { throw new AssertionError(\"No Android account observation in transport fixture\"); } }");
        s.put("androidx/lifecycle/Observer.java", "package androidx.lifecycle; public interface Observer<T> { void onChanged(T value); }");
        s.put("androidx/lifecycle/MutableLiveData.java", "package androidx.lifecycle; public class MutableLiveData<T> { public void observeForever(Observer<? super T> observer) { throw new AssertionError(\"No Android account observation in transport fixture\"); } }");
        s.put("gov/anzong/androidnga/base/util/ToastUtils.java", "package gov.anzong.androidnga.base.util; public class ToastUtils { public static void info(String value) { throw new AssertionError(\"No Android toasts in transport fixture\"); } }");
        s.put("com/justwent/androidnga/bu/UserManager.java", "package com.justwent.androidnga.bu; public class UserManager { public static final UserManager INSTANCE=new UserManager(); public int getActiveIndex() { throw new AssertionError(\"No Android accounts in transport fixture\"); } public androidx.lifecycle.MutableLiveData<Integer> getActiveIndexLiveData() { throw new AssertionError(\"No Android accounts in transport fixture\"); } public androidx.lifecycle.MutableLiveData<java.util.List<sp.phone.common.User>> getUserListLiveData() { throw new AssertionError(\"No Android accounts in transport fixture\"); } }");
        return s;
    }

    private static final String FIXTURE = """
            package fixture;
            import java.io.IOException;
            import java.lang.reflect.Field;
            import java.net.InetAddress;
            import java.net.InetSocketAddress;
            import java.net.Socket;
            import java.net.SocketTimeoutException;
            import java.util.LinkedHashMap;
            import java.util.Map;
            import javax.net.SocketFactory;
            import com.justwen.androidnga.base.network.retrofit.RetrofitHelper;
            import com.trello.rxlifecycle2.LifecycleProvider;
            import com.trello.rxlifecycle2.LifecycleTransformer;
            import com.trello.rxlifecycle2.RxLifecycle;
            import com.trello.rxlifecycle2.android.FragmentEvent;
            import gov.anzong.androidnga.base.util.ContextUtils;
            import gov.anzong.androidnga.http.OnHttpCallBack;
            import io.reactivex.Observable;
            import io.reactivex.android.plugins.RxAndroidPlugins;
            import io.reactivex.plugins.RxJavaPlugins;
            import io.reactivex.schedulers.Schedulers;
            import okhttp3.Call;
            import okhttp3.EventListener;
            import okhttp3.OkHttpClient;
            import okhttp3.Request;
            import okio.Buffer;
            import sp.phone.mvp.model.entity.SubBoard;
            import sp.phone.task.SubBoardSubscriptionState;
            import sp.phone.task.SubscribeSubBoardTask;
            import sp.phone.task.SubBoardSubscriptionClient;
            public class SubscriptionTransport {
                public static Map<String,Object> run(String[] domains,int index,int type,boolean target) throws Exception {
                    return run(domains,index,type,target,false,null);
                }
                public static Map<String,Object> snapshot(String[] domains) throws Exception {
                    return run(domains,1,1,false,true,null);
                }
                public static Map<String,Object> invalidOrigin(String[] domains,String origin) throws Exception {
                    return run(domains,1,0,false,false,origin);
                }
                private static Map<String,Object> run(String[] domains,int index,int type,boolean target,boolean switchAfterCapture,String invalidOrigin) throws Exception {
                    io.reactivex.schedulers.TestScheduler io=new io.reactivex.schedulers.TestScheduler();
                    RxJavaPlugins.setIoSchedulerHandler(ignored -> io);
                    RxAndroidPlugins.setInitMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
                    RxAndroidPlugins.setMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
                    ContextUtils.domains=domains.clone();
                    RetrofitHelper.setCookieProvider(() -> ""); // Deliberately no session/credentials.
                    RetrofitHelper helper=RetrofitHelper.getInstance();
                    ContextUtils.selectDomain(index); // Execute the real helper's preference listener.
                    helper.setUserAgent("fixture-UA-a");
                    sp.phone.common.UserManagerImpl.reads=0;
                    sp.phone.common.UserManagerImpl.active=switchAfterCapture ? new sp.phone.common.User("17","fixture-session-a") : null;
                    SubscribeSubBoardTask task=new SubscribeSubBoardTask(new LifecycleProvider<FragmentEvent>() {
                        public Observable<FragmentEvent> lifecycle() { return Observable.never(); }
                        public <T> LifecycleTransformer<T> bindUntilEvent(FragmentEvent event) { return RxLifecycle.bindUntilEvent(lifecycle(),event); }
                        public <T> LifecycleTransformer<T> bindToLifecycle() { return bindUntilEvent(FragmentEvent.DETACH); }
                    });
                    Field serviceField=SubscribeSubBoardTask.class.getDeclaredField("mService");
                    serviceField.setAccessible(true);
                    Field callsField=SubBoardSubscriptionClient.class.getDeclaredField("calls");
                    callsField.setAccessible(true);
                    Object calls=callsField.get(serviceField.get(task));
                    if (!(calls instanceof OkHttpClient)) throw new AssertionError("Expected the real operation-local OkHttp client");
                    OkHttpClient actualClient=(OkHttpClient)calls;
                    Map<String,Object> result=new LinkedHashMap<>();
                    result.put("selectedBase",domains[index]);
                    policy(result,"",actualClient);
                    policy(result,"shared.",helper.createOkHttpClientBuilder().build());
                    int[] recorded={0},starts={0},dns={0},connects={0},sockets={0},successes={0},errors={0};
                    java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);
                    OkHttpClient recordingClient=actualClient.newBuilder()
                        .proxy(java.net.Proxy.NO_PROXY)
                        .socketFactory(new NoSockets(sockets))
                        .dns(host -> { dns[0]++; throw new AssertionError("Unexpected DNS: "+host); })
                        .eventListener(new EventListener() {
                            public void callStart(Call call) { starts[0]++; }
                            public void connectStart(Call call,InetSocketAddress address,java.net.Proxy proxy) { connects[0]++; throw new AssertionError("Unexpected connect"); }
                        })
                        .addInterceptor(chain -> {
                            Request request=chain.request(); recorded[0]++;
                            result.put("url",request.url().toString()); result.put("scheme",request.url().scheme());
                            result.put("host",request.url().host()); result.put("path",request.url().encodedPath());
                            result.put("encodedQuery",request.url().encodedQuery()); result.put("method",request.method());
                            Buffer buffer=new Buffer(); if (request.body()!=null) request.body().writeTo(buffer);
                            result.put("bodyBytes",buffer.size()); result.put("officialIdentity",request.header("X-User-Agent"));
                            result.put("oneShotBody",request.body()!=null && request.body().isOneShot());
                            result.put("hasUserAgent",request.header("User-Agent")!=null && !request.header("User-Agent").isEmpty());
                            result.put("cookieSnapshot",(switchAfterCapture ? "ngaPassportUid=17; ngaPassportCid=fixture-session-a" : "").equals(request.header("Cookie")));
                            result.put("userAgentSnapshot","fixture-UA-a".equals(request.header("User-Agent")));
                            throw new SocketTimeoutException("read time out");
                        }).build();
                    // Replace only Calls, retaining the exact production client's security policy.
                    serviceField.set(task,new SubBoardSubscriptionClient(recordingClient));
                    if (invalidOrigin!=null) ContextUtils.domains[index]=invalidOrigin;
                    SubBoard board=new SubBoard(); board.setFid(123); board.setTidStr("777");
                    board.setParentFidStr("8"); board.setType(type); board.setChecked(!target);
                    SubBoardSubscriptionState state=new SubBoardSubscriptionState();
                    SubBoardSubscriptionState.Change change=state.begin(board);
                    task.setSubscribed(board,change.isTargetChecked(),new OnHttpCallBack<String>() {
                        public void onSuccess(String message) { successes[0]++; state.complete(board,change,true); done.countDown(); }
                        public void onError(String message) { errors[0]++; result.put("error",message); state.complete(board,change,false); done.countDown(); }
                    });
                    if (switchAfterCapture) {
                        sp.phone.common.UserManagerImpl.active=new sp.phone.common.User("18","fixture-session-b");
                        helper.setUserAgent("fixture-UA-b"); ContextUtils.selectDomain(4);
                    }
                    io.triggerActions();
                    if (!done.await(10,java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("No local transport callback");
                    result.put("accountReads",sp.phone.common.UserManagerImpl.reads);
                    sp.phone.common.UserManagerImpl.active=null;
                    result.put("recordedRequests",recorded[0]); result.put("callStarts",starts[0]);
                    result.put("dnsLookups",dns[0]); result.put("connectStarts",connects[0]); result.put("socketCreations",sockets[0]);
                    result.put("successes",successes[0]); result.put("errors",errors[0]);
                    result.put("pending",state.hasPending()); result.put("checked",board.isChecked());
                    return result;
                }
                private static void policy(Map<String,Object> result,String prefix,OkHttpClient client) {
                    result.put(prefix+"noCookies",client.cookieJar()==okhttp3.CookieJar.NO_COOKIES);
                    result.put(prefix+"noAuthenticator",client.authenticator()==okhttp3.Authenticator.NONE && client.proxyAuthenticator()==okhttp3.Authenticator.NONE);
                    result.put(prefix+"interceptors",client.interceptors().size()+client.networkInterceptors().size());
                    result.put(prefix+"retryOnConnectionFailure",client.retryOnConnectionFailure());
                    result.put(prefix+"followRedirects",client.followRedirects()); result.put(prefix+"followSslRedirects",client.followSslRedirects());
                    result.put(prefix+"connectTimeoutMillis",client.connectTimeoutMillis()); result.put(prefix+"readTimeoutMillis",client.readTimeoutMillis());
                    result.put(prefix+"writeTimeoutMillis",client.writeTimeoutMillis());
                }
                private static class NoSockets extends SocketFactory {
                    private final int[] count; NoSockets(int[] count) { this.count=count; }
                    private Socket forbidden() { count[0]++; throw new AssertionError("Socket creation is forbidden"); }
                    public Socket createSocket() throws IOException { return forbidden(); }
                    public Socket createSocket(String host,int port) throws IOException { return forbidden(); }
                    public Socket createSocket(String host,int port,InetAddress local,int localPort) throws IOException { return forbidden(); }
                    public Socket createSocket(InetAddress host,int port) throws IOException { return forbidden(); }
                    public Socket createSocket(InetAddress host,int port,InetAddress local,int localPort) throws IOException { return forbidden(); }
                }
            }
            """;
}
