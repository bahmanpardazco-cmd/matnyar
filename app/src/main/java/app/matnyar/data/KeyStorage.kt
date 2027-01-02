package app.matnyar.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64

import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the online service key encrypted with a key that never leaves Android Keystore. */
class KeyStorage(context: Context) {
    private val prefs = context.getSharedPreferences("key", Context.MODE_PRIVATE)

    fun clear() = prefs.edit().clear().apply()

    /** False when this phone's Keystore refuses; the key is then not kept at all, rather than openly. */
    fun save(value: String): Boolean = try {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        prefs.edit()
            .putString("iv", encode(cipher.iv))
            .putString("data", encode(cipher.doFinal(value.toByteArray())))
            .apply()
        true
    } catch (e: Exception) { // some phones throw more than the documented GeneralSecurityException
        false
    }

    fun load(): String? {
        val iv = prefs.getString("iv", null) ?: return null
        val data = prefs.getString("data", null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, decode(iv)))
            String(cipher.doFinal(decode(data)))
        } catch (e: Exception) {
            null // Keystore was reset: ask for the key again
        }
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun decode(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private companion object {
        const val ALIAS = "groq"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
