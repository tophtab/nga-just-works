package gov.anzong.androidnga.appearance.stats

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.Executor
import javax.xml.parsers.DocumentBuilderFactory

class AppearanceStatisticsDefaultReportingTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun coldStartDoesNotCreateIdentityWriteOrSendUntilForeground() {
        val h = Harness()
        assertEquals(1, h.store.reads)
        assertEquals(0, h.ids)
        assertEquals(0, h.store.writes)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun freshForegroundAutomaticallyPersistsAndReportsWithoutAnyPreference() {
        for (appearance in listOf("classic", "miuix")) {
            val h = Harness()
            h.coordinator.onForeground(appearance)
            val event = h.transport.events.single()
            assertEquals(AppearanceStatisticsEvent(ID, 1, appearance), event)
            assertEquals(event, h.store.value!!.pending!!.event)
            assertTrue(h.store.value!!.enabled)
            assertEquals(1, h.ids)
            assertEquals(1, h.store.writes)
        }
    }

    @Test fun repeatedForegroundDoesNotDuplicateTheFirstReport() {
        val h = Harness()
        repeat(12) { h.coordinator.onForeground("classic") }
        assertEquals(1, h.transport.events.size)
        assertEquals(1, h.ids)
    }

    @Test fun invalidAppearanceDoesNotCreatePersistOrSend() {
        val h = Harness()
        listOf("", "MIUIX", "unknown").forEach(h.coordinator::onForeground)
        assertEquals(0, h.ids)
        assertEquals(0, h.store.writes)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun foregroundOnlyQueuesWorkAndNeverReadsWritesOrSendsOnCaller() {
        val queue = ArrayDeque<Runnable>()
        val h = Harness(owner = Executor(queue::addLast))
        h.coordinator.onForeground("classic")
        assertEquals(0, h.store.reads)
        assertEquals(0, h.store.writes)
        assertEquals(0, h.ids)
        assertTrue(h.transport.events.isEmpty())
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(1, h.store.reads)
        assertEquals(1, h.transport.events.size)
    }

    @Test fun previousExplicitOptOutIsEnabledWithSameIdentityAndHigherSequence() {
        val previous = legacyDisabled()
        val h = Harness(Store(previous))
        assertTrue(h.transport.events.isEmpty())
        h.coordinator.onForeground("miuix")
        assertEquals(AppearanceStatisticsEvent(ID, previous.sequence + 1, "miuix"), h.transport.events.single())
        assertTrue(h.store.value!!.enabled)
        assertEquals(0, h.ids)
    }

    @Test fun pendingLegacyWithdrawalIsNotDispatchedDuringColdStart() {
        val disabled = legacyDisabled(withdrawal = true)
        val previous = disabled.copy(pending = disabled.pending!!.copy(nextAttemptAt = 0))
        val h = Harness(Store(previous))
        assertEquals(previous, h.store.value)
        assertTrue(h.transport.events.isEmpty())
        assertEquals(0, h.ids)
    }

    @Test fun foregroundSupersedesLegacyWithdrawalEvenWhenItsRetryIsNotDue() {
        val previous = legacyDisabled(withdrawal = true)
        val h = Harness(Store(previous))
        h.coordinator.onForeground("classic")
        val event = h.transport.events.single()
        assertEquals(AppearanceStatisticsEvent(ID, previous.sequence + 1, "classic"), event)
        assertEquals(event, h.store.value!!.pending!!.event)
        assertEquals(0, h.store.value!!.pending!!.attempts)
        assertTrue(h.transport.events.none { it.appearance == null })
        assertEquals(0, h.ids)
    }

    @Test fun invalidForegroundDoesNotRetryLegacyWithdrawalOrEnableIt() {
        val previous = legacyDisabled(withdrawal = true)
        val h = Harness(Store(previous))
        h.coordinator.onForeground("invalid")
        assertEquals(previous, h.store.value)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun migrationWriteFailureNeverSendsOrRotatesIdentity() {
        val previous = legacyDisabled(withdrawal = true)
        val store = Store(previous).apply { failWrite = true }
        val h = Harness(store)
        repeat(3) { h.coordinator.onForeground("classic") }
        assertEquals(previous, store.value)
        assertTrue(h.transport.events.isEmpty())
        assertEquals(0, h.ids)
    }

    @Test fun firstReportWriteFailureNeverSendsAndBlocksThisProcess() {
        val h = Harness(Store().apply { failWrite = true })
        repeat(3) { h.coordinator.onForeground("classic") }
        assertNull(h.store.value)
        assertEquals(1, h.ids)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun unreadableStateDoesNotCreateAnotherIdentityOrSend() {
        val h = Harness(Store().apply { failRead = true })
        repeat(3) { h.coordinator.onForeground("classic") }
        assertEquals(0, h.ids)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun sequenceExhaustionDoesNotWrapOrRotateLegacyIdentity() {
        val previous = legacyDisabled().copy(sequence = AppearanceStatisticsEvent.MAX_SEQUENCE)
        val h = Harness(Store(previous))
        h.coordinator.onForeground("classic")
        assertEquals(previous, h.store.value)
        assertEquals(0, h.ids)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun durableV1WithdrawalMigratesAndRestartKeepsIdentityAndPendingReport() {
        val files = AppearanceStatisticsFileStore { temporary.root }
        val previous = legacyDisabled(withdrawal = true)
        writeLegacyV1(previous)
        val first = Harness(persistence = files)
        assertTrue(first.transport.events.isEmpty())
        first.coordinator.onForeground("miuix")
        val report = first.transport.events.single()
        assertEquals(ID, report.installationId)
        assertEquals(previous.sequence + 1, report.sequence)
        assertEquals(report, files.read()!!.pending!!.event)
        val restarted = Harness(persistence = files)
        assertTrue(restarted.transport.events.isEmpty())
        restarted.coordinator.onForeground("miuix")
        assertEquals(report, restarted.transport.events.single())
        assertEquals(0, first.ids + restarted.ids)
    }

    @Test fun rawV1DisabledFileWithoutPendingMigratesOnlyOnForeground() {
        val previous = legacyDisabled()
        writeLegacyV1(previous)
        val files = AppearanceStatisticsFileStore { temporary.root }
        val h = Harness(persistence = files)
        assertEquals(previous, files.read())
        assertTrue(h.transport.events.isEmpty())
        h.coordinator.onForeground("classic")
        assertEquals(AppearanceStatisticsEvent(ID, previous.sequence + 1, "classic"), h.transport.events.single())
        assertEquals(0, h.ids)
    }

    @Test fun backupRecoveryAndClockRebaseCannotEnableOrSendBeforeForeground() {
        val previous = legacyDisabled(withdrawal = true).copy(lastObservedAt = NOW + 500_000)
        writeLegacyV1(previous, "appearance-statistics.bin.bak")
        File(temporary.root, "appearance-statistics.bin").writeText("uncommitted replacement")
        File(temporary.root, "appearance-statistics.bin.new").writeText("unfinished replacement")
        val files = AppearanceStatisticsFileStore { temporary.root }
        val h = Harness(persistence = files)
        val recovered = files.read()!!
        assertEquals(previous.installationId, recovered.installationId)
        assertEquals(previous.sequence, recovered.sequence)
        assertFalse(recovered.enabled)
        assertNull(recovered.lastAppearance)
        assertEquals(NOW, recovered.lastObservedAt)
        assertNull(recovered.pending!!.event.appearance)
        assertTrue(h.transport.events.isEmpty())
        assertEquals(0, h.ids)
        h.coordinator.onForeground("miuix")
        assertEquals(AppearanceStatisticsEvent(ID, previous.sequence + 1, "miuix"), h.transport.events.single())
    }

    @Test fun invalidGeneratedUuidBlocksWithoutPersistingOrSending() {
        val h = Harness(id = "invalid-uuid")
        repeat(3) { h.coordinator.onForeground("classic") }
        assertEquals(1, h.ids)
        assertEquals(0, h.store.writes)
        assertNull(h.store.value)
        assertTrue(h.transport.events.isEmpty())
    }

    @Test fun reporterRetainsForegroundSamplingAndHasNoUserConsentOrPreferenceApi() {
        val source = moduleRoot().resolve("src/main/java/gov/anzong/androidnga/appearance/stats/AppearanceStatisticsReporter.kt").readText()
        assertTrue(source.contains("onActivityResumed(activity: Activity) { resumed.add(activity); sampleEffectiveAppearance() }"))
        assertTrue(source.contains("onEffectiveAppearanceChanged()"))
        assertTrue(source.contains("if (resumed.isNotEmpty()) sampleEffectiveAppearance()"))
        assertTrue(source.contains("ThemeManager.getInstance().isMiuixStyle"))
        assertTrue(source.contains("application.noBackupFilesDir"))
        listOf("setEnabledByUser", "ConsentStatus", "PREFERENCE_KEY", "onConsentChanged", "addListener").forEach {
            assertFalse("Retired statistics API: $it", source.replace("AutoClearCachePolicy.PREFERENCE_KEY", "").contains(it))
        }
    }

    @Test fun reporterObservesAllFourSettingsAndKeepsTheRealDefaults() {
        val source = moduleRoot().resolve("src/main/java/gov/anzong/androidnga/appearance/stats/AppearanceStatisticsReporter.kt").readText()
        val keys = source.substringAfter("private val SNAPSHOT_KEYS")
        for (key in listOf("PreferenceKey.KEY_PREDICTIVE_BACK", "AutoClearCachePolicy.PREFERENCE_KEY",
                "PreferenceKey.KEY_BOARD_SUB_TABS", "PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES")) {
            assertTrue(key, keys.contains(key))
        }
        assertTrue(source.contains("KEY_PREDICTIVE_BACK, false"))
        assertTrue(source.contains("AutoClearCachePolicy.PREFERENCE_KEY, \"0\""))
        assertTrue(source.contains("BoardSubTabs.isEnabled()"))
        assertTrue(source.contains("KEY_GITHUB_AUTO_CHECK_UPDATES, true"))
    }

    @Test fun reporterSamplesExistingFiveDimensionOwnersFromAnActualResumedActivity() {
        val source = moduleRoot().resolve("src/main/java/gov/anzong/androidnga/appearance/stats/AppearanceStatisticsReporter.kt").readText()
        listOf("BuildConfig.VERSION_NAME", "TabletSplit.isTabletDevice(activity)",
            "MiuixHomeNavigationRepository.initialStyle()", "MiuixHomeNavigationPolicy.platformStyle",
            "Build.VERSION.SDK_INT", "PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE",
            "PreferenceKey.KEY_TABLET_SPLIT", "PreferenceKey.KEY_HOME_LAYOUT",
            "PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM", "registerComponentCallbacks(this)",
            "override fun onConfigurationChanged", "resumed.lastOrNull()").forEach {
            assertTrue("Missing real sampling owner: $it", source.contains(it))
        }
        assertFalse(source.contains("TabletSplit.isTabletDevice(application)"))
        assertFalse(source.contains("TabletSplit.canSplit"))
    }

    @Test fun enabledPendingReportAlsoWaitsForForegroundAfterRestart() {
        val pending = AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 7, "classic"), 0, 0)
        val previous = AppearanceStatisticsState(ID, 7, true, "classic", 0, NOW, pending)
        val h = Harness(Store(previous))
        assertTrue(h.transport.events.isEmpty())
        h.coordinator.onForeground("classic")
        assertEquals(pending.event, h.transport.events.single())
        assertEquals(0, h.ids)
    }

    @Test fun settingsHaveNoStatisticsSwitchEntryOrExplanatoryStrings() {
        val resourceRoot = moduleRoot().resolve("src/main/res")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resourceRoot.resolve("xml/settings.xml"))
        val elements = document.getElementsByTagName("*")
        for (index in 0 until elements.length) {
            val attributes = elements.item(index).attributes
            for (attribute in 0 until attributes.length) {
                val value = attributes.item(attribute).nodeValue
                assertFalse("Statistics settings entry: $value", value.contains("appearance_statistics"))
            }
        }
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resourceRoot.resolve("values/strings.xml")).getElementsByTagName("string")
        for (index in 0 until strings.length) {
            val name = strings.item(index).attributes.getNamedItem("name").nodeValue
            assertFalse("Orphaned statistics setting string: $name", name.contains("appearance_statistics"))
        }
    }

    private fun moduleRoot(): File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .flatMap { sequenceOf(it, it.resolve("nga_phone_base_3.0")) }
        .first { it.resolve("src/main/res/xml/settings.xml").isFile }

    private fun legacyDisabled(withdrawal: Boolean = false) = AppearanceStatisticsState(
        ID, 7, false, null, NOW - 100, NOW,
        if (withdrawal) AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 7, null), 2, NOW + 300_000) else null,
    )

    /** Encode the old format independently of the current production writer. */
    private fun writeLegacyV1(state: AppearanceStatisticsState, name: String = "appearance-statistics.bin") {
        DataOutputStream(File(temporary.root, name).outputStream()).use { out ->
            out.writeInt(0x4E475341)
            out.writeInt(1)
            out.writeUTF(state.installationId)
            out.writeLong(state.sequence)
            out.writeBoolean(false)
            out.writeBoolean(false) // null lastAppearance
            out.writeLong(state.lastReportAt)
            out.writeLong(state.lastObservedAt)
            out.writeBoolean(state.pending != null)
            state.pending?.let { pending ->
                out.writeUTF(pending.event.installationId)
                out.writeLong(pending.event.sequence)
                out.writeBoolean(false) // null withdrawal appearance
                out.writeInt(pending.attempts)
                out.writeLong(pending.nextAttemptAt)
            }
        }
    }

    private class Store(var value: AppearanceStatisticsState? = null) : AppearanceStatisticsStore {
        var reads = 0
        var writes = 0
        var failRead = false
        var failWrite = false
        override fun read(): AppearanceStatisticsState? {
            reads++
            if (failRead) throw IOException("fixture read failure")
            return value
        }
        override fun write(state: AppearanceStatisticsState) {
            if (failWrite) throw IOException("fixture write failure")
            writes++
            value = state
        }
    }

    private class Transport : AppearanceStatisticsTransport {
        val events = mutableListOf<AppearanceStatisticsEvent>()
        override fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest {
            events += event
            return AppearanceStatisticsRequest { }
        }
    }

    private class Harness(
        val store: Store = Store(),
        persistence: AppearanceStatisticsStore = store,
        owner: Executor = Executor(Runnable::run),
        id: String = ID,
    ) {
        var ids = 0
        val transport = Transport()
        val coordinator = AppearanceStatisticsCoordinator(persistence, transport, owner, { NOW }, { ids++; id })
            .also { it.start() }
    }

    companion object {
        private const val ID = "a6f90a78-2be7-4ff4-8ce7-a417a122c9ac"
        private const val NOW = 10_000_000L
    }
}
