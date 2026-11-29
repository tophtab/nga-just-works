package gov.anzong.androidnga.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Pure JVM safety tests; Android's package parser and launcher still need device acceptance. */
public class LauncherIconPolicyTest {

    @Test
    public void classicManifestDefaultsAreAlreadySyncedWithoutWrites() {
        FakeComponents components = new FakeComponents();

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(false, false, components);

        assertEquals(LauncherIconPolicy.Status.ALREADY_SYNCED, result.status);
        assertTrue(components.classic);
        assertFalse(components.miuix);
        assertTrue(components.writes.isEmpty());
        assertTrue(components.resolutionReads > 0);
    }

    @Test
    public void api29To32EnablesAndResolvesNewAliasBeforeDisablingOldAndCanReverse() {
        FakeComponents components = new FakeComponents();

        assertEquals(LauncherIconPolicy.Status.APPLIED,
                LauncherIconPolicy.sync(true, false, components).status);
        assertEquals(Arrays.asList("MIUIX=true", "CLASSIC=false"), components.writes);
        assertFalse(components.classic);
        assertTrue(components.miuix);
        assertEquals(0, components.launcherGaps);

        components.writes.clear();
        assertEquals(LauncherIconPolicy.Status.APPLIED,
                LauncherIconPolicy.sync(false, false, components).status);
        assertEquals(Arrays.asList("CLASSIC=true", "MIUIX=false"), components.writes);
        assertTrue(components.classic);
        assertFalse(components.miuix);
        assertEquals(0, components.launcherGaps);
    }

    @Test
    public void api33SwitchesBothAliasesAtomicallyAndCanReverse() {
        FakeComponents components = new FakeComponents();

        assertEquals(LauncherIconPolicy.Status.APPLIED,
                LauncherIconPolicy.sync(true, true, components).status);
        assertEquals(Arrays.asList("atomic:MIUIX"), components.writes);
        components.writes.clear();
        assertEquals(LauncherIconPolicy.Status.APPLIED,
                LauncherIconPolicy.sync(false, true, components).status);
        assertEquals(Arrays.asList("atomic:CLASSIC"), components.writes);
        assertEquals(0, components.launcherGaps);
    }

    @Test
    public void repeatedColdStartSyncDoesNotRewriteTheSelectedMiuixAlias() {
        FakeComponents components = new FakeComponents();
        components.classic = false;
        components.miuix = true;

        assertEquals(LauncherIconPolicy.Status.ALREADY_SYNCED,
                LauncherIconPolicy.sync(true, true, components).status);
        assertTrue(components.writes.isEmpty());
        assertTrue(components.resolutionReads > 0);
    }

