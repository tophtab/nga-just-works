package sp.phone.profile

import android.os.SystemClock
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.function.BooleanSupplier
import java.util.function.Consumer
import java.util.function.LongSupplier

/** Shared owned-account summaries. Session tickets are process-local; disk keys are stable. */
class ProfileDataCache(clock: LongSupplier?, ttlMillis: Long) {

    val processInstanceId: String = UUID.randomUUID().toString()
    private val entries = HashMap<String, ProfileData>()
    private val held = ConcurrentHashMap<String, String>()
    private val revisions = ConcurrentHashMap<String, Long>()
    private val writeVersions = ConcurrentHashMap<String, Long>()
    private val successes = HashMap<String, Long>()
    private val invalidationListeners = ArrayList<Runnable>()
    private var sequence: Long = 0
    private var entrySequence: Long = 0
    private var loginGeneration: Long = 0
    private var freshnessGeneration: Long = 0
    @Volatile
    private var membershipGeneration: Long = 0
    private var memoryEpoch: Long = ProfileCacheStore.captureEpoch()

    @get:Synchronized
    var login: Login? = null
        private set

    private var store: ProfileCacheStore? = null

    init {
        require(clock != null && ttlMillis > 0L) { "clock and positive ttl required" }
        ProfileCacheStore.registerMemoryClearer { clearMemory() }
    }

    @Synchronized
    fun onAccountChanged(origin: String?, uid: String?): Login? =
        onAccountChanged(origin, uid, if (validUid(uid)) "legacy-own-profile" else null)

    @Synchronized
    fun onAccountChanged(origin: String?, uid: String?, credential: String?): Login? {
        val identity = ProfileCacheStore.identityKey(normalizeOrigin(origin), uid, credential)
        loginGeneration++
        freshnessGeneration++
        login = identity?.let { Login(loginGeneration, uid!!, it) }
        if (store == null) {
            if (identity != null) {
                val previous = held.put(uid!!, identity)
                if (previous != null && previous != identity) entries.remove(previous)
            } else {
                entries.clear()
                held.clear()
                membershipGeneration++
            }
        }
        return login
    }

    @Synchronized
    fun suspendSelection() {
        loginGeneration++
        freshnessGeneration++
        login = null
    }

    @Synchronized
    fun syncHeldAccounts(cacheDir: File?, identities: Map<String, String>?) {
        if (cacheDir != null && store == null) store = ProfileCacheStore(cacheDir)
        val next = identities.orEmpty()
        if (held == next) return
        val retained = next.values.toSet()
        val removed = held.values.filterTo(HashSet()) { it !in retained }
        held.clear()
        held.putAll(next)
        entries.keys.retainAll(retained)
        removed.forEach(::nextRevision)
        val membership = ++membershipGeneration
        val epoch = ProfileCacheStore.captureEpoch()
        val diskStore = store ?: return
        DISK.execute {
            removed.forEach { diskStore.delete(it, epoch) }
            if (membership == membershipGeneration && epoch == ProfileCacheStore.captureEpoch()) {
                diskStore.retainIdentities(retained, epoch)
            }
        }
    }

    @Synchronized
    fun generation(): Long = loginGeneration

    @Synchronized
    fun isSameLoginGeneration(expected: Long): Boolean = login != null && loginGeneration == expected

    @Synchronized
    fun beginRequest(query: String?, selfTarget: Boolean): Request {
        val activeLogin = if (selfTarget) login else null
        return Request(
            owner = this,
            id = ++sequence,
            freshness = freshnessGeneration,
            loginGeneration = loginGeneration,
            login = activeLogin,
            query = query,
            epoch = ProfileCacheStore.captureEpoch(),
            targetUid = activeLogin?.uid,
            identity = activeLogin?.identity,
            revision = activeLogin?.let { revision(it.identity) } ?: 0L,
        )
    }

    @Synchronized
    fun beginOwnedRequest(query: String?, uid: String?, identity: String?): Request {
        if (uid == null || !validUid(uid) || identity == null || held[uid] != identity) {
            return beginRequest(query, false)
        }
        return Request(
            owner = this,
            id = ++sequence,
            freshness = freshnessGeneration,
            loginGeneration = loginGeneration,
            login = null,
            query = query,
            epoch = ProfileCacheStore.captureEpoch(),
            targetUid = uid,
            identity = identity,
            revision = revision(identity),
        )
    }

