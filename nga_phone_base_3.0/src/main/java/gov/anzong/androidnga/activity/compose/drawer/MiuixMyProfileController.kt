package gov.anzong.androidnga.activity.compose.drawer

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Immutable UI owner. Only a process-keyed fingerprint, never credentials, enters UI/cache state. */
internal class MiuixMyProfileOwner private constructor(
    val uid: String,
    val name: String,
    val avatarUrl: String?,
    private val session: String,
) {
    internal val loginIdentity: String get() = session
    internal val authenticated: Boolean get() = uid.isNotEmpty() && session.isNotEmpty()
    fun sameSession(other: MiuixMyProfileOwner?) = other != null && uid == other.uid && session == other.session
    override fun toString() = "MiuixMyProfileOwner(redacted)"

    companion object {
        private val loginKey = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "HmacSHA256")
        private fun loginFingerprint(session: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(loginKey)
            val bytes = session.toByteArray(Charsets.UTF_8)
            val fingerprint = try { mac.doFinal(bytes) } finally { bytes.fill(0) }
            val hex = "0123456789abcdef"
            return buildString(fingerprint.size * 2) {
                fingerprint.forEach { byte ->
                    val value = byte.toInt() and 0xff
                    append(hex[value ushr 4]); append(hex[value and 0x0f])
                }
            }
        }
        // A guest viewer is distinct from every requested target and supplies no credentials.
        fun anonymous() = MiuixMyProfileOwner("", "", null, "")

        fun create(uid: String?, name: String?, avatarUrl: String?, session: String?): MiuixMyProfileOwner? {
            if (uid == null || !uid.matches(Regex("[1-9][0-9]{0,9}")) ||
                uid.toLongOrNull()?.let { it <= Int.MAX_VALUE } != true || session.isNullOrBlank()) return null
            return MiuixMyProfileOwner(uid, name?.takeIf(String::isNotBlank) ?: "UID $uid", avatarUrl, loginFingerprint(session))
        }
        fun <T> selected(accounts: List<T>, index: Int?): T? =
            index?.let(accounts::getOrNull)
    }
}

internal data class MiuixMyProfileDetails(
    val uid: String,
    val name: String,
    val avatarUrl: String?,
    val group: String,
    val postCount: String,
    val registeredAt: String,
    val fame: String,
    val status: String,
    val signature: String,
    val ipLocation: String?,
    val email: String = "暂无资料",
    val phone: String = "暂无资料",
    val money: String = "0",
    val mutedTime: String? = null,
    val adminForums: List<MiuixMyProfileAdminForum> = emptyList(),
    val reputations: List<MiuixMyProfileReputation> = emptyList(),
) {
    val moneyLabel: String get() {
        val amount = money.toBigIntegerOrNull() ?: java.math.BigInteger.ZERO
        val hundred = java.math.BigInteger.valueOf(100)
        val tenThousand = java.math.BigInteger.valueOf(10000)
        return "${amount / tenThousand} 金 · ${(amount % tenThousand) / hundred} 银 · ${amount % hundred} 铜"
    }
}

internal data class MiuixMyProfileAdminForum(val fid: String, val name: String)
internal data class MiuixMyProfileReputation(val name: String, val value: String)

/** Identifies requested profile data, never viewer credentials. */
internal data class MiuixMyProfileTarget(val query: String, val uid: String?, val username: String?) {
    private val explicitUid: String? = query.takeIf { it.startsWith("uid=") }?.removePrefix("uid=")

    fun queryFor(resolvedUid: String?): String = resolvedUid?.let { "uid=$it" } ?: query

    fun accepts(responseUid: String, resolvedUid: String? = null): Boolean =
        responseUid.toIntOrNull()?.let { it != 0 } == true &&
            (explicitUid == null || responseUid == explicitUid) &&
            (resolvedUid == null || responseUid == resolvedUid)
}

