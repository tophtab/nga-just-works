package gov.anzong.androidnga.launcher;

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


/**
 * Runs the actual production LauncherIconManager and LauncherIconPolicy, not a policy reimplementation.
 * Android framework edges alone are private JVM fakes. Binary parsing/real launch is androidTest's job.
 * The isolated loader prevents mockable-android.jar's throwing stubs from replacing this boundary.
 */
public class LauncherIconManagerAdapterTest {
    private static URLClassLoader loader;
    private static Class<?> fixtureClass;
    private static Path temporary;
    private static final String CLASSIC = "gov.anzong.androidnga.launcher.ClassicLauncher";
    private static final String MIUIX = "gov.anzong.androidnga.launcher.MiuixLauncher";

    @BeforeClass
    public static void compileActualProductionAdapter() throws Exception {
        Path module = module();
        Path scratch = Paths.get(System.getenv().getOrDefault("TMPDIR", System.getProperty("java.io.tmpdir")));
        Files.createDirectories(scratch);
        temporary = Files.createTempDirectory(scratch, "nga-launcher-adapter-");
        Path classes = Files.createDirectories(temporary.resolve("classes"));
        Path prodClasses = Paths.get(LauncherIconManager.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path kotlinStdlib = Paths.get(kotlin.Unit.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Map<String, String> sources = frameworkBoundary();
        sources.put("fixture/LauncherFixture.java", FIXTURE);
        List<String> arguments = new ArrayList<>(Arrays.asList(
                "--release", "17", "-cp", prodClasses + java.io.File.pathSeparator + kotlinStdlib,
                "-d", classes.toString()));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = temporary.resolve(source.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue());
            arguments.add(file.toString());
        }
        // Android's unit-test compile bootclasspath does not expose javax.tools. Use the real
        // test JVM's JDK executable and keep its diagnostics separate from behavior failures.
        List<String> command = new ArrayList<>();
        command.add(Paths.get(System.getProperty("java.home"), "bin", "javac").toString());
        command.addAll(arguments);
        Process compilation = new ProcessBuilder(command).redirectErrorStream(true).start();
        String diagnostics = new String(compilation.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        assertEquals("Boundary harness compilation failed (not behavior RED): " + diagnostics,
                0, compilation.waitFor());
        loader = new URLClassLoader(new java.net.URL[]{classes.toUri().toURL(), prodClasses.toUri().toURL(), kotlinStdlib.toUri().toURL()}, null);
        fixtureClass = loader.loadClass("fixture.LauncherFixture");
    }

    @AfterClass
    public static void removePrivateBoundary() throws Exception {
        if (loader != null) loader.close();
        if (temporary != null) {
            try (var files = Files.walk(temporary)) {
                for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    @Test
    public void classicDefaultsAreIdempotentWithNoRealActivityWrites() throws Exception {
        for (int api : Arrays.asList(29, 33)) {
            Object fixture = fixture(api, false);
            assertTrue(sync(fixture, false));
            assertEquals("[]", call(fixture, "writes"));
            assertEquals(0, call(fixture, "realTargetWrites"));
        }
    }

    @Test
    public void api29Through32EnableAndVerifyDedicatedMiuixTargetBeforeDisablingClassic() throws Exception {
        for (int api : Arrays.asList(29, 30, 31, 32)) {
            Object fixture = fixture(api, false);
            assertTrue("Actual adapter rejects the dedicated Miuix target on API " + api, sync(fixture, true));
            assertEquals(2, call(fixture, "state", CLASSIC));
            assertEquals(1, call(fixture, "state", MIUIX));
            assertEquals("[MiuixLauncher=1, ClassicLauncher=2]", call(fixture, "writes"));
            assertTrue(sync(fixture, false));
            assertEquals(1, call(fixture, "state", CLASSIC));
            assertEquals(2, call(fixture, "state", MIUIX));
            assertEquals(0, call(fixture, "realTargetWrites"));
            assertEquals(0, call(fixture, "launcherGaps"));
        }
    }

    @Test
    public void api33UsesOneAtomicAliasBatchWithDedicatedTargetReadback() throws Exception {
        Object fixture = fixture(33, false);
        assertTrue(sync(fixture, true));
        assertEquals("[batch]", call(fixture, "writes"));
        assertEquals(2, call(fixture, "state", CLASSIC));
        assertEquals(1, call(fixture, "state", MIUIX));
        assertEquals(0, call(fixture, "realTargetWrites"));
    }

    @Test
    public void oldMiuixAliasStillPointingAtClassicMainIsRejectedAndRestoresClassic() throws Exception {
        for (int api : Arrays.asList(29, 33)) {
            Object fixture = fixture(api, true);
            assertFalse("Miuix alias may no longer target the classic launch theme", sync(fixture, true));
            assertEquals(1, call(fixture, "state", CLASSIC));
            assertEquals(2, call(fixture, "state", MIUIX));
            assertEquals(0, call(fixture, "realTargetWrites"));
        }
    }

    @Test
    public void persistedMiuixOverrideSurvivesRetargetingWithoutAnyComponentWrite() throws Exception {
        for (int api : Arrays.asList(29, 33)) {
            Object fixture = fixture(api, false);
            call(fixture, "seed", CLASSIC, 2);
            call(fixture, "seed", MIUIX, 1);
            assertTrue(sync(fixture, true));
            assertEquals("[]", call(fixture, "writes"));
            assertEquals(0, call(fixture, "realTargetWrites"));
        }
    }

    @Test
    public void disabledMiuixRealTargetFallsBackWithoutEnablingAnyRealActivity() throws Exception {
        for (int api : Arrays.asList(29, 33)) {
            Object fixture = fixture(api, false);
            call(fixture, "disableMiuixTarget");
            assertFalse(sync(fixture, true));
            assertEquals(1, call(fixture, "state", CLASSIC));
            assertEquals(2, call(fixture, "state", MIUIX));
            assertEquals(0, call(fixture, "realTargetWrites"));
        }
    }

    @Test
    public void missingMiuixRealTargetFallsBackToWorkingClassic() throws Exception {
        Object fixture = fixture(29, false);
        call(fixture, "removeMiuixTarget");
        assertFalse(sync(fixture, true));
        assertEquals(1, call(fixture, "state", CLASSIC));
        assertEquals(2, call(fixture, "state", MIUIX));
    }

    @Test
    public void wrongPackageOrMissingRealMainLauncherQueryCannotBeAccepted() throws Exception {
        for (String fault : Arrays.asList("wrongMiuixPackage", "hideMiuixFromLauncherQuery")) {
            Object fixture = fixture(29, false);
            call(fixture, fault);
            assertFalse(sync(fixture, true));
            assertEquals(1, call(fixture, "state", CLASSIC));
            assertEquals(2, call(fixture, "state", MIUIX));
        }
    }

    @Test
    public void bothEnabledMigrationOverridesConvergeToOneDedicatedMiuixLauncher() throws Exception {
        Object fixture = fixture(29, false);
        call(fixture, "seed", CLASSIC, 1);
        call(fixture, "seed", MIUIX, 1);
        assertTrue(sync(fixture, true));
        assertEquals(2, call(fixture, "state", CLASSIC));
        assertEquals(1, call(fixture, "state", MIUIX));
        assertEquals(0, call(fixture, "launcherGaps"));
    }

    @Test
    public void bothDisabledMigrationOverridesRecoverWithoutTouchingRealTargets() throws Exception {
        Object fixture = fixture(29, false);
        call(fixture, "seed", CLASSIC, 2);
        call(fixture, "seed", MIUIX, 2);
        assertTrue(sync(fixture, true));
        assertEquals(2, call(fixture, "state", CLASSIC));
        assertEquals(1, call(fixture, "state", MIUIX));
        assertEquals(0, call(fixture, "realTargetWrites"));
        assertEquals(0, call(fixture, "launcherGaps"));
    }

    @Test
    public void rejectedAliasEnableOrAtomicBatchLeavesClassicAvailable() throws Exception {
        for (int api : Arrays.asList(29, 33)) {
            Object fixture = fixture(api, false);
            call(fixture, api == 33 ? "rejectBatch" : "rejectMiuixEnable");
            assertFalse(sync(fixture, true));
            assertTrue((Boolean) call(fixture, "classicAvailable"));
            assertEquals(0, call(fixture, "realTargetWrites"));
        }
    }

    @Test
    public void disabledClassicMainOrApplicationFailsClosedWithoutAnyComponentWrite() throws Exception {
        for (String fault : Arrays.asList("disableClassicMain", "disableApplication")) {
            Object fixture = fixture(29, false);
            call(fixture, fault);
            assertFalse(sync(fixture, true));
            assertEquals("[]", call(fixture, "writes"));
            assertEquals(0, call(fixture, "realTargetWrites"));
        }
    }

    private static Object fixture(int api, boolean legacy) throws Exception {
        return fixtureClass.getConstructor(int.class, boolean.class).newInstance(api, legacy);
    }

    private static boolean sync(Object fixture, boolean miuix) throws Exception {
        return (Boolean) call(fixture, "sync", miuix);
    }

    private static Object call(Object fixture, String name, Object... arguments) throws Exception {
        Class<?>[] types = Arrays.stream(arguments).map(value -> value instanceof Boolean ? boolean.class
                : value instanceof Integer ? int.class : String.class).toArray(Class<?>[]::new);
        try {
            return fixtureClass.getMethod(name, types).invoke(fixture, arguments);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof AssertionError) throw (AssertionError) cause;
            if (cause instanceof Exception) throw (Exception) cause;
            throw new AssertionError(cause);
        }
    }

    private static Path module() {
        Path root = Paths.get("").toAbsolutePath();
        while (root != null) {
            Path module = root.resolve("nga_phone_base_3.0");
            if (Files.isRegularFile(module.resolve("src/main/AndroidManifest.xml"))) return module;
            root = root.getParent();
        }
        throw new AssertionError("Cannot locate app module");
    }

    private static Map<String, String> frameworkBoundary() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("android/annotation/TargetApi.java", "package android.annotation; public @interface TargetApi { int value(); }");
        sources.put("android/content/ComponentName.java", """
                package android.content;
                public final class ComponentName {
                    private final String packageName, className;
                    public ComponentName(String p, String c) { packageName=p; className=c; }
                    public String getPackageName() { return packageName; }
                    public String getClassName() { return className; }
                    @Override public boolean equals(Object o) {
                        return o instanceof ComponentName c && packageName.equals(c.packageName) && className.equals(c.className);
                    }
                    @Override public int hashCode() { return java.util.Objects.hash(packageName, className); }
                    @Override public String toString() { return packageName+"/"+className; }
                }
                """);
        sources.put("android/content/Context.java", """
                package android.content;
                public abstract class Context {
                    public Context getApplicationContext() { return this; }
                    public abstract String getPackageName();
                    public abstract android.content.pm.PackageManager getPackageManager();
                }
                """);
        sources.put("android/content/Intent.java", """
                package android.content;
                public final class Intent {
                    public static final String ACTION_MAIN="android.intent.action.MAIN", CATEGORY_LAUNCHER="android.intent.category.LAUNCHER";
                    private final String action;
                    private String packageName;
                    private final java.util.Set<String> categories = new java.util.HashSet<>();
                    public Intent(String action) { this.action=action; }
                    public Intent addCategory(String category) { categories.add(category); return this; }
                    public Intent setPackage(String p) { packageName=p; return this; }
                    public String getAction() { return action; }
                    public String getPackage() { return packageName; }
                    public java.util.Set<String> getCategories() { return categories; }
                    public ComponentName getComponent() { return null; }
                }
                """);
        sources.put("android/content/pm/ApplicationInfo.java", "package android.content.pm; public class ApplicationInfo { public boolean enabled=true; }");
        sources.put("android/content/pm/ActivityInfo.java", """
                package android.content.pm;
                public class ActivityInfo {
                    public String name, packageName, targetActivity;
                    public boolean enabled, exported=true;
                    public ApplicationInfo applicationInfo;
                }
                """);
        sources.put("android/content/pm/ResolveInfo.java", "package android.content.pm; public class ResolveInfo { public ActivityInfo activityInfo; }");
        sources.put("android/content/pm/PackageManager.java", """
                package android.content.pm;
                public abstract class PackageManager {
                    public static final int COMPONENT_ENABLED_STATE_DEFAULT=0, COMPONENT_ENABLED_STATE_ENABLED=1,
                        COMPONENT_ENABLED_STATE_DISABLED=2, COMPONENT_ENABLED_STATE_DISABLED_USER=3,
                        COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED=4, DONT_KILL_APP=1, MATCH_DISABLED_COMPONENTS=512;
                    public static class NameNotFoundException extends Exception { public NameNotFoundException(String m) { super(m); } }
                    public abstract int getComponentEnabledSetting(android.content.ComponentName component);
                    public abstract ActivityInfo getActivityInfo(android.content.ComponentName component, int flags) throws NameNotFoundException;
                    public abstract java.util.List<ResolveInfo> queryIntentActivities(android.content.Intent intent, int flags);
                    public abstract void setComponentEnabledSetting(android.content.ComponentName component, int state, int flags);
                    public abstract void setComponentEnabledSettings(java.util.List<ComponentEnabledSetting> settings);
                    public static final class ComponentEnabledSetting {
                        private final android.content.ComponentName component;
                        private final int state, flags;
                        public ComponentEnabledSetting(android.content.ComponentName c, int s, int f) { component=c; state=s; flags=f; }
                        public android.content.ComponentName getComponentName() { return component; }
                        public int getEnabledState() { return state; }
                        public int getEnabledFlags() { return flags; }
                    }
                }
                """);
        sources.put("android/os/Build.java", """
                package android.os;
                public final class Build {
                    public static final class VERSION { public static int SDK_INT=29; }
                    public static final class VERSION_CODES { public static final int TIRAMISU=33; }
                }
                """);
        sources.put("android/util/Log.java", "package android.util; public final class Log { public static int w(String t, String m, Throwable f) { return 0; } }");
        return sources;
    }

    private static final String FIXTURE = """
            package fixture;
            import android.content.*;
            import android.content.pm.*;
            import gov.anzong.androidnga.launcher.LauncherIconManager;
            import java.util.*;
            public final class LauncherFixture extends Context {
                private static final String PACKAGE="com.github.tophtab.ngajustworks.debug";
                private static final String C="gov.anzong.androidnga.launcher.ClassicLauncher", M="gov.anzong.androidnga.launcher.MiuixLauncher";
                private static final String MAIN="gov.anzong.androidnga.activity.MainActivity", MIUIX_MAIN="gov.anzong.androidnga.activity.MiuixMainActivity";
                private final FakePackageManager pm = new FakePackageManager();
                public LauncherFixture(int api, boolean legacy) {
                    android.os.Build.VERSION.SDK_INT=api;
                    pm.add(MAIN, true, null); pm.add(MIUIX_MAIN, true, null);
                    pm.add(C, true, MAIN); pm.add(M, false, legacy ? MAIN : MIUIX_MAIN);
                }
                @Override public String getPackageName() { return PACKAGE; }
                @Override public PackageManager getPackageManager() { return pm; }
                public boolean sync(boolean miuix) { return LauncherIconManager.syncVerified(this, miuix); }
                public void seed(String component, int value) { pm.states.put(component, value); }
                public int state(String component) { return pm.states.getOrDefault(component, 0); }
                public String writes() { return pm.writes.toString(); }
                public int realTargetWrites() { return pm.targetWrites; }
                public int launcherGaps() { return pm.gaps; }
                public boolean classicAvailable() { return pm.enabled(C) && pm.enabled(MAIN); }
                public void disableMiuixTarget() { pm.states.put(MIUIX_MAIN, 2); }
                public void removeMiuixTarget() { pm.infos.remove(MIUIX_MAIN); }
                public void wrongMiuixPackage() { pm.infos.get(M).packageName="foreign.package"; }
                public void hideMiuixFromLauncherQuery() { pm.hideMiuix=true; }
                public void rejectMiuixEnable() { pm.rejectMiuix=true; }
                public void rejectBatch() { pm.rejectBatch=true; }
                public void disableClassicMain() { pm.states.put(MAIN, 2); }
                public void disableApplication() { pm.application.enabled=false; }
                private static final class FakePackageManager extends PackageManager {
                    final ApplicationInfo application=new ApplicationInfo();
                    final Map<String, ActivityInfo> infos=new HashMap<>();
                    final Map<String, Integer> states=new HashMap<>();
                    final List<String> writes=new ArrayList<>();
                    int targetWrites, gaps;
                    boolean hideMiuix, rejectMiuix, rejectBatch;
                    void add(String name, boolean enabled, String target) {
                        ActivityInfo info=new ActivityInfo(); info.name=name; info.enabled=enabled;
                        info.packageName=PACKAGE; info.targetActivity=target; info.applicationInfo=application; infos.put(name, info);
                    }
                    boolean enabled(String name) {
                        ActivityInfo info=infos.get(name);
                        int state=states.getOrDefault(name, 0);
                        return info!=null && (state==0 ? info.enabled : state==1);
                    }
                    @Override public int getComponentEnabledSetting(ComponentName c) { checkPackage(c); return states.getOrDefault(c.getClassName(), 0); }
                    @Override public ActivityInfo getActivityInfo(ComponentName c, int flags) throws NameNotFoundException {
                        checkPackage(c);
                        if ((flags & MATCH_DISABLED_COMPONENTS)==0) throw new AssertionError("Must inspect disabled/default components");
                        ActivityInfo info=infos.get(c.getClassName());
                        if (info==null) throw new NameNotFoundException(c.toString());
                        return info;
                    }
                    @Override public List<ResolveInfo> queryIntentActivities(Intent intent, int flags) {
                        if (!Intent.ACTION_MAIN.equals(intent.getAction()) || !intent.getCategories().contains(Intent.CATEGORY_LAUNCHER)
                            || !PACKAGE.equals(intent.getPackage()) || intent.getComponent()!=null || flags!=0)
                            throw new AssertionError("Must query the actual enabled package MAIN/LAUNCHER set, not resolve an explicit class");
                        List<ResolveInfo> result=new ArrayList<>();
                        for (String name : List.of(C, M)) {
                            if (!enabled(name) || (name.equals(M) && hideMiuix)) continue;
                            ResolveInfo info=new ResolveInfo(); info.activityInfo=infos.get(name); result.add(info);
                        }
                        return result;
                    }
                    @Override public void setComponentEnabledSetting(ComponentName c, int state, int flags) {
                        validateWrite(c, flags);
                        if (rejectMiuix && c.getClassName().equals(M) && state==1) throw new IllegalStateException("OEM rejected enable");
                        writes.add(c.getClassName().substring(c.getClassName().lastIndexOf('.')+1)+"="+state);
                        states.put(c.getClassName(), state); checkGap();
                    }
                    @Override public void setComponentEnabledSettings(List<ComponentEnabledSetting> settings) {
                        if (rejectBatch) throw new IllegalStateException("OEM rejected batch");
                        if (settings.size()!=2) throw new AssertionError("Atomic batch must contain both stable aliases");
                        for (ComponentEnabledSetting setting : settings) validateWrite(setting.getComponentName(), setting.getEnabledFlags());
                        writes.add("batch");
                        for (ComponentEnabledSetting setting : settings) states.put(setting.getComponentName().getClassName(), setting.getEnabledState());
                        checkGap();
                    }
                    private void validateWrite(ComponentName c, int flags) {
                        checkPackage(c);
                        if (!List.of(C, M).contains(c.getClassName())) { targetWrites++; throw new AssertionError("Never change a real activity"); }
                        if (flags!=DONT_KILL_APP) throw new AssertionError("Must keep the running application alive");
                    }
                    private void checkPackage(ComponentName c) { if (!PACKAGE.equals(c.getPackageName())) throw new AssertionError("Wrong installed package"); }
                    private void checkGap() { if (!enabled(C) && !enabled(M)) gaps++; }
                }
            }
            """;
}
