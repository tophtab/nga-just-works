package sp.phone.profile

import android.content.Context
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.function.BooleanSupplier

/**
 * Whitelisted profile-summary files under cacheDir/own-profiles-v1.
 */
class ProfileCacheStore(cacheDir: File?) {

    private val cacheDir: File = requireNotNull(cacheDir) { "cacheDir required" }

    private fun root(): File? {
        val expected = File(cacheDir.canonicalFile, "own-profiles-v1")
        if (expected.canonicalFile != expected.absoluteFile) return null
        if (!expected.exists() && !expected.mkdirs() && !expected.isDirectory) return null
        return expected.takeIf { it.isDirectory && it.canonicalFile == it.absoluteFile }
    }

    private inline fun <T> withRoot(default: T, block: (File) -> T): T =
        runCatching { root()?.let(block) ?: default }.getOrDefault(default)

    fun save(summary: ProfileSummary?): Boolean = saveIfEpoch(summary, captureEpoch())

    fun saveIfEpoch(
        summary: ProfileSummary?,
        expectedEpoch: Long,
        stillCurrent: BooleanSupplier = BooleanSupplier { true },
    ): Boolean {
        if (summary == null || !ProfileDataCache.validUid(summary.uid) ||
            !validIdentityKey(summary.identityKey) || !bounded(summary)
        ) {
            return false
        }
        synchronized(LOCK) {
            if (expectedEpoch != epoch || !stillCurrent.asBoolean) return false
            return withRoot(false) { root ->
                val identityKey = summary.identityKey!!
                val target = targetFile(root, identityKey)
                val temp = File(root, "$identityKey.tmp-${TEMP_SEQUENCE.incrementAndGet()}")
                try {
                    if (!isDirectChild(root, temp) || !isDirectChild(root, target) || !temp.createNewFile()) {
                        return@withRoot false
                    }
                    write(temp, summary)
                    if (expectedEpoch != epoch || !stillCurrent.asBoolean ||
                        !isDirectChild(root, temp) || !isDirectChild(root, target) ||
                        !temp.renameTo(target)
                    ) {
                        temp.delete()
                        false
                    } else {
                        true
                    }
                } catch (_: Exception) {
                    temp.delete()
                    false
                }
            }
        }
    }

    /** Origin/UID digest is mandatory: a bare UID lookup can cross a forum/account boundary. */
    fun load(uid: String?, identityKey: String?): ProfileSummary? {
        if (!ProfileDataCache.validUid(uid) || !validIdentityKey(identityKey)) return null
        synchronized(LOCK) {
            return withRoot(null) { root ->
                val file = targetFile(root, identityKey!!)
                if (!isDirectChild(root, file) || !file.isFile) return@withRoot null
                try {
                    if (file.length() !in 1..MAX_FILE_BYTES) throw IOException("size")
                    read(file).takeIf { uid == it.uid && identityKey == it.identityKey }
                } catch (_: Exception) {
                    deleteTreeWithoutFollowingLinks(file, root)
                    null
                }
            }
        }
    }

    fun delete(identityKey: String?, expectedEpoch: Long): Boolean {
        if (!validIdentityKey(identityKey)) return false
        synchronized(LOCK) {
            if (expectedEpoch != epoch) return false
            val root = try {
                root() ?: return true
            } catch (_: Exception) {
                return false
            }
            val file = targetFile(root, identityKey!!)
            return !file.exists() || (isDirectChild(root, file) && deleteTreeWithoutFollowingLinks(file, root))
        }
    }

    fun retainIdentities(retainedIdentities: Set<String>?, expectedEpoch: Long) {
        val retained = retainedIdentities?.toSet().orEmpty()
        synchronized(LOCK) {
            if (expectedEpoch != epoch) return
            withRoot(Unit) { root ->
                root.listFiles()?.forEach { child ->
                    val key = child.name.takeIf { it.endsWith(".bin") }?.removeSuffix(".bin")
                    if (key == null || key !in retained) {
                        deleteTreeWithoutFollowingLinks(child, root)
                    }
                }
            }
        }
    }

