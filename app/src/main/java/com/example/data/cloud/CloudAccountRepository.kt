package com.example.data.cloud

import android.content.Context
import androidx.core.content.edit
import com.example.R
import com.example.data.preferences.AccountVaultCrypto
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Cloud-backed account repository using the provisioned named Firestore database.
 *
 * Security invariants:
 * - Always initialized with R.string.firestore_database_id (never parameterless).
 * - Never self-authenticates; relies on fail-fast requireUserId().
 * - Every user's profile and audit logs are strictly scoped to users/{uid}.
 * - Bridge tokens are ALWAYS sealed with Android Keystore AES-256-GCM before persisting
 *   locally or syncing as an encrypted envelope (never stored in plaintext in Firestore).
 */
class CloudAccountRepository(
    context: Context,
    private val db: FirebaseFirestore,
    private val accountVault: AccountVaultCrypto
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(CLOUD_BRIDGE_PREFS, Context.MODE_PRIVATE)
    private val auth = Firebase.auth

    constructor(context: Context, accountVault: AccountVaultCrypto) : this(
        context = context.applicationContext,
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        accountVault = accountVault
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Usuário precisa estar autenticado com Google.")
    }

    fun observeProfile(uid: String): Flow<CloudUserProfile?> = flow {
        require(uid.isNotBlank()) { "UID inválido" }
        val docPath = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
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
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docPath)
                    }
                    throw error
                }
        )
    }

    fun observeAuditLogs(uid: String): Flow<List<CloudAuditLog>> = flow {
        require(uid.isNotBlank()) { "UID inválido" }
        val path = "users/$uid/audit_logs"
        emitAll(
            db.collection("users").document(uid).collection("audit_logs")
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
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Ensures the authenticated Google user has a cloud profile document in Firestore
     * and a unique AES-256-GCM sealed bridge token bound strictly to their UID.
     */
    suspend fun ensureCloudProfileAndRecordSignIn(): Result<String> = withContext(Dispatchers.IO) {
        var docPath = "users/unauthenticated"
        try {
            val user = auth.currentUser
                ?: return@withContext Result.failure(IllegalStateException("Sessão Google ausente."))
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

            val docRef = db.collection("users").document(uid)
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
                appendAuditLog(uid, AuditAction.ACCOUNT_CREATED, "Conta Kairo criada via $providerLabel")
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
                appendAuditLog(uid, AuditAction.SIGN_IN, "Acesso autenticado via $providerLabel")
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
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "displayName" to clean,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(uid, AuditAction.PROFILE_UPDATED, "Nome de exibição atualizado")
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
            val uid = requireUserId()
            val freshToken = accountVault.generateBridgeToken()
            val sealed = saveSealedBridgeToken(uid, freshToken)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "bridgeTokenEnc" to sealed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendAuditLog(uid, AuditAction.TOKEN_ROTATED, "Token exclusivo do bridge rotacionado")
            Result.success(freshToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudAccountData(): Result<Unit> = withContext(Dispatchers.IO) {
        var docPath = "users/unauthenticated"
        try {
            val uid = requireUserId()
            val logsSnap = db.collection("users").document(uid).collection("audit_logs").get().await()
            for (doc in logsSnap.documents) {
                doc.reference.delete().await()
            }
            val docRef = db.collection("users").document(uid)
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

    private suspend fun appendAuditLog(uid: String, action: AuditAction, detail: String) {
        val logRef = db.collection("users").document(uid).collection("audit_logs").document()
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
     * Returns (plaintextToken, sealedEnvelope).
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

    private companion object {
        const val CLOUD_BRIDGE_PREFS = "kairo_cloud_bridge_vault"
    }
}