    @Test
    public void failureDisablingClassicRestoresAndReadsBackClassic() {
        FakeComponents components = new FakeComponents();
        components.failDisableClassic = true;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(true, false, components);

        assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, result.status);
        assertNotNull(result.failure);
        assertEquals(Arrays.asList("MIUIX=true", "CLASSIC=false", "CLASSIC=true", "MIUIX=false"),
                components.writes);
        assertTrue(components.classic);
        assertFalse(components.miuix);
        assertTrue(components.classicResolved);
        assertEquals(0, components.launcherGaps);
    }

    @Test
    public void unresolvableNewAliasNeverDisablesTheWorkingClassicAlias() {
        FakeComponents components = new FakeComponents();
        components.miuixResolves = false;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(true, false, components);

        assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, result.status);
        assertFalse(components.writes.contains("CLASSIC=false"));
        assertTrue(components.classic);
        assertFalse(components.miuix);
        assertTrue(components.classicResolved);
        assertEquals(0, components.launcherGaps);
    }

    @Test
    public void silentlyIgnoredEnableIsDetectedByReadbackAndFallsBackToClassic() {
        FakeComponents components = new FakeComponents();
        components.ignoreMiuixEnable = true;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(true, false, components);

        assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, result.status);
        assertNotNull(result.failure);
        assertTrue(components.classic);
        assertFalse(components.miuix);
        assertFalse(components.writes.contains("CLASSIC=false"));
        assertTrue(components.classicResolved);
    }

    @Test
    public void atomicFailureRestoresClassicAndVerifiesIt() {
        FakeComponents components = new FakeComponents();
        components.classic = false;
        components.miuix = true;
        components.failAtomic = true;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(false, true, components);

        assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, result.status);
        assertEquals(Arrays.asList("atomic:CLASSIC", "atomic:CLASSIC", "CLASSIC=true", "MIUIX=false"),
                components.writes);
        assertTrue(components.classic);
        assertFalse(components.miuix);
        assertTrue(components.classicResolved);
        assertEquals(0, components.launcherGaps);
    }

    @Test
    public void failedClassicRecoveryDoesNotDisableTheOnlyWorkingMiuixAlias() {
        FakeComponents components = new FakeComponents();
        components.classic = false;
        components.miuix = true;
        components.failEnableClassic = true;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(false, false, components);

        assertEquals(LauncherIconPolicy.Status.FAILED, result.status);
        assertNotNull(result.failure);
        assertFalse(components.classic);
        assertTrue(components.miuix);
        assertFalse(components.writes.contains("MIUIX=false"));
        assertEquals(0, components.launcherGaps);
    }

    @Test
    public void coldStartRepairsBothDisabledAndCollapsesBothEnabled() {
        FakeComponents components = new FakeComponents();
        components.classic = false;
        components.miuix = false;

        assertEquals(LauncherIconPolicy.Status.APPLIED,
                LauncherIconPolicy.sync(false, false, components).status);
        assertTrue(components.classic);
        assertFalse(components.miuix);
        components.classic = true;
        components.miuix = true;
        components.writes.clear();
        assertEquals(LauncherIconPolicy.Status.APPLIED,
                LauncherIconPolicy.sync(true, true, components).status);
        assertEquals(Arrays.asList("atomic:MIUIX"), components.writes);
        assertFalse(components.classic);
        assertTrue(components.miuix);
    }

    @Test
    public void disabledRealMainIsAReportedFailureAndIsNeverMutatedByAliasPolicy() {
        FakeComponents components = new FakeComponents();
        components.mainEnabled = false;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(true, false, components);

        assertEquals(LauncherIconPolicy.Status.FAILED, result.status);
        assertNotNull(result.failure);
        assertTrue(components.writes.isEmpty());
    }

    @Test
    public void packageReadFailureIsReportedWithoutEscapingToApplicationStartup() {
        FakeComponents components = new FakeComponents();
        components.failRead = true;

        LauncherIconPolicy.Result result = LauncherIconPolicy.sync(true, true, components);

        assertEquals(LauncherIconPolicy.Status.FAILED, result.status);
        assertNotNull(result.failure);
        assertTrue(components.writes.isEmpty());
    }

    private static final class FakeComponents implements LauncherIconPolicy.Components {
        boolean classic = true;
        boolean miuix;
        boolean mainEnabled = true;
        boolean miuixResolves = true;
        boolean failDisableClassic;
        boolean failEnableClassic;
        boolean ignoreMiuixEnable;
        boolean failAtomic;
        boolean failRead;
        boolean classicResolved;
        boolean newAliasResolved;
        int resolutionReads;
        int launcherGaps;
        final List<String> writes = new ArrayList<>();

        @Override
        public boolean isMainEnabled() {
            if (failRead) {
                throw new SecurityException("package query denied");
            }
            return mainEnabled;
        }

        @Override
        public boolean isEnabled(LauncherIconPolicy.Alias alias) {
            return alias == LauncherIconPolicy.Alias.CLASSIC ? classic : miuix;
        }

        @Override
        public boolean resolvesToMain(LauncherIconPolicy.Alias alias) {
            resolutionReads++;
            boolean resolved = mainEnabled && isEnabled(alias)
                    && (alias == LauncherIconPolicy.Alias.CLASSIC || miuixResolves);
            if (resolved) {
                newAliasResolved = true;
                if (alias == LauncherIconPolicy.Alias.CLASSIC) {
                    classicResolved = true;
                }
            }
            return resolved;
        }

        @Override
        public void setEnabled(LauncherIconPolicy.Alias alias, boolean enabled) {
            writes.add(alias + "=" + enabled);
            if (!enabled) {
                assertTrue("old alias must not be disabled before resolving the new one",
                        newAliasResolved);
            }
            if (alias == LauncherIconPolicy.Alias.CLASSIC) {
                if (!enabled && failDisableClassic) {
                    throw new SecurityException("cannot disable classic");
                }
                if (enabled && failEnableClassic) {
                    throw new SecurityException("cannot enable classic");
                }
                classic = enabled;
            } else if (!enabled || !ignoreMiuixEnable) {
                miuix = enabled;
            }
            if (!classic && !miuix) {
                launcherGaps++;
            }
            newAliasResolved = false;
        }

        @Override
        public void setAtomically(LauncherIconPolicy.Alias selected) {
            writes.add("atomic:" + selected);
            if (failAtomic) {
                throw new SecurityException("atomic package update rejected");
            }
            classic = selected == LauncherIconPolicy.Alias.CLASSIC;
            miuix = selected == LauncherIconPolicy.Alias.MIUIX;
            if (!classic && !miuix) {
                launcherGaps++;
            }
        }
    }
}
