package gov.anzong.androidnga.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconTest {

    private class FakeComponents : LauncherIconPolicy.Components {
        var classic = true; var miuix = false; var mainEnabled = true; var miuixResolves = true
        var failDisableClassic = false; var failEnableClassic = false; var ignoreMiuixEnable = false
        var failAtomic = false; var failRead = false; var classicResolved = false; var newResolved = false
        var reads = 0; var gaps = 0
        val writes = mutableListOf<String>()

        override fun isMainEnabled() = if (failRead) throw SecurityException("denied") else mainEnabled
        override fun isEnabled(alias: LauncherIconPolicy.Alias) = if (alias == LauncherIconPolicy.Alias.CLASSIC) classic else miuix
        override fun resolvesToMain(alias: LauncherIconPolicy.Alias): Boolean {
            reads++
            val ok = mainEnabled && isEnabled(alias) && (alias == LauncherIconPolicy.Alias.CLASSIC || miuixResolves)
            if (ok) { newResolved = true; if (alias == LauncherIconPolicy.Alias.CLASSIC) classicResolved = true }
            return ok
        }
        override fun setEnabled(alias: LauncherIconPolicy.Alias, enabled: Boolean) {
            writes += "$alias=$enabled"
            if (!enabled) assertTrue("old disabled before resolving new", newResolved)
            if (alias == LauncherIconPolicy.Alias.CLASSIC) {
                if (!enabled && failDisableClassic) throw SecurityException("fail disable")
                if (enabled && failEnableClassic) throw SecurityException("fail enable")
                classic = enabled
            } else if (!enabled || !ignoreMiuixEnable) {
                miuix = enabled
            }
            if (!classic && !miuix) gaps++
            newResolved = false
        }
        override fun setAtomically(selected: LauncherIconPolicy.Alias) {
            writes += "atomic:$selected"
            if (failAtomic) throw SecurityException("atomic rejected")
            classic = selected == LauncherIconPolicy.Alias.CLASSIC
            miuix = selected == LauncherIconPolicy.Alias.MIUIX
            if (!classic && !miuix) gaps++
        }
    }

    @Test
    fun alreadySyncedAndBothDirectionSwitchesWorkWithoutGaps() {
        val c0 = FakeComponents()
        assertEquals(LauncherIconPolicy.Status.ALREADY_SYNCED, LauncherIconPolicy.sync(false, false, c0).status)
        assertTrue(c0.writes.isEmpty() && c0.reads > 0)

        val m0 = FakeComponents().apply { classic = false; miuix = true }
        assertEquals(LauncherIconPolicy.Status.ALREADY_SYNCED, LauncherIconPolicy.sync(true, true, m0).status)
        assertTrue(m0.writes.isEmpty() && m0.reads > 0)

        val seq = FakeComponents()
        assertEquals(LauncherIconPolicy.Status.APPLIED, LauncherIconPolicy.sync(true, false, seq).status)
        assertEquals(listOf("MIUIX=true", "CLASSIC=false"), seq.writes)
        seq.writes.clear()
        assertEquals(LauncherIconPolicy.Status.APPLIED, LauncherIconPolicy.sync(false, false, seq).status)
        assertEquals(listOf("CLASSIC=true", "MIUIX=false"), seq.writes)
        assertEquals(0, seq.gaps)

        val atom = FakeComponents()
        assertEquals(LauncherIconPolicy.Status.APPLIED, LauncherIconPolicy.sync(true, true, atom).status)
        assertEquals(listOf("atomic:MIUIX"), atom.writes)
        atom.writes.clear()
        assertEquals(LauncherIconPolicy.Status.APPLIED, LauncherIconPolicy.sync(false, true, atom).status)
        assertEquals(listOf("atomic:CLASSIC"), atom.writes)

        val repair = FakeComponents().apply { classic = false; miuix = false }
        assertEquals(LauncherIconPolicy.Status.APPLIED, LauncherIconPolicy.sync(false, false, repair).status)
        assertTrue(repair.classic && !repair.miuix)
        repair.classic = true; repair.miuix = true; repair.writes.clear()
        assertEquals(LauncherIconPolicy.Status.APPLIED, LauncherIconPolicy.sync(true, true, repair).status)
        assertEquals(listOf("atomic:MIUIX"), repair.writes)
    }

    @Test
    fun fallsBackToClassicOnErrorsAndReportsUnrecoverableFailures() {
        val f1 = FakeComponents().apply { failDisableClassic = true }
        val r1 = LauncherIconPolicy.sync(true, false, f1)
        assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, r1.status)
        assertNotNull(r1.failure)
        assertEquals(listOf("MIUIX=true", "CLASSIC=false", "CLASSIC=true", "MIUIX=false"), f1.writes)
        assertTrue(f1.classic && !f1.miuix && f1.classicResolved && f1.gaps == 0)

        for (cfg in listOf<FakeComponents.() -> Unit>({ miuixResolves = false }, { ignoreMiuixEnable = true })) {
            val c = FakeComponents().apply(cfg)
            assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, LauncherIconPolicy.sync(true, false, c).status)
            assertTrue("CLASSIC=false" !in c.writes && c.classic && !c.miuix && c.classicResolved && c.gaps == 0)
        }

        val af = FakeComponents().apply { classic = false; miuix = true; failAtomic = true }
        assertEquals(LauncherIconPolicy.Status.CLASSIC_FALLBACK, LauncherIconPolicy.sync(false, true, af).status)
        assertEquals(listOf("atomic:CLASSIC", "atomic:CLASSIC", "CLASSIC=true", "MIUIX=false"), af.writes)

        val rf = FakeComponents().apply { classic = false; miuix = true; failEnableClassic = true }
        assertEquals(LauncherIconPolicy.Status.FAILED, LauncherIconPolicy.sync(false, false, rf).status)
        assertTrue(!rf.classic && rf.miuix && "MIUIX=false" !in rf.writes && rf.gaps == 0)

        for (cfg in listOf<FakeComponents.() -> Unit>({ mainEnabled = false }, { failRead = true })) {
            val c = FakeComponents().apply(cfg)
            val res = LauncherIconPolicy.sync(true, true, c)
            assertEquals(LauncherIconPolicy.Status.FAILED, res.status)
            assertTrue(res.failure != null && c.writes.isEmpty())
        }
    }
}
