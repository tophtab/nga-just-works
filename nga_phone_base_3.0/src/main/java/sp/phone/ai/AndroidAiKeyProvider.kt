package sp.phone.ai

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

internal class AndroidAiKeyProvider @JvmOverloads constructor(
    private val alias: String = KEY_ALIAS,
) : AiConfigStore.KeyProvider {
    @Throws(GeneralSecurityException::class, IOException::class)
    override fun getExisting(): SecretKey? {
        val key = openKeyStore().getKey(alias, null) ?: return null
        if (key !is SecretKey) {
            throw GeneralSecurityException("Invalid AI configuration key")
        }
        return key
    }

    @Throws(GeneralSecurityException::class)
    override fun create(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    @Throws(GeneralSecurityException::class, IOException::class)
    override fun delete() {
        openKeyStore().deleteEntry(alias)
    }

    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "sp.phone.ai.config.v1"

        @Throws(GeneralSecurityException::class, IOException::class)
        private fun openKeyStore(): KeyStore {
            val keyStore = KeyStore.getInstance(PROVIDER)
            keyStore.load(null)
            return keyStore
        }
    }
}
