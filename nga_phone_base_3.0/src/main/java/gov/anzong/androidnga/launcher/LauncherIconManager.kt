package gov.anzong.androidnga.launcher

import android.annotation.TargetApi
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

/**
 * Changes only stable launcher aliases, never either real MainActivity target or its task mode.
 *
 * These component names are persisted by Android and launchers: keep both aliases in
 * every future manifest, even if the icon design or appearance setting changes again.
 */
object LauncherIconManager {
    private const val TAG = "LauncherIconManager"
    private const val CLASSIC_ALIAS = "gov.anzong.androidnga.launcher.ClassicLauncher"
    private const val MIUIX_ALIAS = "gov.anzong.androidnga.launcher.MiuixLauncher"
    private const val MAIN_ACTIVITY = "gov.anzong.androidnga.activity.MainActivity"
    private const val MIUIX_MAIN_ACTIVITY = "gov.anzong.androidnga.activity.MiuixMainActivity"

    /** Call after ThemeManager has read the stored preference, including on a cold start. */
    @JvmStatic
    @Synchronized
    fun sync(context: Context, miuixStyle: Boolean) {
        syncVerified(context, miuixStyle)
    }

    /** True only when PackageManager readback selected the requested alias, not fallback. */
    @JvmStatic
    @Synchronized
    fun syncVerified(context: Context, miuixStyle: Boolean): Boolean {
        return try {
            val result = LauncherIconPolicy.sync(
                miuixStyle,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                AndroidComponents(context),
            )
            if (result.failure != null) {
                Log.w(TAG, "Launcher sync: ${result.status}", result.failure)
            }
            result.status == LauncherIconPolicy.Status.ALREADY_SYNCED ||
                result.status == LauncherIconPolicy.Status.APPLIED
        } catch (failure: RuntimeException) {
            // PackageManager acquisition must not crash Application.onCreate either.
            Log.w(TAG, "Launcher sync unavailable; real MainActivity was not modified", failure)
            false
        }
    }

    private class AndroidComponents(context: Context) : LauncherIconPolicy.Components {
        private val packageManager: PackageManager
        private val packageName: String
        private val classic: ComponentName
        private val miuix: ComponentName
        private val main: ComponentName
        private val miuixMain: ComponentName

        init {
            val app = context.applicationContext ?: context
            packageManager = app.packageManager
            packageName = app.packageName
            classic = ComponentName(packageName, CLASSIC_ALIAS)
            miuix = ComponentName(packageName, MIUIX_ALIAS)
            main = ComponentName(packageName, MAIN_ACTIVITY)
            miuixMain = ComponentName(packageName, MIUIX_MAIN_ACTIVITY)
        }

        override fun isMainEnabled(): Boolean {
            return componentEnabled(main) && activityInfo(main).applicationInfo.enabled
        }

        override fun isEnabled(alias: LauncherIconPolicy.Alias): Boolean {
            return componentEnabled(component(alias))
        }

        override fun resolvesToMain(alias: LauncherIconPolicy.Alias): Boolean {
            val expectedTarget = if (alias == LauncherIconPolicy.Alias.CLASSIC) main else miuixMain
            // An enabled alias alone does not prove its real launch target is available.
            if (!componentEnabled(expectedTarget) || !activityInfo(expectedTarget).applicationInfo.enabled) {
                return false
            }
            // Do not use an explicit-component intent: that could resolve an alias without
            // a MAIN/LAUNCHER filter and would not prove it appears in the actual launcher.
            val launcher = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(packageName)
            val resolved = packageManager.queryIntentActivities(launcher, 0)
            val expectedName = component(alias).className
            for (result in resolved) {
                val info = result.activityInfo
                if (info != null &&
                    expectedName == info.name &&
                    packageName == info.packageName &&
                    componentEnabled(component(alias)) &&
                    expectedTarget.className == info.targetActivity &&
                    info.applicationInfo.enabled
                ) {
                    return true
                }
            }
            return false
        }

        override fun setEnabled(alias: LauncherIconPolicy.Alias, enabled: Boolean) {
            packageManager.setComponentEnabledSetting(
                component(alias),
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        }

        override fun setAtomically(selected: LauncherIconPolicy.Alias) {
            Api33.setAliases(packageManager, classic, miuix, selected)
        }

        private fun component(alias: LauncherIconPolicy.Alias): ComponentName {
            return if (alias == LauncherIconPolicy.Alias.CLASSIC) classic else miuix
        }

        private fun componentEnabled(component: ComponentName): Boolean {
            val override = packageManager.getComponentEnabledSetting(component)
            if (override == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                // DEFAULT means the manifest value, not "enabled" for both aliases.
                return activityInfo(component).enabled
            }
            return override == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }

        private fun activityInfo(component: ComponentName): ActivityInfo {
            return try {
                packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
            } catch (missing: PackageManager.NameNotFoundException) {
                throw IllegalStateException("Stable launcher component missing: $component", missing)
            }
        }
    }

    /** Isolate API 33 types so API 29-32 only load the ordered single-component path. */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33 {
        fun setAliases(
            packageManager: PackageManager,
            classic: ComponentName,
            miuix: ComponentName,
            selected: LauncherIconPolicy.Alias,
        ) {
            packageManager.setComponentEnabledSettings(
                listOf(
                    PackageManager.ComponentEnabledSetting(
                        classic,
                        if (selected == LauncherIconPolicy.Alias.CLASSIC) {
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        } else {
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        },
                        PackageManager.DONT_KILL_APP,
                    ),
                    PackageManager.ComponentEnabledSetting(
                        miuix,
                        if (selected == LauncherIconPolicy.Alias.MIUIX) {
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        } else {
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        },
                        PackageManager.DONT_KILL_APP,
                    ),
                ),
            )
        }
    }
}
