package com.example.data.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.util.Patterns
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val FIREBASE_UNAVAILABLE_MSG =
    "Autenticação indisponível: a configuração do Firebase (app/google-services.json) não foi fornecida."

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun mapFirebaseAuthError(error: Exception): String {
    if (error is FirebaseAuthException) {
        return when (error.errorCode) {
            "ERROR_INVALID_EMAIL" -> "Formato de e-mail inválido."
            "ERROR_WRONG_PASSWORD",
            "ERROR_INVALID_CREDENTIAL" -> "E-mail ou senha incorretos."
            "ERROR_USER_NOT_FOUND" -> "Nenhuma conta encontrada para este e-mail."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Este e-mail já está cadastrado. Tente entrar."
            "ERROR_WEAK_PASSWORD" -> "A senha é muito fraca. Use pelo menos 6 caracteres."
            "ERROR_USER_DISABLED" -> "Esta conta foi desativada no Firebase."
            "ERROR_TOO_MANY_REQUESTS" -> "Muitas tentativas. Aguarde alguns instantes e tente novamente."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Login por e-mail/senha não está ativo no Console do Firebase. Ative em Authentication → Sign-in method."
            else -> error.localizedMessage ?: "Erro de autenticação (${error.errorCode})."
        }
    }
    val msg = error.localizedMessage.orEmpty()
    return when {
        msg.contains("network", ignoreCase = true) -> "Sem conexão com a internet. Verifique sua rede."
        msg.isNotBlank() -> msg
        else -> "Falha ao autenticar no Firebase."
    }
}

/**
 * Silent auto sign-in using GetGoogleIdOption (one credential option per request for API 36).
 * Safe no-op when Firebase or default_web_client_id is unavailable.
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val auth = FirebaseRuntime.getAuthOrNull(context) ?: run {
        onUnauthenticated()
        return
    }
    if (auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = FirebaseRuntime.resolveGoogleWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google Sign-In using GetSignInWithGoogleOption (one credential option per request).
 * Validates FirebaseApp initialization and default_web_client_id availability first.
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val auth = FirebaseRuntime.getAuthOrNull(context) ?: run {
        onAuthError(FIREBASE_UNAVAILABLE_MSG)
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("Não foi possível iniciar o login com Google sem uma Activity ativa.")
        return
    }
    val clientId = FirebaseRuntime.resolveGoogleWebClientId(context) ?: run {
        onAuthError(
            "Login com Google indisponível: recurso default_web_client_id ausente no arquivo app/google-services.json."
        )
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Tipo de credencial inesperado retornado pelo Google.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(mapFirebaseAuthError(e))
        }
    }
}

/**
 * Real Firebase Auth Email/Password sign-in (requires Email/Password enabled in Firebase Console).
 */
fun signInWithEmailPassword(
    context: Context,
    email: String,
    password: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    val auth = FirebaseRuntime.getAuthOrNull(context) ?: run {
        onAuthError(FIREBASE_UNAVAILABLE_MSG)
        return
    }
    val cleanEmail = email.trim()
    if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onAuthError("Informe um e-mail válido.")
        return
    }
    if (password.length < 6) {
        onAuthError("A senha deve ter pelo menos 6 caracteres.")
        return
    }
    scope.launch {
        try {
            auth.signInWithEmailAndPassword(cleanEmail, password).await()
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Email sign-in failed", e)
            onAuthError(mapFirebaseAuthError(e))
        }
    }
}

@Volatile
private var pendingSignupDisplayName: String? = null

fun consumePendingSignupDisplayName(): String? {
    val value = pendingSignupDisplayName
    pendingSignupDisplayName = null
    return value
}

/**
 * Real Firebase Auth Email/Password sign-up (requires Email/Password enabled in Firebase Console).
 */
fun signUpWithEmailPassword(
    context: Context,
    name: String,
    email: String,
    password: String,
    confirmPassword: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    val auth = FirebaseRuntime.getAuthOrNull(context) ?: run {
        onAuthError(FIREBASE_UNAVAILABLE_MSG)
        return
    }
    val cleanName = name.trim()
    val cleanEmail = email.trim()
    if (cleanName.length < 2) {
        onAuthError("Informe seu nome (mínimo de 2 caracteres).")
        return
    }
    if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onAuthError("Informe um e-mail válido.")
        return
    }
    if (password.length < 6) {
        onAuthError("A senha deve ter pelo menos 6 caracteres.")
        return
    }
    if (password != confirmPassword) {
        onAuthError("As senhas não coincidem.")
        return
    }
    scope.launch {
        try {
            pendingSignupDisplayName = cleanName.take(100)
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user
            if (user != null) {
                try {
                    user.updateProfile(
                        userProfileChangeRequest {
                            displayName = cleanName.take(100)
                        }
                    ).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Auth", "Profile displayName update warning: ${e.message}")
                }
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            pendingSignupDisplayName = null
            Log.e("Auth", "Email sign-up failed", e)
            onAuthError(mapFirebaseAuthError(e))
        }
    }
}

/**
 * Sends a Firebase password reset email.
 */
fun sendPasswordResetEmail(
    context: Context,
    email: String,
    onSent: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val auth = FirebaseRuntime.getAuthOrNull(context) ?: run {
        onError(FIREBASE_UNAVAILABLE_MSG)
        return
    }
    val cleanEmail = email.trim()
    if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onError("Digite seu e-mail no campo acima para receber o link de redefinição.")
        return
    }
    scope.launch {
        try {
            auth.sendPasswordResetEmail(cleanEmail).await()
            onSent("E-mail de redefinição enviado para $cleanEmail.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Password reset failed", e)
            onError(mapFirebaseAuthError(e))
        }
    }
}

/**
 * Safe sign-out: clears Credential Manager state and signs out inside NonCancellable.
 * Safe no-op on FirebaseAuth when Firebase is unavailable.
 */
fun signOutFromCloud(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeSignOut: () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeSignOut()
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { FirebaseRuntime.getAuthOrNull()?.signOut() }
                onSignOutComplete()
            }
        }
    }
}
