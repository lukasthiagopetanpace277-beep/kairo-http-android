package com.example.data.preferences

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hashes and verifies local account passwords using PBKDF2-HMAC-SHA256 with a random per-user salt.
 */
object PasswordHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    const val LEGACY_ITERATIONS = 120_000
    const val CURRENT_ITERATIONS = 310_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    data class HashedPassword(
        val hashBase64: String,
        val saltBase64: String,
        val iterations: Int
    )

    fun hash(password: String, iterations: Int = CURRENT_ITERATIONS): HashedPassword {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val chars = password.toCharArray()
        return try {
            val derived = derive(chars, salt, iterations)
            try {
                HashedPassword(
                    hashBase64 = Base64.encodeToString(derived, Base64.NO_WRAP),
                    saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                    iterations = iterations
                )
            } finally {
                derived.fill(0)
            }
        } finally {
            chars.fill('\u0000')
        }
    }

    fun verify(
        password: String,
        expectedHashBase64: String,
        saltBase64: String,
        iterations: Int = LEGACY_ITERATIONS
    ): Boolean {
        val chars = password.toCharArray()
        return try {
            runCatching {
                val safeIterations = iterations.coerceIn(LEGACY_ITERATIONS, 1_000_000)
                val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
                val expected = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
                val actual = derive(chars, salt, safeIterations)
                try {
                    MessageDigest.isEqual(actual, expected)
                } finally {
                    actual.fill(0)
                    expected.fill(0)
                }
            }.getOrDefault(false)
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
