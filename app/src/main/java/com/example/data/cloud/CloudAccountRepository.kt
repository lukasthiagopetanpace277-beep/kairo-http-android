package com.example.data.cloud

import android.content.Context
import androidx.core.content.edit
import com.example.data.preferences.AccountVaultCrypto
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Cloud-backed account repository using the provisioned named Firestore database.
 *
 * Security & Resilience invariants:
 * - Obtains FirebaseAuth and FirebaseFirestore exclusively via FirebaseRuntime (never parameterless).
 * - Construction NEVER crashes when app/google-services.json is absent; cloud calls degrade cleanly.
 * - Every user's profile and audit logs are strictly scoped to users/{uid}.
 * - Bridge tokens are ALWAYS sealed with Android Keystore AES-256-GCM before persisting
 *   locally or syncing as an encrypted envelope (never stored in plaintext in Firestore).
 */
class CloudAccountRepository(
    context: Context,
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth?,
    private val accountVault: AccountVaultCrypto
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(CLOUD_BRIDGE_PREFS, Context.MODE_PRIVATE)

    val isCloudAvailable: Boolean
        get() = db != null && auth != null

    constructor(context: Context, accountVault: AccountVaultCrypto) : this(
        context = context.applicationContext,
        db = FirebaseRuntime.getFirestoreOrNull(context.applicationContext),
        auth = FirebaseRuntime.getAuthOrNull(context.applicationContext),
        accountVault = accountVault
    )

    private fun requireCloudDb(): FirebaseFirestore {
        return db ?: throw IllegalStateException(
            "Serviço Cloud Firestore indisponível: configuração Firebase ausente."
        )
    }

    private fun requireUserId(): String {
        val currentAuth = auth ?: throw IllegalStateException(
            "Firebase Authentication indisponível: configuração Firebase ausente."
        )
        return currentAuth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Usuário precisa estar autenticado.")
    }

    fun observeProfile(uid: String): Flow<CloudUserProfile?> {
        val firestore = db ?: return flowOf(null)
        if (uid.isBlank() || uid == LOCAL_SCOPE_UID) return flowOf(null)
        return flow {
            val docPath = "users/$uid"
            emitAll(
                firestore.collection("users").document(uid)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObject(
                            CloudUserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val toLog = firestoreError ?: (error as? Exception)
                        if (toLog != null && auth?.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.GET, docPath)
                        }
                        throw error
                    }
            )
        }
    }

    fun observeAuditLogs(uid: String): Flow<List<CloudAuditLog>> {
        val firestore = db ?: return flowOf(emptyList())
        if (uid.isBlank() || uid == LOCAL_SCOPE_UID) return flowOf(emptyList())
        return flow {
            val path = "users/$uid/audit_logs"
            emitAll(
                firestore.collection("users").document(uid).collection("audit_logs")
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(20)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(
                            CloudAuditLog::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val toLog = firestoreError ?: (error as? Exception)
                        if (toLog != null && auth?.currentUser?.uid == uid) {
                            handleFirestoreError(toLog, OperationType.LIST, path)
                        }
                        throw error
                    }
            )
        }
    }

    /**
     * Ensures the authenticated Firebase user has a cloud profile document in Firestore
     * and a unique AES-256-GCM sealed bridge token bound strictly to their UID.
     */
    suspend fun ensureCloudProfileAndRecordSignIn(): Result<String> = withContext(Dispatchers.IO) {
        var docPath = "users/unauthenticated"
        try {
            val firestore = requireCloudDb()
            val user = auth?.currentUser
                ?: return@withContext Result.failure(IllegalStateException("Sessão Firebase ausente."))
            val uid = user.uid
            val isGoogle = user.providerData.any { it.providerId == "google.com" }
            val providerLabel = if (isGoogle) "Google" else "e-mail e senha"
            val email = user.email?.trim().orEmpty().ifBlank { "$uid@firebase.local" }.take(254)
            val pendingName = consumePendingSignupDisplayName()
            val displayName = pendingName?.takeIf { it.isNotBlank() }
                ?: user.displayName?.trim().orEmpty()
                    .ifBlank { email.substringBefore("@").ifBlank { "Usuário Kairo" } }
                    .take(100)
            val photoUrl = user.photoUrl?.toString()?.takeIf { it.isNotBlank() && it.length <= 1000 }

            val docRef = firestore.collection("users").document(uid)
            docPath = docRef.path

            val localTokenPair = getOrCreateSealedBridgeToken(uid)
            val snap = docRef.get().await()

            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "role" to "user",
                    "bridgeTokenEnc" to localTokenPair.second,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl != null) payload["photoUrl"] = photoUrl
                docRef.set(payload).await()
                appendAuditLog(firestore, uid, AuditAction.ACCOUNT_CREATED, "Conta Kairo criada via $providerLabel")
            } else {
                val updatePayload = mutableMapOf<String, Any>(
                    "displayName" to (snap.getString("displayName")?.takeIf { it.isNotBlank() } ?: displayName),
                    "email" to email,
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl != null) updatePayload["photoUrl"] = photoUrl
                docRef.update(updatePayload).await()

                // Sync device-bound sealed envelope separately to satisfy Action 3 rules
                val remoteEnc = snap.getString("bridgeTokenEnc").orEmpty()
                if (remoteEnc != localTokenPair.second) {
                    docRef.update(
                        mapOf(
                            "bridgeTokenEnc" to localTokenPair.second,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                appendAuditLog(firestore, uid, AuditAction.SIGN_IN, "Acesso autenticado via $providerLabel")
            }

            Result.success(localTokenPair.first)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.length < 2 || clean.length > 100) {
            return@withContext Result.failure(
                IllegalArgumentException("O nome deve ter entre 2 e 100 caracteres.")
            )
        }
        var docPath = "users/unauthenticated"
        try {
            val firestore = requireCloudDb()
            val uid = requireUserId()
            val docRef = firestore.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "displayName" to clean,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(firestore, uid, AuditAction.PROFILE_UPDATED, "Nome de exibição atualizado")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun rotateCloudBridgeToken(): Result<String> = withContext(Dispatchers.IO) {
        var docPath = "users/unauthenticated"
        try {
            val firestore = requireCloudDb()
            val uid = requireUserId()
            val freshToken = accountVault.generateBridgeToken()
            val sealed = saveSealedBridgeToken(uid, freshToken)
            val docRef = firestore.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "bridgeTokenEnc" to sealed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(firestore, uid, AuditAction.TOKEN_ROTATED, "Token exclusivo do bridge rotacionado")
            Result.success(freshToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    fun rotateLocalBridgeToken(scopeId: String = LOCAL_SCOPE_UID): String {
        val freshToken = accountVault.generateBridgeToken()
        saveSealedBridgeToken(scopeId, freshToken)
        return freshToken
    }

    suspend fun deleteCloudAccountData(): Result<Unit> = withContext(Dispatchers.IO) {
        var docPath = "users/unauthenticated"
        try {
            val firestore = requireCloudDb()
            val uid = requireUserId()
            val logsSnap = firestore.collection("users").document(uid).collection("audit_logs").get().await()
            for (doc in logsSnap.documents) {
                doc.reference.delete().await()
            }
            val docRef = firestore.collection("users").document(uid)
            docPath = docRef.path
            docRef.delete().await()
            clearLocalSealedBridgeToken(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun appendAuditLog(
        firestore: FirebaseFirestore,
        uid: String,
        action: AuditAction,
        detail: String
    ) {
        val logRef = firestore.collection("users").document(uid).collection("audit_logs").document()
        try {
            logRef.set(
                mapOf(
                    "userId" to uid,
                    "action" to action.name,
                    "detail" to detail.take(200),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, logRef.path)
        }
    }

    /**
     * Loads or generates the unique AES-256-GCM sealed bridge token bound strictly to [uid].
     * Works both in Cloud mode (real Firebase UID) and Local mode (LOCAL_SCOPE_UID).
     */
    fun getOrCreateSealedBridgeToken(uid: String): Pair<String, String> {
        val key = bridgePrefKey(uid)
        val aad = "kairo:cloud:v1:bridge_token:$uid"
        val existingSealed = prefs.getString(key, null)
        if (!existingSealed.isNullOrBlank()) {
            val opened = accountVault.openField(existingSealed, aad)
            if (!opened.isNullOrBlank()) {
                return opened to existingSealed
            }
        }
        val fresh = accountVault.generateBridgeToken()
        val sealed = saveSealedBridgeToken(uid, fresh)
        return fresh to sealed
    }

    private fun saveSealedBridgeToken(uid: String, token: String): String {
        val sealed = accountVault.sealField(token, "kairo:cloud:v1:bridge_token:$uid")
        prefs.edit { putString(bridgePrefKey(uid), sealed) }
        return sealed
    }

    private fun clearLocalSealedBridgeToken(uid: String) {
        prefs.edit { remove(bridgePrefKey(uid)) }
    }

    private fun bridgePrefKey(uid: String): String =
        "cloud_bridge_${accountVault.computeEmailHash("uid:$uid")}"

    companion object {
        const val LOCAL_SCOPE_UID = "__local_workbench__"
        private const val CLOUD_BRIDGE_PREFS = "kairo_cloud_bridge_vault"
    }
}