internal data class MiuixMyProfileState(
    val owner: MiuixMyProfileOwner? = null,
    val details: MiuixMyProfileDetails? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
    // Opaque, in-memory identity for scroll state; changes on UID or credential changes.
    val ownerKey: Any = Any(),
    val target: MiuixMyProfileTarget? = null,
)

internal fun interface MiuixMyProfileCancel { fun cancel() }
internal fun interface MiuixMyProfileLoader {
    fun load(uid: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel
    fun selfProfileCache(): MiuixMyProfileCache? = null
    fun memoryOwned(owner: MiuixMyProfileOwner): MiuixMyProfileDetails? = null
    fun loadOwned(
        owner: MiuixMyProfileOwner,
        onNetworkStart: () -> Boolean = { true },
        callback: (MiuixMyProfileDetails?) -> Unit,
    ): MiuixMyProfileCancel = if (onNetworkStart()) load(owner.uid, callback) else MiuixMyProfileCancel {}
    fun loadQuery(query: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel = load(query, callback)
}

/** Main-thread controller. Account notifications select synchronously; loading is separately settled. */
internal class MiuixMyProfileController(
    private val loader: MiuixMyProfileLoader,
    private val monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val target: MiuixMyProfileTarget? = null,
    cache: MiuixMyProfileCache? = if (target == null) loader.selfProfileCache() else null,
    private val onChange: (MiuixMyProfileState) -> Unit,
) {
    // Keep the existing Kotlin trailing-lambda and Java two-argument call sites intact.
    constructor(loader: MiuixMyProfileLoader, onChange: (MiuixMyProfileState) -> Unit) :
        this(loader, { System.nanoTime() / 1_000_000L }, null, loader.selfProfileCache(), onChange)

    var state = MiuixMyProfileState(target = target)
        private set
    private var generation = 0L
    private var pending: MiuixMyProfileCancel? = null
    private var inFlight = false
    private var validatedAt: Long? = null
    private val ownCache = cache.takeIf { target == null }
    private var cacheLease: MiuixMyProfileCache.Lease? = null
    internal val hasSelfProfileCache: Boolean get() = ownCache != null


    private fun publish(value: MiuixMyProfileState) {
        if (value == state) return
        state = value
        onChange(value)
    }

    private fun invalidate() {
        // Invalidate before cancellation: even an inline cancel callback is already obsolete.
        generation++
        val previous = pending
        pending = null
        inFlight = false
        previous?.cancel()
    }

    fun select(owner: MiuixMyProfileOwner?) {
        val nextLease = ownCache?.select(owner)
        val sameLease = cacheLease?.sameGeneration(nextLease) == true || cacheLease == null && nextLease == null
        if ((state.owner?.sameSession(owner) == true || state.owner == null && owner == null) && sameLease) {
            if (state.owner?.name != owner?.name || state.owner?.avatarUrl != owner?.avatarUrl) {
                publish(state.copy(owner = owner))
            }
            if (!inFlight) restoreSharedSnapshot()
            return
        }
        invalidate()
        cacheLease = nextLease
        val cached = sharedSnapshot(owner)
        validatedAt = cached?.validatedAt
        publish(MiuixMyProfileState(owner = owner, details = cached?.details, target = target))
    }

    private fun sharedSnapshot(owner: MiuixMyProfileOwner?): MiuixMyProfileCache.Snapshot? {
        val cache = ownCache ?: return null
        val lease = cacheLease ?: return null
        cache.read(lease)?.let { return it }
        if (owner == null || !cache.isCurrent(lease)) return null
        // The independent profile page may already have populated the same login's memory entry.
        val memory = loader.memoryOwned(owner) ?: return null
        cache.store(lease, memory) ?: return null
        return cache.read(lease)
    }

    private fun restoreSharedSnapshot() {
        val cached = sharedSnapshot(state.owner) ?: return
        validatedAt = cached.validatedAt
        val details = state.details?.takeIf { it == cached.details } ?: cached.details
        publish(state.copy(details = details, loading = false, failed = false))
    }

    private fun isFresh(): Boolean {
        if (ownCache != null) return state.details != null && ownCache.read(cacheLease) != null
        val at = validatedAt ?: return false
        if (state.details == null) return false
        return monotonicClock() - at in 0L until 60_000L
    }

    fun load(force: Boolean = false) {
        val owner = state.owner ?: return
        if (target == null && !owner.authenticated) return
        if (inFlight) {
            if (!force || state.loading) return
            // An explicit refresh/edit must not disappear into an older silent request.
            invalidate()
        }
        if (!force) restoreSharedSnapshot()
        if (!force && (state.failed || isFresh())) return
        if (ownCache != null && !ownCache.isCurrent(cacheLease)) return
        if (force) {
            validatedAt = null
            cacheLease = ownCache?.invalidate(cacheLease)
        }
        val requestLease = cacheLease
        val requestGeneration = ++generation
        val silent = !force && state.details != null
        inFlight = true
        // A disk lookup is in flight for cancellation purposes but has no network progress UI.
        fun beforeNetwork(): Boolean {
            if (requestGeneration != generation || !inFlight) return false
            if (!silent && (force || ownCache == null)) publish(state.copy(loading = true, failed = false))
            // Publication can synchronously stop this owner or switch accounts.
            return requestGeneration == generation && inFlight && state.owner?.sameSession(owner) == true
        }
        val complete: (MiuixMyProfileDetails?) -> Unit = complete@{ response ->
            if (requestGeneration == generation && inFlight && state.owner?.sameSession(owner) == true) {
                inFlight = false
                pending = null
                if (ownCache != null && !ownCache.isCurrent(requestLease)) {
                    // An independent account/edit observer can retire a cache lease even before
                    // this controller receives its notification. Settle, but never accept its data.
                    publish(state.copy(loading = false))
                    return@complete
                }
                val expectedTargetUid = state.details?.uid
                val accepted = response?.takeIf {
                    if (target == null) it.uid == owner.uid else target.accepts(it.uid, expectedTargetUid)
                }
                if (accepted != null) {
                    validatedAt = monotonicClock()
                    val cached = ownCache?.store(requestLease, accepted) ?: accepted
                    val details = state.details?.takeIf { it == cached } ?: cached
                    publish(state.copy(details = details, loading = false, failed = false))
                } else if (!silent) {
                    publish(state.copy(loading = false, failed = true))
                }
            }
        }
        val request = try {
            if (target == null) loader.loadOwned(owner, ::beforeNetwork, complete)
            else if (beforeNetwork()) loader.loadQuery(target.queryFor(state.details?.uid), complete)
            else null
        } catch (_: RuntimeException) {
            complete(null)
            null
        }
        // The adapter may complete synchronously in tests or fail before returning a handle.
        if (requestGeneration == generation && inFlight) pending = request else request?.cancel()
    }

    fun clearFailedWarmup() {
        if (hasSelfProfileCache && !inFlight && state.failed && state.details == null) {
            publish(state.copy(failed = false))
        }
    }

    /** Manual refresh coalesces with an already visible request; edits always retire it. */
    fun prepareRefresh() {
        if (ownCache != null && (!inFlight || !state.loading)) invalidateDetails()
    }

    /** Successful editor return invalidates now, not only when queued work can run again. */
    fun invalidateDetails() {
        invalidate()
        validatedAt = null
        cacheLease = ownCache?.invalidate(cacheLease)
        if (state.loading) publish(state.copy(loading = false))
    }

    /** Lifecycle destruction is not logout; the process cache keeps this login's fresh success. */
    fun dispose() {
        invalidate()
        cacheLease = null
        validatedAt = null
        publish(MiuixMyProfileState(target = target))
    }

    fun deactivate() {
        invalidate()
        publish(state.copy(loading = false, failed = false))
    }

    // STOP retires requests, not this owner/session's successful in-memory content or scroll key.
    fun stop() = deactivate()
}
