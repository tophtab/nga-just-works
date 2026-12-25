package gov.anzong.androidnga.appearance.stats

import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Connection
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Timeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.ArrayDeque
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

class AppearanceStatisticsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun foregroundLifecycle_queuesOnOwner_deduplicatesAndUsesBeijingDayHeartbeat() {
        val queue = ArrayDeque<Runnable>()
        val start = Instant.parse("2026-12-31T15:59:59Z").toEpochMilli()
        val h = Harness(initialNow = start, owner = Executor(queue::addLast))

        // Invalid input and startup do nothing.
        listOf("", "MIUIX", "invalid").forEach(h.coordinator::onForeground)
        h.coordinator.onForeground("classic")
        assertEquals(0, h.store.reads)
        assertTrue(h.transport.sent.isEmpty())

        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(1, h.ids)
        assertEquals(AppearanceStatisticsEvent(ID, 1, "classic"), h.transport.sent.single().event)

        // Repeated foreground on same Beijing day does not resend.
        repeat(3) { h.coordinator.onForeground("classic") }
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(1, h.transport.sent.size)
        h.transport.complete(0, true)
        h.now += 999
        h.coordinator.onForeground("classic")
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(1, h.transport.sent.size)

        // Crossing Beijing midnight triggers sequence 2.
        h.now++
        h.coordinator.onForeground("classic")
        while (queue.isNotEmpty()) queue.removeFirst().run()
        assertEquals(listOf(1L, 2L), h.transport.sent.map { it.event.sequence })
    }

    @Test
    fun retryBackoff_cancellationFencingAndBackwardClockRebase() {
        val store = MemoryStore()
        val first = Harness(store)
        first.coordinator.onForeground("classic")
        val original = first.transport.sent.single().event
        first.transport.complete(0, false)

        // Backoff blocks retries until 60s elapsed; backward clock after restart rebases safely.
        val restarted = Harness(store, initialNow = first.now - 100_000)
        restarted.coordinator.onForeground("classic")
        assertTrue(restarted.transport.sent.isEmpty())
        restarted.now += 59_999
        restarted.coordinator.onForeground("classic")
        assertTrue(restarted.transport.sent.isEmpty())
        restarted.now++
        restarted.coordinator.onForeground("classic")
        assertEquals(original, restarted.transport.sent.single().event)
        assertEquals(0, restarted.ids)

        // Appearance change supersedes in-flight request and ignores stale callback.
        restarted.coordinator.onForeground("miuix")
        assertTrue(restarted.transport.sent[0].cancelled)
        assertEquals(2L, restarted.transport.sent[1].event.sequence)
        restarted.transport.complete(0, true)
        assertEquals("miuix", store.value!!.pending!!.event.appearance)
        restarted.transport.complete(1, true)
        assertNull(store.value!!.pending)
    }

    @Test
    fun persistenceAndSequenceFailures_failClosedWithoutRotatingIdentity() {
        // Unreadable store fails closed.
        val unreadable = Harness(MemoryStore().apply { failRead = true })
        unreadable.coordinator.onForeground("classic")
        assertEquals(0, unreadable.ids)
        assertTrue(unreadable.transport.sent.isEmpty())

        // Write failure blocks network and keeps durable state.
        val writable = Harness()
        writable.coordinator.onForeground("classic")
        val durable = writable.store.value!!
        writable.store.failWrite = true
        writable.coordinator.onForeground("miuix")
        assertEquals(durable, writable.store.value)
        assertTrue(writable.transport.sent.single().cancelled)
        assertEquals(1, writable.transport.sent.size)

        // Exhausted sequence never overflows or regenerates identity.
        val maxed = MemoryStore(durable.copy(sequence = AppearanceStatisticsEvent.MAX_SEQUENCE, pending = null))
        val hMax = Harness(maxed)
        hMax.coordinator.onForeground("miuix")
        assertTrue(hMax.transport.sent.isEmpty())
        assertEquals(0, hMax.ids)

        // Invalid UUID fails closed.
        val badId = Harness(id = "invalid-uuid")
        badId.coordinator.onForeground("classic")
        assertTrue(badId.transport.sent.isEmpty())
        assertNull(badId.store.value)
    }

    @Test
    fun fileStore_expressivePendingEventSurvivesProcessRestart() {
        val folder = temporary.newFolder()
        val profile = AppearanceStatisticsProfile(
            "7.0.0", NA, "phone", NA, NA, "enabled", "200", "enabled", "disabled",
        )
        val firstTransport = FakeTransport()
        val firstProcess = AppearanceStatisticsCoordinator(
            AppearanceStatisticsFileStore { folder }, firstTransport, Executor(Runnable::run), { NOW }, { ID },
        ).also { it.start() }

        firstProcess.onForeground("expressive", profile)

        val event = AppearanceStatisticsEvent(ID, 1, "expressive", profile)
        assertEquals(event, firstTransport.sent.single().event)
        val restartedTransport = FakeTransport()
        val restartedProcess = AppearanceStatisticsCoordinator(
            AppearanceStatisticsFileStore { folder }, restartedTransport, Executor(Runnable::run), { NOW }, { ID },
        ).also { it.start() }
        restartedProcess.onForeground("expressive", profile)
        assertEquals(event, restartedTransport.sent.single().event)
    }

    @Test
    fun fileStore_roundTripsMiuixLiquidBottomBarProfile() {
        val folder = temporary.newFolder()
        val liquid = AppearanceStatisticsProfile(
            "7.0.0", "liquid", "tablet", "enabled", "fill",
        )
        val state = AppearanceStatisticsState(
            ID, 1, true, "miuix", NOW, NOW, null, liquid, liquid,
        )
        val store = AppearanceStatisticsFileStore { folder }
        store.write(state)
        assertEquals(state, store.read())
    }

    @Test
    fun fileStore_v1v2MigrationBackupRecoveryAndCorruptionRejection() {
        // v1 disabled withdrawal migrates to v3 on foreground with same identity and sequence + 1.
        val v1Dir = temporary.newFolder()
        val legacyDisabled = AppearanceStatisticsState(
            ID, 7, false, null, NOW - 100, NOW,
            AppearanceStatisticsPending(AppearanceStatisticsEvent(ID, 7, null), 2, NOW + 300_000),
        )
        writeBinary(legacyDisabled, 1, v1Dir)
        val v1Store = AppearanceStatisticsFileStore { v1Dir }
        assertEquals(legacyDisabled, v1Store.read())
        val h1 = Harness(v1Store)
        assertTrue(h1.transport.sent.isEmpty())
        h1.coordinator.onForeground("miuix", TABLET)
        assertEquals(AppearanceStatisticsEvent(ID, 8, "miuix", TABLET), h1.transport.sent.single().event)
        DataInputStream(File(v1Dir, FILE).inputStream()).use {
            assertEquals(0x4E475341, it.readInt())
            assertEquals(3, it.readInt())
        }

        // Backup recovery restores from .bak when primary & .new are corrupt.
        val bakDir = temporary.newFolder()
        writeBinary(legacyDisabled.copy(lastObservedAt = NOW + 500_000), 1, bakDir, "$FILE.bak")
        File(bakDir, FILE).writeText("corrupt")
        File(bakDir, "$FILE.new").writeText("partial")
        val recovered = AppearanceStatisticsFileStore { bakDir }.also { Harness(it) }.read()!!
        assertEquals(ID, recovered.installationId)
        assertEquals(NOW, recovered.lastObservedAt)

        // Standalone corruption fails closed.
        val badDir = temporary.newFolder()
        File(badDir, FILE).writeText("garbage")
        val hBad = Harness(AppearanceStatisticsFileStore { badDir })
        hBad.coordinator.onForeground("classic")
        assertTrue(hBad.transport.sent.isEmpty())
        assertEquals(0, hBad.ids)
    }

    @Test
    fun profileValidation_andDailyPreferencesAdvanceSequence() {
        val classicPhone = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "classic", "os4", false, true, "compact")
        assertEquals(AppearanceStatisticsProfile("3.0.0", NA, "phone", NA, NA), classicPhone)
        assertTrue(classicPhone.isValidFor("classic"))
        assertTrue(classicPhone.isValidFor("expressive"))
        assertFalse(classicPhone.isValidFor("miuix"))

        val expressivePhone = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "expressive", "floating", false, true, "compact")
        assertEquals(AppearanceStatisticsProfile("3.0.0", NA, "phone", NA, NA), expressivePhone)
        assertTrue(expressivePhone.isValidFor("expressive"))

        val tablet = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "miuix", "floating", true, true, "fill")
        assertEquals(TABLET, tablet)
        assertTrue(tablet.isValidFor("miuix"))
        val liquid = AppearanceStatisticsProfile.fromConfiguration("3.0.0", "miuix", "liquid", true, true, "fill")
        assertEquals("liquid", liquid.bottomBar)
        assertTrue(liquid.isValidFor("miuix"))

        // Invalid versions & enums rejected.
        listOf(
            PHONE.copy(version = ""),
            PHONE.copy(version = "a".repeat(65)),
            PHONE.copy(version = "3.0\n"),
            PHONE.copy(version = "版本"),
            PHONE.copy(bottomBar = "side"),
            PHONE.copy(tabletMode = "foldable"),
            PHONE.copy(tabletSplit = "enabled"),
            TABLET.copy(homeLayout = "wide"),
            PHONE.copy(autoClearCache = "500"),
            PHONE.copy(boardTabs = "yes"),
        ).forEach { assertFalse("Accepted invalid profile: $it", it.isValidFor("miuix")) }

        // Metadata changes advance sequence monotonically without recreating identity.
        val h = Harness()
        val withDaily = TABLET.copy(predictiveBack = "disabled", autoClearCache = "200", boardTabs = "enabled", autoCheckUpdates = "enabled")
        val frames = listOf(PHONE, PHONE.copy(version = "3.0.1"), TABLET, withDaily)
        frames.forEachIndexed { idx, frame ->
            repeat(2) { h.coordinator.onForeground("miuix", frame) }
            assertEquals(idx + 1L, h.transport.sent.last().event.sequence)
            h.transport.complete(idx, true)
        }
        assertEquals(1, h.ids)
    }

    @Test
    fun httpTransport_serializesAllAppearancesWithStableDetailsAndHeaders() {
        val client = AppearanceStatisticsHttpTransport.newClient()
        listOf("classic", "miuix", "expressive").forEachIndexed { index, appearance ->
            val profile = AppearanceStatisticsProfile(
                "7.0.0", if (appearance == "miuix") "liquid" else NA,
                "tablet", "enabled", "compact", "enabled", "200", "disabled", "enabled",
            )
            val request = AppearanceStatisticsHttpTransport.request(
                AppearanceStatisticsEvent(ID, index + 1L, appearance, profile),
            ).newBuilder().header("User-Agent", "must-not-leak").header("Cookie", "must-not-leak").build()
            val chain = RecordingChain(request)

            client.networkInterceptors.single().intercept(chain).close()

            assertEquals("POST", chain.forwarded!!.method)
            assertEquals("https://nga-appearance-stats.ghr0229.workers.dev/v1/appearance", chain.forwarded!!.url.toString())
            assertEquals(
                "{\"installation_id\":\"$ID\",\"sequence\":${index + 1},\"appearance\":\"$appearance\",\"details\":{" +
                    "\"version\":\"7.0.0\",\"bottom_bar\":\"${profile.bottomBar}\",\"tablet_mode\":\"tablet\",\"tablet_split\":\"enabled\",\"home_layout\":\"compact\"," +
                    "\"predictive_back\":\"enabled\",\"auto_clear_cache\":\"200\",\"board_tabs\":\"disabled\",\"auto_check_updates\":\"enabled\"}}",
                body(chain.forwarded!!),
            )
            assertEquals(setOf("Content-Type", "Content-Length", "Host"), chain.forwarded!!.headers.names())
            assertEquals("application/json; charset=utf-8", chain.forwarded!!.header("Content-Type"))
            assertEquals("nga-appearance-stats.ghr0229.workers.dev", chain.forwarded!!.header("Host"))
            assertEquals(body(request).toByteArray().size.toString(), chain.forwarded!!.header("Content-Length"))
            assertTrue(body(chain.forwarded!!).toByteArray().size <= 512)
        }
    }

    @Test
    fun httpTransport_enforcesWireSchemaHeadersDestinationGuardAnd204OnlyAck() {
        val report = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 12, "miuix", TABLET))
        val withdrawal = AppearanceStatisticsHttpTransport.request(AppearanceStatisticsEvent(ID, 13, null))
        assertEquals("https://nga-appearance-stats.ghr0229.workers.dev/v1/appearance", report.url.toString())
        assertEquals("https://nga-appearance-stats.ghr0229.workers.dev/v1/opt-out", withdrawal.url.toString())
        assertEquals("{\"installation_id\":\"$ID\",\"sequence\":13}", body(withdrawal))
        assertTrue(body(report).toByteArray().size <= 512)

        val client = AppearanceStatisticsHttpTransport.newClient()
        assertSame(CookieJar.NO_COOKIES, client.cookieJar)
        assertSame(Authenticator.NONE, client.authenticator)
        assertFalse(client.followRedirects)
        assertFalse(client.retryOnConnectionFailure)

        // Network interceptor strips contaminated headers.
        val dirty = report.newBuilder()
            .header("User-Agent", "okhttp").header("Cookie", "c=1").header("Authorization", "Bearer x").build()
        val stripChain = RecordingChain(dirty)
        client.networkInterceptors.single().intercept(stripChain).close()
        assertEquals(setOf("Content-Type", "Content-Length", "Host"), stripChain.forwarded!!.headers.names())

        // Application interceptor rejects lookalike/cleartext/unexpected paths.
        val guard = client.interceptors.single()
        listOf(
            "http://nga-appearance-stats.ghr0229.workers.dev/v1/appearance",
            "https://nga-appearance-stats.ghr0229.workers.dev.evil.invalid/v1/appearance",
            "https://nga-appearance-stats.ghr0229.workers.dev:444/v1/appearance",
            "https://nga-appearance-stats.ghr0229.workers.dev/admin",
            "https://nga-appearance-stats.ghr0229.workers.dev/v1/appearance?uid=1",
        ).forEach { url ->
            val chain = RecordingChain(Request.Builder().url(url).post("".toRequestBody()).build())
            try { guard.intercept(chain); fail("Rejected destination allowed: $url") } catch (_: IOException) {}
        }

        // Only 204 counts as acknowledged.
        val calls = RecordingCalls()
        val transport = AppearanceStatisticsHttpTransport(calls)
        val acks = listOf(204, 200, 302, 429, 500).map { code ->
            calls.code = code
            var ok = false
            transport.send(AppearanceStatisticsEvent(ID, 1, "classic")) { ok = it }
            ok
        }
        assertEquals(listOf(true, false, false, false, false), acks)
    }

    private fun body(request: Request) = Buffer().also { request.body!!.writeTo(it) }.readUtf8()

    private fun writeBinary(state: AppearanceStatisticsState, format: Int, folder: File, name: String = FILE) {
        DataOutputStream(File(folder, name).outputStream()).use { out ->
            out.writeInt(0x4E475341); out.writeInt(format)
            out.writeUTF(state.installationId); out.writeLong(state.sequence); out.writeBoolean(state.enabled)
            out.writeBoolean(state.lastAppearance != null); state.lastAppearance?.let(out::writeUTF)
            out.writeLong(state.lastReportAt); out.writeLong(state.lastObservedAt)
            out.writeBoolean(state.pending != null)
            state.pending?.let { p ->
                out.writeUTF(p.event.installationId); out.writeLong(p.event.sequence)
                out.writeBoolean(p.event.appearance != null); p.event.appearance?.let(out::writeUTF)
                out.writeInt(p.attempts); out.writeLong(p.nextAttemptAt)
            }
        }
    }

    private class MemoryStore(var value: AppearanceStatisticsState? = null) : AppearanceStatisticsStore {
        var reads = 0; var writes = 0; var failRead = false; var failWrite = false
        override fun read(): AppearanceStatisticsState? { reads++; if (failRead) throw IOException("read"); return value }
        override fun write(state: AppearanceStatisticsState) { if (failWrite) throw IOException("write"); writes++; value = state }
    }

    private class FakeTransport : AppearanceStatisticsTransport {
        class Sent(val event: AppearanceStatisticsEvent, val callback: (Boolean) -> Unit, var cancelled: Boolean = false)
        val sent = mutableListOf<Sent>()
        override fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest {
            val entry = Sent(event, callback).also(sent::add)
            return AppearanceStatisticsRequest { entry.cancelled = true }
        }
        fun complete(index: Int, success: Boolean) = sent[index].callback(success)
    }

    private class Harness(
        private val persistence: AppearanceStatisticsStore = MemoryStore(),
        initialNow: Long = NOW,
        owner: Executor = Executor(Runnable::run),
        id: String = ID,
    ) {
        val store: MemoryStore get() = persistence as MemoryStore
        var now = initialNow
        var ids = 0
        val transport = FakeTransport()
        val coordinator = AppearanceStatisticsCoordinator(persistence, transport, owner, { now }, { ids++; id }).also { it.start() }
    }

    private class RecordingCalls : Call.Factory {
        var code = 204
        override fun newCall(request: Request): Call = object : Call {
            override fun request() = request
            override fun execute() = response(request, code)
            override fun enqueue(responseCallback: Callback) = responseCallback.onResponse(this, execute())
            override fun cancel() {}
            override fun isExecuted() = true
            override fun isCanceled() = false
            override fun timeout() = Timeout()
            override fun clone() = newCall(request)
        }
    }

    private class RecordingChain(private val input: Request) : Interceptor.Chain {
        var forwarded: Request? = null
        override fun request() = input
        override fun proceed(request: Request) = response(request, 204).also { forwarded = request }
        override fun connection(): Connection? = null
        override fun call() = RecordingCalls().newCall(input)
        override fun connectTimeoutMillis() = 1_000
        override fun readTimeoutMillis() = 1_000
        override fun writeTimeoutMillis() = 1_000
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit) = this
        override fun withReadTimeout(timeout: Int, unit: TimeUnit) = this
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit) = this
    }

    companion object {
        private const val ID = "8d0977e6-3040-4587-887a-d3f99b1b53b7"
        private const val NOW = 10_000_000L
        private const val FILE = "appearance-statistics.bin"
        private const val NA = "not_applicable"
        private val PHONE = AppearanceStatisticsProfile("3.0.0", "classic", "phone", NA, NA)
        private val TABLET = AppearanceStatisticsProfile("3.0.0", "floating", "tablet", "enabled", "fill")
        private fun response(request: Request, code: Int) = Response.Builder()
            .request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .body("".toResponseBody()).build()
    }
}
