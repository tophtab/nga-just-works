package gov.anzong.androidnga.appearance.stats

import java.util.UUID
import java.util.concurrent.Executor

/** Only bounded application/configuration categories; no account or device attributes. */
internal data class AppearanceStatisticsProfile(
    val version: String,
    val bottomBar: String,
    val tabletMode: String,
    val tabletSplit: String,
    val homeLayout: String,
    val predictiveBack: String = UNKNOWN,
    val autoClearCache: String = UNKNOWN,
    val boardTabs: String = UNKNOWN,
    val autoCheckUpdates: String = UNKNOWN,
) {
    // Old records contain no settings. Only two shapes are valid, never a partial snapshot.
    val legacy: Boolean get() = predictiveBack == UNKNOWN && autoClearCache == UNKNOWN &&
        boardTabs == UNKNOWN && autoCheckUpdates == UNKNOWN

    fun isValid(): Boolean = VERSION.matches(version) && bottomBar in BOTTOM_BARS &&
        (legacy || predictiveBack in BOOL_VALUES && autoClearCache in CLEAR_VALUES &&
            boardTabs in BOOL_VALUES && autoCheckUpdates in BOOL_VALUES) && when (tabletMode) {
            "phone" -> tabletSplit == NOT_APPLICABLE && homeLayout == NOT_APPLICABLE
            "tablet" -> tabletSplit in BOOL_VALUES && homeLayout in setOf("fill", "compact")
            else -> false
        }

    fun isValidFor(appearance: String?): Boolean = isValid() && when (appearance) {
        "classic", "expressive" -> bottomBar == NOT_APPLICABLE
        "miuix" -> bottomBar in setOf("classic", "floating", "os4", "liquid")
        else -> false
    }

    companion object {
        const val NOT_APPLICABLE = "not_applicable"
        const val UNKNOWN = "unknown"
        private val BOOL_VALUES = setOf("enabled", "disabled")
        private val CLEAR_VALUES = setOf("0", "50", "100", "200")
        private val VERSION = Regex("[A-Za-z0-9._+-]{1,64}")
        private val BOTTOM_BARS = setOf("classic", "floating", "os4", "liquid", NOT_APPLICABLE)

        /** bottomBar is already platform-resolved; rail and current split visibility are irrelevant. */
        fun fromConfiguration(version: String, appearance: String, bottomBar: String, tablet: Boolean,
                              splitEnabled: Boolean, homeLayout: String,
                              predictiveBack: Boolean? = null, autoClearCache: String? = null,
                              boardTabs: Boolean? = null, autoCheckUpdates: Boolean? = null): AppearanceStatisticsProfile =
            AppearanceStatisticsProfile(version, if (appearance != "miuix") NOT_APPLICABLE else bottomBar,
                if (tablet) "tablet" else "phone",
                if (!tablet) NOT_APPLICABLE else if (splitEnabled) "enabled" else "disabled",
                if (!tablet) NOT_APPLICABLE else if (homeLayout == "compact") "compact" else "fill",
                toggle(predictiveBack), autoClearCache ?: UNKNOWN, toggle(boardTabs), toggle(autoCheckUpdates))

        private fun toggle(value: Boolean?) = when (value) {
            true -> "enabled"
            false -> "disabled"
            null -> UNKNOWN
        }
    }
}

internal data class AppearanceStatisticsEvent(
    val installationId: String,
    val sequence: Long,
    val appearance: String?,
    val profile: AppearanceStatisticsProfile? = null,
) {
    companion object { const val MAX_SEQUENCE = 9007199254740991L }
}
internal data class AppearanceStatisticsPending(val event: AppearanceStatisticsEvent, val attempts: Int, val nextAttemptAt: Long)
internal data class AppearanceStatisticsState(
    val installationId: String,
    val sequence: Long,
    val enabled: Boolean, // V1 file compatibility; false is migrated on the next valid foreground.
    val lastAppearance: String?,
    val lastReportAt: Long,
    val lastObservedAt: Long,
    val pending: AppearanceStatisticsPending?,
    val desiredProfile: AppearanceStatisticsProfile? = null,
    val sentProfile: AppearanceStatisticsProfile? = null,
)
internal interface AppearanceStatisticsStore {
    /** null means no identity yet; corruption/read errors must throw, not reset identity. */
    fun read(): AppearanceStatisticsState?
    fun write(state: AppearanceStatisticsState)
}
internal fun interface AppearanceStatisticsRequest { fun cancel() }
internal interface AppearanceStatisticsTransport {
    fun send(event: AppearanceStatisticsEvent, callback: (Boolean) -> Unit): AppearanceStatisticsRequest
}

