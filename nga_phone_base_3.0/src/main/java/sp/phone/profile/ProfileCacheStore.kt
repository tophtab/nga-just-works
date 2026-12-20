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
import java.security.NoSuchAlgorithmException
import java.util.Arrays
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import java.util.function.BooleanSupplier

/**
 * Whitelisted profile-summary files under cacheDir/own-profiles-v1. This store never serializes a
 * response, cookie, account credential, contact detail, or caller-owned mutable collection.
 */
class ProfileCacheStore(cacheDir: File?) {

    private val cacheDir: File

    init {
        if (cacheDir == null) throw IllegalArgumentException("cacheDir required")
        this.cacheDir = cacheDir
    }

    @Throws(IOException::class)
    private fun root(): File? {
        val base = cacheDir.canonicalFile
        val expected = File(base, "own-profiles-v1")
        val actual = expected.canonicalFile
        if (actual != expected.absoluteFile) return null // Never follow a replaced symlink.
        if (!expected.exists() && !expected.mkdirs() && !expected.isDirectory) return null
        if (!expected.isDirectory || expected.canonicalFile != expected.absoluteFile) return null
        return expected
    }

    fun save(summary: ProfileSummary?): Boolean = saveIfEpoch(summary, captureEpoch())

    @JvmOverloads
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
            val root = try {
                root()
            } catch (_: IOException) {
                return false
            } catch (_: RuntimeException) {
                return false
            } ?: return false
            val identityKey = summary.identityKey!!
            val target = targetFile(root, identityKey)
            val temp = File(root, "$identityKey.tmp-${TEMP_SEQUENCE.incrementAndGet()}")
            return try {
                if (!isDirectChild(root, temp) || !isDirectChild(root, target) || !temp.createNewFile()) {
                    return false
                }
                write(temp, summary)
                if (expectedEpoch != epoch || !stillCurrent.asBoolean ||
                    !isDirectChild(root, temp) || !isDirectChild(root, target)
                ) {
                    temp.delete()
                    return false
                }
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return false
                }
                true
            } catch (_: IOException) {
                temp.delete()
                false
            } catch (_: RuntimeException) {
                temp.delete()
                false
            }
        }
    }

    /** Origin/UID digest is mandatory: a bare UID lookup can cross a forum/account boundary. */
    fun load(uid: String?, identityKey: String?): ProfileSummary? {
        if (!ProfileDataCache.validUid(uid) || !validIdentityKey(identityKey)) return null
        synchronized(LOCK) {
            val root = try {
                root()
            } catch (_: IOException) {
                return null
            } catch (_: RuntimeException) {
                return null
            } ?: return null
            val file = targetFile(root, identityKey!!)
            if (!isDirectChild(root, file) || !file.isFile) return null
            return try {
                if (file.length() <= 0L || file.length() > MAX_FILE_BYTES) throw IOException("size")
                val summary = read(file)
                if (uid != summary.uid || identityKey != summary.identityKey) null else summary
            } catch (_: IOException) {
                deleteTreeWithoutFollowingLinks(file, root)
                null
            } catch (_: RuntimeException) {
                deleteTreeWithoutFollowingLinks(file, root)
                null
            }
        }
    }

    fun delete(identityKey: String?, expectedEpoch: Long): Boolean {
        if (!validIdentityKey(identityKey)) return false
        synchronized(LOCK) {
            if (expectedEpoch != epoch) return false
            val root = try {
                root()
            } catch (_: IOException) {
                return false
            } catch (_: RuntimeException) {
                return false
            } ?: return true
            val file = targetFile(root, identityKey!!)
            return !file.exists() || (isDirectChild(root, file) && deleteTreeWithoutFollowingLinks(file, root))
        }
    }

    fun retainIdentities(retainedIdentities: Set<String>?, expectedEpoch: Long) {
        val retained: Set<String> =
            if (retainedIdentities == null) Collections.emptySet() else HashSet(retainedIdentities)
        synchronized(LOCK) {
            if (expectedEpoch != epoch) return
            val root = try {
                root()
            } catch (_: IOException) {
                return
            } catch (_: RuntimeException) {
                return
            } ?: return
            val children = root.listFiles() ?: return
            for (child in children) {
                val name = child.name
                val key = if (name.endsWith(".bin")) name.substring(0, name.length - 4) else null
                if (key == null || !retained.contains(key)) {
                    deleteTreeWithoutFollowingLinks(child, root)
                }
            }
        }
    }

    class ProfileSummary(
        @JvmField val uid: String?,
        @JvmField val identityKey: String?,
        @JvmField val name: String?,
        @JvmField val avatarUrl: String?,
        @JvmField val memberGroup: String?,
        @JvmField val postCount: String?,
        @JvmField val registeredAt: String?,
        @JvmField val money: String?,
        @JvmField val frame: String?,
        @JvmField val signature: String?,
        @JvmField val muted: Boolean,
        @JvmField val mutedTime: String?,
        @JvmField val nuked: Boolean,
        adminForums: List<AdminForum>?,
        reputations: List<Reputation>?,
    ) {
        @JvmField
        val adminForums: List<AdminForum> =
            if (adminForums == null) Collections.emptyList()
            else Collections.unmodifiableList(ArrayList(adminForums))

        @JvmField
        val reputations: List<Reputation> =
            if (reputations == null) Collections.emptyList()
            else Collections.unmodifiableList(ArrayList(reputations))

        fun toProfileData(): ProfileData {
            val data = ProfileData()
            data.uid = uid
            data.userName = name
            data.avatarUrl = avatarUrl
            data.memberGroup = memberGroup
            data.postCount = postCount
            data.registerDate = registeredAt
            data.money = money
            data.frame = frame
            data.sign = signature
            data.isMuted = muted
            data.mutedTime = mutedTime
            data.isNuked = nuked
            val forums = ArrayList<AdminForumsData>(adminForums.size)
            for (item in adminForums) forums.add(AdminForumsData(item.fid, item.name))
            data.adminForums = forums
            val values = ArrayList<ReputationData>(reputations.size)
            for (item in reputations) values.add(ReputationData(item.name, item.value))
            data.reputationEntryList = values
            // Email, phone, IP location and any unrecognized response fields are intentionally absent.
            return data
        }

        companion object {
            @JvmStatic
            fun fromProfileData(data: ProfileData?, identityKey: String?): ProfileSummary? {
                if (data == null || !ProfileDataCache.validUid(data.uid) ||
                    !validIdentityKey(identityKey) || data.userName == null || data.userName!!.trim().isEmpty()
                ) {
                    return null
                }
                val forums = ArrayList<AdminForum>()
                @Suppress("UNCHECKED_CAST")
                val rawForums = data.adminForums as List<AdminForumsData?>?
                if (rawForums != null) {
                    for (item in rawForums) {
                        if (item != null && forums.size < MAX_LIST_ITEMS) {
                            forums.add(AdminForum(nullToEmpty(item.fid), nullToEmpty(item.forumName)))
                        }
                    }
                }
                val reputations = ArrayList<Reputation>()
                @Suppress("UNCHECKED_CAST")
                val rawReputations = data.reputationEntryList as List<ReputationData?>?
                if (rawReputations != null) {
                    for (item in rawReputations) {
                        if (item != null && reputations.size < MAX_LIST_ITEMS) {
                            reputations.add(Reputation(nullToEmpty(item.name), nullToEmpty(item.data)))
                        }
                    }
                }
                val summary = ProfileSummary(
                    data.uid,
                    identityKey,
                    nullToEmpty(data.userName),
                    data.avatarUrl,
                    nullToEmpty(data.memberGroup),
                    nullToEmpty(data.postCount),
                    nullToEmpty(data.registerDate),
                    nullToEmpty(data.money),
                    nullToEmpty(data.frame),
                    nullToEmpty(data.sign),
                    data.isMuted,
                    safeMutedTime(data.mutedTime),
                    data.isNuked,
                    forums,
                    reputations,
                )
                return if (bounded(summary)) summary else null
            }
        }
    }

    class AdminForum(
        @JvmField val fid: String?,
        @JvmField val name: String?,
    )

    class Reputation(
        @JvmField val name: String?,
        @JvmField val value: String?,
    )

    companion object {
        private const val MAGIC = 0x4f505631 // OPV1
        private const val VERSION = 1
        private const val MAX_FILE_BYTES = 512 * 1024
        private const val MAX_STRING_CHARS = 16 * 1024
        private const val MAX_LIST_ITEMS = 128
        private val LOCK = Any()
        private val TEMP_SEQUENCE = AtomicLong()
        private val MEMORY_CLEARERS = CopyOnWriteArrayList<Runnable>()
        @Volatile
        private var epoch: Long = 0

        @JvmStatic
        fun captureEpoch(): Long = epoch

        private fun targetFile(root: File, identityKey: String): File =
            File(root, "$identityKey.bin")

        @JvmStatic
        fun identityKey(origin: String?, uid: String?, credential: String?): String? {
            if (!ProfileDataCache.validUid(uid) || origin == null || origin.isEmpty() ||
                origin.length > 2048 || credential == null || credential.isEmpty() ||
                credential.length > 512
            ) {
                return null
            }
            val input = "$origin\u0000$uid\u0000$credential".toByteArray(StandardCharsets.UTF_8)
            return try {
                val digest = MessageDigest.getInstance("SHA-256").digest(input)
                val result = StringBuilder(digest.size * 2)
                for (value in digest) {
                    val item = value.toInt() and 0xff
                    result.append("0123456789abcdef"[item ushr 4])
                    result.append("0123456789abcdef"[item and 0x0f])
                }
                result.toString()
            } catch (impossible: NoSuchAlgorithmException) {
                throw AssertionError(impossible)
            } finally {
                Arrays.fill(input, 0.toByte())
            }
        }

        @JvmStatic
        fun registerMemoryClearer(clearer: Runnable?) {
            if (clearer != null) MEMORY_CLEARERS.addIfAbsent(clearer)
        }

        @JvmStatic
        fun unregisterMemoryClearer(clearer: Runnable?) {
            if (clearer != null) MEMORY_CLEARERS.remove(clearer)
        }

        /** Synchronous API for the manual/automatic clear coordinator; only the reserved child is deleted. */
        @JvmStatic
        fun clearAll(context: Context?) {
            if (context == null) return
            val app = context.applicationContext
            clearAllFiles((app ?: context).cacheDir)
        }

        @JvmStatic
        fun clearAllFiles(cacheDir: File?) {
            if (cacheDir == null) return
            val root = try {
                val base = cacheDir.canonicalFile
                File(base, "own-profiles-v1")
            } catch (error: IOException) {
                throw IllegalStateException("Cannot resolve own profile cache", error)
            } catch (error: RuntimeException) {
                throw IllegalStateException("Cannot resolve own profile cache", error)
            }
            val deleted: Boolean
            synchronized(LOCK) {
                epoch++
                deleted = deleteTreeWithoutFollowingLinks(root, root.parentFile)
            }
            for (clearer in MEMORY_CLEARERS) {
                try {
                    clearer.run()
                } catch (_: RuntimeException) {
                    // Continue invalidating peers.
                }
            }
            if (!deleted) throw IllegalStateException("Cannot clear own profile cache")
        }

        @Throws(IOException::class)
        private fun write(file: File, value: ProfileSummary) {
            FileOutputStream(file).use { raw ->
                DataOutputStream(BufferedOutputStream(raw)).use { output ->
                    output.writeInt(MAGIC)
                    output.writeInt(VERSION)
                    output.writeUTF(value.uid!!)
                    output.writeUTF(value.identityKey!!)
                    output.writeUTF(value.name!!)
                    writeNullable(output, value.avatarUrl)
                    output.writeUTF(value.memberGroup!!)
                    output.writeUTF(value.postCount!!)
                    output.writeUTF(value.registeredAt!!)
                    output.writeUTF(value.money!!)
                    output.writeUTF(value.frame!!)
                    output.writeUTF(value.signature!!)
                    output.writeBoolean(value.muted)
                    writeNullable(output, value.mutedTime)
                    output.writeBoolean(value.nuked)
                    output.writeInt(value.adminForums.size)
                    for (item in value.adminForums) {
                        output.writeUTF(item.fid!!)
                        output.writeUTF(item.name!!)
                    }
                    output.writeInt(value.reputations.size)
                    for (item in value.reputations) {
                        output.writeUTF(item.name!!)
                        output.writeUTF(item.value!!)
                    }
                    output.flush()
                    raw.fd.sync()
                }
            }
            if (file.length() <= 0L || file.length() > MAX_FILE_BYTES) throw IOException("size")
        }

        @Throws(IOException::class)
        private fun read(file: File): ProfileSummary {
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
                if (adminCount < 0 || adminCount > MAX_LIST_ITEMS) throw IOException("admin count")
                val forums = ArrayList<AdminForum>(adminCount)
                for (i in 0 until adminCount) {
                    forums.add(AdminForum(input.readUTF(), input.readUTF()))
                }
                val reputationCount = input.readInt()
                if (reputationCount < 0 || reputationCount > MAX_LIST_ITEMS) {
                    throw IOException("reputation count")
                }
                val reputations = ArrayList<Reputation>(reputationCount)
                for (i in 0 until reputationCount) {
                    reputations.add(Reputation(input.readUTF(), input.readUTF()))
                }
                if (input.read() != -1) throw IOException("trailing bytes")
                val result = ProfileSummary(
                    uid, identity, name, avatar, group, posts, registered,
                    money, frame, signature, muted, mutedTime, nuked, forums, reputations,
                )
                if (!ProfileDataCache.validUid(uid) || !validIdentityKey(identity) || !bounded(result)) {
                    throw IOException("invalid record")
                }
                return result
            }
        }

        private fun bounded(value: ProfileSummary): Boolean {
            if (value.uid == null || value.identityKey == null || value.name == null ||
                value.name.trim().isEmpty() || value.memberGroup == null ||
                value.postCount == null || value.registeredAt == null || value.money == null ||
                value.frame == null || value.signature == null ||
                value.adminForums.size > MAX_LIST_ITEMS || value.reputations.size > MAX_LIST_ITEMS
            ) {
                return false
            }
            for (field in arrayOf(
                value.uid, value.identityKey, value.name, value.avatarUrl,
                value.memberGroup, value.postCount, value.registeredAt, value.money,
                value.frame, value.signature, value.mutedTime,
            )) {
                if (field != null && field.length > MAX_STRING_CHARS) return false
            }
            @Suppress("UNCHECKED_CAST")
            for (item in value.adminForums as List<AdminForum?>) {
                if (item == null || !bounded(item.fid) || !bounded(item.name)) return false
            }
            @Suppress("UNCHECKED_CAST")
            for (item in value.reputations as List<Reputation?>) {
                if (item == null || !bounded(item.name) || !bounded(item.value)) return false
            }
            return true
        }

        private fun bounded(value: String?): Boolean =
            value != null && value.length <= MAX_STRING_CHARS

        private fun validIdentityKey(key: String?): Boolean {
            if (key == null || key.length != 64) return false
            for (i in 0 until key.length) {
                val c = key[i]
                if (c !in '0'..'9' && c !in 'a'..'f') return false
            }
            return true
        }

        private fun isDirectChild(root: File, child: File): Boolean = try {
            root.canonicalFile == child.canonicalFile.parentFile &&
                child.canonicalFile == child.absoluteFile
        } catch (_: IOException) {
            false
        }

        /** Deletes a file/tree without following a link whose canonical target escapes the parent. */
        private fun deleteTreeWithoutFollowingLinks(target: File?, allowedParent: File?): Boolean {
            if (target == null || allowedParent == null) return false
            return try {
                if (Files.isSymbolicLink(target.toPath())) return target.delete()
                val canonicalParent = allowedParent.canonicalFile
                val canonicalTarget = target.canonicalFile
                val absoluteTarget = target.absoluteFile
                if (canonicalTarget != absoluteTarget) {
                    return !target.exists() || target.delete() // A symlink itself, never its target.
                }
                val prefix = canonicalParent.path + File.separator
                if (!canonicalTarget.path.startsWith(prefix)) return false
                if (target.isDirectory) {
                    val children = target.listFiles()
                    if (children != null) {
                        for (child in children) deleteTreeWithoutFollowingLinks(child, target)
                    }
                }
                !target.exists() || target.delete()
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        @Throws(IOException::class)
        private fun writeNullable(output: DataOutputStream, value: String?) {
            output.writeBoolean(value != null)
            if (value != null) output.writeUTF(value)
        }

        @Throws(IOException::class)
        private fun readNullable(input: DataInputStream): String? =
            if (input.readBoolean()) input.readUTF() else null

        private fun safeMutedTime(value: String?): String? {
            if (value == null) return null
            val trimmed = value.trim()
            return if (trimmed.startsWith("{") || trimmed.startsWith("[")) "[账号标记]" else value
        }

        private fun nullToEmpty(value: String?): String = value ?: ""
    }
}
