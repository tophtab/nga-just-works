package gov.anzong.androidnga.appearance.stats

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.Executor

class AppearanceStatisticsDimensionsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun phoneAndClassicConfigurationUseNotApplicableRatherThanTabletDefaults() {
        val profile = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "classic", "os4", false, true, "compact")
        assertEquals(AppearanceStatisticsProfile("3.0.0", NA, "phone", NA, NA), profile)
        assertTrue(profile.isValidFor("classic"))
        assertFalse(profile.isValidFor("miuix"))
        assertFalse(profile.isValidFor(null))
    }

    @Test fun tabletConfigurationCountsEnabledSettingEvenWithoutAnActiveLandscapeSplit() {
        val enabled = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "miuix", "floating", true, true, "fill")
        assertEquals(AppearanceStatisticsProfile("3.0.0", "floating", "tablet", "enabled", "fill"), enabled)
        val disabled = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "miuix", "os4", true, false, "compact")
        assertEquals(AppearanceStatisticsProfile("3.0.0", "os4", "tablet", "disabled", "compact"), disabled)
        assertTrue(enabled.isValidFor("miuix"))
        assertTrue(disabled.isValidFor("miuix"))
    }

    @Test fun homeLayoutFallbackMatchesTheExistingCompactOnlyRenderer() {
        val profile = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "classic", "floating", true, true, "invalid")
        assertEquals("fill", profile.homeLayout)
        assertEquals(NA, profile.bottomBar)
        assertTrue(profile.isValidFor("classic"))
    }

    @Test fun versionAllowsOnlyTheCompleteAsciiContractIncludingItsExactLengthBoundary() {
        listOf("v3.0-rc_1+test", "a".repeat(64)).forEach { assertTrue(PHONE.copy(version = it).isValidFor("miuix")) }
        listOf("", "a".repeat(65), "3.0\n", "3.0\r", "3 0", "3/0", "3\"0", "版本3", "Ａ", "3\\0").forEach {
            assertFalse("Invalid version accepted: $it", PHONE.copy(version = it).isValidFor("miuix"))
        }
    }

    @Test fun allEnumsAndTheirDependentNotApplicableValuesAreValidated() {
        listOf(PHONE.copy(bottomBar = "side"), PHONE.copy(bottomBar = NA),
            PHONE.copy(tabletMode = "foldable"), PHONE.copy(tabletSplit = "enabled"),
            PHONE.copy(homeLayout = "fill"), TABLET.copy(tabletSplit = NA),
            TABLET.copy(tabletSplit = "on"), TABLET.copy(homeLayout = NA),
            TABLET.copy(homeLayout = "wide")).forEach { assertFalse(it.toString(), it.isValidFor("miuix")) }
        assertFalse(PHONE.isValidFor("classic"))
    }

    @Test fun eachMetadataOnlyChangeAllocatesAHigherSequenceWithoutChangingIdentityOrAppearance() {
        val h = Harness()
        val snapshots = listOf(PHONE, PHONE.copy(version = "3.0.1"), PHONE.copy(bottomBar = "floating"),
            TABLET, TABLET.copy(tabletSplit = "disabled"), TABLET.copy(homeLayout = "compact"),
            TABLET.copy(bottomBar = "os4"))
        snapshots.forEach { h.coordinator.onForeground("miuix", it) }
        assertEquals(snapshots, h.transport.sent.map { it.event.profile })
        assertEquals(snapshots.indices.map { it.toLong() + 1 }, h.transport.sent.map { it.event.sequence })
        assertTrue(h.transport.sent.all { it.event.installationId == ID && it.event.appearance == "miuix" })
        assertEquals(snapshots.last(), h.state.desiredProfile)
        assertEquals(1, h.ids)
    }

    @Test fun unchangedForegroundSnapshotDoesNotDuplicatePendingOrAcknowledgedReports() {
        val h = Harness()
        repeat(12) { h.coordinator.onForeground("miuix", PHONE.copy()) }
        assertEquals(1, h.transport.sent.size)
        h.transport.complete(0, true)
        repeat(12) { h.coordinator.onForeground("miuix", PHONE.copy()) }
        assertEquals(1, h.transport.sent.size)
        assertEquals(1L, h.state.sequence)
        assertEquals(PHONE, h.state.desiredProfile)
        assertEquals(PHONE, h.state.sentProfile)
    }

    @Test fun metadataChangeCancelsOldFrameAndAnOldAckCannotClearTheNewDesiredSnapshot() {
        val h = Harness()
        h.coordinator.onForeground("miuix", PHONE)
        h.transport.complete(0, true)
        val second = PHONE.copy(version = "3.0.1")
        h.coordinator.onForeground("miuix", second)
        h.coordinator.onForeground("miuix", TABLET)
        assertTrue(h.transport.sent[1].cancelled)
        val latest = h.transport.sent[2].event
        h.transport.complete(1, true)
        assertEquals(latest, h.state.pending!!.event)
        assertEquals(TABLET, h.state.desiredProfile)
        assertEquals(PHONE, h.state.sentProfile)
        h.transport.complete(2, true)
        assertNull(h.state.pending)
        assertEquals(TABLET, h.state.sentProfile)
    }

    @Test fun anOldFailureCannotBackOffANewMetadataFrame() {
        val h = Harness()
        h.coordinator.onForeground("miuix", PHONE)
        h.coordinator.onForeground("miuix", TABLET)
        h.transport.complete(0, false)
        assertEquals(0, h.state.pending!!.attempts)
        assertEquals(0L, h.state.pending!!.nextAttemptAt)
        assertEquals(TABLET, h.state.pending!!.event.profile)
    }

    @Test fun metadataChangeSupersedesTheOldFailedSnapshotBeforeItsRetryIsDue() {
        val h = Harness()
        h.coordinator.onForeground("miuix", PHONE)
        h.transport.complete(0, false)
        h.coordinator.onForeground("miuix", TABLET)
        assertEquals(2L, h.transport.sent.last().event.sequence)
        assertEquals(TABLET, h.transport.sent.last().event.profile)
        assertEquals(0, h.state.pending!!.attempts)
    }

    @Test fun failureAndRestartRetryTheExactDurableProfileAndSequenceOnlyOnDueForeground() {
        val files = AppearanceStatisticsFileStore { temporary.root }
        val first = Harness(files)
        first.coordinator.onForeground("miuix", TABLET)
        val original = first.transport.sent.single().event
        first.transport.complete(0, false)
        val restarted = Harness(AppearanceStatisticsFileStore { temporary.root })
        assertTrue(restarted.transport.sent.isEmpty())
        restarted.coordinator.onForeground("miuix", TABLET)
        assertTrue(restarted.transport.sent.isEmpty())
        restarted.now += 60_000
        restarted.coordinator.onForeground("miuix", TABLET)
        assertEquals(original, restarted.transport.sent.single().event)
        assertEquals(TABLET, restarted.state.desiredProfile)
        assertNull(restarted.state.sentProfile)
        restarted.transport.complete(0, true)
        assertEquals(TABLET, files.read()!!.sentProfile)
        assertEquals(0, restarted.ids)
    }

    @Test fun foregroundMetadataOnlyQueuesDiskSequenceAndTransportWorkOnTheOwner() {
        val queue = ArrayDeque<Runnable>()
        val store = MemoryStore()
        val h = Harness(store, Executor(queue::addLast))
        h.coordinator.onForeground("miuix", TABLET)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
        assertEquals(0, h.ids)
        assertTrue(h.transport.sent.isEmpty())
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(1, store.writes)
        assertEquals(TABLET, store.value!!.pending!!.event.profile)
        assertEquals(1, h.transport.sent.size)
    }

    @Test fun invalidSnapshotCannotCreateIdentityOrSupersedeAValidPendingReport() {
        val h = Harness()
        h.coordinator.onForeground("miuix", PHONE.copy(version = "invalid version"))
        assertEquals(0, h.ids)
        assertTrue(h.transport.sent.isEmpty())
        h.coordinator.onForeground("miuix", PHONE)
        val original = h.state
        h.coordinator.onForeground("classic", PHONE)
        assertEquals(original, h.state)
        assertFalse(h.transport.sent.single().cancelled)
    }

    @Test fun failedMetadataPersistenceKeepsTheLastDurableSnapshotAndBlocksThisProcess() {
        val memory = MemoryStore()
        val h = Harness(memory)
        h.coordinator.onForeground("miuix", PHONE)
        val durable = h.state
        memory.failWrite = true
        h.coordinator.onForeground("miuix", TABLET)
        h.transport.complete(0, true)
        assertEquals(durable, h.state)
        assertTrue(h.transport.sent.single().cancelled)
        assertEquals(1, h.transport.sent.size)
        assertEquals(1, h.ids)
    }

    @Test fun metadataCannotWrapAnExhaustedSequenceOrResetIdentity() {
        val previous = legacy(true, false).copy(sequence = AppearanceStatisticsEvent.MAX_SEQUENCE,
            desiredProfile = PHONE, sentProfile = PHONE)
        val h = Harness(MemoryStore(previous))
        h.coordinator.onForeground("miuix", TABLET)
        assertEquals(previous, h.state)
        assertTrue(h.transport.sent.isEmpty())
        assertEquals(0, h.ids)
    }

    @Test fun v2FileRestoresFiveValuesAndEnrichesOnSameIdentityOnlyOnce() {
        val pending = AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 42, "miuix", TABLET), 2, NOW + 300_000)
        val old = legacy(true, true).copy(desiredProfile = TABLET, sentProfile = PHONE, pending = pending)
        writeBinary(old, 2, temporary.root)
        val file = AppearanceStatisticsFileStore { temporary.root }
        assertEquals(old, file.read())
        val h = Harness(file)
        val current = TABLET.copy(predictiveBack = "enabled", autoClearCache = "200", boardTabs = "disabled", autoCheckUpdates = "enabled")
        h.coordinator.onForeground("miuix", current)
        assertEquals(AppearanceStatisticsEvent(ID, 43, "miuix", current), h.transport.sent.single().event)
        assertEquals(current, file.read()!!.pending!!.event.profile)
        h.transport.complete(0, true)
        val next = Harness(file)
        next.coordinator.onForeground("miuix", current)
        assertTrue(next.transport.sent.isEmpty())
        assertEquals(current, next.state.sentProfile)
        assertEquals(0, h.ids + next.ids)
    }

    @Test fun allDailyPreferencesAffectSequenceAndInvalidCacheCannotEnterPayload() {
        val h = Harness()
        val profile = AppearanceStatisticsProfile.fromConfiguration("6.5.0", "miuix", "os4", false, true, "fill",
            predictiveBack = false, autoClearCache = "0", boardTabs = true, autoCheckUpdates = true)
        assertEquals(listOf("disabled", "0", "enabled", "enabled"), listOf(profile.predictiveBack,
            profile.autoClearCache, profile.boardTabs, profile.autoCheckUpdates))
        val frames = listOf(profile, profile.copy(predictiveBack = "enabled"), profile,
            profile.copy(boardTabs = "disabled"), profile, profile.copy(autoCheckUpdates = "disabled"), profile,
            profile.copy(autoClearCache = "50"), profile.copy(autoClearCache = "100"), profile.copy(autoClearCache = "200"))
        frames.forEachIndexed { index, sample ->
            repeat(2) { h.coordinator.onForeground("miuix", sample) }
            assertEquals(index + 1L, h.state.sequence)
            assertEquals(sample, h.transport.sent.last().event.profile)
            h.transport.complete(index, true)
        }
        assertFalse(profile.copy(autoClearCache = "500").isValid())
        assertFalse(profile.copy(boardTabs = "yes").isValid())
        assertFalse(profile.copy(autoCheckUpdates = "false").isValid())
        assertFalse(profile.copy(predictiveBack = "unknown").isValid())
    }

    @Test fun independentRawV1FixturesPreserveEveryIdentitySequenceDisabledAndPendingField() {
        for (enabled in listOf(false, true)) for (pending in listOf(false, true)) {
            val folder = temporary.newFolder()
            val previous = legacy(enabled, pending)
            writeBinary(previous, 1, folder)
            val originalBytes = File(folder, FILE).readBytes()
            assertEquals(previous, AppearanceStatisticsFileStore { folder }.read())
            assertArrayEquals(originalBytes, File(folder, FILE).readBytes())
        }
    }

    @Test fun v1MetadataMigrationUsesAHigherSequenceAndV3FileWithoutResettingTheOldIdentity() {
        for (enabled in listOf(false, true)) {
            val folder = temporary.newFolder()
            val previous = legacy(enabled, true)
            writeBinary(previous, 1, folder)
            val files = AppearanceStatisticsFileStore { folder }
            val h = Harness(files)
            assertEquals(previous, files.read())
            assertTrue(h.transport.sent.isEmpty())
            h.coordinator.onForeground("miuix", TABLET)
            val event = h.transport.sent.single().event
            assertEquals(ID, event.installationId)
            assertEquals(previous.sequence + 1, event.sequence)
            assertEquals(TABLET, event.profile)
            assertEquals(event, files.read()!!.pending!!.event)
            assertEquals(TABLET, files.read()!!.desiredProfile)
            assertNull(files.read()!!.sentProfile)
            DataInputStream(File(folder, FILE).inputStream()).use { input ->
                assertEquals(0x4E475341, input.readInt())
                assertEquals(3, input.readInt())
            }
            val restarted = Harness(AppearanceStatisticsFileStore { folder })
            restarted.coordinator.onForeground("miuix", TABLET)
            assertEquals(event, restarted.transport.sent.single().event)
            assertEquals(0, h.ids + restarted.ids)
        }
    }

    @Test fun v2RoundTripPreservesDesiredPendingAndPreviouslyAcknowledgedProfilesIndependently() {
        val event = AppearanceStatisticsEvent(ID, 43, "miuix", TABLET)
        val previous = AppearanceStatisticsState(ID, 43, true, "miuix", NOW - 100, NOW,
            AppearanceStatisticsPending(event, 2, NOW + 300_000), TABLET,
            AppearanceStatisticsProfile.fromConfiguration("2.9.0", "classic", "classic", false, true, "fill"))
        val files = AppearanceStatisticsFileStore { temporary.root }
        files.write(previous)
        assertEquals(previous, AppearanceStatisticsFileStore { temporary.root }.read())
    }

    @Test fun v2WithdrawalsKeepNullProfilesAndTheExactLegacyTombstone() {
        val previous = legacy(false, true)
        val files = AppearanceStatisticsFileStore { temporary.root }
        files.write(previous)
        val read = files.read()!!
        assertEquals(previous, read)
        assertNull(read.desiredProfile)
        assertNull(read.sentProfile)
        assertNull(read.pending!!.event.profile)
    }

    @Test fun v2RejectsAnInvalidPersistedPendingEnumWithoutRegeneratingIdentity() {
        val previous = legacy(true, true).copy(desiredProfile = TABLET,
            pending = AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 42, "miuix", TABLET.copy(bottomBar = "side")), 2, NOW + 300_000))
        writeBinary(previous, 2, temporary.root)
        val files = AppearanceStatisticsFileStore { temporary.root }
        try { files.read(); fail("Invalid profile enum accepted") } catch (_: IOException) { }
        val h = Harness(files)
        h.coordinator.onForeground("miuix", TABLET)
        assertEquals(0, h.ids)
        assertTrue(h.transport.sent.isEmpty())
    }

    @Test fun v2WriterRejectsInconsistentPendingDesiredSentAndWithdrawalMetadata() {
        val event = AppearanceStatisticsEvent(ID, 42, "miuix", TABLET)
        val valid = legacy(true, true).copy(desiredProfile = TABLET,
            pending = AppearanceStatisticsPending(event, 0, 0))
        val invalid = listOf(valid.copy(desiredProfile = PHONE), valid.copy(sentProfile = PHONE.copy(version = "bad version")),
            legacy(false, true).copy(desiredProfile = PHONE), legacy(false, false).copy(sentProfile = PHONE),
            valid.copy(pending = valid.pending!!.copy(event = event.copy(profile = null))))
        val files = AppearanceStatisticsFileStore { temporary.root }
        invalid.forEach { state ->
            try { files.write(state); fail("Inconsistent metadata accepted: $state") } catch (_: IOException) { }
        }
        assertNull(files.read())
    }

    private fun legacy(enabled: Boolean, withPending: Boolean) = AppearanceStatisticsState(ID, 42, enabled,
        if (enabled) "miuix" else null, NOW - 1_000, NOW,
        if (withPending) AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 42, if (enabled) "miuix" else null), 2, NOW + 300_000) else null)

    /** Independently encode both versions; v1 has no profile bytes whatsoever. */
    private fun writeBinary(state: AppearanceStatisticsState, format: Int, folder: File) {
        DataOutputStream(File(folder, FILE).outputStream()).use { out ->
            out.writeInt(0x4E475341); out.writeInt(format)
            out.writeUTF(state.installationId); out.writeLong(state.sequence); out.writeBoolean(state.enabled)
            out.nullable(state.lastAppearance); out.writeLong(state.lastReportAt); out.writeLong(state.lastObservedAt)
            out.writeBoolean(state.pending != null)
            state.pending?.let {
                out.writeUTF(it.event.installationId); out.writeLong(it.event.sequence); out.nullable(it.event.appearance)
                if (format == 2) out.profile(it.event.profile)
                out.writeInt(it.attempts); out.writeLong(it.nextAttemptAt)
            }
            if (format == 2) { out.profile(state.desiredProfile); out.profile(state.sentProfile) }
        }
    }
    private fun DataOutputStream.nullable(value: String?) { writeBoolean(value != null); if (value != null) writeUTF(value) }
    private fun DataOutputStream.profile(value: AppearanceStatisticsProfile?) {
        writeBoolean(value != null)
        if (value != null) {
            writeUTF(value.version); writeUTF(value.bottomBar); writeUTF(value.tabletMode)
            writeUTF(value.tabletSplit); writeUTF(value.homeLayout)
        }
    }

    private class MemoryStore(var value: AppearanceStatisticsState? = null) : AppearanceStatisticsStore {
        var reads = 0
        var writes = 0
        var failWrite = false
        override fun read(): AppearanceStatisticsState? { reads++; return value }
        override fun write(state: AppearanceStatisticsState) {
            if (failWrite) throw IOException("fixture write failure")
            writes++; value = state
        }
    }
    private class Transport : AppearanceStatisticsTransport {
        data class Sent(val event: AppearanceStatisticsEvent, val callback: (Boolean) -> Unit, var cancelled: Boolean = false)
        val sent = mutableListOf<Sent>()
        override fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest {
            val frame = Sent(event, callback)
            sent += frame
            return AppearanceStatisticsRequest { frame.cancelled = true }
        }
        fun complete(index: Int, success: Boolean) = sent[index].callback(success)
    }
    private class Harness(private val persistence: AppearanceStatisticsStore = MemoryStore(), owner: Executor = Executor(Runnable::run)) {
        var now = NOW
        var ids = 0
        val state get() = persistence.read()!!
        val transport = Transport()
        val coordinator = AppearanceStatisticsCoordinator(persistence, transport, owner, { now }, { ids++; ID }).also { it.start() }
    }
    companion object {
        private const val ID = "a6f90a78-2be7-4ff4-8ce7-a417a122c9ac"
        private const val NOW = 10_000_000L
        private const val FILE = "appearance-statistics.bin"
        private const val NA = "not_applicable"
        private val PHONE = AppearanceStatisticsProfile("3.0.0", "classic", "phone", NA, NA)
        private val TABLET = AppearanceStatisticsProfile("3.0.0", "floating", "tablet", "enabled", "fill")
    }
}