    @Synchronized
    fun isCurrent(request: Request?): Boolean {
        if (request == null || request.owner !== this || request.retired ||
            request.loginGeneration != loginGeneration ||
            request.epoch != ProfileCacheStore.captureEpoch()
        ) {
            return false
        }
        if (request.login != null && (login !== request.login || request.freshness != freshnessGeneration)) {
            return false
        }
        val targetUid = request.targetUid ?: return true
        return request.revision == revision(request.identity) && held[targetUid] == request.identity
    }

    @Synchronized
    fun accepts(request: Request?, responseUid: String?): Boolean {
        val query = request?.query
        if (request == null || !isCurrent(request) || !validResponseUid(responseUid) || query.isNullOrEmpty()) {
            return false
        }
        if (query.startsWith("uid=") && query.substring(4) != responseUid) return false
        return request.targetUid == null || request.targetUid == responseUid
    }

    @Synchronized
    fun put(request: Request?, data: ProfileData?): Boolean {
        if (request == null || data == null || !accepts(request, data.uid) || request.targetUid == null) {
            return false
        }
        val key = request.identity ?: return false
        if (request.id < (successes[key] ?: 0L)) return false
        val summary = ProfileCacheStore.ProfileSummary.fromProfileData(data, key) ?: return false
        val summaryUid = summary.uid ?: return false
        successes[key] = request.id
        memoryEpoch = request.epoch
        entries[key] = summary.toProfileData()
        val writeVersion = ++entrySequence
        writeVersions[key] = writeVersion
        val revision = revision(key)
        val epoch = request.epoch
        store?.let { diskStore ->
            DISK.execute {
                diskStore.saveIfEpoch(
                    summary,
                    epoch,
                    BooleanSupplier {
                        revision == revision(key) &&
                            writeVersion == (writeVersions[key] ?: 0L) &&
                            held[summaryUid] == key
                    },
                )
            }
        }
        return true
    }

    @Synchronized
    fun get(owner: Login?, targetUid: String?): ProfileData? =
        if (owner == null || login !== owner || owner.uid != targetUid) null
        else getOwned(targetUid, owner.identity)

    @Synchronized
    fun ownedVersion(uid: String?, identity: String?): Long =
        if (memoryEpoch != ProfileCacheStore.captureEpoch() || uid == null || !validUid(uid) ||
            identity == null || identity != held[uid] || identity !in entries
        ) 0L else (writeVersions[identity] ?: 0L)

    @Synchronized
    fun getOwned(uid: String?, identity: String?): ProfileData? {
        val currentEpoch = ProfileCacheStore.captureEpoch()
        if (memoryEpoch != currentEpoch) {
            entries.clear()
            memoryEpoch = currentEpoch
        }
        if (uid == null || !validUid(uid) || identity == null || held[uid] != identity) return null
        return copy(entries[identity])
    }

    fun restorePersistent(uid: String?, identity: String?, callback: Consumer<ProfileData?>?) {
        val epoch = ProfileCacheStore.captureEpoch()
        val (diskStore, generation, revision) = synchronized(this) {
            Triple(store, loginGeneration, revision(identity))
        }
        DISK.execute {
            val summary = diskStore?.load(uid, identity)
            val result = synchronized(this@ProfileDataCache) {
                if (generation == loginGeneration && revision == revision(identity) &&
                    epoch == ProfileCacheStore.captureEpoch() &&
                    uid != null && identity != null && held[uid] == identity
                ) {
                    val data = entries[identity] ?: summary?.toProfileData()?.also {
                        entries[identity] = it
                        writeVersions[identity] = ++entrySequence
                    }
                    copy(data)
                } else {
                    null
                }
            }
            callback?.accept(result)
        }
    }

    @Synchronized
    fun invalidate(owner: Login?) {
        if (owner == null || login !== owner) return
        invalidateOwned(owner.uid, owner.identity)
        freshnessGeneration++
    }

    @Synchronized
    fun invalidateOwned(uid: String?, identity: String?) {
        if (uid == null || identity == null || held[uid] != identity) return
        entries.remove(identity)
        val revision = nextRevision(identity)
        val epoch = ProfileCacheStore.captureEpoch()
        store?.let { diskStore ->
            DISK.execute {
                if (revision == revision(identity)) diskStore.delete(identity, epoch)
            }
        }
        invalidationListeners.toList().forEach { it.run() }
    }

    @Synchronized
    fun addInvalidationListener(listener: Runnable?) {
        if (listener != null && listener !in invalidationListeners) invalidationListeners.add(listener)
    }

