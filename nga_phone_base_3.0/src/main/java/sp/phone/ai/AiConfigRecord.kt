package sp.phone.ai

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Versioned, authenticated record codec; also exercised with real AES-GCM on the JVM. */
internal object AiConfigRecord {
    // Modified UTF may use three bytes per UTF-16 unit, including the 8 Ki custom prompt.
    const val MAX_RECORD_BYTES: Int = 48 * 1024
    private const val MAX_LEGACY_RECORD_BYTES = 16 * 1024
    private val HEADER = byteArrayOf('N'.code.toByte(), 'G'.code.toByte(), 'A'.code.toByte(), 'I'.code.toByte(), 2)
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

    @JvmStatic
    @Throws(GeneralSecurityException::class, IOException::class)
    fun encrypt(config: AiConfig, key: SecretKey): ByteArray {
        val plaintext = serialize(config)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            // Let the provider create the nonce: Android Keystore enforces randomized encryption.
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(HEADER)
            val nonce = cipher.iv
            if (nonce == null || nonce.size != NONCE_BYTES) {
                throw GeneralSecurityException("Invalid configuration nonce")
            }
            val ciphertext = cipher.doFinal(plaintext)
            val record = ByteArray(HEADER.size + NONCE_BYTES + ciphertext.size)
            System.arraycopy(HEADER, 0, record, 0, HEADER.size)
            System.arraycopy(nonce, 0, record, HEADER.size, NONCE_BYTES)
            System.arraycopy(ciphertext, 0, record, HEADER.size + NONCE_BYTES, ciphertext.size)
            if (record.size > MAX_RECORD_BYTES) {
                throw IOException("Configuration record exceeds limit")
            }
            return record
        } finally {
            plaintext.fill(0)
        }
    }

    @JvmStatic
    @Throws(GeneralSecurityException::class, IOException::class)
    fun decrypt(record: ByteArray?, key: SecretKey): AiConfig {
        if (record == null || record.size < HEADER.size + NONCE_BYTES + TAG_BITS / 8
            || record.size > MAX_RECORD_BYTES
        ) {
            throw IOException("Invalid configuration record")
        }
        for (i in 0 until HEADER.size - 1) {
            if (record[i] != HEADER[i]) {
                throw IOException("Unsupported configuration record")
            }
        }
        val version = record[HEADER.size - 1].toInt()
        if (version != 1 && version != 2) {
            throw IOException("Unsupported configuration record")
        }
        if (version == 1 && record.size > MAX_LEGACY_RECORD_BYTES) {
            throw IOException("Invalid configuration record")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(TAG_BITS, record, HEADER.size, NONCE_BYTES),
        )
        cipher.updateAAD(record, 0, HEADER.size)
        val plaintext = cipher.doFinal(
            record,
            HEADER.size + NONCE_BYTES,
            record.size - HEADER.size - NONCE_BYTES,
        )
        try {
            DataInputStream(ByteArrayInputStream(plaintext)).use { input ->
                val endpoint = input.readUTF()
                val apiKey = input.readUTF()
                val model = input.readUTF()
                val prompt = if (version == 1) {
                    AiProfilePrompt.DEFAULT
                } else {
                    AiProfilePrompt(AiProfilePrompt.Style.fromId(input.readUTF()), input.readUTF())
                }
                val config = AiConfig(endpoint, apiKey, model, prompt)
                if (input.available() != 0) {
                    throw IOException("Unexpected configuration data")
                }
                return config
            }
        } finally {
            plaintext.fill(0)
        }
    }

    @Throws(IOException::class)
    private fun serialize(config: AiConfig): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeUTF(config.endpoint)
            output.writeUTF(config.apiKey)
            output.writeUTF(config.model)
            output.writeUTF(config.profilePrompt.style.id)
            output.writeUTF(config.profilePrompt.customText)
        }
        return bytes.toByteArray()
    }
}
