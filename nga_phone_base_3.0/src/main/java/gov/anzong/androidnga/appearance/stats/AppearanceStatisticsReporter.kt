package gov.anzong.androidnga.appearance.stats

import android.app.Activity
import android.app.Application
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import sp.phone.theme.ThemeManager
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Executors

/** Application-scoped dispatcher. Lifecycle/settings callers never touch files or the network. */
class AppearanceStatisticsReporter private constructor(application: Application) :
    Application.ActivityLifecycleCallbacks, SharedPreferences.OnSharedPreferenceChangeListener {

    private val main = Handler(Looper.getMainLooper())
    private val resumed = Collections.newSetFromMap(IdentityHashMap<Activity, Boolean>())
    private val owner = Executors.newSingleThreadExecutor { task -> Thread(task, "appearance-statistics").apply { isDaemon = true } }
    private val coordinator = AppearanceStatisticsCoordinator(
        AppearanceStatisticsFileStore { application.noBackupFilesDir },
        AppearanceStatisticsHttpTransport(), owner, System::currentTimeMillis,
    )

    init {
        application.registerActivityLifecycleCallbacks(this)
        PreferenceUtils.getDefaultPreferences().registerOnSharedPreferenceChangeListener(this)
        coordinator.start() // queues its first disk read; no file/client initialization on this thread
    }

    private fun sampleEffectiveAppearance() {
        coordinator.onForeground(if (ThemeManager.getInstance().isMiuixStyle) "miuix" else "classic")
    }

    override fun onActivityResumed(activity: Activity) { resumed.add(activity); sampleEffectiveAppearance() }
    override fun onActivityPaused(activity: Activity) { resumed.remove(activity) }
    override fun onActivityDestroyed(activity: Activity) { resumed.remove(activity) }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { }
    override fun onActivityStarted(activity: Activity) { }
    override fun onActivityStopped(activity: Activity) { }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) { }
    override fun onSharedPreferenceChanged(preferences: SharedPreferences, key: String?) {
        if (key == PreferenceKey.KEY_UI_STYLE) main.post {
            // KEY_UI_STYLE is desired, not rendered. Only ThemeManager's effective value is used.
            if (resumed.isNotEmpty()) sampleEffectiveAppearance()
        }
    }

    companion object {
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
