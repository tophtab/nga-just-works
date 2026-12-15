package gov.anzong.androidnga.appearance.stats

import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Connection
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Timeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

class AppearanceStatisticsClientTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun startupWithoutValidForegroundDoesNotCreateIdentityPersistOrUseNetwork() {
        val h = Harness()
        repeat(10) { h.coordinator.onForeground("invalid") }
        assertEquals(0, h.ids)
        assertNull(h.store.value)
        assertEquals(0, h.store.writes)
        assertTrue(h.transport.sent.isEmpty())
    }

    @Test fun constructionAndPublicEventsDoNotReadFilesOrSendOnCallerThread() {
        val queue = ArrayDeque<Runnable>()
        val h = Harness(owner = Executor(queue::addLast))
        h.coordinator.onForeground("classic")
        assertEquals(0, h.store.reads)
        assertTrue(h.transport.sent.isEmpty())
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(1, h.transport.sent.size)
        assertTrue(h.store.writes > 0)
        val writes = h.store.writes
        val reads = h.store.reads
        h.store.failWrite = true
        h.coordinator.onForeground("miuix")
        assertEquals(writes, h.store.writes)
        assertEquals(reads, h.store.reads)
        assertFalse(h.transport.sent.single().cancelled)
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertTrue(h.transport.sent.single().cancelled)
        assertEquals(1, h.transport.sent.size)
    }

    @Test fun firstForegroundImmediatelySendsPersistedRandomIdentityAndSequenceOne() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        val event = h.transport.sent.single().event
        assertEquals(ID, event.installationId)
        assertEquals(1L, event.sequence)
        assertEquals("classic", event.appearance)
        assertEquals(event, h.store.value!!.pending!!.event)
        assertEquals(1, h.ids)
    }

    @Test fun resumeHeartbeatUsesBeijingCalendarDaysAndDoesNotDuplicateInFlight() {
        val h = Harness(initialNow = java.time.Instant.parse("2026-12-31T15:59:59Z").toEpochMilli())
        h.coordinator.onForeground("classic")
        repeat(3) { h.coordinator.onForeground("classic") }
        assertEquals(1, h.transport.sent.size)
        h.transport.complete(0, true)
        h.now += 999
        h.coordinator.onForeground("classic")
        assertEquals(1, h.transport.sent.size)
        h.now++
        h.coordinator.onForeground("classic")
        assertEquals(listOf(1L, 2L), h.transport.sent.map { it.event.sequence })
        h.transport.complete(1, true)
        h.coordinator.onForeground("classic")
        assertEquals(2, h.transport.sent.size)
    }

    @Test fun sameBeijingDayRestartDoesNotResendAndMidnightDoesNotDependOnTheAckTime() {
        val store = MemoryStore()
        val start = java.time.Instant.parse("2026-12-31T15:59:59Z").toEpochMilli()
        val h = Harness(store, start)
        h.coordinator.onForeground("classic")
        h.now = start + 1200
        h.transport.complete(0, true)
        val next = Harness(store, h.now)
        next.coordinator.onForeground("classic")
        assertEquals(2L, next.transport.sent.single().event.sequence)
        next.transport.complete(0, true)
        val again = Harness(store, h.now + 1200)
        repeat(5) { again.coordinator.onForeground("classic") }
        assertTrue(again.transport.sent.isEmpty())
    }

    @Test fun lostResponseAcrossBeijingMidnightRequiresFreshSequenceAfterRestart() {
        val start = java.time.Instant.parse("2026-12-31T15:59:59Z").toEpochMilli()
        for (delay in listOf(0L, 1500L)) {
            val dir = temporary.newFolder()
            val first = Harness(AppearanceStatisticsFileStore { dir }, start)
            first.coordinator.onForeground("classic")
            val old = first.transport.sent.single().event
            first.now += delay
            first.transport.complete(0, false) // The server may already have committed this event.
            val files = AppearanceStatisticsFileStore { dir }
            val next = Harness(files, start + 90_000L)
            repeat(2) { next.coordinator.onForeground("classic") }
            val fresh = next.transport.sent.single().event
            assertEquals(old.installationId, fresh.installationId)
            assertEquals(old.sequence + 1, fresh.sequence)
            assertEquals(fresh, files.read()!!.pending!!.event)
            next.transport.complete(0, true)
            next.coordinator.onForeground("classic")
            assertEquals(1, next.transport.sent.size)
        }
    }

    @Test fun pendingFromYesterdayIsSupersededOnceAndOldCallbackIsFenced() {
        val h = Harness(initialNow = java.time.Instant.parse("2026-12-31T15:59:59Z").toEpochMilli())
        h.coordinator.onForeground("classic")
        h.now += 1000
        repeat(3) { h.coordinator.onForeground("classic") }
        assertEquals(listOf(1L, 2L), h.transport.sent.map { it.event.sequence })
        assertTrue(h.transport.sent.first().cancelled)
        h.transport.complete(0, true)
        assertEquals(2L, h.store.value!!.pending!!.event.sequence)
    }

    @Test fun onlyEffectiveAppearanceInputChangesTheReportBeforeTheDailyHeartbeat() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        h.transport.complete(0, true)
        // A desired preference can already be Miuix while ThemeManager still returns classic.
        h.coordinator.onForeground("classic")
        assertEquals(1, h.transport.sent.size)
        h.coordinator.onForeground("miuix")
        assertEquals("miuix", h.transport.sent.last().event.appearance)
        assertEquals(2L, h.transport.sent.last().event.sequence)
    }

    @Test fun failedEventWaitsForFutureForegroundAndRetriesWithTheSameSequence() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        val original = h.transport.sent.single().event
        h.transport.complete(0, false)
        repeat(20) { h.coordinator.onForeground("classic") }
        h.now += 59_999
        h.coordinator.onForeground("classic")
        assertEquals(1, h.transport.sent.size)
        h.now++
        h.coordinator.onForeground("classic")
        assertEquals(original, h.transport.sent.last().event)
        h.transport.complete(1, false)
        h.now += 299_999
        h.coordinator.onForeground("classic")
        assertEquals(2, h.transport.sent.size)
        h.now++
        h.coordinator.onForeground("classic")
        assertEquals(original, h.transport.sent.last().event)
        assertEquals(1, h.ids)
    }

    @Test fun appearanceChangeSupersedesFailedOldAppearanceImmediately() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        h.transport.complete(0, false)
        h.coordinator.onForeground("miuix")
        assertEquals(2, h.transport.sent.size)
        assertEquals(2L, h.transport.sent.last().event.sequence)
        assertEquals("miuix", h.transport.sent.last().event.appearance)
    }

    @Test fun appearanceChangeCancelsReportPersistsHigherSequenceAndIgnoresStaleCallback() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        h.coordinator.onForeground("miuix")
        assertTrue(h.transport.sent.first().cancelled)
        val latest = h.transport.sent.last().event
        assertEquals("miuix", latest.appearance)
        assertEquals(2L, latest.sequence)
        h.transport.complete(0, true)
        assertEquals(latest, h.store.value!!.pending!!.event)
        assertTrue(h.store.value!!.enabled)
        h.transport.complete(1, true)
        h.coordinator.onForeground("miuix")
        assertEquals(2, h.transport.sent.size)
        assertNull(h.store.value!!.pending)
    }

    @Test fun failedReportSurvivesColdRestartButRetriesOnlyInForeground() {
        val store = MemoryStore()
        val first = Harness(store)
        first.coordinator.onForeground("classic")
        first.transport.complete(0, false)
        val report = store.value!!.pending!!.event
        val second = Harness(store, initialNow = first.now + 60_000)
        assertTrue(second.transport.sent.isEmpty())
        second.coordinator.onForeground("classic")
        assertEquals(report, second.transport.sent.single().event)
        second.transport.complete(0, true)
        second.coordinator.onForeground("classic")
        assertEquals(1, second.transport.sent.size)
        assertEquals(0, second.ids)
    }

    @Test fun rapidAppearanceChangesKeepIdentityAndMonotonicSequences() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        h.coordinator.onForeground("miuix")
        h.coordinator.onForeground("classic")
        val latest = h.transport.sent.last().event
        assertEquals(ID, latest.installationId)
        assertEquals(3L, latest.sequence)
        assertEquals("classic", latest.appearance)
        assertTrue(h.transport.sent[1].cancelled)
        h.transport.complete(1, true)
        h.transport.complete(0, false)
        assertEquals(latest, h.store.value!!.pending!!.event)
        assertTrue(h.store.value!!.enabled)
        h.transport.complete(2, true)
        assertNull(h.store.value!!.pending)
        assertEquals(1, h.ids)
    }

    @Test fun staleAppearanceCallbackCannotClearNewAppearanceOrThrottleItsRetry() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        h.coordinator.onForeground("miuix")
        h.transport.complete(0, false)
        assertEquals(0, h.store.value!!.pending!!.attempts)
        assertEquals("miuix", h.store.value!!.pending!!.event.appearance)
        h.transport.complete(1, true)
        assertNull(h.store.value!!.pending)
    }

    @Test fun coldRestartKeepsHeartbeatThrottleAndDoesNotReportFromStartupAlone() {
        val fileStore = AppearanceStatisticsFileStore { temporary.root }
        val first = Harness(fileStore)
        first.coordinator.onForeground("miuix")
        first.transport.complete(0, true)
        val second = Harness(AppearanceStatisticsFileStore { temporary.root }, first.now + 1)
        assertTrue(second.transport.sent.isEmpty())
        second.coordinator.onForeground("miuix")
        assertTrue(second.transport.sent.isEmpty())
        second.now = first.now + DAY
        second.coordinator.onForeground("miuix")
        assertEquals(ID, second.transport.sent.single().event.installationId)
        assertEquals(2L, second.transport.sent.single().event.sequence)
        assertEquals(0, second.ids)
    }

    @Test fun coldRestartRetainsFailedReportAndItsBackoffAndSequence() {
        val first = Harness(AppearanceStatisticsFileStore { temporary.root })
        first.coordinator.onForeground("classic")
        first.transport.complete(0, false)
        val second = Harness(AppearanceStatisticsFileStore { temporary.root }, first.now + 1)
        second.coordinator.onForeground("classic")
        assertTrue(second.transport.sent.isEmpty())
        second.now = first.now + 60_000
        second.coordinator.onForeground("classic")
        assertEquals(first.transport.sent.single().event, second.transport.sent.single().event)
    }

    @Test fun backwardClockAfterRestartDoesNotDuplicateOrFreezeTheHeartbeatForever() {
        val store = MemoryStore()
        val first = Harness(store)
        first.coordinator.onForeground("classic")
        first.transport.complete(0, true)
        val second = Harness(store, initialNow = first.now - 100_000)
        second.coordinator.onForeground("classic")
        assertTrue(second.transport.sent.isEmpty())
        second.now += DAY
        second.coordinator.onForeground("classic")
        assertEquals(2L, second.transport.sent.single().event.sequence)
    }

    @Test fun backwardClockAfterRestartRebasesReportBackoffWithoutBusyRetry() {
        val store = MemoryStore()
        val first = Harness(store)
        first.coordinator.onForeground("classic")
        first.transport.complete(0, false)
        val second = Harness(store, initialNow = first.now - 100_000)
        assertTrue(second.transport.sent.isEmpty())
        second.coordinator.onForeground("classic")
        assertTrue(second.transport.sent.isEmpty())
        second.now += 59_999
        second.coordinator.onForeground("classic")
        assertTrue(second.transport.sent.isEmpty())
        second.now++
        second.coordinator.onForeground("classic")
        assertEquals(first.transport.sent.single().event, second.transport.sent.single().event)
    }

    @Test fun failedPersistencePreventsNetworkAndDoesNotRegenerateIdentity() {
        val store = MemoryStore().apply { failWrite = true }
        val h = Harness(store)
        h.coordinator.onForeground("classic")
        h.coordinator.onForeground("miuix")
        assertTrue(h.transport.sent.isEmpty())
        assertNull(store.value)
        assertEquals(1, h.ids)
    }

    @Test fun failedAppearancePersistenceKeepsDurableStateAndBlocksThisRun() {
        val h = Harness()
        h.coordinator.onForeground("classic")
        val durable = h.store.value!!
        h.store.failWrite = true
        h.coordinator.onForeground("miuix")
        assertEquals(durable, h.store.value)
        assertTrue(h.transport.sent.single().cancelled)
        h.transport.complete(0, true)
        h.now += DAY * 2
        h.coordinator.onForeground("miuix")
        assertEquals(durable, h.store.value)
        assertEquals(1, h.transport.sent.size)
        assertEquals(1, h.ids)
    }

    @Test fun failedAppearanceAfterAcknowledgementRestartsFromTheLastDurableSequence() {
        val fileStore = AppearanceStatisticsFileStore { temporary.root }
        var failWrites = false
        val writesCanFail = object : AppearanceStatisticsStore {
            override fun read() = fileStore.read()
            override fun write(state: AppearanceStatisticsState) {
                if (failWrites) throw IOException("fixture all local writes fail")
                fileStore.write(state)
            }
        }
        val first = Harness(writesCanFail)
        first.coordinator.onForeground("classic")
        first.transport.complete(0, true)
        val durable = fileStore.read()!!
        failWrites = true
        first.coordinator.onForeground("miuix")
        assertEquals(durable, fileStore.read())
        first.now += DAY
        first.coordinator.onForeground("miuix")
        assertEquals(1, first.transport.sent.size)

        val restarted = Harness(AppearanceStatisticsFileStore { temporary.root }, first.now)
        assertTrue(restarted.transport.sent.isEmpty())
        restarted.coordinator.onForeground("miuix")
        val report = restarted.transport.sent.single().event
        assertEquals(ID, report.installationId)
        assertEquals(2L, report.sequence)
        assertEquals("miuix", report.appearance)
        assertEquals(0, restarted.ids)
    }

    @Test fun failedLegacyMigrationKeepsDurableStateAndRetriesOnlyInAnotherProcess() {
        val store = MemoryStore().apply {
            value = AppearanceStatisticsState(ID, 2, false, null, 0, 10_000_000L, null)
            failWrite = true
        }
        val durable = store.value!!
        val first = Harness(store)
        repeat(3) { first.coordinator.onForeground("miuix") }
        assertEquals(durable, store.value)
        assertTrue(first.transport.sent.isEmpty())
        assertEquals(0, first.ids)
        store.failWrite = false
        first.coordinator.onForeground("miuix")
        assertTrue(first.transport.sent.isEmpty())
        val restarted = Harness(store, first.now + DAY)
        assertTrue(restarted.transport.sent.isEmpty())
        restarted.coordinator.onForeground("classic")
        assertEquals(AppearanceStatisticsEvent(ID, 3, "classic"), restarted.transport.sent.single().event)
        assertEquals(0, restarted.ids)
    }

    @Test fun unreadableStateFailsClosedInsteadOfGeneratingAnotherIdentity() {
        val store = MemoryStore().apply { failRead = true }
        val h = Harness(store)
        h.coordinator.onForeground("classic")
        h.coordinator.onForeground("classic")
        assertTrue(h.transport.sent.isEmpty())
        assertEquals(0, h.ids)
    }

    @Test fun safeIntegerExhaustionNeverOverflowsOrRotatesIdentity() {
        val store = MemoryStore()
        val first = Harness(store)
        first.coordinator.onForeground("classic")
        first.transport.complete(0, true)
        store.value = store.value!!.copy(sequence = AppearanceStatisticsEvent.MAX_SEQUENCE)
        val second = Harness(store)
        second.coordinator.onForeground("miuix")
        assertTrue(second.transport.sent.isEmpty())
        assertTrue(store.value!!.enabled)
        assertEquals(AppearanceStatisticsEvent.MAX_SEQUENCE, store.value!!.sequence)
        assertEquals(0, second.ids)
    }

    @Test fun atomicStorePreservesLegacyWithdrawalAndIgnoresUncommittedReplacement() {
        val fileStore = AppearanceStatisticsFileStore { temporary.root }
        val saved = AppearanceStatisticsState(ID, 2, false, null, 0, 10_000_000L,
            AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 2, null), 1, 10_060_000L))
        fileStore.write(saved)
        File(temporary.root, "appearance-statistics.bin.new").writeText("unfinished replacement")
        assertEquals(saved, AppearanceStatisticsFileStore { temporary.root }.read())
        assertFalse(saved.enabled)
        assertNull(saved.pending!!.event.appearance)
    }

    @Test fun atomicStoreRejectsCorruptionInsteadOfResettingSequence() {
        File(temporary.root, "appearance-statistics.bin").writeText("invalid state")
        val h = Harness(AppearanceStatisticsFileStore { temporary.root })
        h.coordinator.onForeground("classic")
        assertTrue(h.transport.sent.isEmpty())
        assertEquals(0, h.ids)
    }

    @Test fun protocolUsesOnlyFixedEndpointsAndExactAllowedJsonFields() {
        val report = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 12, "miuix"))
        val withdrawal = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 13, null))
        assertEquals("https://nga-appearance-stats.ghr0229.workers.dev/v1/appearance", report.url.toString())
        assertEquals("https://nga-appearance-stats.ghr0229.workers.dev/v1/opt-out", withdrawal.url.toString())
        assertEquals("POST", report.method)
        assertEquals("{\"installation_id\":\"$ID\",\"sequence\":12,\"appearance\":\"miuix\"}", body(report))
        assertEquals("{\"installation_id\":\"$ID\",\"sequence\":13}", body(withdrawal))
        assertNull(report.header("User-Agent"))
        assertNull(report.header("Cookie"))
        assertNull(report.header("Authorization"))
    }

    @Test fun networkBoundaryStripsAutomaticUserAgentAndEveryForumOrAccountHeader() {
        val client = AppearanceStatisticsHttpTransport.newClient()
        val contaminated = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 1, "classic"))
            .newBuilder().header("User-Agent", "okhttp/fixture")
            .header("Cookie", "synthetic-cookie").header("Authorization", "synthetic-auth")
            .header("Proxy-Authorization", "synthetic-proxy").header("X-User-Agent", "Nga_Official")
            .header("Referer", "https://example.invalid/").header("Origin", "https://example.invalid/")
            .header("X-App-Version", "fixture").build()
        val chain = RecordingChain(contaminated)
        client.networkInterceptors.single().intercept(chain).close()
        val wire = chain.forwarded!!
        assertEquals(setOf("Content-Type", "Content-Length", "Host"), wire.headers.names())
        assertEquals("nga-appearance-stats.ghr0229.workers.dev", wire.header("Host"))
        assertEquals(body(contaminated), body(wire))
    }

    @Test fun clientHasNoCookiesAuthenticatorsRedirectsTransportRetriesOrLogging() {
        val client = AppearanceStatisticsHttpTransport.newClient()
        assertSame(CookieJar.NO_COOKIES, client.cookieJar)
        assertSame(Authenticator.NONE, client.authenticator)
        assertSame(Authenticator.NONE, client.proxyAuthenticator)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertFalse(client.retryOnConnectionFailure)
        assertTrue(client.callTimeoutMillis in 1..12_000)
        assertTrue(client.connectTimeoutMillis in 1..5_000)
        assertEquals(1, client.interceptors.size)
        assertEquals(1, client.networkInterceptors.size)
    }

    @Test fun networkBoundaryRejectsLookalikeHostsCleartextPortsAndUnexpectedPaths() {
        val guard = AppearanceStatisticsHttpTransport.newClient().interceptors.single()
        listOf(
            "http://nga-appearance-stats.ghr0229.workers.dev/v1/appearance",
            "https://nga-appearance-stats.ghr0229.workers.dev.evil.invalid/v1/appearance",
            "https://nga-appearance-stats.ghr0229.workers.dev:444/v1/appearance",
            "https://nga-appearance-stats.ghr0229.workers.dev/admin",
            "https://nga-appearance-stats.ghr0229.workers.dev/v1/appearance?account=fixture"
        ).forEach { url ->
            val chain = RecordingChain(Request.Builder().url(url).post("".toResponseBodyRequest()).build())
            try { guard.intercept(chain); fail("Expected rejected destination") } catch (_: IOException) { }
            assertNull(chain.forwarded)
        }
    }

    @Test fun responseOnlyAcknowledgesEmpty204AndDoesNotTreatRedirectOrFailureAsSuccess() {
        val calls = RecordingCalls()
        val transport = AppearanceStatisticsHttpTransport(calls)
        val acknowledgements = mutableListOf<Boolean>()
        listOf(204, 200, 302, 429, 500).forEach { code ->
            calls.code = code
            transport.send(AppearanceStatisticsEvent(ID, 1, "classic"), acknowledgements::add)
        }
        assertEquals(listOf(true, false, false, false, false), acknowledgements)
        assertEquals(5, calls.requests.size)
    }

    @Test fun boundedDailySnapshotUsesExactWireKeysAndStaysWithinTheBodyLimit() {
        for (cache in listOf("0", "50", "100", "200")) {
            val profile = AppearanceStatisticsProfile.fromConfiguration("a".repeat(64), "classic", "os4", false, true,
                "fill", false, cache, true, false)
            val request = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID,
                AppearanceStatisticsEvent.MAX_SEQUENCE, "classic", profile))
            val payload = body(request)
            assertTrue(payload.endsWith("\"predictive_back\":\"disabled\",\"auto_clear_cache\":\"$cache\"," +
                "\"board_tabs\":\"enabled\",\"auto_check_updates\":\"disabled\"}}"))
            assertTrue(payload.toByteArray().size <= 512)
            assertEquals(setOf("Content-Type"), request.headers.names())
        }
    }

    @Test fun profileProtocolContainsExactlyTheFiveAllowedDetailsKeys() {
        val profile = AppearanceStatisticsProfile("3.0.0+test_1", "os4", "tablet", "disabled", "compact")
        val request = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 12, "miuix", profile))
        assertEquals("{\"installation_id\":\"$ID\",\"sequence\":12,\"appearance\":\"miuix\",\"details\":{\"version\":\"3.0.0+test_1\",\"bottom_bar\":\"os4\",\"tablet_mode\":\"tablet\",\"tablet_split\":\"disabled\",\"home_layout\":\"compact\"}}", body(request))
        assertEquals(setOf("Content-Type"), request.headers.names())
    }

    @Test fun classicPhoneProtocolUsesNotApplicableForTheBottomBarAndBothTabletSettings() {
        val profile = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "classic", "os4", false, true, "compact")
        val request = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 1, "classic", profile))
        assertEquals("{\"installation_id\":\"$ID\",\"sequence\":1,\"appearance\":\"classic\",\"details\":{\"version\":\"3.0.0\",\"bottom_bar\":\"not_applicable\",\"tablet_mode\":\"phone\",\"tablet_split\":\"not_applicable\",\"home_layout\":\"not_applicable\"}}", body(request))
    }

    @Test fun protocolRejectsInvalidProfilesAndNeverAttachesDetailsToAWithdrawal() {
        val profile = AppearanceStatisticsProfile("3.0.0", "classic", "phone", "not_applicable", "not_applicable")
        val invalid = listOf(profile.copy(version = "3.0\n"), profile.copy(version = "版本"),
            profile.copy(version = "a".repeat(65)), profile.copy(bottomBar = "side"),
            profile.copy(tabletMode = "unknown"), profile.copy(tabletSplit = "enabled"),
            profile.copy(homeLayout = "compact"))
        invalid.forEach {
            try { AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 1, "miuix", it)); fail("Invalid profile accepted") }
            catch (_: IllegalArgumentException) { }
        }
        for (appearance in listOf<String?>("classic", null)) {
            try { AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 1, appearance, profile)); fail("Inapplicable profile accepted") }
            catch (_: IllegalArgumentException) { }
        }
        assertEquals("{\"installation_id\":\"$ID\",\"sequence\":2}", body(AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 2, null))))
    }

    @Test fun metadataRequestsRetainDedicatedWireHeadersAndTheExistingBodySizeLimit() {
        val profile = AppearanceStatisticsProfile("a".repeat(64), "os4", "tablet", "disabled", "compact")
        val request = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 1, "miuix", profile))
            .newBuilder().header("Cookie", "synthetic-cookie").header("User-Agent", "forum-fixture")
            .header("Authorization", "synthetic-auth").header("X-App-Version", "forbidden").build()
        val chain = RecordingChain(request)
        AppearanceStatisticsHttpTransport.newClient().networkInterceptors.single().intercept(chain).close()
        val wire = chain.forwarded!!
        assertEquals(setOf("Content-Type", "Content-Length", "Host"), wire.headers.names())
        assertEquals(body(request), body(wire))
        assertEquals(request.body!!.contentLength().toString(), wire.header("Content-Length"))
        assertTrue(request.body!!.contentLength() in 1..512)
    }

    private fun body(request: Request): String = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
    private fun String.toResponseBodyRequest() = okhttp3.RequestBody.create(null, this)

    private class MemoryStore : AppearanceStatisticsStore {
        var value: AppearanceStatisticsState? = null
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
            writes++
            if (failWrite) throw IOException("fixture write failure")
            value = state
        }
    }

    private class FakeTransport : AppearanceStatisticsTransport {
        class Sent(val event: AppearanceStatisticsEvent, val callback: (Boolean) -> Unit, var cancelled: Boolean = false)
        val sent = mutableListOf<Sent>()
        override fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest {
            val entry = Sent(event, callback)
            sent += entry
            return AppearanceStatisticsRequest { entry.cancelled = true }
        }
        fun complete(index: Int, success: Boolean) { sent[index].callback(success) }
    }

    private class Harness(
        private val persistence: AppearanceStatisticsStore = MemoryStore(),
        initialNow: Long = 1_000_000L,
        owner: Executor = Executor(Runnable::run),
    ) {
        val store: MemoryStore get() = persistence as MemoryStore
        var now = initialNow
        var ids = 0
        val transport = FakeTransport()
        val coordinator = AppearanceStatisticsCoordinator(persistence, transport, owner, { now }, { ids++; ID }).also { it.start() }
    }

    private class RecordingCalls : Call.Factory {
        var code = 204
        val requests = mutableListOf<Request>()
        override fun newCall(request: Request): Call {
            requests += request
            return object : Call {
                override fun request() = request
                override fun execute(): Response = response(request, code)
                override fun enqueue(responseCallback: Callback) { responseCallback.onResponse(this, execute()) }
                override fun cancel() { }
                override fun isExecuted() = true
                override fun isCanceled() = false
                override fun timeout() = Timeout()
                override fun clone(): Call = newCall(request)
            }
        }
    }

    private class RecordingChain(private val input: Request) : Interceptor.Chain {
        var forwarded: Request? = null
        override fun request() = input
        override fun proceed(request: Request): Response { forwarded = request; return response(request, 204) }
        override fun connection(): Connection? = null
        override fun call(): Call = RecordingCalls().newCall(input)
        override fun connectTimeoutMillis() = 1_000
        override fun readTimeoutMillis() = 1_000
        override fun writeTimeoutMillis() = 1_000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    companion object {
        private const val ID = "8d0977e6-3040-4587-887a-d3f99b1b53b7"
        private const val DAY = 24 * 60 * 60 * 1000L
        private fun response(request: Request, code: Int): Response = Response.Builder()
            .request(request).protocol(Protocol.HTTP_1_1).code(code).message("offline fixture")
            .body("".toResponseBody()).build()
    }
}
