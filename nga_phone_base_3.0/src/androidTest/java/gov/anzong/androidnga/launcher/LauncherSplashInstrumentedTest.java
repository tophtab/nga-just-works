package gov.anzong.androidnga.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.os.SystemClock;
import android.util.Xml;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.xmlpull.v1.XmlPullParser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import gov.anzong.androidnga.activity.MainActivity;

/** Real package parser, ShortcutService and activity launch checks. Requires an API29+ device. */
@RunWith(AndroidJUnit4.class)
public class LauncherSplashInstrumentedTest {
    private static final String CLASSIC = "gov.anzong.androidnga.launcher.ClassicLauncher";
    private static final String MIUIX = "gov.anzong.androidnga.launcher.MiuixLauncher";
    private static final String MAIN = "gov.anzong.androidnga.activity.MainActivity";
    private static final String MIUIX_MAIN = "gov.anzong.androidnga.activity.MiuixMainActivity";
    private Context context;
    private PackageManager pm;
    private int classicState;
    private int miuixState;
    private int miuixMainState;
    private boolean classicWasEnabled;

    @Before
    public void rememberExactOverrides() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        pm = context.getPackageManager();
        classicState = pm.getComponentEnabledSetting(component(CLASSIC));
        miuixState = pm.getComponentEnabledSetting(component(MIUIX));
        miuixMainState = pm.getComponentEnabledSetting(component(MIUIX_MAIN));
        classicWasEnabled = enabled(CLASSIC);
    }

    @After
    public void restoreExactOverridesWithoutWritingAnAppearancePreference() {
        if (pm == null) return;
        if (pm.getComponentEnabledSetting(component(MIUIX_MAIN)) != miuixMainState) {
            pm.setComponentEnabledSetting(component(MIUIX_MAIN), miuixMainState, PackageManager.DONT_KILL_APP);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            Api33.restore(pm, component(CLASSIC), classicState, component(MIUIX), miuixState);
        } else if (classicWasEnabled) {
            pm.setComponentEnabledSetting(component(CLASSIC), classicState, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(component(MIUIX), miuixState, PackageManager.DONT_KILL_APP);
        } else {
            pm.setComponentEnabledSetting(component(MIUIX), miuixState, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(component(CLASSIC), classicState, PackageManager.DONT_KILL_APP);
        }
    }

    @Test
    public void parsedAliasesInheritTheCorrectTargetThemeAndBothRealTargetsStayEnabled() throws Exception {
        assertTrue(MainActivity.class.isAssignableFrom(Class.forName(MIUIX_MAIN)));
        for (boolean miuix : Arrays.asList(false, true)) {
            assertTrue(LauncherIconManager.syncVerified(context, miuix));
            ResolveInfo resolved = onlyEnabledLauncher();
            ActivityInfo alias = pm.getActivityInfo(component(miuix ? MIUIX : CLASSIC),
                    PackageManager.GET_META_DATA | PackageManager.MATCH_DISABLED_COMPONENTS);
            assertEquals(miuix ? MIUIX : CLASSIC, resolved.activityInfo.name);
            assertEquals(miuix ? MIUIX_MAIN : MAIN, resolved.activityInfo.targetActivity);
            assertEquals(resolved.activityInfo.targetActivity, alias.targetActivity);
            int theme = context.getResources().getIdentifier(miuix ? "AppTheme.Launch.Miuix" : "AppTheme.Launch",
                    "style", context.getPackageName());
            assertTrue("Missing dedicated target theme", theme != 0);
            assertEquals(theme, alias.getThemeResource());
            assertNotNull(alias.metaData);
            assertTrue(alias.metaData.getInt("android.app.shortcuts") != 0);
            assertTrue(enabled(MAIN));
            assertTrue(enabled(MIUIX_MAIN));
        }
    }

    @Test
    public void actualLauncherIntentsInstantiateTheSelectedMainSubclass() {
        for (boolean miuix : Arrays.asList(false, true)) {
            assertTrue(LauncherIconManager.syncVerified(context, miuix));
            Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component(miuix ? MIUIX : CLASSIC))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(launch)) {
                scenario.onActivity(activity -> assertEquals(miuix ? MIUIX_MAIN : MAIN,
                        activity.getClass().getName()));
            }
        }
    }

    @Test
    public void nativeStaticShortcutIntentsResolveToTheVariantRealRootEvenWithItsAliasDisabled() throws Exception {
        for (boolean miuix : Arrays.asList(false, true)) {
            assertTrue(LauncherIconManager.syncVerified(context, !miuix));
            ActivityInfo alias = pm.getActivityInfo(component(miuix ? MIUIX : CLASSIC),
                    PackageManager.GET_META_DATA | PackageManager.MATCH_DISABLED_COMPONENTS);
            List<Intent> intents = parseShortcutIntents(alias.metaData.getInt("android.app.shortcuts"));
            assertEquals(4, intents.size());
            for (int i = 0; i < intents.size(); i++) {
                Intent intent = intents.get(i);
                assertNotNull(intent.getComponent());
                assertEquals(context.getPackageName(), intent.getComponent().getPackageName());
                assertEquals(i % 2 == 0 ? (miuix ? MIUIX_MAIN : MAIN)
                        : "gov.anzong.androidnga.activity.TopicListActivity", intent.getComponent().getClassName());
                assertNotNull("Shortcut target must resolve in the installed build", pm.resolveActivity(intent, 0));
            }
        }
    }

    @Test
    public void shortcutServiceRetainsStableIdsAndUpdatesTheVariantBackStackAfterSwitching() {
        ShortcutManager shortcuts = context.getSystemService(ShortcutManager.class);
        assertNotNull(shortcuts);
        Set<String> expectedIds = new HashSet<>(Arrays.asList("shortcut_id_daxuanwo", "shortcut_id_yishiting"));
        for (boolean miuix : Arrays.asList(false, true)) {
            assertTrue(LauncherIconManager.syncVerified(context, miuix));
            String root = miuix ? MIUIX_MAIN : MAIN;
            List<ShortcutInfo> manifest = shortcuts.getManifestShortcuts();
            long deadline = SystemClock.uptimeMillis() + 3000;
            while (!shortcutsMatch(manifest, expectedIds, root) && SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(50);
                manifest = shortcuts.getManifestShortcuts();
            }
            assertTrue("ShortcutService has not published the selected variant's two stable shortcuts",
                    shortcutsMatch(manifest, expectedIds, root));
            for (ShortcutInfo shortcut : manifest) {
                assertEquals(miuix ? MIUIX : CLASSIC, shortcut.getActivity().getClassName());
            }
        }
    }

    @Test
    public void retainedMiuixAliasOverrideMigratesWithoutDisablingEitherRealTarget() throws Exception {
        int originalMain = pm.getComponentEnabledSetting(component(MAIN));
        pm.setComponentEnabledSetting(component(MIUIX), PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
        pm.setComponentEnabledSetting(component(CLASSIC), PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        assertTrue(LauncherIconManager.syncVerified(context, true));
        assertEquals(MIUIX_MAIN, onlyEnabledLauncher().activityInfo.targetActivity);
        assertEquals(originalMain, pm.getComponentEnabledSetting(component(MAIN)));
        assertEquals(miuixMainState, pm.getComponentEnabledSetting(component(MIUIX_MAIN)));
        assertTrue(enabled(MAIN));
        assertTrue(enabled(MIUIX_MAIN));
    }

    @Test
    public void disabledMiuixRealTargetFallsBackRatherThanBeingReenabledByTheManager() throws Exception {
        pm.setComponentEnabledSetting(component(MIUIX_MAIN), PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        assertFalse(LauncherIconManager.syncVerified(context, true));
        assertEquals(MAIN, onlyEnabledLauncher().activityInfo.targetActivity);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                pm.getComponentEnabledSetting(component(MIUIX_MAIN)));
        assertTrue(enabled(MAIN));
    }

    private boolean shortcutsMatch(List<ShortcutInfo> manifest, Set<String> ids, String root) {
        Set<String> actualIds = new HashSet<>();
        if (manifest.size() != 2) return false;
        for (ShortcutInfo shortcut : manifest) {
            actualIds.add(shortcut.getId());
            Intent[] intents = shortcut.getIntents();
            if (intents.length != 2 || intents[0].getComponent() == null
                    || !root.equals(intents[0].getComponent().getClassName())
                    || !context.getPackageName().equals(intents[0].getComponent().getPackageName())) return false;
        }
        return ids.equals(actualIds);
    }

    private List<Intent> parseShortcutIntents(int resource) throws Exception {
        List<Intent> intents = new ArrayList<>();
        try (XmlResourceParser parser = context.getResources().getXml(resource)) {
            for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlPullParser.START_TAG && "intent".equals(parser.getName())) {
                    intents.add(Intent.parseIntent(context.getResources(), parser, Xml.asAttributeSet(parser)));
                }
            }
        }
        return intents;
    }

    private ResolveInfo onlyEnabledLauncher() {
        List<ResolveInfo> launchers = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.getPackageName()), 0);
        assertEquals(1, launchers.size());
        return launchers.get(0);
    }

    private boolean enabled(String name) throws Exception {
        ComponentName component = component(name);
        int state = pm.getComponentEnabledSetting(component);
        return state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                ? pm.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
                : state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    private ComponentName component(String name) {
        return new ComponentName(context.getPackageName(), name);
    }

    @TargetApi(33)
    private static final class Api33 {
        static void restore(PackageManager pm, ComponentName classic, int classicState,
                            ComponentName miuix, int miuixState) {
            pm.setComponentEnabledSettings(Arrays.asList(
                    new PackageManager.ComponentEnabledSetting(classic, classicState, PackageManager.DONT_KILL_APP),
                    new PackageManager.ComponentEnabledSetting(miuix, miuixState, PackageManager.DONT_KILL_APP)));
        }
    }
}
