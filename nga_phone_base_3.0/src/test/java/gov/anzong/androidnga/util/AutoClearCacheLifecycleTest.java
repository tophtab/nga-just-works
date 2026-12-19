package gov.anzong.androidnga.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the real lifecycle adapter against controllable framework edges and actual temporary
 * files. The Coil facade is a boundary shim exercising real file deletion and Coil v2 journal
 * rewrites on temporary directories, not a simulated filesystem or a claim about Android instrumentation.
 */
public class AutoClearCacheLifecycleTest {
    private static Path temporary;
    private static Path classes;
    private static Path root;

    private static Path prodClasses;
    private static Path commonClasses;
    private static Path kotlinStdlib;

    @BeforeClass public static void compileLifecycleAdapter() throws Exception {
        root = Paths.get("").toAbsolutePath();
        if (!Files.isDirectory(root.resolve("nga_phone_base_3.0/src/main/java"))) root = root.getParent();
        Path scratch = Paths.get(System.getProperty("java.io.tmpdir")).toRealPath();
        Files.createDirectories(scratch);
        temporary = Files.createTempDirectory(scratch, "compiled-");
        classes = Files.createDirectory(temporary.resolve("classes"));
        prodClasses = Paths.get(AutoClearCache.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        commonClasses = Paths.get(gov.anzong.androidnga.common.base.JavaBean.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        kotlinStdlib = Paths.get(kotlin.Unit.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Map<String, String> sources = frameworkBoundary();
        sources.put("fixture/CacheFixture.java", FIXTURE);
        String cp = String.join(java.io.File.pathSeparator,
                prodClasses.toString(), commonClasses.toString(), kotlinStdlib.toString());
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin/javac").toString(),
                "--release", "17", "-cp", cp, "-d", classes.toString()));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path path = temporary.resolve(source.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, source.getValue());
            command.add(path.toString());
        }
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(compilation.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(output, 0, compilation.waitFor());
    }

    @AfterClass public static void removeFixture() throws Exception {
        if (temporary == null) return;
        try (java.util.stream.Stream<Path> paths = Files.walk(temporary)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new)) {
                Files.deleteIfExists(path);
            }
        }
    }

    @Test public void defaultsAndWrongTypesAreOffWithoutUiThreadDiskWork() throws Exception { run("defaults"); }
    @Test public void clearsRealCoilFilesButPreservesDraftsOfflinePostsAccountsAndUserFiles() throws Exception { run("clear"); }
    @Test public void clearsARealPopulatedCoilJournalAndCommittedImageEntry() throws Exception { run("populated"); }
    @Test public void reclaimsLegacyImageCacheDirectoryDuringCleanup() throws Exception { run("legacy"); }
    @Test public void preferenceListenerWakesAfterTheInitiallyDisabledCheck() throws Exception { run("enable"); }
    @Test public void disabledSettingBeforeDeletionCancelsCleanup() throws Exception { run("disable"); }
    @Test public void symlinkAddedAfterTheFirstScanCancelsCleanup() throws Exception { run("symlink"); }
    @Test public void throttlesAndKeepsOnlyOneWorkerInFlight() throws Exception { run("throttle"); }
    @Test public void persistenceAndExecutorFailuresDoNotDeleteOrStrandTheGate() throws Exception { run("failures"); }
    @Test public void installationIsIdempotentAndSkipsNonMainProcesses() throws Exception { run("install"); }
    @Test public void combinedImageAndProfileThresholdClearsBothOwners() throws Exception { run("combined"); }
    @Test public void recognizesThe200MiBThreshold() throws Exception { run("200"); }
    @Test public void manualClearIgnoresDisabledAutomaticSettingAndWaitsForBothOwners() throws Exception { run("manual"); }
    @Test public void manualProfileNoOpIsFailureNotPrematureSuccess() throws Exception { run("manual-no-op"); }
    @Test public void manualAndAutomaticShareOneInFlightGate() throws Exception { run("manual-busy"); }
    @Test public void manualExecutorFailureReleasesGateAndReportsFailure() throws Exception { run("manual-executor"); }

    @Test public void appInstallsAfterPreferenceMigrationAndConfiguresCoilImageLoader() throws Exception {
        String app = Files.readString(root.resolve("nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/NgaClientApp.kt"));
        int installation = app.indexOf("AutoClearCache.install(this)");
        assertTrue("Lifecycle trigger must be connected in the real application", installation >= 0);
        assertTrue("Install only after preference migration", installation > app.indexOf("PreferenceUtils.transfer(this)"));
        assertTrue("NgaClientApp must implement Coil ImageLoaderFactory", app.contains("ImageLoaderFactory"));
        assertTrue("NgaClientApp must configure Coil DiskCache directory matching policy",
                app.contains("DiskCache.Builder()") && app.contains("AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY"));
        assertTrue("NgaClientApp must cap Coil disk cache at 256 MiB",
                app.contains("256L * 1024L * 1024L") && app.contains(".maxSizeBytes("));
        assertTrue("NgaClientApp must configure Coil MemoryCache", app.contains("MemoryCache.Builder(this)"));
    }

    private void run(String scenario) throws Exception {
        Path fixtureRoot = Files.createTempDirectory(temporary, scenario + "-");
        try (URLClassLoader loader = new URLClassLoader(new URL[]{
                classes.toUri().toURL(), prodClasses.toUri().toURL(), commonClasses.toUri().toURL(),
                kotlinStdlib.toUri().toURL()},
                ClassLoader.getSystemClassLoader().getParent())) {
            Class<?> fixture = loader.loadClass("fixture.CacheFixture");
            try {
                assertEquals("verified", fixture.getMethod("run", String.class, Path.class).invoke(null, scenario, fixtureRoot));
            } catch (InvocationTargetException error) {
                Throwable cause = error.getCause();
                if (cause instanceof Error) throw (Error) cause;
                if (cause instanceof Exception) throw (Exception) cause;
                throw new RuntimeException(cause);
            }
        }
    }

    @Test public void realProfileStoreFilesAreCountedAndClearedByBothModesWithStaleWritesFenced() throws Exception {
        Path realRoot = Files.createDirectory(temporary.resolve("real-profile-owner"));
        Path realClasses = Files.createDirectory(realRoot.resolve("classes"));
        Map<String, String> sources = frameworkBoundary();
        sources.remove("sp/phone/profile/ProfileCacheStore.java");
        sources.put("fixture/RealProfileOwner.java", REAL_PROFILE_FIXTURE);
        String cp = String.join(java.io.File.pathSeparator,
                prodClasses.toString(), commonClasses.toString(), kotlinStdlib.toString());
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin/javac").toString(),
                "--release", "17", "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                "-d", realClasses.toString()));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path path = realRoot.resolve(source.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, source.getValue());
            command.add(path.toString());
        }
        Process compile = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(compile.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(output, 0, compile.waitFor());
        Path data = Files.createDirectory(realRoot.resolve("fixture-data"));
        try (URLClassLoader loader = new URLClassLoader(new URL[]{
                realClasses.toUri().toURL(), prodClasses.toUri().toURL(), commonClasses.toUri().toURL(),
                kotlinStdlib.toUri().toURL()},
                ClassLoader.getSystemClassLoader().getParent())) {
            try {
                assertEquals("verified", loader.loadClass("fixture.RealProfileOwner").getMethod("run", Path.class).invoke(null, data));
            } catch (InvocationTargetException error) {
                Throwable cause = error.getCause();
                if (cause instanceof Error) throw (Error) cause;
                if (cause instanceof Exception) throw (Exception) cause;
                throw new RuntimeException(cause);
            }
        }
    }

    private static final String REAL_PROFILE_FIXTURE = """
            package fixture;
            import android.app.Application;
            import gov.anzong.androidnga.base.util.*;
            import gov.anzong.androidnga.util.*;
            import sp.phone.profile.*;
            import sp.phone.http.bean.ProfileData;
            import coil.Coil;
            import java.io.*;
            import java.nio.file.*;
            import java.util.*;
            import java.util.concurrent.atomic.AtomicInteger;
            public final class RealProfileOwner {
                static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
                public static String run(Path root) throws Exception {
                    Application app = new Application();
                    app.cache = Files.createDirectory(root.resolve("cache")).toFile();
                    app.files = Files.createDirectory(root.resolve("files")).toFile();
                    Path draft = Files.writeString(app.files.toPath().resolve("draft.txt"), "protected draft");
                    Path upload = Files.writeString(app.cache.toPath().resolve("selected-upload.jpg"), "protected upload");
                    app.settings.data.put("userList", "protected synthetic account");
                    PreferenceUtils.preferences = app.settings;
                    Path images = Files.createDirectory(app.cache.toPath().resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY));
                    Path image = Files.write(images.resolve("a".repeat(64) + ".1"), new byte[200]);
                    String identity = ProfileCacheStore.identityKey("https://example.invalid", "101", "synthetic-profile-session");
                    ProfileData profile = new ProfileData(); profile.setUid("101"); profile.setUserName("synthetic summary");
                    ProfileCacheStore store = new ProfileCacheStore(app.cache);
                    var summary = ProfileCacheStore.ProfileSummary.fromProfileData(profile, identity);
                    require(store.save(summary), "real profile store could not write fixture record");
                    Path record = app.cache.toPath().resolve("own-profiles-v1").resolve(identity + ".bin");
                    require(Files.exists(record), "real store filename contract changed");
                    require(AutoClearCachePolicy.safeAppCacheBytes(app.cache, app.files) == 200L + Files.size(record),
                            "real identity-key profile was not counted with image bytes");
                    AtomicInteger memoryClears = new AtomicInteger(); ProfileCacheStore.registerMemoryClearer(memoryClears::incrementAndGet);
                    long before = ProfileCacheStore.captureEpoch();
                    List<AppCacheCoordinator.Result> results = new ArrayList<>();
                    AutoClearCache.install(app);
                    AutoClearCache.clearManually(app, results::add);
                    require(results.isEmpty() && Files.exists(record), "manual callback ran before owners finished");
                    ThreadUtils.drain(); ThreadUtils.drainMain();
                    require(results.equals(List.of(AppCacheCoordinator.Result.CLEARED)) && !Files.exists(record) && !Files.exists(image),
                            "real manual profile/image clear did not finish successfully");
                    require(Coil.memoryClears == 1 && Coil.diskClears == 1, "manual clear did not clear both Coil memory and disk caches");
                    require(memoryClears.get() == 1 && !store.saveIfEpoch(summary, before), "real clear did not synchronously fence memory/stale writes");
                    require(store.save(summary), "profile could not be rebuilt after clear");
                    long journalBytes = Files.exists(images.resolve("journal")) ? Files.size(images.resolve("journal")) : 0L;
                    long imageBytes = 50L*1024L*1024L - Files.size(record) - journalBytes;
                    try (RandomAccessFile file = new RandomAccessFile(image.toFile(), "rw")) { file.setLength(imageBytes); }
                    require(AutoClearCachePolicy.safeCacheBytes(images.toFile(), app.cache, app.files) < 50L*1024L*1024L,
                            "fixture image alone unexpectedly reaches the limit");
                    app.settings.data.put(AutoClearCachePolicy.PREFERENCE_KEY, "50"); app.resume(); ThreadUtils.drain();
                    require(!Files.exists(record) && !Files.exists(image) && Coil.memoryClears == 2 && Coil.diskClears == 2 && memoryClears.get() == 2,
                            "real automatic combined threshold counted but failed to clear profile/image owners");
                    require(Files.readString(draft).equals("protected draft") && Files.readString(upload).equals("protected upload")
                            && app.settings.data.get("userList").equals("protected synthetic account"), "protected app data changed");
                    return "verified";
                }
            }
            """;

    private static Map<String, String> frameworkBoundary() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("android/content/Context.java", """
                package android.content;
                public class Context {
                    public static final int MODE_PRIVATE = 0;
                    public Context getApplicationContext() { return this; }
                    public java.io.File getCacheDir() { throw new AssertionError("fixture context has no cache"); }
                    public java.io.File getFilesDir() { throw new AssertionError("fixture context has no files"); }
                }
                """);
        sources.put("android/content/SharedPreferences.java", """
                package android.content;
                public interface SharedPreferences {
                    String getString(String key, String fallback);
                    long getLong(String key, long fallback);
                    Editor edit();
                    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
                    interface Editor { Editor putLong(String key, long value); boolean commit(); }
                    interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences store, String key); }
                }
                """);
        sources.put("android/app/Activity.java", "package android.app; public class Activity {}\n");
        sources.put("android/os/Bundle.java", "package android.os; public class Bundle {}\n");
        sources.put("android/os/SystemClock.java", """
                package android.os;
                public final class SystemClock { public static long now = 1_000L; public static long elapsedRealtime() { return now; } }
                """);
        sources.put("android/os/Build.java", """
                package android.os;
                public final class Build { public static final class VERSION { public static int SDK_INT = 25; } }
                """);
        sources.put("android/os/StrictMode.java", """
                package android.os;
                public final class StrictMode {
                    public static ThreadPolicy getThreadPolicy() { return new ThreadPolicy(); }
                    public static void setThreadPolicy(ThreadPolicy policy) {}
                    public static final class ThreadPolicy { public static final class Builder {
                        public Builder(ThreadPolicy policy) {} public Builder permitUnbufferedIo() { return this; }
                        public ThreadPolicy build() { return new ThreadPolicy(); }
                    } }
                }
                """);
        sources.put("android/app/Application.java", """
                package android.app;
                import android.content.*; import android.os.Bundle; import java.io.File; import java.util.*;
                public class Application extends Context {
                    public static String process = "fixture.package";
                    public static String getProcessName() { return process; }
                    public String getPackageName() { return "fixture.package"; }
                    public File cache; public File files; public int pathReads;
                    public final fixture.MapPreferences settings = new fixture.MapPreferences();
                    public final fixture.MapPreferences runtime = new fixture.MapPreferences();
                    public final List<ActivityLifecycleCallbacks> callbacks = new ArrayList<>();
                    public SharedPreferences getSharedPreferences(String name, int mode) {
                        return runtime;
                    }
                    public File getCacheDir() { pathReads++; return cache; }
                    public File getFilesDir() { pathReads++; return files; }
                    public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks callback) { callbacks.add(callback); }
                    public void resume() { for (ActivityLifecycleCallbacks callback : callbacks) callback.onActivityResumed(new Activity()); }
                    public interface ActivityLifecycleCallbacks {
                        void onActivityCreated(Activity activity, Bundle state); void onActivityStarted(Activity activity);
                        void onActivityResumed(Activity activity); void onActivityPaused(Activity activity);
                        void onActivityStopped(Activity activity); void onActivitySaveInstanceState(Activity activity, Bundle state);
                        void onActivityDestroyed(Activity activity);
                    }
                }
                """);
        sources.put("fixture/MapPreferences.java", """
                package fixture;
                import android.content.SharedPreferences; import java.util.*;
                public final class MapPreferences implements SharedPreferences {
                    public final Map<String,Object> data = new HashMap<>(); public int reads; public boolean commit = true;
                    public final List<OnSharedPreferenceChangeListener> listeners = new ArrayList<>();
                    public String getString(String key, String fallback) { reads++; return data.containsKey(key) ? (String)data.get(key) : fallback; }
                    public long getLong(String key, long fallback) { reads++; return data.containsKey(key) ? (Long)data.get(key) : fallback; }
                    public Editor edit() { return new Editor() {
                        public Editor putLong(String key, long value) { data.put(key, value); return this; }
                        public boolean commit() { return commit; }
                    }; }
                    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { listeners.add(listener); }
                    public void change(String key, String value) { data.put(key, value); for (var listener : listeners) listener.onSharedPreferenceChanged(this, key); }
                }
                """);
        sources.put("gov/anzong/androidnga/base/util/PreferenceUtils.java", """
                package gov.anzong.androidnga.base.util;
                public final class PreferenceUtils {
                    public static android.content.SharedPreferences preferences;
                    public static android.content.SharedPreferences getDefaultPreferences() { return preferences; }
                }
                """);
        sources.put("gov/anzong/androidnga/base/util/ThreadUtils.java", """
                package gov.anzong.androidnga.base.util;
                import java.util.*; import java.util.concurrent.atomic.AtomicReference;
                public final class ThreadUtils {
                    public static final Queue<Runnable> tasks = new ArrayDeque<>(); public static boolean reject;
                    public static final Queue<Runnable> mainTasks = new ArrayDeque<>();
                    private static final Thread uiThread = Thread.currentThread();
                    public static boolean isMainThread() { return Thread.currentThread() == uiThread; }
                    public static void postOnMainThread(Runnable task) { mainTasks.add(task); }
                    public static void drainMain() { if (!isMainThread()) throw new AssertionError("callback not on main"); while(!mainTasks.isEmpty()) mainTasks.remove().run(); }
                    public static void postOnSubThread(Runnable task) { if (reject) { reject = false; throw new java.util.concurrent.RejectedExecutionException(); } tasks.add(task); }
                    public static void drain() throws Exception {
                        while (!tasks.isEmpty()) {
                            Runnable task = tasks.remove(); AtomicReference<Throwable> error = new AtomicReference<>();
                            Thread worker = new Thread(() -> { try { task.run(); } catch(Throwable e) { error.set(e); } }, "cache-fixture-worker");
                            worker.start(); worker.join(5_000L); if(worker.isAlive()) throw new AssertionError("worker did not finish");
                            if(error.get() != null) throw new AssertionError("background worker failed", error.get());
                        }
                    }
                }
                """);
        sources.put("coil/memory/MemoryCache.java", """
                package coil.memory;
                public interface MemoryCache {
                    void clear();
                }
                """);
        sources.put("coil/disk/DiskCache.java", """
                package coil.disk;
                public interface DiskCache {
                    void clear();
                }
                """);
        sources.put("coil/ImageLoader.java", """
                package coil;
                import coil.disk.DiskCache;
                import coil.memory.MemoryCache;
                public interface ImageLoader {
                    MemoryCache getMemoryCache();
                    DiskCache getDiskCache();
                }
                """);
        sources.put("coil/Coil.java", """
                package coil;
                import android.app.Application;
                import android.content.Context;
                import coil.disk.DiskCache;
                import coil.memory.MemoryCache;
                import java.io.IOException;
                import java.nio.file.*;
                public final class Coil {
                    public static int gets, memoryClears, diskClears;
                    public static Runnable beforeGet;
                    public static ImageLoader imageLoader(Context context) {
                        if (gov.anzong.androidnga.base.util.ThreadUtils.isMainThread()) throw new AssertionError("Coil initialized on UI thread");
                        Application app = (Application) context;
                        gets++;
                        if (beforeGet != null) { Runnable run = beforeGet; beforeGet = null; run.run(); }
                        return new ImageLoader() {
                            @Override public MemoryCache getMemoryCache() {
                                return () -> {
                                    if (!Thread.currentThread().getName().equals("cache-fixture-worker")) throw new AssertionError("memory clear ran on UI thread");
                                    memoryClears++;
                                };
                            }
                            @Override public DiskCache getDiskCache() {
                                return () -> {
                                    if (!Thread.currentThread().getName().equals("cache-fixture-worker")) throw new AssertionError("disk clear ran on UI thread");
                                    diskClears++;
                                    Path dir = app.cache.toPath().resolve("image_cache");
                                    try {
                                        if (Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                                            try (var entries = Files.list(dir)) {
                                                for (Path entry : entries.toArray(Path[]::new)) {
                                                    if (!"journal".equals(entry.getFileName().toString())) Files.deleteIfExists(entry);
                                                }
                                            }
                                            Files.writeString(dir.resolve("journal"), "libcore.io.DiskLruCache\\n1\\n1\\n2\\n\\n");
                                        }
                                    } catch (IOException e) {
                                        throw new RuntimeException(e);
                                    }
                                };
                            }
                        };
                    }
                }
                """);
        sources.put("sp/phone/profile/ProfileCacheStore.java", """
                package sp.phone.profile;
                import java.nio.file.*;
                public final class ProfileCacheStore {
                    public static final class Companion {
                        public void clearAll(android.content.Context context) { ProfileCacheStore.clearAll(context); }
                    }
                    public static final Companion Companion = new Companion();
                    public static int clearCalls, memoryClearCalls; public static boolean noOp, fail;
                    public static Runnable beforeClear;
                    public static void clearAll(android.content.Context context) {
                        if (gov.anzong.androidnga.base.util.ThreadUtils.isMainThread()) throw new AssertionError("profile clear ran on UI thread");
                        clearCalls++; memoryClearCalls++;
                        if (beforeClear != null) beforeClear.run();
                        if (fail) throw new IllegalStateException("fake profile owner failure");
                        if (noOp) return;
                        Path root = context.getCacheDir().toPath().resolve("own-profiles-v1");
                        try {
                            if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
                                try (var paths = Files.list(root)) { for(Path child : paths.toArray(Path[]::new)) Files.delete(child); }
                                Files.delete(root);
                            }
                        } catch(Exception error) { throw new RuntimeException(error); }
                    }
                }
                """);
        sources.put("sp/phone/common/UserManagerImpl.java", """
                package sp.phone.common;
                public final class UserManagerImpl {
                    private static final UserManagerImpl INSTANCE = new UserManagerImpl();
                    public static final class Companion {
                        public UserManagerImpl getInstance() { return INSTANCE; }
                    }
                    public static final Companion Companion = new Companion();
                    public static int clears;
                    public static UserManagerImpl getInstance() { return INSTANCE; }
                    public boolean clearAvatarUrl() {
                        if (gov.anzong.androidnga.base.util.ThreadUtils.isMainThread()) throw new AssertionError("avatar clear ran on UI thread");
                        clears++;
                        return true;
                    }
                }
                """);
        return sources;
    }

    private static final String FIXTURE = """
            package fixture;
            import android.app.Application; import android.os.SystemClock;
            import gov.anzong.androidnga.base.util.*; import gov.anzong.androidnga.util.*;
            import coil.Coil; import java.nio.file.*; import java.io.*;
            public final class CacheFixture {
                static final long MIB = 1024L*1024L; static final String KEY = AutoClearCachePolicy.PREFERENCE_KEY;
                static final String ENTRY_KEY = "a".repeat(64);
                static final String IMAGE = ENTRY_KEY + ".1";
                static Application app; static Path cache, image, draft, offline, account, userFile, otherCache;
                static void require(boolean condition, String message) { if(!condition) throw new AssertionError(message); }
                static void setup(Path root) throws Exception {
                    app = new Application(); app.cache = Files.createDirectory(root.resolve("cache")).toFile();
                    app.files = Files.createDirectory(root.resolve("files")).toFile();
                    cache = Files.createDirectory(app.cache.toPath().resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY));
                    image = Files.createFile(cache.resolve(IMAGE));
                    draft = Files.writeString(app.files.toPath().resolve("draft.txt"), "fixture draft");
                    offline = Files.writeString(app.files.toPath().resolve("offline-post.json"), "fixture offline post");
                    account = Files.writeString(Files.createDirectory(root.resolve("shared_prefs")).resolve("account.xml"), "fixture account");
                    userFile = Files.writeString(app.cache.toPath().resolve("selected-upload.jpg"), "fixture upload");
                    otherCache = Files.writeString(Files.createDirectory(app.cache.toPath().resolve("other-cache")).resolve("keep"), "fixture other cache");
                    PreferenceUtils.preferences = app.settings;
                    app.settings.data.put("userList", "fixture-account-never-sent");
                }
                static void size(long bytes) throws Exception { try(RandomAccessFile file = new RandomAccessFile(image.toFile(), "rw")) { file.setLength(bytes); } }
                static Path ownProfile(int uid, long bytes) throws Exception {
                    Path path = Files.createDirectories(app.cache.toPath().resolve("own-profiles-v1")).resolve(uid + ".bin");
                    try(RandomAccessFile file = new RandomAccessFile(path.toFile(), "rw")) { file.setLength(bytes); }
                    return path;
                }
                static void protectedFiles() throws Exception {
                    require(Files.readString(draft).equals("fixture draft"), "draft changed");
                    require(Files.readString(offline).equals("fixture offline post"), "offline post changed");
                    require(Files.readString(account).equals("fixture account"), "account file changed");
                    require(Files.readString(userFile).equals("fixture upload"), "user file changed");
                    require(Files.readString(otherCache).equals("fixture other cache"), "other cache changed");
                    require(app.settings.data.get("userList").equals("fixture-account-never-sent"), "account preferences changed");
                }
                static void next() { SystemClock.now += AutoClearCachePolicy.COOLDOWN_MILLIS + 1L; app.resume(); }
                public static String run(String scenario, Path root) throws Exception {
                    setup(root);
                    if(scenario.equals("install")) {
                        Application.process = "fixture.package:other"; AutoClearCache.install(app);
                        require(app.callbacks.size() == 0, "secondary process registered cleanup");
                        Application.process = "fixture.package"; AutoClearCache.install(app); AutoClearCache.install(app);
                        require(app.callbacks.size() == 1, "duplicate lifecycle registration"); return "verified";
                    }
                    AutoClearCache.install(app);
                    if(scenario.startsWith("manual")) {
                        size(256L); Path own = ownProfile(101, 128L);
                        java.util.List<AppCacheCoordinator.Result> result = new java.util.ArrayList<>();
                        if(scenario.equals("manual-busy")) {
                            app.settings.data.put(KEY, "50"); size(50L*MIB); app.resume();
                            AutoClearCache.clearManually(app, result::add);
                            require(result.isEmpty(), "busy callback was delivered before UI dispatch");
                            ThreadUtils.drainMain();
                            require(result.equals(java.util.List.of(AppCacheCoordinator.Result.BUSY)), "manual/auto gate was not shared");
                            require(ThreadUtils.tasks.size() == 1, "manual scheduled a competing clear");
                            ThreadUtils.drain(); require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(own), "automatic shared owner did not clear");
                            protectedFiles(); return "verified";
                        }
                        if(scenario.equals("manual-executor")) {
                            ThreadUtils.reject = true; AutoClearCache.clearManually(app, result::add); ThreadUtils.drainMain();
                            require(result.equals(java.util.List.of(AppCacheCoordinator.Result.FAILED)), "executor failure falsely succeeded");
                            require(Files.exists(own) && Files.exists(image), "failed dispatch touched files"); result.clear();
                        }
                        if(scenario.equals("manual-no-op")) sp.phone.profile.ProfileCacheStore.noOp = true;
                        AutoClearCache.clearManually(app, result::add);
                        require(result.isEmpty() && Files.exists(own) && Files.exists(image), "manual clear completed prematurely");
                        ThreadUtils.drain(); require(result.isEmpty(), "manual callback ran on worker"); ThreadUtils.drainMain();
                        require(sp.phone.profile.ProfileCacheStore.clearCalls == 1 && sp.phone.profile.ProfileCacheStore.memoryClearCalls == 1,
                                "manual did not invoke the profile memory/disk owner");
                        if(scenario.equals("manual-no-op")) {
                            require(result.equals(java.util.List.of(AppCacheCoordinator.Result.FAILED)) && Files.exists(own), "no-op owner falsely succeeded");
                        } else {
                            require(result.equals(java.util.List.of(AppCacheCoordinator.Result.CLEARED)) && !Files.exists(own) && !Files.exists(image),
                                    "manual did not clear both owners with automatic setting disabled");
                        }
                        require(Coil.memoryClears == 1 && Coil.diskClears == 1, "manual clear did not clear both Coil memory and disk caches");
                        require(sp.phone.common.UserManagerImpl.clears == 1, "legacy avatar cache reset was not preserved");
                        protectedFiles(); return "verified";
                    }
                    if(scenario.equals("legacy")) {
                        Path legacy = Files.createDirectory(app.cache.toPath().resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY));
                        Path legacyFile = Files.createFile(legacy.resolve("b".repeat(64) + ".0"));
                        try(RandomAccessFile file = new RandomAccessFile(legacyFile.toFile(), "rw")) { file.setLength(50L*MIB); }
                        Files.writeString(legacy.resolve("journal"), "libcore.io.DiskLruCache\\n1\\n1\\n1\\n\\nCLEAN " + "b".repeat(64) + " " + (50L*MIB) + "\\n");
                        app.settings.data.put(KEY, "50");
                        app.resume(); ThreadUtils.drain();
                        require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(legacy) && !Files.exists(image),
                                "legacy image cache was not reclaimed during cleanup");
                        protectedFiles(); return "verified";
                    }
                    if(scenario.equals("combined") || scenario.equals("200")) {
                        Path own = ownProfile(101, MIB/2); Path second = ownProfile(102, MIB/2);
                        app.settings.data.put(KEY, scenario.equals("200") ? "200" : "50");
                        size(scenario.equals("200") ? 200L*MIB : 49L*MIB);
                        app.resume(); ThreadUtils.drain();
                        require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(image), "combined/200 MB threshold did not clear image cache");
                        require(!Files.exists(own) && !Files.exists(second) && sp.phone.profile.ProfileCacheStore.clearCalls == 1
                                && sp.phone.profile.ProfileCacheStore.memoryClearCalls == 1, "automatic threshold counted profiles but did not clear them");
                        protectedFiles(); return "verified";
                    }
                    if(scenario.equals("defaults")) {
                        for(Object value : new Object[]{null, "0", "", "garbage", "050", "500", 50, false}) {
                            if(value == null) app.settings.data.remove(KEY); else app.settings.data.put(KEY, value);
                            int reads = app.settings.reads; next();
                            require(app.settings.reads == reads && app.pathReads == 0, "UI lifecycle performed disk work");
                            require(ThreadUtils.tasks.size() == 1, "expected one background request"); ThreadUtils.drain();
                            require(Coil.gets == 0 && app.pathReads == 0, "disabled policy touched image cache");
                        }
                        return "verified";
                    }
                    if(scenario.equals("enable")) {
                        size(50L*MIB); app.resume(); ThreadUtils.drain();
                        require(Coil.diskClears == 0 && app.pathReads == 0, "default-off check touched image files");
                        app.settings.change(KEY, "50");
                        require(ThreadUtils.tasks.size() == 1, "standard preference change did not wake cleanup");
                        ThreadUtils.drain(); require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(image), "enabled check did not clean");
                        protectedFiles(); return "verified";
                    }
                    app.settings.data.put(KEY, "50"); size(50L*MIB);
                    if(scenario.equals("populated")) {
                        Path metadata = Files.write(cache.resolve(ENTRY_KEY + ".0"), new byte[16]);
                        Files.writeString(cache.resolve("journal"),
                                "libcore.io.DiskLruCache\\n1\\n1\\n2\\n\\nCLEAN " + ENTRY_KEY + " 16 " + (50L*MIB) + "\\n");
                        require(Files.exists(metadata) && AutoClearCachePolicy.safeCacheBytes(cache.toFile(), app.cache, app.files) >= 50L*MIB,
                                "real Coil v2 journal was rejected by policy");
                    }
                    if(scenario.equals("disable")) Coil.beforeGet = () -> app.settings.data.put(KEY, "0");
                    if(scenario.equals("symlink")) Coil.beforeGet = () -> {
                        try { Files.createSymbolicLink(cache.resolve("b".repeat(64) + ".1"), draft); }
                        catch(Exception e) { throw new RuntimeException(e); }
                    };
                    if(scenario.equals("failures")) {
                        app.runtime.commit = false; app.resume(); ThreadUtils.drain();
                        require(Coil.diskClears == 0 && Files.exists(image), "failed persistence deleted files");
                        protectedFiles(); app.runtime.commit = true; app.runtime.data.clear();
                        ThreadUtils.reject = true; next(); require(ThreadUtils.tasks.size() == 0, "rejected executor was not isolated");
                        next(); require(ThreadUtils.tasks.size() == 1, "failed executor stranded gate"); ThreadUtils.drain();
                        require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(image), "successful retry did not clean");
                        protectedFiles(); return "verified";
                    }
                    if(scenario.equals("throttle")) {
                        size(1L); for(int i=0;i<20;i++) app.resume();
                        require(ThreadUtils.tasks.size() == 1, "concurrent lifecycle requests queued duplicate workers");
                        require(app.pathReads == 0 && app.settings.reads == 0, "request blocked on disk"); ThreadUtils.drain();
                        require(Coil.diskClears == 0, "below threshold cleared");
                        size(50L*MIB); app.resume(); require(ThreadUtils.tasks.size() == 0, "monotonic limit ignored");
                        next(); ThreadUtils.drain(); require(Coil.diskClears == 0, "persisted limit ignored");
                        app.runtime.data.put("last_attempt_at", System.currentTimeMillis() - AutoClearCachePolicy.COOLDOWN_MILLIS - 1_000L);
                        next(); ThreadUtils.drain(); require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(image), "expired limit blocked cleanup");
                        protectedFiles(); return "verified";
                    }
                    app.resume(); require(ThreadUtils.tasks.size() == 1, "not scheduled");
                    require(Files.exists(image) && app.pathReads == 0, "cleanup ran in lifecycle callback");
                    ThreadUtils.drain();
                    if(scenario.equals("clear") || scenario.equals("populated")) {
                        require(Coil.memoryClears == 1 && Coil.diskClears == 1 && !Files.exists(image), "Coil clear did not remove image");
                        require(!Files.exists(cache.resolve(ENTRY_KEY + ".0")), "Coil clear did not remove metadata entry");
                        require(Files.isDirectory(cache), "cache parent should remain");
                    } else require(Coil.diskClears == 0 && Files.exists(image), "late safety change did not cancel deletion");
                    protectedFiles(); return "verified";
                }
            }
            """;
}