    @Synchronized
    private fun clearMemory() {
        memoryEpoch = ProfileCacheStore.captureEpoch()
        entries.clear()
        revisions.clear()
        writeVersions.clear()
        successes.clear()
        freshnessGeneration++
        membershipGeneration++
        invalidationListeners.toList().forEach { it.run() }
    }

    private fun revision(key: String?): Long = key?.let { revisions[it] } ?: 0L

    private fun nextRevision(key: String): Long = (revision(key) + 1L).also { revisions[key] = it }

    @Synchronized
    fun retire(request: Request?) {
        if (request != null && request.owner === this) request.retired = true
    }

    class Login internal constructor(
        val generation: Long,
        val uid: String,
        val identity: String,
    ) {
        override fun toString(): String = "ProfileDataCache.Login(redacted)"
    }

    class Request internal constructor(
        internal val owner: ProfileDataCache,
        internal val id: Long,
        internal val freshness: Long,
        internal val loginGeneration: Long,
        val login: Login?,
        internal val query: String?,
        internal val epoch: Long,
        val targetUid: String?,
        val identity: String?,
        internal val revision: Long,
    ) {
        internal var retired: Boolean = false

        val isSelfRequest: Boolean
            get() = targetUid != null

        override fun toString(): String = "ProfileDataCache.Request(redacted)"
    }

    companion object {
        const val DEFAULT_TTL_MILLIS: Long = 5L * 60L * 1000L
        private val ALLOWED_HOSTS = setOf("bbs.nga.cn", "bbs.ngacn.cc", "nga.178.com", "nga.donews.com", "ngabbs.com")

        private val DISK: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "own-profile-cache").apply { isDaemon = true }
        }

        private val INSTANCE = ProfileDataCache(LongSupplier { SystemClock.elapsedRealtime() }, DEFAULT_TTL_MILLIS)

        fun getInstance(): ProfileDataCache = INSTANCE

        fun isSelfTarget(query: String?, activeUid: String?, encodedUsername: String?): Boolean {
            if (!validUid(activeUid) || query.isNullOrEmpty()) return false
            if (query.startsWith("uid=")) return query.substring(4) == activeUid
            return query.startsWith("username=") && !encodedUsername.isNullOrEmpty() &&
                query.substring(9) == encodedUsername
        }

        @Throws(Exception::class)
        fun awaitDiskIdle() {
            DISK.submit {}.get()
        }

        fun validUid(uid: String?): Boolean =
            uid != null && uid.length in 1..10 && uid[0] in '1'..'9' && uid.all { it in '0'..'9' } &&
                (uid.toIntOrNull() ?: 0) > 0

        private fun validResponseUid(uid: String?): Boolean {
            if (validUid(uid)) return true
            if (uid == null || !uid.startsWith("-")) return false
            val abs = uid.substring(1)
            return abs.length in 1..10 && abs[0] in '1'..'9' && abs.all { it in '0'..'9' } &&
                (uid.toIntOrNull() ?: 0) < 0
        }

        fun normalizeOrigin(input: String?): String? {
            if (input == null || input.length > 2048) return null
            val uri = runCatching { URI(input) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
                (uri.rawPath != null && uri.rawPath.isNotEmpty() && uri.rawPath != "/") ||
                (scheme != "http" && scheme != "https") || host !in ALLOWED_HOSTS
            ) {
                return null
            }
            return "$scheme://$host${if (uri.port < 0) "" else ":${uri.port}"}"
        }

        fun copy(source: ProfileData?): ProfileData? = source?.let { s ->
            ProfileData().apply {
                uid = s.uid
                userName = s.userName
                avatarUrl = s.avatarUrl
                emailAddress = s.emailAddress
                phoneNumber = s.phoneNumber
                memberGroup = s.memberGroup
                postCount = s.postCount
                registerDate = s.registerDate
                money = s.money
                frame = s.frame
                sign = s.sign
                isMuted = s.isMuted
                mutedTime = s.mutedTime
                isNuked = s.isNuked
                ipLoc = s.ipLoc
                adminForums = s.adminForums?.mapNotNullTo(ArrayList()) { it?.let { f -> AdminForumsData(f.fid, f.forumName) } }
                reputationEntryList = s.reputationEntryList?.mapNotNullTo(ArrayList()) { it?.let { r -> ReputationData(r.name, r.data) } }
            }
        }
    }
}
