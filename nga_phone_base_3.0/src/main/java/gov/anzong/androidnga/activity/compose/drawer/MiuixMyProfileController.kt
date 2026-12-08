package gov.anzong.androidnga.activity.compose.drawer

/** Immutable UI owner. Credentials stay request-local and never enter logs or saved state. */
internal class MiuixMyProfileOwner private constructor(
    val uid: String,
    val name: String,
    val avatarUrl: String?,
    private val session: String,
) {
    fun sameSession(other: MiuixMyProfileOwner?) = other != null && uid == other.uid && session == other.session
    override fun toString() = "MiuixMyProfileOwner(redacted)"

    companion object {
        // A guest viewer is distinct from every requested target and supplies no credentials.
        fun anonymous() = MiuixMyProfileOwner("", "", null, "")

        fun create(uid: String?, name: String?, avatarUrl: String?, session: String?): MiuixMyProfileOwner? {
            if (uid == null || !uid.matches(Regex("[1-9][0-9]{0,9}")) ||
                uid.toLongOrNull()?.let { it <= Int.MAX_VALUE } != true || session.isNullOrBlank()) return null
            return MiuixMyProfileOwner(uid, name?.takeIf(String::isNotBlank) ?: "UID $uid", avatarUrl, session)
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
    fun loadQuery(query: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel = load(query, callback)
}

/** Main-thread controller. Account notifications select synchronously; loading is separately settled. */
internal class MiuixMyProfileController(
    private val loader: MiuixMyProfileLoader,
    private val monotonicClock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val target: MiuixMyProfileTarget? = null,
    private val onChange: (MiuixMyProfileState) -> Unit,
) {
    // Keep the existing Kotlin trailing-lambda and Java two-argument call sites intact.
    constructor(loader: MiuixMyProfileLoader, onChange: (MiuixMyProfileState) -> Unit) :
        this(loader, { System.nanoTime() / 1_000_000L }, null, onChange)

    var state = MiuixMyProfileState(target = target)
        private set
    private var generation = 0L
    private var pending: MiuixMyProfileCancel? = null
    private var inFlight = false
    private var validatedAt: Long? = null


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
        if (state.owner?.sameSession(owner) == true || state.owner == null && owner == null) {
            if (state.owner?.name != owner?.name || state.owner?.avatarUrl != owner?.avatarUrl) {
                publish(state.copy(owner = owner))
            }
            return
        }
        invalidate()
        validatedAt = null
        publish(MiuixMyProfileState(owner = owner, target = target))
    }

    private fun isFresh(): Boolean {
        val at = validatedAt ?: return false
        if (state.details == null) return false
        return monotonicClock() - at in 0L until 60_000L
    }

    fun load(force: Boolean = false) {
        val owner = state.owner ?: return
        if (inFlight) {
            if (!force || state.loading) return
            // An explicit refresh/edit must not disappear into an older silent request.
            invalidate()
        }
        if (!force && (state.failed || isFresh())) return
        if (force) validatedAt = null
        val requestGeneration = ++generation
        val silent = !force && state.details != null
        inFlight = true
        if (!silent) publish(state.copy(loading = true, failed = false))
        if (requestGeneration != generation || !inFlight) return
        val complete: (MiuixMyProfileDetails?) -> Unit = { response ->
            if (requestGeneration == generation && inFlight && state.owner?.sameSession(owner) == true) {
                inFlight = false
                pending = null
                val expectedTargetUid = state.details?.uid
                val accepted = response?.takeIf {
                    if (target == null) it.uid == owner.uid else target.accepts(it.uid, expectedTargetUid)
                }
                if (accepted != null) {
                    validatedAt = monotonicClock()
                    val details = state.details?.takeIf { it == accepted } ?: accepted
                    publish(state.copy(details = details, loading = false, failed = false))
                } else if (!silent) {
                    publish(state.copy(loading = false, failed = true))
                }
            }
        }
        val request = try {
            if (target == null) loader.load(owner.uid, complete)
            else loader.loadQuery(target.queryFor(state.details?.uid), complete)
        } catch (_: RuntimeException) {
            complete(null)
            null
        }
        // The adapter may complete synchronously in tests or fail before returning a handle.
        if (requestGeneration == generation && inFlight) pending = request else request?.cancel()
    }

    fun deactivate() {
        invalidate()
        publish(state.copy(loading = false, failed = false))
    }

    // STOP retires requests, not this owner/session's successful in-memory content or scroll key.
    fun stop() = deactivate()
}