    class ProfileSummary(
        val uid: String?,
        val identityKey: String?,
        val name: String?,
        val avatarUrl: String?,
        val memberGroup: String?,
        val postCount: String?,
        val registeredAt: String?,
        val money: String?,
        val frame: String?,
        val signature: String?,
        val muted: Boolean,
        val mutedTime: String?,
        val nuked: Boolean,
        adminForums: List<AdminForum>?,
        reputations: List<Reputation>?,
    ) {
        val adminForums: List<AdminForum> = adminForums?.toList().orEmpty()

        val reputations: List<Reputation> = reputations?.toList().orEmpty()

        fun toProfileData(): ProfileData = ProfileData().apply {
            uid = this@ProfileSummary.uid
            userName = name
            avatarUrl = this@ProfileSummary.avatarUrl
            memberGroup = this@ProfileSummary.memberGroup
            postCount = this@ProfileSummary.postCount
            registerDate = registeredAt
            money = this@ProfileSummary.money
            frame = this@ProfileSummary.frame
            sign = signature
            isMuted = muted
            mutedTime = this@ProfileSummary.mutedTime
            isNuked = nuked
            adminForums = this@ProfileSummary.adminForums.mapTo(ArrayList()) { AdminForumsData(it.fid, it.name) }
            reputationEntryList = this@ProfileSummary.reputations.mapTo(ArrayList()) { ReputationData(it.name, it.value) }
        }

        companion object {
            fun fromProfileData(data: ProfileData?, identityKey: String?): ProfileSummary? {
                if (data == null || !ProfileDataCache.validUid(data.uid) ||
                    !validIdentityKey(identityKey) || data.userName.isNullOrBlank()
                ) {
                    return null
                }
                val forums = data.adminForums.orEmpty().asSequence()
                    .filterNotNull()
                    .take(MAX_LIST_ITEMS)
                    .map { AdminForum(it.fid.orEmpty(), it.forumName.orEmpty()) }
                    .toList()
                val reputations = data.reputationEntryList.orEmpty().asSequence()
                    .filterNotNull()
                    .take(MAX_LIST_ITEMS)
                    .map { Reputation(it.name.orEmpty(), it.data.orEmpty()) }
                    .toList()
                return ProfileSummary(
                    uid = data.uid,
                    identityKey = identityKey,
                    name = data.userName.orEmpty(),
                    avatarUrl = data.avatarUrl,
                    memberGroup = data.memberGroup.orEmpty(),
                    postCount = data.postCount.orEmpty(),
                    registeredAt = data.registerDate.orEmpty(),
                    money = data.money.orEmpty(),
                    frame = data.frame.orEmpty(),
                    signature = data.sign.orEmpty(),
                    muted = data.isMuted,
                    mutedTime = safeMutedTime(data.mutedTime),
                    nuked = data.isNuked,
                    adminForums = forums,
                    reputations = reputations,
                ).takeIf(::bounded)
            }
        }
    }

    class AdminForum(
        val fid: String?,
        val name: String?,
    )

    class Reputation(
        val name: String?,
        val value: String?,
    )

    companion object {
        private const val MAGIC = 0x4f505631 // OPV1
        private const val VERSION = 1
        private const val MAX_FILE_BYTES = 512 * 1024
        private const val MAX_STRING_CHARS = 16 * 1024
        private const val MAX_LIST_ITEMS = 128
        private const val HEX = "0123456789abcdef"
        private val LOCK = Any()
        private val TEMP_SEQUENCE = AtomicLong()
        private val MEMORY_CLEARERS = CopyOnWriteArrayList<Runnable>()
        @Volatile
        private var epoch: Long = 0

        fun captureEpoch(): Long = epoch

        private fun targetFile(root: File, identityKey: String): File = File(root, "$identityKey.bin")

        fun identityKey(origin: String?, uid: String?, credential: String?): String? {
            if (!ProfileDataCache.validUid(uid) || origin.isNullOrEmpty() || origin.length > 2048 ||
                credential.isNullOrEmpty() || credential.length > 512
            ) {
                return null
            }
            val input = "$origin\u0000$uid\u0000$credential".toByteArray(StandardCharsets.UTF_8)
            return try {
                val digest = MessageDigest.getInstance("SHA-256").digest(input)
                buildString(digest.size * 2) {
                    for (value in digest) {
                        val b = value.toInt() and 0xff
                        append(HEX[b ushr 4])
                        append(HEX[b and 0x0f])
                    }
                }
            } finally {
                input.fill(0)
            }
        }

        fun registerMemoryClearer(clearer: Runnable?) {
            if (clearer != null) MEMORY_CLEARERS.addIfAbsent(clearer)
        }

        fun unregisterMemoryClearer(clearer: Runnable?) {
            if (clearer != null) MEMORY_CLEARERS.remove(clearer)
        }

        fun clearAll(context: Context?) {
            if (context == null) return
            clearAllFiles((context.applicationContext ?: context).cacheDir)
        }

        fun clearAllFiles(cacheDir: File?) {
            if (cacheDir == null) return
            val root = try {
                File(cacheDir.canonicalFile, "own-profiles-v1")
            } catch (error: Exception) {
                throw IllegalStateException("Cannot resolve own profile cache", error)
            }
            val deleted = synchronized(LOCK) {
                epoch++
                deleteTreeWithoutFollowingLinks(root, root.parentFile)
            }
            MEMORY_CLEARERS.forEach { runCatching { it.run() } }
            if (!deleted) throw IllegalStateException("Cannot clear own profile cache")
        }

        private fun write(file: File, value: ProfileSummary) {
            FileOutputStream(file).use { raw ->
                DataOutputStream(BufferedOutputStream(raw)).use { out ->
                    out.writeInt(MAGIC)
                    out.writeInt(VERSION)
                    out.writeUTF(value.uid!!)
                    out.writeUTF(value.identityKey!!)
                    out.writeUTF(value.name!!)
                    writeNullable(out, value.avatarUrl)
                    out.writeUTF(value.memberGroup!!)
                    out.writeUTF(value.postCount!!)
                    out.writeUTF(value.registeredAt!!)
                    out.writeUTF(value.money!!)
                    out.writeUTF(value.frame!!)
                    out.writeUTF(value.signature!!)
                    out.writeBoolean(value.muted)
                    writeNullable(out, value.mutedTime)
                    out.writeBoolean(value.nuked)
                    out.writeInt(value.adminForums.size)
                    value.adminForums.forEach { out.writeUTF(it.fid!!); out.writeUTF(it.name!!) }
                    out.writeInt(value.reputations.size)
                    value.reputations.forEach { out.writeUTF(it.name!!); out.writeUTF(it.value!!) }
                    out.flush()
                    raw.fd.sync()
                }
            }
            if (file.length() !in 1..MAX_FILE_BYTES) throw IOException("size")
        }

        private fun read(file: File): ProfileSummary =
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
                if (input.readInt() != MAGIC || input.readInt() != VERSION) throw IOException("version")
                val uid = input.readUTF()
                val identity = input.readUTF()
                val name = input.readUTF()
                val avatar = readNullable(input)
                val group = input.readUTF()
                val posts = input.readUTF()
                val registered = input.readUTF()
                val money = input.readUTF()
                val frame = input.readUTF()
                val signature = input.readUTF()
                val muted = input.readBoolean()
                val mutedTime = readNullable(input)
                val nuked = input.readBoolean()
                val adminCount = input.readInt()
                if (adminCount !in 0..MAX_LIST_ITEMS) throw IOException("admin count")
                val forums = List(adminCount) { AdminForum(input.readUTF(), input.readUTF()) }
                val repCount = input.readInt()
                if (repCount !in 0..MAX_LIST_ITEMS) throw IOException("reputation count")
                val reputations = List(repCount) { Reputation(input.readUTF(), input.readUTF()) }
                if (input.read() != -1) throw IOException("trailing bytes")
                val result = ProfileSummary(
                    uid, identity, name, avatar, group, posts, registered,
                    money, frame, signature, muted, mutedTime, nuked, forums, reputations,
                )
                if (!ProfileDataCache.validUid(uid) || !validIdentityKey(identity) || !bounded(result)) {
                    throw IOException("invalid record")
                }
                result
            }

