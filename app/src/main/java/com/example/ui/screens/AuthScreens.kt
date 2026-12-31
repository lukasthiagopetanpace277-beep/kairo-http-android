package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import com.example.R
import com.example.data.cloud.FirebaseConfigStatus
import com.example.data.cloud.attemptAutoSignIn
import com.example.data.cloud.onGoogleSignInClicked
import com.example.data.cloud.sendPasswordResetEmail
import com.example.data.cloud.signInWithEmailPassword
import com.example.data.cloud.signUpWithEmailPassword
import com.example.data.preferences.AccountVaultCrypto
import com.example.ui.theme.MonoSmallStyle
import com.example.ui.theme.Status2xx
import com.example.ui.theme.Status4xx

private enum class CloudAuthMode {
    LOGIN,
    SIGNUP
}

private enum class ActiveAuthAction {
    NONE,
    EMAIL,
    GOOGLE,
    RESET
}

@Composable
fun CloudAuthScreen(
    firebaseStatus: FirebaseConfigStatus,
    onAuthSuccess: () -> Unit,
    onContinueWithoutCloud: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isFirebaseReady = firebaseStatus is FirebaseConfigStatus.Ready
    val hasGoogleClientId = (firebaseStatus as? FirebaseConfigStatus.Ready)?.hasGoogleSignInClientId == true

    val credentialManager = remember(context, hasGoogleClientId) {
        if (hasGoogleClientId) runCatching { CredentialManager.create(context) }.getOrNull() else null
    }
    val vaultMeta = remember(context) {
        runCatching { AccountVaultCrypto(context).getProtectionMetadata() }
            .getOrDefault(AccountVaultCrypto.VaultSecurityMetadata(false, "Android Keystore"))
    }

    var isCheckingSession by remember(isFirebaseReady, hasGoogleClientId) {
        mutableStateOf(isFirebaseReady && hasGoogleClientId && credentialManager != null)
    }
    var mode by remember { mutableStateOf(CloudAuthMode.LOGIN) }
    var activeAction by remember { mutableStateOf(ActiveAuthAction.NONE) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val isBusy = activeAction != ActiveAuthAction.NONE

    BackHandler(enabled = mode == CloudAuthMode.SIGNUP && !isBusy) {
        errorMessage = null
        infoMessage = null
        mode = CloudAuthMode.LOGIN
    }

    LaunchedEffect(isFirebaseReady, hasGoogleClientId, credentialManager) {
        if (isFirebaseReady && hasGoogleClientId && credentialManager != null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isCheckingSession = false
                    onAuthSuccess()
                },
                onUnauthenticated = {
                    isCheckingSession = false
                },
                scope = scope
            )
        } else {
            isCheckingSession = false
        }
    }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            MaterialTheme.colorScheme.background
        )
    )

    if (isCheckingSession) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(bgBrush),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AuthBrandHeader(isFirebaseReady = isFirebaseReady)
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp
                )
            }
        }
        return
    }

    fun submitEmailAuth() {
        if (isBusy || !isFirebaseReady) return
        errorMessage = null
        infoMessage = null
        activeAction = ActiveAuthAction.EMAIL
        if (mode == CloudAuthMode.LOGIN) {
            signInWithEmailPassword(
                context = context,
                email = email,
                password = password,
                onAuthSuccess = {
                    activeAction = ActiveAuthAction.NONE
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    activeAction = ActiveAuthAction.NONE
                    errorMessage = msg
                },
                scope = scope
            )
        } else {
            signUpWithEmailPassword(
                context = context,
                name = name,
                email = email,
                password = password,
                confirmPassword = confirmPassword,
                onAuthSuccess = {
                    activeAction = ActiveAuthAction.NONE
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    activeAction = ActiveAuthAction.NONE
                    errorMessage = msg
                },
                scope = scope
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AuthBrandHeader(isFirebaseReady = isFirebaseReady)

            Spacer(modifier = Modifier.height(22.dp))

            if (firebaseStatus is FirebaseConfigStatus.Unavailable) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, Status4xx.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("firebase_unavailable_card")
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = "Firebase não configurado",
                                tint = Status4xx,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Autenticação na nuvem indisponível",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "A configuração do Firebase (app/google-services.json) não foi fornecida neste build, então o login por e-mail/senha e o login com Google estão temporariamente desativados.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Status4xx.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = firebaseStatus.reason,
                                style = MonoSmallStyle,
                                color = Status4xx,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Text(
                            text = "Todas as funcionalidades locais do Kairo (Histórico, HTTPQL, Replay, Sitemap, Conversor, Achados, Escopo, Match & Replace, Workflows, WebSockets, Bridge MCP e Cofre AES-256-GCM) continuam disponíveis normalmente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onContinueWithoutCloud,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("continue_local_mode_button")
                        ) {
                            Text("Abrir bancada local (sem nuvem)")
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Login / Signup mode switcher
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isLogin = mode == CloudAuthMode.LOGIN
                            Surface(
                                onClick = {
                                    if (!isBusy) {
                                        errorMessage = null
                                        infoMessage = null
                                        mode = CloudAuthMode.LOGIN
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isLogin) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isLogin) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("auth_mode_login_tab")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Entrar",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isLogin) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    if (!isBusy) {
                                        errorMessage = null
                                        infoMessage = null
                                        mode = CloudAuthMode.SIGNUP
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (!isLogin) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (!isLogin) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("auth_mode_signup_tab")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Criar conta",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (!isLogin) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = mode,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "auth_heading"
                        ) { currentMode ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (currentMode == CloudAuthMode.LOGIN) {
                                        "Entrar no Kairo"
                                    } else {
                                        "Criar conta na nuvem"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (currentMode == CloudAuthMode.LOGIN) {
                                        "Acesse com seu e-mail e senha ou continue com sua conta Google."
                                    } else {
                                        "Cadastre-se com e-mail e senha ou entre direto com Google."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (mode == CloudAuthMode.SIGNUP) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = {
                                    name = it.take(100)
                                    errorMessage = null
                                },
                                label = { Text("Nome") },
                                placeholder = { Text("Seu nome") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                singleLine = true,
                                enabled = !isBusy,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("signup_name_input")
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = {
                                email = it
                                errorMessage = null
                                infoMessage = null
                            },
                            label = { Text("E-mail") },
                            placeholder = { Text("voce@exemplo.com") },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Email,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            singleLine = true,
                            enabled = !isBusy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_email_input")
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                errorMessage = null
                            },
                            label = {
                                Text(if (mode == CloudAuthMode.SIGNUP) "Senha (mín. 6 caracteres)" else "Senha")
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Outlined.VisibilityOff
                                        else Icons.Outlined.Visibility,
                                        contentDescription = if (showPassword) "Ocultar senha" else "Mostrar senha",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None
                            else PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !isBusy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = if (mode == CloudAuthMode.LOGIN) ImeAction.Done else ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (mode == CloudAuthMode.LOGIN) submitEmailAuth()
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_password_input")
                        )

                        if (mode == CloudAuthMode.SIGNUP) {
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    errorMessage = null
                                },
                                label = { Text("Confirmar senha") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                visualTransformation = if (showPassword) VisualTransformation.None
                                else PasswordVisualTransformation(),
                                singleLine = true,
                                enabled = !isBusy,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { submitEmailAuth() }
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("signup_confirm_password_input")
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    onClick = {
                                        if (isBusy) return@TextButton
                                        errorMessage = null
                                        infoMessage = null
                                        activeAction = ActiveAuthAction.RESET
                                        sendPasswordResetEmail(
                                            context = context,
                                            email = email,
                                            onSent = { msg ->
                                                activeAction = ActiveAuthAction.NONE
                                                infoMessage = msg
                                            },
                                            onError = { msg ->
                                                activeAction = ActiveAuthAction.NONE
                                                errorMessage = msg
                                            },
                                            scope = scope
                                        )
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .heightIn(min = 48.dp)
                                        .testTag("forgot_password_button")
                                ) {
                                    Text(
                                        text = if (activeAction == ActiveAuthAction.RESET) "Enviando…"
                                        else "Esqueci minha senha",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }

                        if (errorMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (infoMessage != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Status2xx.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = infoMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Status2xx,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        // Primary Email/Password action button
                        Button(
                            onClick = { submitEmailAuth() },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag(
                                    if (mode == CloudAuthMode.LOGIN) "email_login_button"
                                    else "email_signup_button"
                                )
                        ) {
                            if (activeAction == ActiveAuthAction.EMAIL) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(if (mode == CloudAuthMode.LOGIN) "Entrando…" else "Criando conta…")
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Email,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (mode == CloudAuthMode.LOGIN) "Entrar com e-mail e senha"
                                    else "Criar conta com e-mail"
                                )
                            }
                        }

                        // Clear "OU" divider
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Text(
                                text = "OU",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }

                        // Google Sign-In option (only active when default_web_client_id exists)
                        OutlinedButton(
                            onClick = {
                                if (isBusy) return@OutlinedButton
                                if (!hasGoogleClientId || credentialManager == null) {
                                    errorMessage =
                                        "Login com Google indisponível: recurso default_web_client_id ausente no arquivo app/google-services.json."
                                    return@OutlinedButton
                                }
                                errorMessage = null
                                infoMessage = null
                                activeAction = ActiveAuthAction.GOOGLE
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        activeAction = ActiveAuthAction.NONE
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        activeAction = ActiveAuthAction.NONE
                                        errorMessage = msg
                                    },
                                    onAuthCancelled = {
                                        activeAction = ActiveAuthAction.NONE
                                    },
                                    scope = scope
                                )
                            },
                            enabled = !isBusy && hasGoogleClientId && credentialManager != null,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("google_sign_in_button")
                        ) {
                            if (activeAction == ActiveAuthAction.GOOGLE) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Autenticando com Google…")
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Login,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (hasGoogleClientId) "Entrar com Google"
                                    else "Google Sign-In não configurado",
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (!hasGoogleClientId) {
                            Text(
                                text = "Adicione um cliente OAuth Web (default_web_client_id) no app/google-services.json para ativar o login com Google.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Status4xx,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDone,
                                contentDescription = null,
                                tint = Status2xx,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Firebase Auth + Cloud Firestore",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Security,
                            contentDescription = null,
                            tint = Status2xx,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Cofre ativo • AES-256-GCM • ${vaultMeta.levelLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                    Text(
                        text = if (isFirebaseReady) {
                            "Seja via e-mail/senha ou Google, cada conta recebe um token kr_... exclusivo e criptografado no hardware do dispositivo antes de sincronizar apenas o envelope cifrado com o Firestore."
                        } else {
                            "Mesmo sem Firebase configurado, o cofre local AES-256-GCM e o token kr_... exclusivo do bridge MCP/extensão funcionam normalmente."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthBrandHeader(isFirebaseReady: Boolean) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.ic_kairo_emblem_1798724615967)
    } else {
        null
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = R.drawable.ic_kairo_emblem_1798724615967,
            contentDescription = "Logotipo Kairo",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(18.dp))
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Kairo",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isFirebaseReady) "BANCADA HTTP • CONTA NA NUVEM" else "BANCADA HTTP • MODO LOCAL",
            style = MonoSmallStyle,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
