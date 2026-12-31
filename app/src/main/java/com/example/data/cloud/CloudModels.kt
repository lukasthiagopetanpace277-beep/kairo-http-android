package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val role: String = "user",
    val bridgeTokenEnc: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null
)

enum class AuditAction(val label: String) {
    ACCOUNT_CREATED("Conta criada na nuvem"),
    SIGN_IN("Acesso autenticado"),
    PROFILE_UPDATED("Perfil atualizado"),
    TOKEN_ROTATED("Token do bridge rotacionado");

    companion object {
        fun fromRaw(raw: String): AuditAction =
            entries.firstOrNull { it.name == raw } ?: SIGN_IN
    }
}

@Keep
@IgnoreExtraProperties
data class CloudAuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = AuditAction.SIGN_IN.name,
    val detail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
