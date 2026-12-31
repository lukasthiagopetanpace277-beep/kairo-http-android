package com.example.data.cloud

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

sealed class FirebaseConfigStatus {
    data class Ready(
        val appName: String,
        val projectId: String,
        val databaseId: String?,
        val hasGoogleSignInClientId: Boolean
    ) : FirebaseConfigStatus()

    data class Unavailable(val reason: String) : FirebaseConfigStatus()
}

/**
 * Centralized, crash-safe initializer and service locator for Firebase.
 *
 * Guarantees:
 * - No premature Firebase.auth / FirebaseFirestore calls before FirebaseApp exists.
 * - No duplicate FirebaseApp initialization across Activities or ViewModels.
 * - Never trusts the mere presence of google-services.json; validates real fields
 *   (applicationId, apiKey, projectId) and rejects placeholder values.
 * - Resolves R.string.default_web_client_id safely at runtime so builds still compile
 *   and launch cleanly even when app/google-services.json is absent.
 */
object FirebaseRuntime {

    private const val TAG = "FirebaseRuntime"
    private const val REMIX_PLACEHOLDER_PROJECT = "remixed-project-id"

    @Volatile
    private var cachedStatus: FirebaseConfigStatus? = null

    @Volatile
    private var cachedApp: FirebaseApp? = null

    fun initialize(context: Context): FirebaseConfigStatus {
        val appContext = context.applicationContext
        cachedStatus?.let { existing ->
            if (existing is FirebaseConfigStatus.Ready && cachedApp != null) {
                return existing
            }
            if (existing is FirebaseConfigStatus.Unavailable) {
                return existing
            }
        }

        synchronized(this) {
            cachedStatus?.let { existing ->
                if (existing is FirebaseConfigStatus.Ready && cachedApp != null) {
                    return existing
                }
                if (existing is FirebaseConfigStatus.Unavailable) {
                    return existing
                }
            }

            val status = try {
                val existingApp = FirebaseApp.getApps(appContext).firstOrNull()
                val app = if (existingApp != null) {
                    if (isOptionsValid(existingApp.options)) {
                        existingApp
                    } else {
                        Log.w(TAG, "FirebaseApp existente possui opções inválidas ou placeholder.")
                        null
                    }
                } else {
                    val options = runCatching { FirebaseOptions.fromResource(appContext) }.getOrNull()
                    if (options != null && isOptionsValid(options)) {
                        FirebaseApp.initializeApp(appContext, options)
                    } else {
                        Log.w(TAG, "Configuração do Firebase ausente ou inválida (app/google-services.json).")
                        null
                    }
                }

                if (app != null) {
                    cachedApp = app
                    val databaseId = resolveFirestoreDatabaseId(appContext)
                    val hasWebClientId = resolveGoogleWebClientId(appContext) != null
                    val projectId = app.options.projectId.orEmpty()
                    FirebaseConfigStatus.Ready(
                        appName = app.name,
                        projectId = projectId,
                        databaseId = databaseId,
                        hasGoogleSignInClientId = hasWebClientId
                    )
                } else {
                    cachedApp = null
                    FirebaseConfigStatus.Unavailable(
                        reason = "Arquivo app/google-services.json ausente ou configuração do Firebase incompleta."
                    )
                }
            } catch (e: Exception) {
                cachedApp = null
                Log.w(TAG, "Falha controlada ao inicializar Firebase: ${e.javaClass.simpleName}: ${e.message}")
                FirebaseConfigStatus.Unavailable(
                    reason = "Não foi possível inicializar o Firebase neste ambiente (${e.javaClass.simpleName})."
                )
            }

            cachedStatus = status
            return status
        }
    }

    fun getStatus(context: Context? = null): FirebaseConfigStatus {
        cachedStatus?.let { return it }
        return if (context != null) {
            initialize(context)
        } else {
            FirebaseConfigStatus.Unavailable("Firebase ainda não inicializado.")
        }
    }

    fun isReady(context: Context? = null): Boolean = getStatus(context) is FirebaseConfigStatus.Ready

    fun getAppOrNull(context: Context? = null): FirebaseApp? {
        if (context != null) initialize(context)
        return cachedApp
    }

    fun getAuthOrNull(context: Context? = null): FirebaseAuth? {
        val app = getAppOrNull(context) ?: return null
        return try {
            FirebaseAuth.getInstance(app)
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseAuth indisponível: ${e.message}")
            null
        }
    }

    fun getCurrentUserOrNull(context: Context? = null): FirebaseUser? {
        return try {
            getAuthOrNull(context)?.currentUser
        } catch (e: Exception) {
            Log.w(TAG, "Falha ao ler usuário atual do FirebaseAuth: ${e.message}")
            null
        }
    }

    fun getFirestoreOrNull(context: Context): FirebaseFirestore? {
        val appContext = context.applicationContext
        val app = getAppOrNull(appContext) ?: return null
        val databaseId = resolveFirestoreDatabaseId(appContext)
        if (databaseId.isNullOrBlank()) {
            Log.w(TAG, "Recurso firestore_database_id ausente ou vazio; Cloud Firestore desativado.")
            return null
        }
        return try {
            FirebaseFirestore.getInstance(app, databaseId)
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseFirestore indisponível: ${e.message}")
            null
        }
    }

    /**
     * Resolves the Google OAuth Web Client ID generated by the Google Services plugin
     * without hardcoding a client ID or breaking compilation when google-services.json is absent.
     */
    fun resolveGoogleWebClientId(context: Context): String? {
        return try {
            val resId = context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                context.packageName
            )
            if (resId == 0) return null
            val raw = context.getString(resId).trim()
            if (raw.isBlank() || raw.contains("YOUR_", ignoreCase = true) || raw.contains("placeholder", ignoreCase = true)) {
                null
            } else {
                raw
            }
        } catch (e: Exception) {
            Log.w(TAG, "default_web_client_id indisponível: ${e.message}")
            null
        }
    }

    fun resolveFirestoreDatabaseId(context: Context): String? {
        return try {
            val raw = context.getString(R.string.firestore_database_id).trim()
            raw.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "firestore_database_id indisponível: ${e.message}")
            null
        }
    }

    private fun isOptionsValid(options: FirebaseOptions): Boolean {
        val appId = options.applicationId.trim()
        val apiKey = options.apiKey.trim()
        val projectId = options.projectId?.trim().orEmpty()
        if (appId.isBlank() || apiKey.isBlank() || projectId.isBlank()) return false
        if (projectId.equals(REMIX_PLACEHOLDER_PROJECT, ignoreCase = true)) return false
        if (apiKey.contains("YOUR_", ignoreCase = true) || apiKey.contains("placeholder", ignoreCase = true)) {
            return false
        }
        return true
    }

    @VisibleForTesting
    fun resetForTests() {
        synchronized(this) {
            cachedStatus = null
            cachedApp = null
        }
    }
}
