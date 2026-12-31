package com.example.data.preferences

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the optional remote Caido companion instance token using an Android Keystore AES-GCM key.
 */
class TokenVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun saveToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            clearToken()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        prefs.edit {
            putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            putString(KEY_CT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }
    }

    fun loadToken(): String? {
        val ivStr = prefs.getString(KEY_IV, null) ?: return null
        val ctStr = prefs.getString(KEY_CT, null) ?: return null
        return runCatching {
            val iv = Base64.decode(ivStr, Base64.NO_WRAP)
            val ct = Base64.decode(ctStr, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    fun hasToken(): Boolean = prefs.contains(KEY_CT)

    fun clearToken() {
        prefs.edit {
            remove(KEY_IV)
            remove(KEY_CT)
        }
    }

    fun clearLegacyGlobalBridgeToken() {
        if (prefs.contains(KEY_BRIDGE_IV) || prefs.contains(KEY_BRIDGE_CT)) {
            prefs.edit {
                remove(KEY_BRIDGE_IV)
                remove(KEY_BRIDGE_CT)
            }
        }
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "kairo_companion_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val PREFS_NAME = "kairo_secure_vault"
        const val KEY_IV = "token_iv"
        const val KEY_CT = "token_ct"
        const val KEY_BRIDGE_IV = "bridge_token_iv"
        const val KEY_BRIDGE_CT = "bridge_token_ct"
    }
}
