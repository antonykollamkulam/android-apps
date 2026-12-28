package app.phoneagent.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.phoneagent.agent.Provider
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys stay in the Android Keystore. The preference file holds only ciphertext.
 * Nothing here is written to the log.
 */
class KeyVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun read(provider: Provider): String? {
        return try {
            val stored = prefs.getString(provider.id, null) ?: return null
            val blob = Base64.decode(stored, Base64.NO_WRAP)
            if (blob.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, blob.copyOfRange(0, IV_BYTES)),
            )
            val clear = cipher.doFinal(blob.copyOfRange(IV_BYTES, blob.size))
            String(clear, Charsets.UTF_8).ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    /** Null when the key was saved. A short message when the phone could not store it. */
    fun save(provider: Provider, value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(provider.id).apply()
            return null
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val blob = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, blob, 0, iv.size)
            System.arraycopy(ct, 0, blob, iv.size, ct.size)
            prefs.edit().putString(provider.id, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
            null
        } catch (_: Exception) {
            "Could not save the key on this phone."
        }
    }

    fun has(provider: Provider): Boolean = !prefs.getString(provider.id, null).isNullOrBlank()

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS = "phone_agent_keys"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "phone_agent_key_vault"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
    }
}
