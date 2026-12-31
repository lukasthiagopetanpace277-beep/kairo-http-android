package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "kairo_prefs")

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultUserAgent: String = "Kairo/1.0 (Android)",
    val defaultTimeoutSeconds: Int = 20,
    val defaultFollowRedirects: Boolean = true,
    val companionInstanceUrl: String = "",
    val bridgePort: Int = 8787
)

class AppPreferences(
    private val context: Context,
    private val vaultCrypto: AccountVaultCrypto
) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_UA = stringPreferencesKey("default_user_agent")
        val DEFAULT_TIMEOUT = intPreferencesKey("default_timeout_seconds")
        val FOLLOW_REDIRECTS = booleanPreferencesKey("default_follow_redirects")
        val COMPANION_URL = stringPreferencesKey("companion_instance_url")
        val BRIDGE_PORT = intPreferencesKey("local_bridge_port")
        // Legacy plaintext keys (auto-migrated and wiped)
        val LEGACY_SESSION_NAME = stringPreferencesKey("session_user_name")
        val LEGACY_SESSION_EMAIL = stringPreferencesKey("session_user_email")
        // Encrypted session keys (AES-256-GCM via Android Keystore)
        val SESSION_NAME_ENC = stringPreferencesKey("session_user_name_enc_v2")
        val SESSION_EMAIL_ENC = stringPreferencesKey("session_user_email_enc_v2")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.DARK)
        AppSettings(
            themeMode = theme,
            defaultUserAgent = prefs[Keys.DEFAULT_UA] ?: "Kairo/1.0 (Android)",
            defaultTimeoutSeconds = (prefs[Keys.DEFAULT_TIMEOUT] ?: 20).coerceIn(5, 120),
            defaultFollowRedirects = prefs[Keys.FOLLOW_REDIRECTS] ?: true,
            companionInstanceUrl = prefs[Keys.COMPANION_URL] ?: "",
            bridgePort = (prefs[Keys.BRIDGE_PORT] ?: 8787).coerceIn(1024, 65535)
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultUserAgent(userAgent: String) {
        context.dataStore.edit { it[Keys.DEFAULT_UA] = userAgent.trim() }
    }

    suspend fun setDefaultTimeoutSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_TIMEOUT] = seconds.coerceIn(5, 120) }
    }

    suspend fun setDefaultFollowRedirects(follow: Boolean) {
        context.dataStore.edit { it[Keys.FOLLOW_REDIRECTS] = follow }
    }

    suspend fun setCompanionInstanceUrl(url: String) {
        context.dataStore.edit { it[Keys.COMPANION_URL] = url.trim() }
    }

    suspend fun setBridgePort(port: Int) {
        context.dataStore.edit { it[Keys.BRIDGE_PORT] = port.coerceIn(1024, 65535) }
    }

    val userSession: Flow<UserSession?> = context.dataStore.data.map { prefs ->
        val sealedEmail = prefs[Keys.SESSION_EMAIL_ENC]
        val sealedName = prefs[Keys.SESSION_NAME_ENC]
        if (!sealedEmail.isNullOrBlank()) {
            val email = vaultCrypto.openSessionField("email", sealedEmail)
            val name = sealedName?.let { vaultCrypto.openSessionField("name", it) }.orEmpty()
            if (email.isNullOrBlank()) null else UserSession(name = name, email = email)
        } else {
            val legacyEmail = prefs[Keys.LEGACY_SESSION_EMAIL]
            val legacyName = prefs[Keys.LEGACY_SESSION_NAME]
            if (legacyEmail.isNullOrBlank()) null
            else UserSession(name = legacyName.orEmpty(), email = legacyEmail)
        }
    }

    suspend fun migrateLegacySessionIfNeeded(): Boolean {
        var migrated = false
        context.dataStore.edit { prefs ->
            val legacyEmail = prefs[Keys.LEGACY_SESSION_EMAIL]
            val legacyName = prefs[Keys.LEGACY_SESSION_NAME]
            val hasSealedEmail = !prefs[Keys.SESSION_EMAIL_ENC].isNullOrBlank()
            if (!legacyEmail.isNullOrBlank() && !hasSealedEmail) {
                prefs[Keys.SESSION_EMAIL_ENC] =
                    vaultCrypto.sealSessionField("email", legacyEmail.trim().lowercase())
                prefs[Keys.SESSION_NAME_ENC] =
                    vaultCrypto.sealSessionField("name", legacyName.orEmpty().trim())
                migrated = true
            }
            if (prefs.contains(Keys.LEGACY_SESSION_EMAIL) || prefs.contains(Keys.LEGACY_SESSION_NAME)) {
                prefs.remove(Keys.LEGACY_SESSION_EMAIL)
                prefs.remove(Keys.LEGACY_SESSION_NAME)
            }
        }
        return migrated
    }

    suspend fun setUserSession(name: String, email: String) {
        val sealedName = vaultCrypto.sealSessionField("name", name.trim())
        val sealedEmail = vaultCrypto.sealSessionField("email", email.trim().lowercase())
        context.dataStore.edit {
            it[Keys.SESSION_NAME_ENC] = sealedName
            it[Keys.SESSION_EMAIL_ENC] = sealedEmail
            it.remove(Keys.LEGACY_SESSION_NAME)
            it.remove(Keys.LEGACY_SESSION_EMAIL)
        }
    }

    suspend fun clearUserSession() {
        context.dataStore.edit {
            it.remove(Keys.SESSION_NAME_ENC)
            it.remove(Keys.SESSION_EMAIL_ENC)
            it.remove(Keys.LEGACY_SESSION_NAME)
            it.remove(Keys.LEGACY_SESSION_EMAIL)
        }
    }
}

data class UserSession(
    val name: String,
    val email: String
)
