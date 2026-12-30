package gov.anzong.androidnga.util

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.SystemClock
import coil.Coil
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ThreadUtils
import sp.phone.common.UserManagerImpl
import sp.phone.profile.ProfileCacheStore
import java.util.function.BooleanSupplier
import java.util.function.Consumer

/**
 * Opportunistic, background-only cleanup of rebuildable app caches plus Coil images.
 * Never treats the whole app cache, files directory, WebView data, or external storage as disposable.
 */
class AutoClearCache private constructor(
    private val application: Application,
) : Application.ActivityLifecycleCallbacks, SharedPreferences.OnSharedPreferenceChangeListener {

    private var observedPreferences: SharedPreferences? = null
    private var nextAllowedElapsedMillis = Long.MIN_VALUE

    /**
     * Called on activity resume and on an explicit preference change. All preferences, directory
     * inspection, durable rate limiting, Coil initialization, and deletion stay off the UI thread.
     */
    @Synchronized
    private fun requestCheck(preferenceChanged: Boolean) {
        if (preferenceChanged) nextAllowedElapsedMillis = Long.MIN_VALUE
        val elapsed = SystemClock.elapsedRealtime()
        if (elapsed < nextAllowedElapsedMillis || !RUN_GATE.tryAcquire()) return
        nextAllowedElapsedMillis = if (elapsed > Long.MAX_VALUE - AutoClearCachePolicy.COOLDOWN_MILLIS) {
            Long.MAX_VALUE
        } else {
            elapsed + AutoClearCachePolicy.COOLDOWN_MILLIS
        }
        try {
            ThreadUtils.postOnSubThread {
                try {
                    checkOnWorker()
                } catch (_: RuntimeException) {
                    // Bad preference types, unavailable storage or a failed cache owner must never
                    // crash the foreground app or fall back to deleting a broader directory.
                } finally {
                    RUN_GATE.release()
                }
            }
        } catch (_: RuntimeException) {
            RUN_GATE.release()
        }
    }

    private fun checkOnWorker() {
        val preferences = PreferenceUtils.getDefaultPreferences() ?: return
        if (observedPreferences == null) {
            // SharedPreferences listeners are weak references; this process-long object owns it.
            observedPreferences = preferences
            preferences.registerOnSharedPreferenceChangeListener(this)
        }
        val setting = preferences.getString(AutoClearCachePolicy.PREFERENCE_KEY, "0")
        if (AutoClearCachePolicy.thresholdBytes(setting) == 0L) return

        val runtime = application.getSharedPreferences(RUNTIME_PREFERENCES, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!AutoClearCachePolicy.isAttemptDue(now, runtime.getLong(LAST_ATTEMPT, 0L))) return
        // Persist before even scanning. Failed writes, unsafe paths and failed clears are throttled;
        // process recreation and frequent background/foreground transitions cannot cause a loop.
        if (!runtime.edit().putLong(LAST_ATTEMPT, now).commit()) return

        val cacheRoot = application.cacheDir ?: return
        val filesDirectory = application.filesDir ?: return
        if (!AutoClearCachePolicy.shouldClear(
                setting,
                AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory),
            )
        ) return
        clearOnWorker(
            application,
            BooleanSupplier {
                setting == preferences.getString(AutoClearCachePolicy.PREFERENCE_KEY, "0") &&
                    AutoClearCachePolicy.shouldClear(
                        setting,
                        AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory),
                    )
            },
            BooleanSupplier {
                setting == preferences.getString(AutoClearCachePolicy.PREFERENCE_KEY, "0")
            },
        )
    }

    override fun onSharedPreferenceChanged(preferences: SharedPreferences?, key: String?) {
        if (AutoClearCachePolicy.PREFERENCE_KEY == key) requestCheck(true)
    }

    override fun onActivityResumed(activity: Activity) {
        requestCheck(false)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    companion object {
        private const val RUNTIME_PREFERENCES = "auto_clear_cache_runtime"
        private const val LAST_ATTEMPT = "last_attempt_at"
        private val RUN_GATE = AutoClearCachePolicy.RunGate()
        private var instance: AutoClearCache? = null

        /** Register after preference migration. Installation itself does not open preferences or files. */
        @Synchronized
        fun install(application: Application) {
            if (instance != null || application.packageName != Application.getProcessName()) return
            val created = AutoClearCache(application)
            instance = created
            application.registerActivityLifecycleCallbacks(created)
        }

        /** Manual clearing ignores the automatic threshold, but shares its single-flight gate/owners. */
        fun clearManually(context: Context?, completion: Consumer<AppCacheCoordinator.Result>?) {
            if (!RUN_GATE.tryAcquire()) {
                reportResult(completion, AppCacheCoordinator.Result.BUSY)
                return
            }
            try {
                ThreadUtils.postOnSubThread {
                    val result = try {
                        clearOnWorker(context, BooleanSupplier { true }, BooleanSupplier { true })
                    } catch (_: RuntimeException) {
                        AppCacheCoordinator.Result.FAILED
                    } finally {
                        RUN_GATE.release()
                    }
                    reportResult(completion, result)
                }
            } catch (_: RuntimeException) {
                RUN_GATE.release()
                reportResult(completion, AppCacheCoordinator.Result.FAILED)
            }
        }

        private fun reportResult(
            completion: Consumer<AppCacheCoordinator.Result>?,
            result: AppCacheCoordinator.Result,
        ) {
            if (completion != null) {
                ThreadUtils.postOnMainThread { completion.accept(result) }
            }
        }

        @OptIn(ExperimentalCoilApi::class)
        private fun clearOnWorker(
            context: Context?,
            canStart: BooleanSupplier,
            canContinue: BooleanSupplier,
        ): AppCacheCoordinator.Result {
            if (context == null || ThreadUtils.isMainThread()) return AppCacheCoordinator.Result.FAILED
            val app = context.applicationContext ?: context
            return AppCacheCoordinator.clear(
                app.cacheDir,
                app.filesDir,
                object : AppCacheCoordinator.Owners {
                    private var imageLoader: ImageLoader? = null

                    override fun prepareImages() {
                        imageLoader = Coil.imageLoader(app)
                    }

                    override fun clearProfiles() {
                        ProfileCacheStore.clearAll(app)
                    }

                    override fun clearImages() {
                        val loader = imageLoader ?: Coil.imageLoader(app)
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                        AutoClearCachePolicy.clearResidualImageCacheFiles(app.cacheDir, app.filesDir)
                        AutoClearCachePolicy.clearLegacyImageCache(app.cacheDir, app.filesDir)
                    }

                    // Preserve the old manual cleanup's narrowly scoped legacy avatar URL cache.
                    // This API does not remove accounts, login credentials or application settings.
                    override fun clearAvatarUrls(): Boolean {
                        return UserManagerImpl.getInstance().clearAvatarUrl()
                    }
                },
                canStart,
                canContinue,
            )
        }
    }
}
