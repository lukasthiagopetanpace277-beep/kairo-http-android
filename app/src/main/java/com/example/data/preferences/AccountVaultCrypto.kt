package com.example.data.preferences

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import androidx.core.content.edit
import com.example.data.local.LocalAccountEntity
import java.security.KeyStore
import java.security.MessageDigest
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware-backed cryptographic vault for local Kairo accounts.
 *
 * - Master key: Android Keystore AES-256-GCM (attempts StrongBox on API 28+, falls back to TEE/Keystore).
 * - Field sealing: AES-256-GCM with 128-bit authentication tag, fresh random IV per operation,
 *   and strict Associated Authenticated Data (AAD) binding each ciphertext to its field and account.
 * - Email blind index & account integrity MAC: HMAC-SHA256 using a 256-bit random key wrapped
 *   by the Keystore master key, enabling O(1) lookup without storing plaintext emails in SQLite.
 */
class AccountVaultCrypto(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedHmacKey: ByteArray? = null

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return generateMasterKey(useStrongBox = true)
            } catch (_: StrongBoxUnavailableException) {
                // Device does not include a StrongBox chip; fall back to TEE/Keystore.
            } catch (_: ProviderException) {
                // Some OEM ROMs throw ProviderException when StrongBox is unavailable.
            }
        }
        return generateMasterKey(useStrongBox = false)
    }

    private fun generateMasterKey(useStrongBox: Boolean): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val builder = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun getOrCreateHmacKey(): ByteArray {
        cachedHmacKey?.let { return it }
        synchronized(this) {
            cachedHmacKey?.let { return it }
            val existingSealed = prefs.getString(KEY_WRAPPED_HMAC, null)
            if (!existingSealed.isNullOrBlank()) {
                val opened = openFieldBytes(existingSealed, AAD_HMAC_KEY)
                if (opened != null && opened.size == HMAC_KEY_BYTES) {
                    cachedHmacKey = opened
                    return opened
                }
            }
            val freshKey = ByteArray(HMAC_KEY_BYTES)
            SecureRandom().nextBytes(freshKey)
            val sealed = sealFieldBytes(freshKey, AAD_HMAC_KEY)
            prefs.edit { putString(KEY_WRAPPED_HMAC, sealed) }
            cachedHmacKey = freshKey
            return freshKey
        }
    }

    fun isSealed(value: String): Boolean {
        if (!value.startsWith(ENVELOPE_PREFIX)) return false
        val parts = value.split(':')
        return parts.size == 3 && parts[1].isNotBlank() && parts[2].isNotBlank()
    }

    fun sealField(plaintext: String, aadContext: String): String {
        val bytes = plaintext.toByteArray(Charsets.UTF_8)
        return try {
            sealFieldBytes(bytes, aadContext)
        } finally {
            bytes.fill(0)
        }
    }

    fun openField(sealed: String, aadContext: String): String? {
        val bytes = openFieldBytes(sealed, aadContext) ?: return null
        return try {
            String(bytes, Charsets.UTF_8)
        } finally {
            bytes.fill(0)
        }
    }

    private fun sealFieldBytes(plaintext: ByteArray, aadContext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        cipher.updateAAD(aadContext.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ENVELOPE_PREFIX$ivB64:$ctB64"
    }

    private fun openFieldBytes(sealed: String, aadContext: String): ByteArray? {
        if (!isSealed(sealed)) return null
        return runCatching {
            val parts = sealed.split(':')
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ct = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadContext.toByteArray(Charsets.UTF_8))
            cipher.doFinal(ct)
        }.getOrNull()
    }

    fun computeEmailHash(rawEmail: String): String {
        val normalized = rawEmail.trim().lowercase(Locale.ROOT)
        return computeHmac("kairo:email:v2:$normalized")
    }

    fun sealName(name: String, emailHash: String): String =
        sealField(name.trim(), aadForField("name", emailHash))

    fun openName(sealedName: String, emailHash: String): String? =
        openField(sealedName, aadForField("name", emailHash))

    fun sealEmail(email: String, emailHash: String): String =
        sealField(email.trim().lowercase(Locale.ROOT), aadForField("email", emailHash))

    fun openEmail(sealedEmail: String, emailHash: String): String? =
        openField(sealedEmail, aadForField("email", emailHash))

    fun wrapPasswordHash(rawHashBase64: String, emailHash: String): String =
        sealField(rawHashBase64, aadForField("pwd", emailHash))

    fun unwrapPasswordHash(storedHash: String, emailHash: String): String? {
        return if (isSealed(storedHash)) {
            openField(storedHash, aadForField("pwd", emailHash))
        } else {
            storedHash.takeIf { it.isNotBlank() }
        }
    }

    fun generateBridgeToken(): String {
        val bytes = ByteArray(BRIDGE_TOKEN_BYTES)
        SecureRandom().nextBytes(bytes)
        return try {
            BRIDGE_TOKEN_PREFIX + Base64.encodeToString(
                bytes,
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
        } finally {
            bytes.fill(0)
        }
    }

    fun sealBridgeToken(token: String, emailHash: String): String =
        sealField(token.trim(), aadForField("bridge_token", emailHash))

    fun openBridgeToken(sealedToken: String, emailHash: String): String? =
        openField(sealedToken, aadForField("bridge_token", emailHash))

    fun sealSessionField(field: String, value: String): String =
        sealField(value, "kairo:session:v2:$field")

    fun openSessionField(field: String, sealed: String): String? =
        openField(sealed, "kairo:session:v2:$field")

    fun computeAccountIntegrityMac(account: LocalAccountEntity): String {
        val canonical = buildString {
            append("v").append(account.cryptoVersion).append('|')
            append(account.id).append('|')
            append(account.emailHash).append('|')
            append(account.encryptedName).append('|')
            append(account.encryptedEmail).append('|')
            append(account.encryptedBridgeToken).append('|')
            append(account.passwordHash).append('|')
            append(account.passwordSalt).append('|')
            append(account.kdfIterations).append('|')
            append(account.cryptoVersion).append('|')
            append(account.createdAt).append('|')
            append(account.protectedAt)
        }
        return computeHmac(canonical)
    }

    fun verifyAccountIntegrityMac(account: LocalAccountEntity): Boolean {
        if (account.integrityMac.isBlank()) return false
        return runCatching {
            val expected = Base64.decode(account.integrityMac, Base64.NO_WRAP)
            val actual = Base64.decode(computeAccountIntegrityMac(account), Base64.NO_WRAP)
            MessageDigest.isEqual(actual, expected)
        }.getOrDefault(false)
    }

    private fun computeHmac(input: String): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(getOrCreateHmacKey(), HMAC_ALGORITHM))
        val digest = mac.doFinal(input.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    private fun aadForField(field: String, emailHash: String): String =
        "kairo:acct:v2:$field:$emailHash"

    fun getProtectionMetadata(): VaultSecurityMetadata {
        return runCatching {
            val key = getOrCreateMasterKey()
            val factory = SecretKeyFactory.getInstance(key.algorithm, KEYSTORE_PROVIDER)
            val keyInfo = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (keyInfo.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX ->
                        VaultSecurityMetadata(
                            hardwareBacked = true,
                            levelLabel = "StrongBox (chip dedicado)"
                        )
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT,
                    KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE ->
                        VaultSecurityMetadata(
                            hardwareBacked = true,
                            levelLabel = "TEE (hardware seguro)"
                        )
                    else ->
                        VaultSecurityMetadata(
                            hardwareBacked = false,
                            levelLabel = "Android Keystore"
                        )
                }
            } else {
                @Suppress("DEPRECATION")
                val hw = keyInfo.isInsideSecureHardware
                VaultSecurityMetadata(
                    hardwareBacked = hw,
                    levelLabel = if (hw) "TEE (hardware seguro)" else "Android Keystore"
                )
            }
        }.getOrDefault(
            VaultSecurityMetadata(
                hardwareBacked = false,
                levelLabel = "Android Keystore"
            )
        )
    }

    data class VaultSecurityMetadata(
        val hardwareBacked: Boolean,
        val levelLabel: String
    )

    companion object {
        const val CURRENT_CRYPTO_VERSION = 3
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "kairo_account_vault_master_v2"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val HMAC_ALGORITHM = "HmacSHA256"
        private const val HMAC_KEY_BYTES = 32
        private const val BRIDGE_TOKEN_BYTES = 32
        private const val BRIDGE_TOKEN_PREFIX = "kr_"
        private const val ENVELOPE_PREFIX = "gcm1:"
        private const val PREFS_NAME = "kairo_account_vault_prefs"
        private const val KEY_WRAPPED_HMAC = "wrapped_hmac_key_v2"
        private const val AAD_HMAC_KEY = "kairo:vault:hmac-key:v2"
    }
}
