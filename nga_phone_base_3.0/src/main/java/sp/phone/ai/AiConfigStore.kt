package sp.phone.ai

import android.content.Context
import androidx.annotation.WorkerThread
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Non-sensitive display snapshot of AI configuration state. Never contains keys or endpoints. */
data class AiConfigSummary(
    val loaded: Boolean,
    val configured: Boolean,
    val model: String?,
) {
    companion object {
        val UNLOADED = AiConfigSummary(loaded = false, configured = false, model = null)
        val UNCONFIGURED = AiConfigSummary(loaded = true, configured = false, model = null)
    }
}

/** Owns the only saved AI configuration; no preferences, public files, or backup data are used. */
class AiConfigStore internal constructor(
    private val file: RecordFile,
    private val keys: KeyProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @JvmOverloads
    constructor(
        context: Context,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        AndroidAiConfigFile(context.applicationContext),
        AndroidAiKeyProvider(),
        ioDispatcher,
    )

    @WorkerThread
    @Throws(StorageException::class)
    fun load(): AiConfig? {
        synchronized(STORAGE_LOCK) {
            return loadLocked()
        }
    }

    @Throws(StorageException::class)
    suspend fun loadAsync(): AiConfig? = withContext(ioDispatcher) {
        load()
    }

    @WorkerThread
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
                publishSummaryLocked(summaryFor(config))
            } catch (e: Exception) {
                if (e is IOException || e is GeneralSecurityException || e is RuntimeException) {
                    throw StorageException("无法安全保存 AI 配置，请稍后重试")
                }
                throw e
            }
        }
    }

    @Throws(StorageException::class)
    suspend fun saveAsync(config: AiConfig?) = withContext(ioDispatcher) {
        save(config)
    }

    @WorkerThread
    @Throws(StorageException::class)
    fun clear() {
        synchronized(STORAGE_LOCK) {
            var failed = false
            var fileDeleted = false
            var keyDeleted = false
            try {
                file.delete()
                fileDeleted = true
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
                keyDeleted = true
            } catch (e: Exception) {
                if (e is IOException || e is GeneralSecurityException || e is RuntimeException) {
                    failed = true
                } else {
                    throw e
                }
            }
            if (fileDeleted || keyDeleted) {
                publishSummaryLocked(AiConfigSummary.UNCONFIGURED)
            }
            if (failed) {
                throw StorageException("未能完整清除 AI 配置，请重试")
            }
        }
    }

    @Throws(StorageException::class)
    suspend fun clearAsync() = withContext(ioDispatcher) {
        clear()
    }

    /** Loads the non-sensitive summary snapshot once in the background if not yet initialized. */
    suspend fun ensureSummaryLoaded(): AiConfigSummary {
        val current = summaryState.value
        if (current.loaded) {
            return current
        }
        return withContext(ioDispatcher) {
            synchronized(STORAGE_LOCK) {
                val latest = summaryState.value
                if (latest.loaded) {
                    return@withContext latest
                }
                try {
                    loadLocked()
                } catch (_: StorageException) {
                    // Invalid records reset summary to UNCONFIGURED inside loadLocked();
                    // transient read failures leave existing summary semantics intact.
                }
                summaryState.value
            }
        }
    }

    @Throws(StorageException::class)
    private fun loadLocked(): AiConfig? {
        val record: ByteArray?
        val key: SecretKey?
        try {
            record = file.read()
            if (record == null) {
                publishSummaryLocked(AiConfigSummary.UNCONFIGURED)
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
                val config = AiConfigRecord.decrypt(record, key)
                publishSummaryLocked(summaryFor(config))
                return config
            } catch (e: Exception) {
                if (e !is IOException && e !is GeneralSecurityException && e !is RuntimeException) {
                    throw e
                }
                // A corrupt or invalidated record never falls back to a plaintext or cached key.
            }
        }
        discardInvalidRecord()
        publishSummaryLocked(AiConfigSummary.UNCONFIGURED)
        throw StorageException("AI 配置已失效，请重新配置")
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

    class StorageException internal constructor(safeMessage: String) : Exception(safeMessage, null)

    companion object {
        // Settings and summaries may create separate stores. Serialize their file/key transactions.
        private val STORAGE_LOCK = Any()
        private val summaryState = MutableStateFlow(AiConfigSummary.UNLOADED)

        /** Process-wide read-only non-sensitive AI configuration summary snapshot. */
        val summary: StateFlow<AiConfigSummary> = summaryState.asStateFlow()

        private fun summaryFor(config: AiConfig): AiConfigSummary {
            return AiConfigSummary(
                loaded = true,
                configured = true,
                model = config.model.takeIf(String::isNotBlank),
            )
        }

        private fun publishSummaryLocked(next: AiConfigSummary) {
            summaryState.value = next
        }

        internal fun resetSummaryForTest() {
            synchronized(STORAGE_LOCK) {
                summaryState.value = AiConfigSummary.UNLOADED
            }
        }
    }
}
