package sp.phone.ai

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/** Android adapter: both committed and temporary records stay in the backup-excluded directory. */
internal class AndroidAiConfigFile(file: File) : AiConfigStore.RecordFile {
    private val atomicFile = AtomicFile(file)

    constructor(context: Context) : this(File(context.noBackupFilesDir, FILE_NAME))

    @Throws(IOException::class)
    override fun read(): ByteArray? {
        try {
            atomicFile.openRead().use { input ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                // Return at most limit + 1; the codec rejects an oversized record without parsing it.
                while (bytes.size() <= AiConfigRecord.MAX_RECORD_BYTES) {
                    val read = input.read(
                        buffer,
                        0,
                        minOf(buffer.size, AiConfigRecord.MAX_RECORD_BYTES + 1 - bytes.size()),
                    )
                    if (read == -1) {
                        break
                    }
                    bytes.write(buffer, 0, read)
                }
                return bytes.toByteArray()
            }
        } catch (missing: FileNotFoundException) {
            val base = atomicFile.baseFile
            if (!base.exists() && !File(base.path + ".bak").exists()) {
                return null
            }
            throw missing
        }
    }

    @Throws(IOException::class)
    override fun write(ciphertext: ByteArray) {
        var output: FileOutputStream? = null
        try {
            output = atomicFile.startWrite()
            output.write(ciphertext)
            output.fd.sync()
            atomicFile.finishWrite(output)
            output = null
        } catch (failure: Exception) {
            if (failure is IOException || failure is RuntimeException) {
                atomicFile.failWrite(output)
            }
            throw failure
        }
        // AtomicFile.finishWrite reports some rename failures only through the platform logger.
        if (!ciphertext.contentEquals(read())) {
            throw IOException("Configuration write did not commit")
        }
    }

    @Throws(IOException::class)
    override fun delete() {
        atomicFile.delete()
        val base = atomicFile.baseFile
        if (base.exists() || File(base.path + ".bak").exists()
            || File(base.path + ".new").exists()
        ) {
            throw IOException("Configuration record could not be deleted")
        }
    }

    companion object {
        const val FILE_NAME: String = "ai-config.bin"
    }
}
