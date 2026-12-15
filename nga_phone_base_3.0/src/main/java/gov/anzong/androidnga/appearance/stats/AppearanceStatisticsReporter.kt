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
class AppearanceStatisticsReporter private constructor(application: Application) :
    Application.ActivityLifecycleCallbacks, SharedPreferences.OnSharedPreferenceChangeListener, ComponentCallbacks {

    private val main = Handler(Looper.getMainLooper())
    private val resumed = LinkedHashSet<Activity>()
    private val owner = Executors.newSingleThreadExecutor { task -> Thread(task, "appearance-statistics").apply { isDaemon = true } }
    private val coordinator = AppearanceStatisticsCoordinator(
        AppearanceStatisticsFileStore { application.noBackupFilesDir },
        AppearanceStatisticsHttpTransport(), owner, System::currentTimeMillis,
    )

    init {
        application.registerActivityLifecycleCallbacks(this)
        application.registerComponentCallbacks(this)
        PreferenceUtils.getDefaultPreferences().registerOnSharedPreferenceChangeListener(this)
        coordinator.start() // queues its first disk read; no file/client initialization on this thread
    }

    private fun sampleEffectiveAppearance() {
        // Maximum window metrics must come from a real resumed host, never an app context/pane.
        val activity = resumed.lastOrNull() ?: return
        val appearance = if (ThemeManager.getInstance().isMiuixStyle) "miuix" else "classic"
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

    override fun onActivityResumed(activity: Activity) { resumed.add(activity); sampleEffectiveAppearance() }
    override fun onActivityPaused(activity: Activity) { resumed.remove(activity) }
    override fun onActivityDestroyed(activity: Activity) { resumed.remove(activity) }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { }
    override fun onActivityStarted(activity: Activity) { }
    override fun onActivityStopped(activity: Activity) { }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) { }
    override fun onSharedPreferenceChanged(preferences: SharedPreferences, key: String?) {
        if (key == null || key in SNAPSHOT_KEYS) main.post {
            // UI preference is desired, not rendered. ThemeManager supplies the effective style.
            if (resumed.isNotEmpty()) sampleEffectiveAppearance()
        }
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        main.post { if (resumed.isNotEmpty()) sampleEffectiveAppearance() }
    }
    override fun onLowMemory() { }

    companion object {
        private val SNAPSHOT_KEYS = setOf(PreferenceKey.KEY_UI_STYLE, PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM,
            PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, PreferenceKey.KEY_TABLET_SPLIT, PreferenceKey.KEY_HOME_LAYOUT,
            PreferenceKey.KEY_PREDICTIVE_BACK, AutoClearCachePolicy.PREFERENCE_KEY, PreferenceKey.KEY_BOARD_SUB_TABS,
            PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES)
        private var instance: AppearanceStatisticsReporter? = null
        @JvmStatic fun install(application: Application) {
            if (instance == null) instance = AppearanceStatisticsReporter(application)
        }

        @JvmStatic fun onEffectiveAppearanceChanged() {
            val current = instance ?: return
            current.main.post { if (current.resumed.isNotEmpty()) current.sampleEffectiveAppearance() }
        }
    }
}