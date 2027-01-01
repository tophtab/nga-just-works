package sp.phone.ai

import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sp.phone.ai.AiConfigAndPromptTest.MemoryFile
import sp.phone.ai.AiConfigAndPromptTest.MemoryKeys
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.SecretKey

class AiConfigStoreAsyncTest {

    @Before
    fun setUp() {
        AiConfigStore.resetSummaryForTest()
    }

    @After
    fun tearDown() {
        AiConfigStore.resetSummaryForTest()
    }

    @Test
    fun asyncCrudRunsOnInjectedIoDispatcherAndSyncsNonSensitiveSummary() = runBlocking {
        val callerThread = Thread.currentThread().name
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ai-config-test-io")
        }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val file = TrackingRecordFile(MemoryFile())
            val keys = MemoryKeys()
            val store = AiConfigStore(file, keys, dispatcher)

            assertEquals(AiConfigSummary.UNLOADED, AiConfigStore.summary.value)

            // Empty load transitions summary to UNCONFIGURED on the IO thread.
            assertNull(store.loadAsync())
            assertTrue(file.readThreads.isNotEmpty())
            assertTrue(file.readThreads.all { it != callerThread && it.startsWith("ai-config-test-io") })
            assertEquals(AiConfigSummary.UNCONFIGURED, AiConfigStore.summary.value)

            // Save updates summary with model name only (no endpoint or apiKey).
            val config = AiConfig("https://private.example.test/v1", "sk-secret-token", "gpt-4.1-mini")
            store.saveAsync(config)
            assertTrue(file.writeThreads.isNotEmpty())
            assertTrue(file.writeThreads.all { it != callerThread && it.startsWith("ai-config-test-io") })

            val savedSummary = AiConfigStore.summary.value
            assertTrue(savedSummary.loaded)
            assertTrue(savedSummary.configured)
            assertEquals("gpt-4.1-mini", savedSummary.model)
            assertFalse(savedSummary.toString().contains("sk-secret-token"))
            assertFalse(savedSummary.toString().contains("private.example.test"))

            // Load from a second store instance sees the saved config and preserves summary.
            val loaded = AiConfigStore(file, keys, dispatcher).loadAsync()
            assertEquals("gpt-4.1-mini", loaded?.model)
            assertEquals("sk-secret-token", loaded?.apiKey)
            assertEquals(savedSummary, AiConfigStore.summary.value)

            // Clear resets summary to UNCONFIGURED on the IO thread.
            store.clearAsync()
            assertTrue(file.deleteThreads.isNotEmpty())
            assertTrue(file.deleteThreads.all { it != callerThread && it.startsWith("ai-config-test-io") })
            assertEquals(AiConfigSummary.UNCONFIGURED, AiConfigStore.summary.value)
        } finally {
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun ensureSummaryLoadedReadsOnceAndDeduplicatesConcurrentWarmups() = runBlocking {
        val executor = Executors.newFixedThreadPool(2) { runnable -> Thread(runnable, "ai-summary-warmup") }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val memoryFile = MemoryFile()
            val keys = MemoryKeys()
            val writer = AiConfigStore(memoryFile, keys, dispatcher)
            writer.saveAsync(AiConfig("https://example.test/v1", "sk-1", "claude-sonnet-4"))

            // Reset summary to simulate cold process start with persisted ciphertext on disk.
            AiConfigStore.resetSummaryForTest()
            assertFalse(AiConfigStore.summary.value.loaded)

            val file = TrackingRecordFile(memoryFile)
            val reader = AiConfigStore(file, keys, dispatcher)

            val results = listOf(
                async { reader.ensureSummaryLoaded() },
                async { reader.ensureSummaryLoaded() },
                async { reader.ensureSummaryLoaded() },
            ).awaitAll()

            assertEquals(1, file.readCount.get())
            results.forEach { summary ->
                assertTrue(summary.loaded)
                assertTrue(summary.configured)
                assertEquals("claude-sonnet-4", summary.model)
            }

            // Subsequent warm-up is a zero-I/O fast path.
            val cached = reader.ensureSummaryLoaded()
            assertEquals(1, file.readCount.get())
            assertEquals("claude-sonnet-4", cached.model)
        } finally {
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun summaryResetsOnInvalidRecordAndPreservesSemanticsOnTransientReadError() = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "ai-error-io") }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val memoryFile = MemoryFile()
            val keys = MemoryKeys()
            val store = AiConfigStore(memoryFile, keys, dispatcher)

            store.saveAsync(AiConfig("https://example.test/v1", "sk-1", "model-v1"))
            assertEquals("model-v1", AiConfigStore.summary.value.model)

            // Transient keystore read failure must NOT overwrite existing summary.
            keys.failReads = true
            var transientCaught = false
            try {
                store.loadAsync()
            } catch (e: AiConfigStore.StorageException) {
                transientCaught = true
                assertEquals("无法读取安全 AI 配置，请稍后重试", e.message)
                assertNull(e.cause)
            }
            assertTrue(transientCaught)
            assertEquals("model-v1", AiConfigStore.summary.value.model)
            assertTrue(AiConfigStore.summary.value.configured)
            keys.failReads = false

            // Corrupted ciphertext discards record and resets summary to UNCONFIGURED.
            memoryFile.bytes!![memoryFile.bytes!!.lastIndex] =
                (memoryFile.bytes!!.last().toInt() xor 1).toByte()
            var invalidCaught = false
            try {
                store.loadAsync()
            } catch (e: AiConfigStore.StorageException) {
                invalidCaught = true
                assertEquals("AI 配置已失效，请重新配置", e.message)
                assertNull(e.cause)
            }
            assertTrue(invalidCaught)
            assertEquals(AiConfigSummary.UNCONFIGURED, AiConfigStore.summary.value)

            // Partial clear where file delete fails still destroys key and resets summary.
            store.saveAsync(AiConfig("https://example.test/v1", "sk-2", "model-v2"))
            assertEquals("model-v2", AiConfigStore.summary.value.model)
            memoryFile.failDeletes = true
            var partialClearCaught = false
            try {
                store.clearAsync()
            } catch (e: AiConfigStore.StorageException) {
                partialClearCaught = true
                assertEquals("未能完整清除 AI 配置，请重试", e.message)
                assertNull(e.cause)
            }
            assertTrue(partialClearCaught)
            assertEquals(AiConfigSummary.UNCONFIGURED, AiConfigStore.summary.value)
            assertNotEquals("model-v2", AiConfigStore.summary.value.model)
        } finally {
            dispatcher.close()
            executor.shutdownNow()
        }
    }

    private class TrackingRecordFile(
        private val delegate: AiConfigStore.RecordFile,
    ) : AiConfigStore.RecordFile {
        val readCount = AtomicInteger(0)
        val readThreads = mutableListOf<String>()
        val writeThreads = mutableListOf<String>()
        val deleteThreads = mutableListOf<String>()

        @Throws(IOException::class)
        override fun read(): ByteArray? {
            readCount.incrementAndGet()
            synchronized(readThreads) { readThreads.add(Thread.currentThread().name) }
            return delegate.read()
        }

        @Throws(IOException::class)
        override fun write(ciphertext: ByteArray) {
            synchronized(writeThreads) { writeThreads.add(Thread.currentThread().name) }
            delegate.write(ciphertext)
        }

        @Throws(IOException::class)
        override fun delete() {
            synchronized(deleteThreads) { deleteThreads.add(Thread.currentThread().name) }
            delegate.delete()
        }
    }
}
