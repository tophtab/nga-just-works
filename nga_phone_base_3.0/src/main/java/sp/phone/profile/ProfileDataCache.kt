package sp.phone.profile

import android.os.SystemClock
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import java.io.File
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.Objects
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.function.BooleanSupplier
import java.util.function.Consumer
import java.util.function.LongSupplier

/** Shared owned-account summaries. Session tickets are process-local; disk keys are stable. */
class ProfileDataCache(clock: LongSupplier?, ttlMillis: Long) {

    /** Never a persistent cache key: only editor-result restoration uses this process marker. */
    val processInstanceId: String = UUID.randomUUID().toString()
    private val entries = HashMap<String, ProfileData>()
    private val held = ConcurrentHashMap<String, String>()
    private val revisions = ConcurrentHashMap<String, Long>()
    private val writeVersions = ConcurrentHashMap<String, Long>()
    private val successes = HashMap<String, Long>()
    private val invalidationListeners = ArrayList<Runnable>()
    private var sequence: Long = 0
    // Process-local and monotonic even across a cache clear. Zero means no cached document.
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
        if (clock == null || ttlMillis <= 0L) {
            throw IllegalArgumentException("clock and positive ttl required")
        }
        ProfileCacheStore.registerMemoryClearer { clearMemory() }
    }

    /** Legacy pure-cache callers; production always supplies the held account's actual identity. */
    @Synchronized
    fun onAccountChanged(origin: String?, uid: String?): Login? =
        onAccountChanged(origin, uid, if (validUid(uid)) "legacy-own-profile" else null)

    @Synchronized
    fun onAccountChanged(origin: String?, uid: String?, credential: String?): Login? {
        val normalized = normalizeOrigin(origin)
        val identity = ProfileCacheStore.identityKey(normalized, uid, credential)
        loginGeneration++
        freshnessGeneration++
        login = if (identity == null) null else Login(loginGeneration, uid!!, identity)
        if (identity != null && store == null) {
            val previous = held.put(uid!!, identity)
            if (previous != null && previous != identity) entries.remove(previous)
        }
        if (identity == null && store == null) {
            entries.clear()
            held.clear()
            membershipGeneration++
        }
        return login
    }

    /** Retire callbacks immediately during cookie settlement, without treating a switch as logout. */
    @Synchronized
    fun suspendSelection() {
        loginGeneration++
        freshnessGeneration++
        login = null
    }

    /** Main-thread account snapshots; filesystem work is always queued to the dedicated worker. */
    @Synchronized
    fun syncHeldAccounts(cacheDir: File?, identities: Map<String, String>?) {
        if (cacheDir != null && store == null) store = ProfileCacheStore(cacheDir)
        val next = if (identities == null) HashMap() else HashMap(identities)
        if (held == next) return
        val removed = HashSet(held.values)
        removed.removeAll(next.values.toSet())
        held.clear()
        held.putAll(next)
        entries.keys.retainAll(HashSet(next.values))
        for (identity in removed) nextRevision(identity)
        val membership = ++membershipGeneration
        val epoch = ProfileCacheStore.captureEpoch()
        val diskStore = store
        val retained = HashSet(next.values)
        if (diskStore != null) {
            DISK.execute {
                for (identity in removed) diskStore.delete(identity, epoch)
                if (membership != membershipGeneration || epoch != ProfileCacheStore.captureEpoch()) return@execute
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
        val activeLogin = login
        return Request(
            owner = this,
            id = ++sequence,
            freshness = freshnessGeneration,
            loginGeneration = loginGeneration,
            login = if (selfTarget) activeLogin else null,
            query = query,
            epoch = ProfileCacheStore.captureEpoch(),
            targetUid = if (selfTarget && activeLogin != null) activeLogin.uid else null,
            identity = if (selfTarget && activeLogin != null) activeLogin.identity else null,
            revision = if (selfTarget && activeLogin != null) revision(activeLogin.identity) else 0L,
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
        val targetUid = request.targetUid
        return targetUid == null || (request.revision == revision(request.identity) &&
            Objects.equals(held[targetUid], request.identity))
    }

    @Synchronized
    fun accepts(request: Request?, responseUid: String?): Boolean {
        if (request == null || !isCurrent(request) || !validResponseUid(responseUid) ||
            request.query == null || request.query.isEmpty()
        ) {
            return false
        }
        if (request.query.startsWith("uid=") && request.query.substring(4) != responseUid) return false
        return request.targetUid == null || request.targetUid == responseUid
    }

    @Synchronized
    fun put(request: Request?, data: ProfileData?): Boolean {
        if (request == null || data == null || !accepts(request, data.uid) ||
            request.targetUid == null
        ) {
            return false
        }
        val key = request.identity ?: return false
        if (request.id < successes.getOrDefault(key, 0L)) return false
        val summary = ProfileCacheStore.ProfileSummary.fromProfileData(data, key) ?: return false
        val summaryUid = summary.uid ?: return false
        successes[key] = request.id
        memoryEpoch = request.epoch
        entries[key] = summary.toProfileData()
        val writeVersion = ++entrySequence
        writeVersions[key] = writeVersion
        val revision = revision(key)
        val epoch = request.epoch
        val diskStore = store
        if (diskStore != null) {
            DISK.execute {
                diskStore.saveIfEpoch(
                    summary,
                    epoch,
                    BooleanSupplier {
                        revision == revision(key) &&
                            writeVersion == writeVersions.getOrDefault(key, 0L) &&
                            Objects.equals(held[summaryUid], key)
                    },
                )
            }
        }
        return true
    }

    @Synchronized
    fun get(owner: Login?, targetUid: String?): ProfileData? =
        if (owner == null || login !== owner || owner.uid != targetUid) {
            null
        } else {
            getOwned(targetUid, owner.identity)
        }

    /** Allows an existing view to reuse an unchanged rendering without sharing a mutable DTO. */
    @Synchronized
    fun ownedVersion(uid: String?, identity: String?): Long {
        if (memoryEpoch != ProfileCacheStore.captureEpoch() || uid == null || !validUid(uid) ||
            identity == null || identity != held[uid] || !entries.containsKey(identity)
        ) {
            return 0L
        }
        return writeVersions.getOrDefault(identity, 0L)
    }

    /** Held non-selected accounts can read only their own sanitized summary, never the viewer's. */
    @Synchronized
    fun getOwned(uid: String?, identity: String?): ProfileData? {
        if (memoryEpoch != ProfileCacheStore.captureEpoch()) {
            entries.clear()
            memoryEpoch = ProfileCacheStore.captureEpoch()
        }
        if (uid == null || !validUid(uid) || identity == null || held[uid] != identity) return null
        return copy(entries[identity])
    }

    /** Callback is delivered on the worker; callers marshal it to their lifecycle owner. */
    fun restorePersistent(uid: String?, identity: String?, callback: Consumer<ProfileData?>?) {
        val diskStore: ProfileCacheStore?
        val generation: Long
        val revision: Long
        val epoch = ProfileCacheStore.captureEpoch()
        synchronized(this) {
            diskStore = store
            generation = loginGeneration
            revision = revision(identity)
        }
        DISK.execute {
            val summary = diskStore?.load(uid, identity)
            var result: ProfileData? = null
            synchronized(this@ProfileDataCache) {
                if (generation == loginGeneration && revision == revision(identity) &&
                    epoch == ProfileCacheStore.captureEpoch() &&
                    uid != null && identity != null && held[uid] == identity
                ) {
                    result = entries[identity]
                    if (result == null && summary != null) {
                        result = summary.toProfileData()
                        entries[identity] = result!!
                        writeVersions[identity] = ++entrySequence
                    }
                    result = copy(result)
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
        val diskStore = store
        if (diskStore != null) {
            DISK.execute {
                if (revision != revision(identity)) return@execute
                diskStore.delete(identity, epoch)
            }
        }
        for (listener in ArrayList(invalidationListeners)) listener.run()
    }

    @Synchronized
    fun addInvalidationListener(listener: Runnable?) {
        if (listener != null && !invalidationListeners.contains(listener)) {
            invalidationListeners.add(listener)
        }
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
        for (listener in ArrayList(invalidationListeners)) listener.run()
    }

    private fun revision(key: String?): Long =
        if (key == null) 0L else revisions.getOrDefault(key, 0L)

    private fun nextRevision(key: String): Long {
        val value = revision(key) + 1L
        revisions[key] = value
        return value
    }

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
        /** Kept for source compatibility; owned profiles now expire only on explicit invalidation. */
        const val DEFAULT_TTL_MILLIS: Long = 5L * 60L * 1000L

        private val DISK: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "own-profile-cache").apply { isDaemon = true }
        }

        private val INSTANCE = ProfileDataCache(
            LongSupplier { SystemClock.elapsedRealtime() },
            DEFAULT_TTL_MILLIS,
        )

        @JvmStatic
        fun getInstance(): ProfileDataCache = INSTANCE

        @JvmStatic
        fun isSelfTarget(query: String?, activeUid: String?, encodedUsername: String?): Boolean {
            if (!validUid(activeUid) || query == null || query.isEmpty()) return false
            if (query.startsWith("uid=")) return query.substring(4) == activeUid
            return query.startsWith("username=") && !encodedUsername.isNullOrEmpty() &&
                query.substring(9) == encodedUsername
        }

        /** Offline tests can drain actual disk work; this method must not be called by UI code. */
        @JvmStatic
        @Throws(Exception::class)
        fun awaitDiskIdle() {
            DISK.submit {}.get()
        }

        @JvmStatic
        fun validUid(uid: String?): Boolean {
            if (uid == null || uid.isEmpty() || uid.length > 10 || uid[0] == '0') return false
            for (i in 0 until uid.length) {
                if (uid[i] !in '0'..'9') return false
            }
            return try {
                uid.toInt() > 0
            } catch (_: NumberFormatException) {
                false
            }
        }

        private fun validResponseUid(uid: String?): Boolean {
            if (validUid(uid)) return true
            if (uid == null || uid.length < 2 || uid[0] != '-') return false
            val absolute = uid.substring(1)
            if (absolute.length > 10 || absolute[0] == '0') return false
            for (i in 0 until absolute.length) {
                if (absolute[i] !in '0'..'9') return false
            }
            return try {
                uid.toInt() < 0
            } catch (_: NumberFormatException) {
                false
            }
        }

        @JvmStatic
        fun normalizeOrigin(input: String?): String? {
            if (input == null || input.length > 2048) return null
            return try {
                val uri = URI(input)
                var scheme = uri.scheme
                var host = uri.host
                if (scheme == null || host == null || uri.rawUserInfo != null ||
                    uri.rawQuery != null || uri.rawFragment != null ||
                    (uri.rawPath != null && uri.rawPath.isNotEmpty() && uri.rawPath != "/")
                ) {
                    return null
                }
                scheme = scheme.lowercase(Locale.ROOT)
                host = host.lowercase(Locale.ROOT)
                if (scheme != "http" && scheme != "https") return null
                if (host != "bbs.nga.cn" && host != "bbs.ngacn.cc" &&
                    host != "nga.178.com" && host != "nga.donews.com" && host != "ngabbs.com"
                ) {
                    return null
                }
                "$scheme://$host${if (uri.port < 0) "" else ":${uri.port}"}"
            } catch (_: URISyntaxException) {
                null
            }
        }

        @JvmStatic
        fun copy(source: ProfileData?): ProfileData? {
            if (source == null) return null
            val result = ProfileData()
            result.uid = source.uid
            result.userName = source.userName
            result.avatarUrl = source.avatarUrl
            result.emailAddress = source.emailAddress
            result.phoneNumber = source.phoneNumber
            result.memberGroup = source.memberGroup
            result.postCount = source.postCount
            result.registerDate = source.registerDate
            result.money = source.money
            result.frame = source.frame
            result.sign = source.sign
            result.isMuted = source.isMuted
            result.mutedTime = source.mutedTime
            result.isNuked = source.isNuked
            result.ipLoc = source.ipLoc
            @Suppress("UNCHECKED_CAST")
            val admins = source.adminForums as List<AdminForumsData?>?
            if (admins != null) {
                val values = ArrayList<AdminForumsData>(admins.size)
                for (item in admins) {
                    if (item != null) values.add(AdminForumsData(item.fid, item.forumName))
                }
                result.adminForums = values
            }
            @Suppress("UNCHECKED_CAST")
            val reputations = source.reputationEntryList as List<ReputationData?>?
            if (reputations != null) {
                val values = ArrayList<ReputationData>(reputations.size)
                for (item in reputations) {
                    if (item != null) values.add(ReputationData(item.name, item.data))
                }
                result.reputationEntryList = values
            }
            return result
        }
    }
}
