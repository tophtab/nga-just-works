package gov.anzong.androidnga.launcher;

import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.util.Log;

import java.util.Arrays;
import java.util.List;

/**
 * Changes only stable launcher aliases, never either real MainActivity target or its task mode.
 *
 * These component names are persisted by Android and launchers: keep both aliases in
 * every future manifest, even if the icon design or appearance setting changes again.
 */
public final class LauncherIconManager {
    private static final String TAG = "LauncherIconManager";
    private static final String CLASSIC_ALIAS = "gov.anzong.androidnga.launcher.ClassicLauncher";
    private static final String MIUIX_ALIAS = "gov.anzong.androidnga.launcher.MiuixLauncher";
    private static final String MAIN_ACTIVITY = "gov.anzong.androidnga.activity.MainActivity";
    private static final String MIUIX_MAIN_ACTIVITY = "gov.anzong.androidnga.activity.MiuixMainActivity";

    /** Call after ThemeManager has read the stored preference, including on a cold start. */
    public static synchronized void sync(Context context, boolean miuixStyle) {
        syncVerified(context, miuixStyle);
    }

    /** True only when PackageManager readback selected the requested alias, not fallback. */
    public static synchronized boolean syncVerified(Context context, boolean miuixStyle) {
        try {
            LauncherIconPolicy.Result result = LauncherIconPolicy.sync(miuixStyle,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    new AndroidComponents(context));
            if (result.failure != null) {
                Log.w(TAG, "Launcher sync: " + result.status, result.failure);
            }
            return result.status == LauncherIconPolicy.Status.ALREADY_SYNCED
                    || result.status == LauncherIconPolicy.Status.APPLIED;
        } catch (RuntimeException failure) {
            // PackageManager acquisition must not crash Application.onCreate either.
            Log.w(TAG, "Launcher sync unavailable; real MainActivity was not modified", failure);
            return false;
        }
    }

    private static final class AndroidComponents implements LauncherIconPolicy.Components {
        private final PackageManager packageManager;
        private final String packageName;
        private final ComponentName classic;
        private final ComponentName miuix;
        private final ComponentName main;
        private final ComponentName miuixMain;

        AndroidComponents(Context context) {
            Context app = context.getApplicationContext();
            if (app == null) {
                app = context;
            }
            packageManager = app.getPackageManager();
            packageName = app.getPackageName();
            classic = new ComponentName(packageName, CLASSIC_ALIAS);
            miuix = new ComponentName(packageName, MIUIX_ALIAS);
            main = new ComponentName(packageName, MAIN_ACTIVITY);
            miuixMain = new ComponentName(packageName, MIUIX_MAIN_ACTIVITY);
        }

        @Override
        public boolean isMainEnabled() {
            return componentEnabled(main) && activityInfo(main).applicationInfo.enabled;
        }

        @Override
        public boolean isEnabled(LauncherIconPolicy.Alias alias) {
            return componentEnabled(component(alias));
        }

        @Override
        public boolean resolvesToMain(LauncherIconPolicy.Alias alias) {
            ComponentName expectedTarget = alias == LauncherIconPolicy.Alias.CLASSIC ? main : miuixMain;
            // An enabled alias alone does not prove its real launch target is available.
            if (!componentEnabled(expectedTarget) || !activityInfo(expectedTarget).applicationInfo.enabled) {
                return false;
            }
            // Do not use an explicit-component intent: that could resolve an alias without
            // a MAIN/LAUNCHER filter and would not prove it appears in the actual launcher.
            Intent launcher = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName);
            List<ResolveInfo> resolved = packageManager.queryIntentActivities(launcher, 0);
            String expectedName = component(alias).getClassName();
            for (ResolveInfo result : resolved) {
                ActivityInfo info = result.activityInfo;
                if (info != null && expectedName.equals(info.name)
                        && packageName.equals(info.packageName)
                        && componentEnabled(component(alias))
                        && expectedTarget.getClassName().equals(info.targetActivity)
                        && info.applicationInfo.enabled) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void setEnabled(LauncherIconPolicy.Alias alias, boolean enabled) {
            packageManager.setComponentEnabledSetting(component(alias), enabled
                            ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP);
        }

        @Override
        public void setAtomically(LauncherIconPolicy.Alias selected) {
            Api33.setAliases(packageManager, classic, miuix, selected);
        }

        private ComponentName component(LauncherIconPolicy.Alias alias) {
            return alias == LauncherIconPolicy.Alias.CLASSIC ? classic : miuix;
        }

        private boolean componentEnabled(ComponentName component) {
            int override = packageManager.getComponentEnabledSetting(component);
            if (override == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                // DEFAULT means the manifest value, not "enabled" for both aliases.
                return activityInfo(component).enabled;
            }
            return override == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
        }

        private ActivityInfo activityInfo(ComponentName component) {
            try {
                return packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS);
            } catch (PackageManager.NameNotFoundException missing) {
                throw new IllegalStateException("Stable launcher component missing: " + component, missing);
            }
        }
    }

    /** Isolate API 33 types so API 29-32 only load the ordered single-component path. */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private static final class Api33 {
        static void setAliases(PackageManager packageManager, ComponentName classic,
                               ComponentName miuix, LauncherIconPolicy.Alias selected) {
            packageManager.setComponentEnabledSettings(Arrays.asList(
                    new PackageManager.ComponentEnabledSetting(classic,
                            selected == LauncherIconPolicy.Alias.CLASSIC
                                    ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP),
                    new PackageManager.ComponentEnabledSetting(miuix,
                            selected == LauncherIconPolicy.Alias.MIUIX
                                    ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP)));
        }
    }

    private LauncherIconManager() { }
}