/** One executor owns state, durable sequence allocation, dispatch and callback fencing. No timers. */
internal class AppearanceStatisticsCoordinator(
    private val store: AppearanceStatisticsStore,
    private val transport: AppearanceStatisticsTransport,
    private val owner: Executor,
    private val clock: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private var loaded = false
    private var blocked = false
    private var state: AppearanceStatisticsState? = null
    private var request: AppearanceStatisticsRequest? = null
    private var inFlight: AppearanceStatisticsEvent? = null

    fun start() = owner.execute {
        if (!load()) return@execute
        normalizeClock()
    }

    fun onForeground(appearance: String) = onForeground(appearance, null)

    fun onForeground(appearance: String, profile: AppearanceStatisticsProfile? = null) = owner.execute {
        if (!load() || appearance !in APPEARANCES || profile != null && !profile.isValidFor(appearance)) return@execute
        normalizeClock()
        if (blocked) return@execute
        val current = state
        if (current == null) {
            val id = newId()
            if (!validAppearanceStatisticsId(id)) { fail(); return@execute }
            event(AppearanceStatisticsState(id, 0, false, null, 0, now(), null), appearance, profile)
        } else if (!current.enabled || current.lastAppearance != appearance || current.desiredProfile != profile) {
            // Also fills legacy unknown metadata using the same identity and a higher sequence.
            // A higher sequence supersedes any legacy opt-out, including a pending withdrawal.
            event(current, appearance, profile)
        } else if (current.pending != null) {
            // Yesterday's request may have committed even if its acknowledgement was lost.
            // A duplicate would return 204 without recording today's foreground.
            if (beijingDay(now()) > beijingDay(current.lastObservedAt)) {
                event(current, appearance, profile)
            } else {
                dispatch()
            }
        } else if (beijingDay(now()) > beijingDay(current.lastReportAt)) {
            event(current, appearance, profile)
        }
    }

    private fun load(): Boolean {
        if (blocked) return false
        if (!loaded) {
            try {
                state = store.read()
                loaded = true
            } catch (_: Exception) {
                fail()
            }
        }
        return loaded && !blocked
    }

    /** A rollback rebases remaining waits once, rather than bypassing or freezing the throttle. */
    private fun normalizeClock() {
        val current = state ?: return
        val time = now()
        if (time >= current.lastObservedAt) return
        val pending = current.pending?.let {
            val remaining = (it.nextAttemptAt - current.lastObservedAt).coerceIn(0L, RETRY_MAX_MS)
            it.copy(nextAttemptAt = addTime(time, remaining))
        }
        save(current.copy(lastObservedAt = time,
            lastReportAt = if (current.lastReportAt > time) time else current.lastReportAt, pending = pending))
    }

    /** Superseding events allocate and persist their higher sequence before any network send. */
    private fun event(current: AppearanceStatisticsState, appearance: String, profile: AppearanceStatisticsProfile?) {
        request?.cancel()
        request = null
        inFlight = null // cancelled callbacks cannot acknowledge a newer event
        if (current.sequence >= AppearanceStatisticsEvent.MAX_SEQUENCE) {
            // Never wrap sequence or rotate identity (which would double-count an installation).
            return
        }
        val event = AppearanceStatisticsEvent(current.installationId, current.sequence + 1, appearance, profile)
        if (save(current.copy(sequence = event.sequence, enabled = true, lastAppearance = appearance,
                desiredProfile = profile, lastObservedAt = now(), pending = AppearanceStatisticsPending(event, 0, 0)))) dispatch()
    }

    private fun dispatch() {
        if (blocked) return
        val current = state ?: return
        val pending = current.pending ?: return
        if (inFlight == pending.event || pending.nextAttemptAt > now()) return
        if (!current.enabled || pending.event.appearance !in APPEARANCES) return
        inFlight = pending.event
        val sentAt = now()
        try {
            val sent = transport.send(pending.event) { success -> owner.execute { finish(pending.event, success, sentAt) } }
            if (inFlight == pending.event) request = sent else sent.cancel()
        } catch (_: Exception) {
            finish(pending.event, false, sentAt)
        }
    }

    private fun finish(event: AppearanceStatisticsEvent, success: Boolean, sentAt: Long) {
        if (blocked || inFlight != event || state?.pending?.event != event) return
        inFlight = null
        request = null
        val current = state ?: return
        val time = now()
        if (success) {
            save(current.copy(pending = null, sentProfile = event.profile, lastObservedAt = time,
                lastReportAt = if (event.appearance != null) sentAt.coerceAtMost(time) else current.lastReportAt))
        } else {
            val pending = current.pending ?: return
            val attempts = (pending.attempts + 1).coerceAtMost(30)
            val delay = RETRY_DELAYS[(attempts - 1).coerceAtMost(RETRY_DELAYS.lastIndex)]
            // Preserve the attempt's day across a delayed failure and a process restart.
            val observedAt = if (beijingDay(time) > beijingDay(sentAt)) sentAt else time
            save(current.copy(lastObservedAt = observedAt,
                pending = pending.copy(attempts = attempts, nextAttemptAt = addTime(time, delay))))
            // No timer or immediate resubmission: another foreground must trigger retry.
        }
    }

    private fun save(next: AppearanceStatisticsState): Boolean {
        return try {
            store.write(next)
            state = next
            true
        } catch (_: Exception) {
            fail()
            false
        }
    }

    private fun fail() {
        blocked = true
        request?.cancel()
        request = null
        inFlight = null
        // Retain the last durable state; a later process may retry from its saved sequence.
    }

    private fun now() = clock().coerceAtLeast(0L)
    // The reporting day is UTC+08 regardless of device time zone. Divide before adding the offset
    // so even a corrupt far-future clock cannot overflow.
    private fun beijingDay(time: Long) = time / DAY_MS + (time % DAY_MS + 8 * 3_600_000L) / DAY_MS
    private fun addTime(value: Long, delta: Long) = if (Long.MAX_VALUE - value < delta) Long.MAX_VALUE else value + delta

    companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val RETRY_MAX_MS = 6 * 60 * 60 * 1000L
        private val RETRY_DELAYS = longArrayOf(60_000, 300_000, 1_800_000, RETRY_MAX_MS)
        private val APPEARANCES = setOf("classic", "miuix", "expressive")
    }
}

internal fun validAppearanceStatisticsId(value: String): Boolean = try {
    val id = UUID.fromString(value)
    id.version() == 4 && id.variant() == 2 && id.toString() == value
} catch (_: IllegalArgumentException) { false }
