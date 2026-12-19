package gov.anzong.androidnga.appearance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.InvocationTargetException;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs the real controller/sequence with controllable Android lifecycle and task edges. */
public class AppearanceExitControllerAdapterTest {
    private static URLClassLoader loader;
    private static Class<?> fixture;
    private static Path temporary;

    @BeforeClass public static void compileController() throws Exception {
        Path module = Paths.get("").toAbsolutePath();
        if (!Files.isDirectory(module.resolve("src/main/java/gov/anzong/androidnga/appearance"))) {
            module = module.resolve("nga_phone_base_3.0");
        }
        Path scratch = Paths.get(System.getProperty("user.home"), ".hermes", "cache", "scratch");
        Files.createDirectories(scratch);
        temporary = Files.createTempDirectory(scratch, "nga-appearance-controller-");
        Path classes = Files.createDirectories(temporary.resolve("classes"));
        Path prodClasses = Paths.get(AppearanceExitController.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path kotlinStdlib = Paths.get(kotlin.Unit.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Map<String, String> sources = frameworkBoundary();
        sources.put("fixture/ExitFixture.java", FIXTURE);
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin", "javac").toString(),
                "--release", "17", "-cp", prodClasses + java.io.File.pathSeparator + kotlinStdlib,
                "-d", classes.toString()));
        for (Map.Entry<String, String> entry : sources.entrySet()) {
            Path source = temporary.resolve(entry.getKey());
            Files.createDirectories(source.getParent());
            Files.writeString(source, entry.getValue());
            command.add(source.toString());
        }
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String diagnostics = new String(compilation.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals("Framework boundary did not compile (not behavior RED): " + diagnostics, 0, compilation.waitFor());
        loader = new URLClassLoader(new java.net.URL[]{classes.toUri().toURL(), prodClasses.toUri().toURL(), kotlinStdlib.toUri().toURL()}, null);
        fixture = loader.loadClass("fixture.ExitFixture");
    }

    @AfterClass public static void removeBoundary() throws Exception {
        if (loader != null) loader.close();
        if (temporary != null) try (var files = Files.walk(temporary)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }

    private Object newFixture(boolean initialMiuix) throws Exception {
        return fixture.getConstructor(boolean.class).newInstance(initialMiuix);
    }

    private Object call(Object target, String method, Object... arguments) throws Exception {
        for (var candidate : fixture.getMethods()) {
            if (candidate.getName().equals(method) && candidate.getParameterCount() == arguments.length) {
                try { return candidate.invoke(target, arguments); }
                catch (InvocationTargetException failure) { throw new AssertionError(failure.getCause()); }
            }
        }
        throw new AssertionError("Missing fixture method: " + method);
    }

    @Test public void singleSaveBothDirectionsIsEffectiveBeforeFirstWarmReentry() throws Exception {
        for (boolean initial : Arrays.asList(false, true)) {
            Object f = newFixture(initial);
            call(f, "save", !initial); call(f, "dispatchRequest"); call(f, "endAnimation");
            assertEquals(1, call(f, "originRemovals"));
            assertEquals(initial, call(f, "effective"));
            call(f, "destroyOrigin");
            assertEquals(!initial, call(f, "effective"));
            assertEquals(!initial, call(f, "aliasMiuix"));
            assertEquals(1, call(f, "aliasWrites"));
            assertFalse((Boolean) call(f, "exitGuard"));
            call(f, "openNewHome");
            assertEquals(!initial, call(f, "newHomeStyle"));
        }
    }

    @Test public void destroyedSnapshotBeforePostedRequestDoesNotStrandSavedStyle() throws Exception {
        Object f = newFixture(false);
        call(f, "save", true);
        call(f, "destroyOrigin");
        call(f, "dispatchRequest");
        call(f, "endAnimation");
        assertEquals("Already-destroyed Activities must not enter the destruction barrier",
                true, call(f, "effective"));
        assertEquals(true, call(f, "aliasMiuix"));
        assertEquals(1, call(f, "aliasWrites"));
        assertEquals(false, call(f, "exitGuard"));
    }

    @Test public void pausingBetweenPreferenceAndPostedExitDoesNotLoseTheOriginTask() throws Exception {
        Object f = newFixture(false);
        call(f, "save", true); call(f, "pauseOrigin"); call(f, "dispatchRequest"); call(f, "endAnimation");
        assertEquals("The saved preference's task must exit even after onPause clears foreground",
                1, call(f, "originRemovals"));
        assertFalse("The old task has not been destroyed yet", (Boolean) call(f, "effective"));
        call(f, "destroyOrigin");
        assertTrue((Boolean) call(f, "effective"));
        assertEquals(1, call(f, "aliasWrites"));
    }

    @Test public void switchingAfterOriginAlreadyPausedStillCommitsWithoutRemovingAnUnownedTask() throws Exception {
        Object f = newFixture(false);
        call(f, "pauseOrigin"); call(f, "save", true); call(f, "dispatchRequest"); call(f, "endAnimation");
        assertTrue("The saved preference becomes effective when no Activity remains foreground",
                (Boolean) call(f, "effective"));
        assertEquals("Do not guess which task to remove when its owner is unavailable", 0, call(f, "originRemovals"));
        assertEquals("No known Activity belongs to the request", 0, call(f, "originFinishes"));
        assertEquals("The live task keeps alias ownership until it naturally leaves", 0, call(f, "aliasWrites"));
    }

    @Test public void lateDestructionReconcilesAnAlreadyResumedFirstReentryWithoutASecondLaunch() throws Exception {
        for (boolean initial : Arrays.asList(false, true)) {
            Object f = newFixture(initial);
            call(f, "save", !initial); call(f, "dispatchRequest"); call(f, "endAnimation");
            call(f, "deadline");
            assertFalse((Boolean) call(f, "exitGuard"));
            assertEquals(initial, call(f, "effective"));
            assertEquals(0, call(f, "aliasWrites"));
            call(f, "openNewHome");
            call(f, "destroyOrigin"); call(f, "dispatchRequest");
            assertEquals(!initial, call(f, "effective"));
            assertEquals("The first surviving home must reconcile the committed style", 1, call(f, "homeRecreations"));
            assertEquals(0, call(f, "aliasWrites"));
            assertEquals("Do not remove the surviving task", 0, call(f, "newTaskRemovals"));
        }
    }

    @Test public void externalBrowserTaskIsNeverRemovedAndAliasWaitsForTheOtherWindow() throws Exception {
        Object f = newFixture(false);
        call(f, "makeOriginExternal"); call(f, "openOtherWindow");
        call(f, "save", true); call(f, "dispatchRequest"); call(f, "endAnimation");
        assertEquals(0, call(f, "originRemovals"));
        assertEquals(2, call(f, "originFinishes"));
        call(f, "destroyOrigin");
        assertTrue((Boolean) call(f, "effective"));
        assertEquals(0, call(f, "aliasWrites"));
        call(f, "destroyOtherWindow"); call(f, "dispatchRequest");
        assertEquals(1, call(f, "aliasWrites"));
        assertEquals(0, call(f, "newTaskRemovals"));
    }

    private static Map<String, String> frameworkBoundary() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("androidx/annotation/NonNull.java", "package androidx.annotation; public @interface NonNull {}");
        sources.put("android/os/Bundle.java", "package android.os; public class Bundle {}");
        sources.put("android/os/Looper.java", "package android.os; public class Looper { public static Looper getMainLooper() { return new Looper(); } }");
        sources.put("android/os/Handler.java", """
                package android.os;
                import java.util.*;
                public class Handler {
                    static final List<Runnable> posted = new ArrayList<>();
                    static final List<Runnable> delayed = new ArrayList<>();
                    public Handler(Looper looper) {}
                    public boolean post(Runnable r) { posted.add(r); return true; }
                    public boolean postDelayed(Runnable r, long ms) { delayed.add(r); return true; }
                    public void removeCallbacks(Runnable r) { posted.removeIf(x -> x == r); delayed.removeIf(x -> x == r); }
                    public static void dispatch() { while (!posted.isEmpty()) posted.remove(0).run(); }
                    public static void deadline() { if (!delayed.isEmpty()) delayed.remove(0).run(); }
                    public static void reset() { posted.clear(); delayed.clear(); }
                }
                """);
        sources.put("android/content/ComponentName.java", """
                package android.content;
                public class ComponentName {
                    private final String pkg;
                    public ComponentName(String p, String name) { pkg = p; }
                    public String getPackageName() { return pkg; }
                }
                """);
        sources.put("android/content/Intent.java", "package android.content; public class Intent { public ComponentName getComponent() { return null; } }");
        sources.put("android/content/res/Resources.java", """
                package android.content.res;
                public class Resources {
                    public static class DisplayMetrics { public float density = 1; }
                    public DisplayMetrics getDisplayMetrics() { return new DisplayMetrics(); }
                }
                """);
        sources.put("android/view/View.java", """
                package android.view;
                public class View {
                    public boolean isAttachedToWindow() { return true; }
                    public boolean isShown() { return true; }
                    public void setAlpha(float v) {} public void setScaleX(float v) {}
                    public void setScaleY(float v) {} public void setTranslationY(float v) {}
                    public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
                }
                """);
        sources.put("android/view/Window.java", """
                package android.view;
                public class Window {
                    private final View decor = new View();
                    public void addFlags(int flags) {} public void clearFlags(int flags) {}
                    public View getDecorView() { return decor; }
                }
                """);
        sources.put("android/view/WindowManager.java", "package android.view; public class WindowManager { public static class LayoutParams { public static final int FLAG_NOT_TOUCHABLE=16; } }");
        sources.put("android/content/Context.java", "package android.content; public class Context {}");
        sources.put("android/animation/TimeInterpolator.java", "package android.animation; public interface TimeInterpolator {}");
        sources.put("android/view/animation/AccelerateInterpolator.java", "package android.view.animation; public class AccelerateInterpolator implements android.animation.TimeInterpolator {}");
        sources.put("android/animation/Animator.java", "package android.animation; public class Animator { public interface AnimatorListener { void onAnimationEnd(Animator a); void onAnimationCancel(Animator a); } }");
        sources.put("android/animation/AnimatorListenerAdapter.java", "package android.animation; public class AnimatorListenerAdapter implements Animator.AnimatorListener { public void onAnimationEnd(Animator a) {} public void onAnimationCancel(Animator a) {} }");
        sources.put("android/animation/ValueAnimator.java", """
                package android.animation;
                import java.util.*;
                public class ValueAnimator extends Animator {
                    public interface AnimatorUpdateListener { void onAnimationUpdate(ValueAnimator a); }
                    public static ValueAnimator latest;
                    private final List<Animator.AnimatorListener> listeners = new ArrayList<>();
                    private boolean running;
                    public static ValueAnimator ofFloat(float... values) { latest = new ValueAnimator(); return latest; }
                    public ValueAnimator setDuration(long ms) { return this; }
                    public void setInterpolator(TimeInterpolator i) {}
                    public void addUpdateListener(AnimatorUpdateListener l) {} public Object getAnimatedValue() { return 1f; }
                    public void addListener(Animator.AnimatorListener l) { listeners.add(l); }
                    public void start() { running = true; } public boolean isRunning() { return running; }
                    public void end() { running = false; for (var l : List.copyOf(listeners)) l.onAnimationEnd(this); }
                    public void cancel() { running = false; for (var l : List.copyOf(listeners)) l.onAnimationCancel(this); }
                    public void removeAllListeners() { listeners.clear(); } public void removeAllUpdateListeners() {}
                }
                """);
        sources.put("android/app/Activity.java", """
                package android.app;
                public class Activity {
                    public int task; public boolean destroyed, finishing; public int finishes, recreations;
                    private final android.view.Window window = new android.view.Window();
                    public int getTaskId() { return task; } public boolean isDestroyed() { return destroyed; }
                    public boolean isFinishing() { return finishing; } public android.view.Window getWindow() { return window; }
                    public void finish() { finishing = true; finishes++; } public void recreate() { recreations++; }
                }
                """);
        sources.put("android/app/ActivityManager.java", """
                package android.app;
                import java.util.*;
                public class ActivityManager {
                    public static class RecentTaskInfo { public int taskId; public android.content.ComponentName baseActivity; public android.content.Intent baseIntent; }
                    public static class AppTask {
                        public final RecentTaskInfo info = new RecentTaskInfo(); public boolean gone; public int removals;
                        public RecentTaskInfo getTaskInfo() { return info; } public void finishAndRemoveTask() { removals++; }
                    }
                    public final List<AppTask> tasks = new ArrayList<>();
                    public List<AppTask> getAppTasks() { return tasks.stream().filter(t -> !t.gone).toList(); }
                }
                """);
        sources.put("android/app/Application.java", """
                package android.app;
                import android.os.Bundle;
                public class Application extends android.content.Context {
                    public interface ActivityLifecycleCallbacks {
                        void onActivityCreated(Activity a, Bundle b); void onActivityStarted(Activity a);
                        void onActivityResumed(Activity a); void onActivityPaused(Activity a); void onActivityStopped(Activity a);
                        void onActivityDestroyed(Activity a); void onActivitySaveInstanceState(Activity a, Bundle b);
                    }
                    public ActivityLifecycleCallbacks callbacks;
                    public final ActivityManager manager = new ActivityManager();
                    public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c) { callbacks = c; }
                    public String getPackageName() { return "test.nga"; }
                    public <T> T getSystemService(Class<T> cls) { return cls.cast(manager); }
                }
                """);
        sources.put("com/justwen/androidnga/ui/compose/miuix/NgaUiStyle.java", """
                package com.justwen.androidnga.ui.compose.miuix;
                public class NgaUiStyle {
                    private static boolean exiting;
                    public static boolean getAppearanceExitInProgress() { return exiting; }
                    public static void setAppearanceExitInProgress(boolean v) { exiting = v; }
                }
                """);
        sources.put("gov/anzong/androidnga/activity/BaseActivity.java", "package gov.anzong.androidnga.activity; public class BaseActivity extends android.app.Activity {}");
        sources.put("com/justwen/androidnga/ui/BaseActivity.java", "package com.justwen.androidnga.ui; public class BaseActivity extends android.app.Activity {}");
        sources.put("sp/phone/theme/ThemeManager.java", """
                package sp.phone.theme;
                public class ThemeManager {
                    private static final ThemeManager INSTANCE = new ThemeManager();
                    public static final class Companion { public ThemeManager getInstance() { return INSTANCE; } }
                    public static final Companion Companion = new Companion();
                    public boolean saved, effective;
                    public static ThemeManager getInstance() { return INSTANCE; }
                    public void applySavedAppearance() { effective = saved; }
                    public boolean isMiuixStyle() { return effective; }
                }
                """);
        sources.put("gov/anzong/androidnga/launcher/LauncherIconManager.java", """
                package gov.anzong.androidnga.launcher;
                public class LauncherIconManager {
                    public static int writes; public static boolean miuix;
                    public static boolean syncVerified(android.content.Context app, boolean v) { writes++; miuix = v; return true; }
                }
                """);
        return sources;
    }

    private static final String FIXTURE = """
            package fixture;
            import android.app.*;
            import gov.anzong.androidnga.appearance.AppearanceExitController;
            import gov.anzong.androidnga.activity.BaseActivity;
            import gov.anzong.androidnga.launcher.LauncherIconManager;
            import sp.phone.theme.ThemeManager;
            public class ExitFixture {
                final Application app = new Application();
                final BaseActivity home = new BaseActivity(), settings = new BaseActivity();
                final ActivityManager.AppTask origin = new ActivityManager.AppTask();
                BaseActivity newHome; ActivityManager.AppTask newTask; boolean newHomeStyle;
                public ExitFixture(boolean initial) throws Exception {
                    var singleton = AppearanceExitController.class.getDeclaredField("instance");
                    singleton.setAccessible(true); singleton.set(null, null);
                    android.os.Handler.reset();
                    com.justwen.androidnga.ui.compose.miuix.NgaUiStyle.setAppearanceExitInProgress(false);
                    LauncherIconManager.writes = 0; LauncherIconManager.miuix = initial;
                    ThemeManager.getInstance().saved = initial; ThemeManager.getInstance().effective = initial;
                    AppearanceExitController.install(app);
                    origin.info.taskId = 7; origin.info.baseActivity = new android.content.ComponentName("test.nga", "Home");
                    app.manager.tasks.add(origin);
                    home.task = settings.task = 7;
                    app.callbacks.onActivityCreated(home, null); app.callbacks.onActivityCreated(settings, null);
                    app.callbacks.onActivityResumed(settings);
                }
                public void save(boolean miuix) { ThemeManager.getInstance().saved = miuix; AppearanceExitController.request(); }
                public void dispatchRequest() { android.os.Handler.dispatch(); }
                public void pauseOrigin() { app.callbacks.onActivityPaused(settings); }
                public void endAnimation() { if (android.animation.ValueAnimator.latest != null) android.animation.ValueAnimator.latest.end(); }
                public void deadline() { android.os.Handler.deadline(); }
                public void destroyOrigin() {
                    origin.gone = true;
                    settings.destroyed = true; app.callbacks.onActivityDestroyed(settings);
                    home.destroyed = true; app.callbacks.onActivityDestroyed(home);
                }
                public void makeOriginExternal() { origin.info.baseActivity = new android.content.ComponentName("test.browser", "Browser"); }
                public void openOtherWindow() {
                    newTask = new ActivityManager.AppTask(); newTask.info.taskId = 8;
                    newTask.info.baseActivity = new android.content.ComponentName("test.nga", "Home");
                    app.manager.tasks.add(newTask);
                    newHome = new BaseActivity(); newHome.task = 8;
                    newHomeStyle = effective(); app.callbacks.onActivityCreated(newHome, null);
                }
                public void openNewHome() { openOtherWindow(); app.callbacks.onActivityResumed(newHome); }
                public void destroyOtherWindow() { newTask.gone = true; newHome.destroyed = true; app.callbacks.onActivityDestroyed(newHome); }
                public int originRemovals() { return origin.removals; }
                public int newTaskRemovals() { return newTask.removals; }
                public int originFinishes() { return home.finishes + settings.finishes; }
                public boolean effective() { return ThemeManager.getInstance().effective; }
                public boolean newHomeStyle() { return newHomeStyle; }
                public boolean aliasMiuix() { return LauncherIconManager.miuix; }
                public int aliasWrites() { return LauncherIconManager.writes; }
                public int homeRecreations() { return newHome.recreations; }
                public boolean exitGuard() { return com.justwen.androidnga.ui.compose.miuix.NgaUiStyle.getAppearanceExitInProgress(); }
            }
            """;
}
