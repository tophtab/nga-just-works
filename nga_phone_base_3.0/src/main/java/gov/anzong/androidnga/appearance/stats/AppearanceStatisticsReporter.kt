package gov.anzong.androidnga.appearance.stats

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.activity.MainActivity
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationPolicy
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationRepository
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.TabletSplit
import gov.anzong.androidnga.util.AutoClearCachePolicy
import sp.phone.ui.fragment.BoardSubTabs
import sp.phone.theme.ThemeManager
import java.util.concurrent.Executors

/** Application-scoped dispatcher. Lifecycle/settings callers never touch files or the network. */
class AppearanceStatisticsReporter internal constructor(
    application: Application,
    coordinatorFactory: () -> AppearanceStatisticsCoordinator = { createCoordinator(application) },
) :
    Application.ActivityLifecycleCallbacks, SharedPreferences.OnSharedPreferenceChangeListener, ComponentCallbacks {

    private val main = Handler(Looper.getMainLooper())
    private val resumed = LinkedHashSet<Activity>()
    private val sampleRunnable = Runnable { sampleEffectiveAppearance() }
    private val coordinator by lazy(coordinatorFactory)

    init {
        application.registerActivityLifecycleCallbacks(this)
        application.registerComponentCallbacks(this)
        PreferenceUtils.getDefaultPreferences().registerOnSharedPreferenceChangeListener(this)
    }

    private fun scheduleSample() {
        main.removeCallbacks(sampleRunnable)
        main.post(sampleRunnable)
    }

    private fun sampleEffectiveAppearance() {
        // Maximum window metrics must come from a real resumed host, never an app context/pane.
        val activity = resumed.lastOrNull() ?: return
        // The server freezes the first report. The welcome host still has the pre-setup theme,
        // even after WELCOME_SHOWN is written. Its replacement resumes after confirm or skip.
        if (activity.isFinishing || activity.isDestroyed) return
        if (activity is MainActivity && activity.showingWelcome) return
        val appearance = ThemeManager.getInstance().getUiStyle()
        val bottomBar = if (appearance == "miuix") MiuixHomeNavigationPolicy.platformStyle(
            MiuixHomeNavigationRepository.initialStyle(), Build.VERSION.SDK_INT,
        ) else AppearanceStatisticsProfile.NOT_APPLICABLE
        val tablet = TabletSplit.isTabletDevice(activity)
        val profile = AppearanceStatisticsProfile.fromConfiguration(
            BuildConfig.VERSION_NAME, appearance, bottomBar, tablet,
            if (tablet) PreferenceUtils.getData(PreferenceKey.KEY_TABLET_SPLIT, true) else true,
            if (tablet) PreferenceUtils.getData(PreferenceKey.KEY_HOME_LAYOUT, "fill") else "fill",
            predictiveBack = PreferenceUtils.getData(PreferenceKey.KEY_PREDICTIVE_BACK, false),
            autoClearCache = PreferenceUtils.getData(AutoClearCachePolicy.PREFERENCE_KEY, "0"),
            boardTabs = BoardSubTabs.isEnabled(),
            autoCheckUpdates = PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true),
        )
        coordinator.onForeground(appearance, profile)
    }

    override fun onActivityResumed(activity: Activity) { resumed.add(activity); scheduleSample() }
    override fun onActivityPaused(activity: Activity) { resumed.remove(activity) }
    override fun onActivityDestroyed(activity: Activity) { resumed.remove(activity) }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { }
    override fun onActivityStarted(activity: Activity) { }
    override fun onActivityStopped(activity: Activity) { }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) { }
    override fun onSharedPreferenceChanged(preferences: SharedPreferences, key: String?) {
        if (key == null || key in SNAPSHOT_KEYS) scheduleSample()
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        scheduleSample()
    }
    override fun onLowMemory() { }

    companion object {
        private val SNAPSHOT_KEYS = setOf(PreferenceKey.KEY_UI_STYLE, PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM,
            PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, PreferenceKey.KEY_TABLET_SPLIT, PreferenceKey.KEY_HOME_LAYOUT,
            PreferenceKey.KEY_PREDICTIVE_BACK, AutoClearCachePolicy.PREFERENCE_KEY, PreferenceKey.KEY_BOARD_SUB_TABS,
            PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES)
        private var instance: AppearanceStatisticsReporter? = null
        fun install(application: Application) {
            // Test APKs can share the release version and package name.
            if (BuildConfig.BUILD_TYPE != "release" || BuildConfig.DEBUG) return
            if (instance == null) instance = AppearanceStatisticsReporter(application)
        }

        fun onEffectiveAppearanceChanged() {
            instance?.scheduleSample()
        }
    }
}

private fun createCoordinator(app: Application): AppearanceStatisticsCoordinator {
    val owner = Executors.newSingleThreadExecutor { task ->
        Thread(task, "appearance-statistics").apply { isDaemon = true }
    }
    return AppearanceStatisticsCoordinator(
        AppearanceStatisticsFileStore { app.noBackupFilesDir },
        AppearanceStatisticsHttpTransport(),
        owner,
        System::currentTimeMillis,
    ).also { it.start() }
}
