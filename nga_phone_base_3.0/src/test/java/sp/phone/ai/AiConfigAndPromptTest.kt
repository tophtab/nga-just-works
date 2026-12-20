package sp.phone.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import sp.phone.ai.AiProfilePrompt.Style
import sp.phone.ai.summary.ProfileSummaryInput
import sp.phone.ai.summary.ProfileSummaryLoader
import sp.phone.ai.summary.SummaryController
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.Executor
import java.util.function.Supplier
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class AiConfigAndPromptTest {
    private val file = MemoryFile()
    private val keys = MemoryKeys()
    private val store = AiConfigStore(file, keys)

    @Test
    fun endpointNormalizationPreservesPrefixesPortsAndHttpLanWithoutGuessingVersion() {
        val cases = listOf(
            "https://api.example.test" to "https://api.example.test/chat/completions",
            "https://api.example.test/v1/" to "https://api.example.test/v1/chat/completions",
            "https://api.example.test/v1/chat/completions///" to "https://api.example.test/v1/chat/completions",
            "https://API.example.test:443/custom/v2" to "https://api.example.test/custom/v2/chat/completions",
            "http://192.168.1.10:8080" to "http://192.168.1.10:8080/chat/completions",
            "http://localhost:11434/v1/" to "http://localhost:11434/v1/chat/completions",
            "http://[::1]:8080/custom/v2/chat/completions///" to "http://[::1]:8080/custom/v2/chat/completions",
            " HTTP://API.example.test:80/custom%2Ftenant/v2/ " to "http://api.example.test/custom%2Ftenant/v2/chat/completions",
        )
        for ((input, expected) in cases) {
            assertEquals(expected, AiConfig(input, "test-key", "test-model").endpoint)
        }
    }

    @Test
    fun rejectsUnsafeConfigFieldsAndRedactsDiagnostics() {
        val invalidEndpoints = listOf(
            null, "", "  ", "ftp://api.example.test/v1", "file:///v1", "api.example.test/v1",
            "https:///v1", "https://user:pass@api.example.test/v1", "https://@api.example.test/v1",
            "https://api.example.test/v1?key=k", "https://api.example.test/v1?", "https://api.example.test/v1#f",
            "https://api.example.test/v1#", "https://api.example.test/has space",
            "https://api.example.test\\other/v1", "https://api.example.test/v1\n",
            "https://api.example.test:99999/v1", "https://api.example.test/" + "x".repeat(2048),
            "http://localhost/" + "x".repeat(2048),
        )
        invalidEndpoints.forEach { assertThrows(IllegalArgumentException::class.java) { AiConfig(it, "k", "m") } }
        listOf(null, "", "   ", "key\r\nCookie: x", "key\t", "key space", "密钥", "x".repeat(4097))
            .forEach { assertThrows(IllegalArgumentException::class.java) { AiConfig("https://api.example.test/v1", it, "m") } }
        listOf(null, "", " ", "model\n", "x".repeat(257))
            .forEach { assertThrows(IllegalArgumentException::class.java) { AiConfig("https://api.example.test/v1", "k", it) } }

        val err = assertThrows(IllegalArgumentException::class.java) {
            AiConfig("https://private.example.test/v1?key=synthetic-private-key", "k", "m")
        }
        assertFalse(err.toString().contains("private.example.test"))
        assertFalse(err.toString().contains("synthetic-private-key"))
        assertNull(err.cause)
        assertFalse(AiConfig("https://private.example.test/v1", "synthetic-private-key", "private-model").toString().contains("private"))
    }

    @Test
    fun profilePromptValidatesBoundsBlankCustomAndRedactsDiagnostics() {
        listOf("", " \r\n\t", "\u00a0\u3000\u2003").forEach { blank ->
            assertThrows(IllegalArgumentException::class.java) { AiProfilePrompt(Style.CUSTOM, blank) }
            assertEquals(blank, AiProfilePrompt(Style.DETAILED, blank).customText)
        }
        val limit = "中".repeat(AiProfilePrompt.MAX_CUSTOM_PROMPT_CHARS)
        assertEquals(limit, AiProfilePrompt(Style.CUSTOM, limit).instructions)
        Style.entries.forEach { style ->
            assertThrows(IllegalArgumentException::class.java) { AiProfilePrompt(style, limit + "x") }
            assertThrows(IllegalArgumentException::class.java) { AiProfilePrompt(style, null) }
        }
        assertThrows(IllegalArgumentException::class.java) { AiProfilePrompt(null, "") }

        val sentinel = "CUSTOM_PRIVATE_SENTINEL"
        assertFalse(AiProfilePrompt(Style.CUSTOM, sentinel).toString().contains(sentinel))
        val err = assertThrows(IllegalArgumentException::class.java) {
            AiProfilePrompt(Style.CUSTOM, sentinel.repeat(8192))
        }
        assertFalse(err.toString().contains(sentinel))
        assertNull(err.cause)
    }

    @Test
    fun recordRoundTripsAllStylesMaxMultibyteAndUsesFreshNonces() {
        val key = newKey()
        val customText = "  第一行 😀\r\n\tSecond line\n\n"
        Style.entries.forEach { style ->
            val prompt = AiProfilePrompt(style, customText)
            val expected = cfg("private", prompt)
            val loaded = AiConfigRecord.decrypt(AiConfigRecord.encrypt(expected, key), key)
            assertEquals(prompt, loaded.profilePrompt)
            assertEquals(customText, loaded.profilePrompt.customText)
            assertEquals(prompt.instructions, loaded.profilePrompt.instructions)
        }
        val maxCfg = AiConfig(
            "https://example.test/" + "x".repeat(1990),
            "k".repeat(4096),
            "模".repeat(256),
            AiProfilePrompt(Style.CUSTOM, "中".repeat(AiProfilePrompt.MAX_CUSTOM_PROMPT_CHARS)),
        )
        val maxRecord = AiConfigRecord.encrypt(maxCfg, key)
        assertTrue(maxRecord.size in (16 * 1024 + 1)..AiConfigRecord.MAX_RECORD_BYTES)
        val loadedMax = AiConfigRecord.decrypt(maxRecord, key)
        assertEquals(maxCfg.endpoint, loadedMax.endpoint)
        assertEquals(maxCfg.apiKey, loadedMax.apiKey)
        assertEquals(maxCfg.model, loadedMax.model)
        assertEquals(maxCfg.profilePrompt, loadedMax.profilePrompt)

        val first = AiConfigRecord.encrypt(cfg("first"), key)
        val second = AiConfigRecord.encrypt(cfg("first"), key)
        assertFalse(first.contentEquals(second))
        assertFalse(first.copyOfRange(5, 17).contentEquals(second.copyOfRange(5, 17)))
        assertEquals("first-key", AiConfigRecord.decrypt(first, key).apiKey)
        assertEquals("first-key", AiConfigRecord.decrypt(second, key).apiKey)
    }

    @Test
    fun recordFailsClosedOnMalformedVersionsTamperingAndBadLengths() {
        val key = newKey()
        val c = cfg("private")
        val badPromptFields = listOf(
            emptyArray(),
            arrayOf("unknown", "Text"),
            arrayOf("custom", "\u3000\n"),
            arrayOf("detailed", "x".repeat(8193)),
            arrayOf("custom", "Text", "Unexpected"),
        )
        badPromptFields.forEach { extra ->
            val rec = recordWithFields(2, key, c.endpoint, c.apiKey, c.model, *extra)
            assertThrows(Exception::class.java) { AiConfigRecord.decrypt(rec, key) }
        }
        assertThrows(Exception::class.java) {
            AiConfigRecord.decrypt(recordWithFields(3, key, c.endpoint, c.apiKey, c.model), key)
        }
        assertThrows(Exception::class.java) {
            AiConfigRecord.decrypt(recordWithFields(1, key, c.endpoint, c.apiKey, c.model, "中".repeat(8192)), key)
        }
        val valid = AiConfigRecord.encrypt(c, key)
        for (offset in intArrayOf(0, 4, 5, 17, valid.size - 1)) {
            val tampered = valid.clone().apply { this[offset] = (this[offset].toInt() xor 1).toByte() }
            assertThrows(Exception::class.java) { AiConfigRecord.decrypt(tampered, key) }
        }
        assertThrows(Exception::class.java) { AiConfigRecord.decrypt(valid, newKey()) }
        listOf(
            null, valid.copyOf(10), valid.copyOf(valid.size - 1),
            valid.copyOf(valid.size + 1), ByteArray(AiConfigRecord.MAX_RECORD_BYTES + 1),
        ).forEach { bad ->
            assertThrows(Exception::class.java) { AiConfigRecord.decrypt(bad, key) }
        }
    }

    @Test
    fun storeSaveLoadUpgradeAndControllerFlow() {
        assertNull(store.load())
        assertEquals(0, keys.created)

        // Legacy v1 loads without creating a key and upgrades on next save
        keys.key = newKey()
        file.bytes = recordWithFields(1, keys.key!!, cfg("first").endpoint, "first-key", "first-model")
        val legacyBytes = file.bytes!!.clone()
        val legacyLoaded = store.load()!!
        assertEquals(AiProfilePrompt.DEFAULT, legacyLoaded.profilePrompt)
        assertArrayEquals(legacyBytes, file.bytes)
        assertEquals(0, keys.created)
        store.save(legacyLoaded)
        assertEquals(2.toByte(), file.bytes!![4])

        // Reopen & atomic replacement reuse the key
        store.save(cfg("second"))
        val second = AiConfigStore(file, keys).load()!!
        assertEquals("https://second.example.test/v1/chat/completions", second.endpoint)
        assertEquals("second-key", second.apiKey)
        assertEquals("second-model", second.model)
        assertEquals(0, keys.created)

        // Reopened custom prompt flows through loader + controller snapshot to model
        val customText = "CUSTOM_ROUTE_SENTINEL\n  用两句话说明样本支持的观点。\n"
        val customPrompt = AiProfilePrompt(Style.CUSTOM, customText)
        store.save(cfg("first", customPrompt))
        val sentPrompts = mutableListOf<String>()
        var reads = 0
        val loader = ProfileSummaryLoader { uid, kind, cb ->
            cb.onSuccess(ProfileSummaryLoader.Page(uid, kind, listOf(ProfileSummaryInput.Entry("Public topic", "Board", "2026-01-01", "Public reply"))))
            SummaryController.Cancelable.NONE
        }
        val controller = SummaryController(
            { reads++; AiConfigStore(file, keys).load() },
            { config, input, cb ->
                assertEquals(customPrompt, config.profilePrompt)
                sentPrompts.add(input)
                cb.onSuccess("Synthetic result")
                SummaryController.Cancelable.NONE
            },
            Executor(Runnable::run),
            Supplier { "profile:42" },
            object : SummaryController.Listener {
                override fun onState(state: SummaryController.State) {}
                override fun onConfigurationRequired() = throw AssertionError("Stored config present")
            },
        )
        controller.start("profile:42") { cfg, cb -> loader.load("42", "Viewed user", cfg.profilePrompt, cb) }
        assertEquals(2, reads)
        assertEquals(1, sentPrompts.size)
        assertTrue(sentPrompts[0].contains("输出要求：\n$customText\n"))
        assertTrue(sentPrompts[0].contains("[回复1] Public topic"))
        assertFalse(sentPrompts[0].contains(AiProfilePrompt.DEFAULT.instructions))
        assertEquals(SummaryController.Status.SUCCESS, controller.state.status)
    }

    @Test
    fun storeHandlesCorruptionKeyLossTransientErrorsAndPartialClears() {
        // Lost key discards record without generating replacement
        store.save(cfg("first"))
        keys.key = null
        val lostErr = assertThrows(AiConfigStore.StorageException::class.java) { store.load() }
        assertEquals("AI 配置已失效，请重新配置", lostErr.message)
        assertNull(lostErr.cause)
        assertEquals(1, keys.created)
        assertNull(file.bytes)
        assertNull(store.load())

        // Tampered ciphertext and wrong key discard both file and key
        store.save(cfg("first"))
        file.bytes!![file.bytes!!.lastIndex] = (file.bytes!!.last().toInt() xor 1).toByte()
        assertThrows(AiConfigStore.StorageException::class.java) { store.load() }
        assertNull(file.bytes)
        assertNull(keys.key)
        store.save(cfg("second"))
        keys.key = newKey()
        assertThrows(AiConfigStore.StorageException::class.java) { store.load() }
        assertNull(file.bytes)
        assertNull(keys.key)

        // Failed atomic write preserves previous configuration
        val origPrompt = AiProfilePrompt(Style.CUSTOM, "Original\nPrompt")
        store.save(cfg("first", origPrompt))
        val origBytes = file.bytes!!.clone()
        file.failWrites = true
        val saveErr = assertThrows(AiConfigStore.StorageException::class.java) {
            store.save(cfg("second", AiProfilePrompt(Style.DETAILED, "")))
        }
        assertArrayEquals(origBytes, file.bytes)
        assertFalse(saveErr.toString().contains("synthetic-private-value"))
        assertNull(saveErr.cause)
        file.failWrites = false
        assertEquals(origPrompt, store.load()!!.profilePrompt)

        // Transient keystore read failure preserves record
        keys.failReads = true
        val readErr = assertThrows(AiConfigStore.StorageException::class.java) { store.load() }
        assertArrayEquals(origBytes, file.bytes)
        assertFalse(readErr.toString().contains("synthetic-private-value"))
        keys.failReads = false
        assertEquals("first-key", store.load()!!.apiKey)

        // Partial clear: file delete fails -> key still destroyed; key delete fails -> file still removed
        file.failDeletes = true
        assertThrows(AiConfigStore.StorageException::class.java) { store.clear() }
        assertNull(keys.key)
        assertThrows(AiConfigStore.StorageException::class.java) { store.load() }
        file.failDeletes = false
        store.clear()
        assertNull(store.load())

        store.save(cfg("first"))
        keys.failDeletes = true
        assertThrows(AiConfigStore.StorageException::class.java) { store.clear() }
        assertNull(file.bytes)
        assertNull(store.load())
        keys.failDeletes = false
        store.clear()
        assertNull(keys.key)
    }

    private fun cfg(name: String, prompt: AiProfilePrompt = AiProfilePrompt.DEFAULT) =
        AiConfig("https://$name.example.test/v1", "$name-key", "$name-model", prompt)

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun recordWithFields(version: Int, key: SecretKey, vararg fields: String): ByteArray {
        val header = byteArrayOf('N'.code.toByte(), 'G'.code.toByte(), 'A'.code.toByte(), 'I'.code.toByte(), version.toByte())
        val plain = ByteArrayOutputStream().also { out ->
            DataOutputStream(out).use { d -> fields.forEach(d::writeUTF) }
        }.toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key)
            updateAAD(header)
        }
        return ByteArrayOutputStream().apply {
            write(header); write(cipher.iv); write(cipher.doFinal(plain))
        }.toByteArray()
    }

    private class MemoryFile : AiConfigStore.RecordFile {
        var bytes: ByteArray? = null
        var failWrites = false
        var failDeletes = false
        override fun read(): ByteArray? = bytes?.clone()
        override fun write(ciphertext: ByteArray) {
            if (failWrites) throw IOException("synthetic-private-value")
            bytes = ciphertext.clone()
        }
        override fun delete() {
            if (failDeletes) throw IOException("synthetic-private-value")
            bytes = null
        }
    }

    private class MemoryKeys : AiConfigStore.KeyProvider {
        var key: SecretKey? = null
        var created = 0
        var failReads = false
        var failDeletes = false
        override fun getExisting(): SecretKey? {
            if (failReads) throw GeneralSecurityException("synthetic-private-value")
            return key
        }
        override fun create(): SecretKey =
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it; created++ }
        override fun delete() {
            if (failDeletes) throw GeneralSecurityException("synthetic-private-value")
            key = null
        }
    }
}
