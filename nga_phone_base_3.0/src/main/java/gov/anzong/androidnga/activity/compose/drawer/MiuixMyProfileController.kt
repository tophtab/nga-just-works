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
)

internal fun interface MiuixMyProfileCancel { fun cancel() }
internal fun interface MiuixMyProfileLoader {
    fun load(uid: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel
}

/** Main-thread controller. Account notifications select synchronously; loading is separately settled. */
internal class MiuixMyProfileController(
    private val loader: MiuixMyProfileLoader,
    private val onChange: (MiuixMyProfileState) -> Unit,
) {
    var state = MiuixMyProfileState()
        private set
    private var generation = 0L
    private var pending: MiuixMyProfileCancel? = null

    private fun publish(value: MiuixMyProfileState) {
        state = value
        onChange(value)
    }

    private fun invalidate() {
        // Invalidate before cancellation: even an inline cancel callback is already obsolete.
        generation++
        val previous = pending
        pending = null
        previous?.cancel()
    }

    fun select(owner: MiuixMyProfileOwner?) {
        if (state.owner?.sameSession(owner) == true || state.owner == null && owner == null) {
            publish(state.copy(owner = owner))
            return
        }
        invalidate()
        publish(MiuixMyProfileState(owner = owner))
    }

    fun load(force: Boolean = false) {
        val owner = state.owner ?: return
        if (state.loading || !force && (state.details != null || state.failed)) return
        val requestGeneration = ++generation
        publish(state.copy(loading = true, failed = false))
        val complete: (MiuixMyProfileDetails?) -> Unit = { response ->
            if (requestGeneration == generation && state.loading && state.owner?.sameSession(owner) == true) {
                pending = null
                val accepted = response?.takeIf { it.uid == owner.uid }
                publish(state.copy(details = accepted ?: state.details, loading = false, failed = accepted == null))
            }
        }
        val request = try {
            loader.load(owner.uid, complete)
        } catch (_: RuntimeException) {
            complete(null)
            null
        }
        // The adapter may complete synchronously in tests or fail before returning a handle.
        if (requestGeneration == generation && state.loading) pending = request else request?.cancel()
    }

    fun deactivate() {
        invalidate()
        publish(state.copy(loading = false, failed = false))
    }

    fun stop() {
        invalidate()
        publish(state.copy(details = null, loading = false, failed = false))
    }
}
