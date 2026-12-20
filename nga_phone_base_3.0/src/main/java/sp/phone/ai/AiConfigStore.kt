package sp.phone.ai

import android.content.Context
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.SecretKey

/** Owns the only saved AI configuration; no preferences, public files, or backup data are used. */
class AiConfigStore internal constructor(
    private val file: RecordFile,
    private val keys: KeyProvider,
) {
    constructor(context: Context) : this(
        AndroidAiConfigFile(context.applicationContext),
        AndroidAiKeyProvider(),
    )

    @Throws(StorageException::class)
    fun load(): AiConfig? {
        synchronized(STORAGE_LOCK) {
            val record: ByteArray?
            val key: SecretKey?
            try {
                record = file.read()
                if (record == null) {
                    return null
                }
                key = keys.getExisting()
            } catch (e: Exception) {
                if (e is IOException || e is GeneralSecurityException || e is RuntimeException) {
                    throw StorageException("无法读取安全 AI 配置，请稍后重试")
                }
                throw e
            }
            if (key != null) {
                try {
                    return AiConfigRecord.decrypt(record, key)
                } catch (e: Exception) {
                    if (e !is IOException && e !is GeneralSecurityException && e !is RuntimeException) {
                        throw e
                    }
                    // A corrupt or invalidated record never falls back to a plaintext or cached key.
                }
            }
            discardInvalidRecord()
            throw StorageException("AI 配置已失效，请重新配置")
        }
    }

    @Throws(StorageException::class)
    fun save(config: AiConfig?) {
        if (config == null) {
            throw StorageException("AI 配置不完整，请重新填写")
        }
        synchronized(STORAGE_LOCK) {
            try {
                var key = keys.getExisting()
                if (key == null) {
                    key = keys.create()
                }
                // The entire config is one atomic ciphertext, so endpoint/model/key cannot mix.
                file.write(AiConfigRecord.encrypt(config, key))
            } catch (e: Exception) {
                if (e is IOException || e is GeneralSecurityException || e is RuntimeException) {
                    throw StorageException("无法安全保存 AI 配置，请稍后重试")
                }
                throw e
            }
        }
    }

    @Throws(StorageException::class)
    fun clear() {
        synchronized(STORAGE_LOCK) {
            var failed = false
            try {
                file.delete()
            } catch (e: Exception) {
                if (e is IOException || e is RuntimeException) {
                    failed = true
                } else {
                    throw e
                }
            }
            // Still delete the key if deleting the ciphertext failed, making remnants unreadable.
            try {
                keys.delete()
            } catch (e: Exception) {
                if (e is IOException || e is GeneralSecurityException || e is RuntimeException) {
                    failed = true
                } else {
                    throw e
                }
            }
            if (failed) {
                throw StorageException("未能完整清除 AI 配置，请重试")
            }
        }
    }

    private fun discardInvalidRecord() {
        try {
            file.delete()
        } catch (e: Exception) {
            if (e !is IOException && e !is RuntimeException) {
                throw e
            }
            // An undeletable invalid record is still rejected on every load.
        }
        try {
            keys.delete()
        } catch (e: Exception) {
            if (e !is IOException && e !is GeneralSecurityException && e !is RuntimeException) {
                throw e
            }
            // No record/key is returned to callers on this path.
        }
    }

    internal interface RecordFile {
        @Throws(IOException::class)
        fun read(): ByteArray?

        @Throws(IOException::class)
        fun write(ciphertext: ByteArray)

        @Throws(IOException::class)
        fun delete()
    }

    internal interface KeyProvider {
        @Throws(GeneralSecurityException::class, IOException::class)
        fun getExisting(): SecretKey?

        @Throws(GeneralSecurityException::class, IOException::class)
        fun create(): SecretKey

        @Throws(GeneralSecurityException::class, IOException::class)
        fun delete()
    }

    class StorageException internal constructor(safeMessage: String) : Exception(safeMessage)

    companion object {
        // Settings and summaries may create separate stores. Serialize their file/key transactions.
        private val STORAGE_LOCK = Any()
    }
}
