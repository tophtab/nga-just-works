package sp.phone.ai

import android.util.AtomicFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AiConfigStoreInstrumentedTest {
    private lateinit var file: File
    private lateinit var keys: AndroidAiKeyProvider
    private lateinit var store: AiConfigStore

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        file = File(context.noBackupFilesDir, "ai-config-test-$suffix.bin")
        keys = AndroidAiKeyProvider("sp.phone.ai.test.$suffix")
        store = AiConfigStore(AndroidAiConfigFile(file), keys)
    }

    @After
    fun tearDown() = store.clear()

    @Test
    fun keystoreCiphertext_roundTripsRecoversFromPartialWriteAndClearsOnLostKey() {
        val prompt = AiProfilePrompt(AiProfilePrompt.Style.CUSTOM, "自定义\nSecond line 😀\n")
        val config = AiConfig("https://example.test/v1", "synthetic-device-test-key", "synthetic-model", prompt)
        store.save(config)
        assertNull(keys.getExisting()?.encoded)
        assertFalse(file.readText(StandardCharsets.ISO_8859_1).contains(config.apiKey))

        val reopened = AiConfigStore(AndroidAiConfigFile(file), keys).load()!!
        assertEquals(config.endpoint, reopened.endpoint)
        assertEquals(config.apiKey, reopened.apiKey)
        assertEquals(prompt, reopened.profilePrompt)

        // Interrupted partial write preserves previous committed config.
        AtomicFile(file).startWrite().use { it.write(byteArrayOf(1, 2, 3)); it.fd.sync() }
        assertEquals(config.apiKey, AiConfigStore(AndroidAiConfigFile(file), keys).load()?.apiKey)

        // Lost keystore key rejects ciphertext and cleans up.
        keys.delete()
        assertThrows(AiConfigStore.StorageException::class.java) { store.load() }
        assertFalse(file.exists())
        assertNull(store.load())
    }
}
