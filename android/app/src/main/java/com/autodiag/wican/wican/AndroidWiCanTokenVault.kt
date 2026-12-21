package com.autodiag.wican.wican

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores a WiCAN per-app token encrypted with an Android Keystore AES-GCM key. */
class AndroidWiCanTokenVault(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "wican_token_vault_v1",
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun save(token: String) {
        require(token.matches(Regex("wct_[0-9a-fA-F]{32}"))) {
            "Only WiCAN per-app tokens are accepted"
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val saved = preferences.edit()
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .commit()
        check(saved) { "TOKEN_STORAGE_FAILED" }
    }

    @Synchronized
    fun load(): String? {
        val ivText = preferences.getString(KEY_IV, null) ?: return null
        val ciphertextText = preferences.getString(KEY_CIPHERTEXT, null)
            ?: throw IllegalStateException("TOKEN_VAULT_INCOMPLETE")
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
            )
            val token = cipher.doFinal(Base64.decode(ciphertextText, Base64.NO_WRAP))
                .toString(Charsets.UTF_8)
            check(token.matches(Regex("wct_[0-9a-fA-F]{32}"))) { "TOKEN_VAULT_INVALID_CONTENT" }
            token
        } catch (error: Exception) {
            throw IllegalStateException("TOKEN_DECRYPTION_FAILED", error)
        }
    }

    @Synchronized
    fun clear() {
        check(preferences.edit().remove(KEY_IV).remove(KEY_CIPHERTEXT).commit()) {
            "TOKEN_CLEAR_FAILED"
        }
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "autodiag.wican.token.aesgcm.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_IV = "iv"
        const val KEY_CIPHERTEXT = "ciphertext"
    }
}
