package gov.anzong.androidnga.util;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;

import com.bumptech.glide.Glide;

import java.io.File;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.base.util.ThreadUtils;
import sp.phone.common.UserManagerImpl;
import sp.phone.profile.ProfileCacheStore;

/**
 * Opportunistic, background-only cleanup of rebuildable app caches plus Glide images.
 * Never treats the whole app cache, files directory, WebView data, or external storage as disposable.
 */
public final class AutoClearCache implements Application.ActivityLifecycleCallbacks,
        SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String RUNTIME_PREFERENCES = "auto_clear_cache_runtime";
    private static final String LAST_ATTEMPT = "last_attempt_at";
    private static final AutoClearCachePolicy.RunGate RUN_GATE = new AutoClearCachePolicy.RunGate();
    private static AutoClearCache instance;

    private final Application application;
    private SharedPreferences observedPreferences;
    private long nextAllowedElapsedMillis = Long.MIN_VALUE;

    private AutoClearCache(Application application) {
        this.application = application;
    }

    /** Register after preference migration. Installation itself does not open preferences or files. */
    public static synchronized void install(Application application) {
        if (instance != null || !application.getPackageName().equals(Application.getProcessName())) return;
        instance = new AutoClearCache(application);
        application.registerActivityLifecycleCallbacks(instance);
    }

    /**
     * Called on activity resume and on an explicit preference change. All preferences, directory
     * inspection, durable rate limiting, Glide initialization, and deletion stay off the UI thread.
     */
    private synchronized void requestCheck(boolean preferenceChanged) {
        if (preferenceChanged) nextAllowedElapsedMillis = Long.MIN_VALUE;
        long elapsed = SystemClock.elapsedRealtime();
        if (elapsed < nextAllowedElapsedMillis || !RUN_GATE.tryAcquire()) return;
        nextAllowedElapsedMillis = elapsed > Long.MAX_VALUE - AutoClearCachePolicy.COOLDOWN_MILLIS
                ? Long.MAX_VALUE : elapsed + AutoClearCachePolicy.COOLDOWN_MILLIS;
        try {
            ThreadUtils.postOnSubThread(() -> {
                try {
                    checkOnWorker();
                } catch (RuntimeException ignored) {
                    // Bad preference types, unavailable storage or a failed cache owner must never
                    // crash the foreground app or fall back to deleting a broader directory.
                } finally {
                    RUN_GATE.release();
                }
            });
        } catch (RuntimeException ignored) {
            RUN_GATE.release();
        }
    }

    private void checkOnWorker() {
        SharedPreferences preferences = PreferenceUtils.getDefaultPreferences();
        if (preferences == null) return;
        if (observedPreferences == null) {
            // SharedPreferences listeners are weak references; this process-long object owns it.
            observedPreferences = preferences;
            preferences.registerOnSharedPreferenceChangeListener(this);
        }
        String setting = preferences.getString(AutoClearCachePolicy.PREFERENCE_KEY, "0");
        if (AutoClearCachePolicy.thresholdBytes(setting) == 0L) return;

        SharedPreferences runtime = application.getSharedPreferences(RUNTIME_PREFERENCES, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (!AutoClearCachePolicy.isAttemptDue(now, runtime.getLong(LAST_ATTEMPT, 0L))) return;
        // Persist before even scanning. Failed writes, unsafe paths and failed clears are throttled;
        // process recreation and frequent background/foreground transitions cannot cause a loop.
        if (!runtime.edit().putLong(LAST_ATTEMPT, now).commit()) return;

        File cacheRoot = application.getCacheDir();
        File filesDirectory = application.getFilesDir();
        if (cacheRoot == null || filesDirectory == null) return;
        if (!AutoClearCachePolicy.shouldClear(setting,
                AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory))) return;
        clearOnWorker(application,
                () -> setting.equals(preferences.getString(AutoClearCachePolicy.PREFERENCE_KEY, "0"))
                        && AutoClearCachePolicy.shouldClear(setting,
                        AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory)),
                () -> setting.equals(preferences.getString(AutoClearCachePolicy.PREFERENCE_KEY, "0")));
    }

    /** Manual clearing ignores the automatic threshold, but shares its single-flight gate/owners. */
    public static void clearManually(Context context, Consumer<AppCacheCoordinator.Result> completion) {
        if (!RUN_GATE.tryAcquire()) {
            reportResult(completion, AppCacheCoordinator.Result.BUSY);
            return;
        }
        try {
            ThreadUtils.postOnSubThread(() -> {
                AppCacheCoordinator.Result result;
                try {
                    result = clearOnWorker(context, () -> true, () -> true);
                } catch (RuntimeException ignored) {
                    result = AppCacheCoordinator.Result.FAILED;
                } finally {
                    RUN_GATE.release();
                }
                reportResult(completion, result);
            });
        } catch (RuntimeException ignored) {
            RUN_GATE.release();
            reportResult(completion, AppCacheCoordinator.Result.FAILED);
        }
    }

    private static void reportResult(Consumer<AppCacheCoordinator.Result> completion,
                                     AppCacheCoordinator.Result result) {
        if (completion != null) ThreadUtils.postOnMainThread(() -> completion.accept(result));
    }

    private static AppCacheCoordinator.Result clearOnWorker(Context context,
                                                            BooleanSupplier canStart,
                                                            BooleanSupplier canContinue) {
        if (context == null || ThreadUtils.isMainThread()) return AppCacheCoordinator.Result.FAILED;
        Context appContext = context.getApplicationContext();
        if (appContext == null) appContext = context;
        final Context app = appContext;
        return AppCacheCoordinator.clear(app.getCacheDir(), app.getFilesDir(),
                new AppCacheCoordinator.Owners() {
                    private Glide glide;
                    @Override public void prepareImages() { glide = Glide.get(app); }
                    @Override public void clearProfiles() { ProfileCacheStore.clearAll(app); }
                    @Override public void clearImages() { glide.clearDiskCache(); }
                    // Preserve the old manual cleanup's narrowly scoped legacy avatar URL cache.
                    // This API does not remove accounts, login credentials or application settings.
                    @Override public boolean clearAvatarUrls() { return UserManagerImpl.getInstance().clearAvatarUrl(); }
                }, canStart, canContinue);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if (AutoClearCachePolicy.PREFERENCE_KEY.equals(key)) requestCheck(true);
    }

    @Override public void onActivityResumed(Activity activity) { requestCheck(false); }
    @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) { }
    @Override public void onActivityStarted(Activity activity) { }
    @Override public void onActivityPaused(Activity activity) { }
    @Override public void onActivityStopped(Activity activity) { }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) { }
    @Override public void onActivityDestroyed(Activity activity) { }
}
