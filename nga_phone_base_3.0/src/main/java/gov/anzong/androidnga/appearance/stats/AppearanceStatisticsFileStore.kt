package gov.anzong.androidnga.appearance.stats

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Atomic replacement with rollback recovery; the supplied directory MUST be noBackupFilesDir. */
internal class AppearanceStatisticsFileStore(private val directory: () -> File) : AppearanceStatisticsStore {
    override fun read(): AppearanceStatisticsState? {
        val base = File(directory(), FILE_NAME)
        val backup = File(base.path + ".bak")
        // A backup means replacement was interrupted before commit. Keep the last committed event.
        if (backup.exists()) {
            if (base.exists() && !base.delete() || !backup.renameTo(base)) throw IOException("Stats state recovery failed")
        }
        if (!base.exists()) return null
        if (base.length() !in 1..1024) throw IOException("Invalid stats state size")
        return DataInputStream(base.inputStream()).use { input ->
            if (input.readInt() != MAGIC) throw IOException("Invalid stats state format")
            val format = input.readInt()
            if (format !in 1..3) throw IOException("Invalid stats state format")
            val id = input.readUTF()
            val sequence = input.readLong()
            val enabled = input.readBoolean()
            val appearance = input.readNullable()
            val reportAt = input.readLong()
            val observedAt = input.readLong()
            val pending = if (input.readBoolean()) {
                AppearanceStatisticsPending(AppearanceStatisticsEvent(input.readUTF(), input.readLong(), input.readNullable(),
                    if (format >= 2) input.readProfile(format) else null),
                    input.readInt(), input.readLong())
            } else null
            val state = AppearanceStatisticsState(id, sequence, enabled, appearance, reportAt, observedAt, pending,
                if (format >= 2) input.readProfile(format) else null, if (format >= 2) input.readProfile(format) else null)
            if (!valid(state) || input.read() != -1) throw IOException("Invalid stats state values")
            state
        }
    }

    override fun write(state: AppearanceStatisticsState) {
        if (!valid(state)) throw IOException("Invalid stats state values")
        val folder = directory()
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Stats state directory unavailable")
        val base = File(folder, FILE_NAME)
        val next = File(base.path + ".new")
        val backup = File(base.path + ".bak")
        try {
            FileOutputStream(next).use { file ->
                val out = DataOutputStream(file)
                out.writeInt(MAGIC); out.writeInt(3)
                out.writeUTF(state.installationId); out.writeLong(state.sequence); out.writeBoolean(state.enabled)
                out.writeNullable(state.lastAppearance); out.writeLong(state.lastReportAt); out.writeLong(state.lastObservedAt)
                out.writeBoolean(state.pending != null)
                state.pending?.let {
                    out.writeUTF(it.event.installationId); out.writeLong(it.event.sequence); out.writeNullable(it.event.appearance)
                    out.writeProfile(it.event.profile)
                    out.writeInt(it.attempts); out.writeLong(it.nextAttemptAt)
                }
                out.writeProfile(state.desiredProfile); out.writeProfile(state.sentProfile)
                out.flush()
                file.fd.sync()
            }
            if (backup.exists()) throw IOException("Unrecovered stats state")
            if (base.exists() && !base.renameTo(backup)) throw IOException("Stats state backup failed")
            if (!next.renameTo(base)) throw IOException("Stats state replacement failed")
            if (backup.exists() && !backup.delete()) throw IOException("Stats state commit failed")
        } catch (error: IOException) {
            if (backup.exists()) {
                if (base.exists()) base.delete()
                backup.renameTo(base)
            }
            next.delete()
            throw error
        }
    }

    private fun valid(s: AppearanceStatisticsState): Boolean {
        if (!validAppearanceStatisticsId(s.installationId) || s.sequence !in 1..AppearanceStatisticsEvent.MAX_SEQUENCE ||
            s.lastObservedAt < 0 || s.lastReportAt < 0 ||
            s.enabled && s.lastAppearance !in APPEARANCES || !s.enabled && s.lastAppearance != null) return false
        if (s.desiredProfile != null && !s.desiredProfile.isValidFor(s.lastAppearance) ||
            s.sentProfile != null && !s.sentProfile.isValid() ||
            !s.enabled && (s.desiredProfile != null || s.sentProfile != null)) return false
        val p = s.pending ?: return true
        return p.event.installationId == s.installationId && p.event.sequence == s.sequence &&
            p.event.profile == s.desiredProfile && p.attempts in 0..30 && p.nextAttemptAt >= 0 &&
            (s.enabled && p.event.appearance == s.lastAppearance || !s.enabled && p.event.appearance == null)
    }

    private fun DataInputStream.readProfile(format: Int): AppearanceStatisticsProfile? = if (readBoolean())
        AppearanceStatisticsProfile(readUTF(), readUTF(), readUTF(), readUTF(), readUTF(),
            if (format >= 3) readUTF() else AppearanceStatisticsProfile.UNKNOWN,
            if (format >= 3) readUTF() else AppearanceStatisticsProfile.UNKNOWN,
            if (format >= 3) readUTF() else AppearanceStatisticsProfile.UNKNOWN,
            if (format >= 3) readUTF() else AppearanceStatisticsProfile.UNKNOWN) else null
    private fun DataOutputStream.writeProfile(value: AppearanceStatisticsProfile?) {
        writeBoolean(value != null)
        if (value != null) {
            writeUTF(value.version); writeUTF(value.bottomBar); writeUTF(value.tabletMode)
            writeUTF(value.tabletSplit); writeUTF(value.homeLayout); writeUTF(value.predictiveBack)
            writeUTF(value.autoClearCache); writeUTF(value.boardTabs); writeUTF(value.autoCheckUpdates)
        }
    }

    private fun DataInputStream.readNullable(): String? = if (readBoolean()) readUTF() else null
    private fun DataOutputStream.writeNullable(value: String?) { writeBoolean(value != null); if (value != null) writeUTF(value) }
    companion object {
        private const val FILE_NAME = "appearance-statistics.bin"
        private const val MAGIC = 0x4E475341
        private val APPEARANCES = setOf("classic", "miuix", "expressive")
    }
}