        private fun bounded(value: ProfileSummary): Boolean {
            val required = arrayOf(
                value.uid, value.identityKey, value.name, value.memberGroup,
                value.postCount, value.registeredAt, value.money, value.frame, value.signature,
            )
            if (required.any { it == null || it.length > MAX_STRING_CHARS } || value.name!!.isBlank()) return false
            if (value.avatarUrl != null && value.avatarUrl.length > MAX_STRING_CHARS) return false
            if (value.mutedTime != null && value.mutedTime.length > MAX_STRING_CHARS) return false
            if (value.adminForums.size > MAX_LIST_ITEMS || value.reputations.size > MAX_LIST_ITEMS) return false
            @Suppress("UNCHECKED_CAST")
            val forums = value.adminForums as List<AdminForum?>
            @Suppress("UNCHECKED_CAST")
            val reps = value.reputations as List<Reputation?>
            return forums.all { it != null && bounded(it.fid) && bounded(it.name) } &&
                reps.all { it != null && bounded(it.name) && bounded(it.value) }
        }

        private fun bounded(value: String?): Boolean = value != null && value.length <= MAX_STRING_CHARS

        private fun validIdentityKey(key: String?): Boolean =
            key != null && key.length == 64 && key.all { it in '0'..'9' || it in 'a'..'f' }

        private fun isDirectChild(root: File, child: File): Boolean = runCatching {
            root.canonicalFile == child.canonicalFile.parentFile && child.canonicalFile == child.absoluteFile
        }.getOrDefault(false)

        private fun deleteTreeWithoutFollowingLinks(target: File?, allowedParent: File?): Boolean {
            if (target == null || allowedParent == null) return false
            return runCatching {
                if (Files.isSymbolicLink(target.toPath())) return@runCatching target.delete()
                val canonicalParent = allowedParent.canonicalFile
                val canonicalTarget = target.canonicalFile
                if (canonicalTarget != target.absoluteFile) return@runCatching !target.exists() || target.delete()
                if (!canonicalTarget.path.startsWith(canonicalParent.path + File.separator)) return@runCatching false
                if (target.isDirectory) {
                    target.listFiles()?.forEach { deleteTreeWithoutFollowingLinks(it, target) }
                }
                !target.exists() || target.delete()
            }.getOrDefault(false)
        }

        private fun writeNullable(output: DataOutputStream, value: String?) {
            output.writeBoolean(value != null)
            if (value != null) output.writeUTF(value)
        }

        private fun readNullable(input: DataInputStream): String? =
            if (input.readBoolean()) input.readUTF() else null

        private fun safeMutedTime(value: String?): String? {
            val trimmed = value?.trim() ?: return null
            return if (trimmed.startsWith("{") || trimmed.startsWith("[")) "[账号标记]" else value
        }
    }
}
