package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.CloudAccountRepository
import com.example.data.cloud.FirebaseConfigStatus
import com.example.data.cloud.FirebaseRuntime
import com.example.data.cloud.OperationType
import com.example.data.cloud.handleFirestoreError
import com.example.data.preferences.AccountVaultCrypto
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseSafeInitTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FirebaseRuntime.resetForTests()
        // Clear any auto-initialized FirebaseApps in JVM test environment to simulate missing config
        FirebaseApp.getApps(context).toList().forEach { app ->
            runCatching { app.delete() }
        }
    }

    @After
    fun tearDown() {
        FirebaseRuntime.resetForTests()
    }

    @Test
    fun `uninitialized runtime never throws and exposes null services`() {
        // Without calling initialize, getters must stay safe and never throw IllegalStateException
        assertNull(FirebaseRuntime.getAuthOrNull())
        assertNull(FirebaseRuntime.getCurrentUserOrNull())
        assertFalse(FirebaseRuntime.isReady())
        val status = FirebaseRuntime.getStatus()
        assertTrue(status is FirebaseConfigStatus.Unavailable)
    }

    @Test
    fun `handleFirestoreError is safe when Firebase is not initialized`() {
        val json = handleFirestoreError(
            IllegalStateException("Simulated error without Firebase"),
            OperationType.GET,
            "users/test"
        )
        assertNotNull(json)
        val parsed = org.json.JSONObject(json)
        assertTrue(parsed.getString("error").contains("Simulated error without Firebase"))
        assertEquals("users/test", parsed.getString("path"))
    }

    @Test
    fun `CloudAccountRepository degrades cleanly without Firebase`() = runBlocking {
        val vault = AccountVaultCrypto(context)
        val repo = CloudAccountRepository(
            context = context,
            db = null,
            auth = null,
            accountVault = vault
        )

        assertFalse(repo.isCloudAvailable)
        assertNull(repo.observeProfile("any-uid").first())
        assertEquals(emptyList<Any>(), repo.observeAuditLogs("any-uid").first())

        val syncRes = repo.ensureCloudProfileAndRecordSignIn()
        assertTrue(syncRes.isFailure)

        val updateRes = repo.updateDisplayName("Teste")
        assertTrue(updateRes.isFailure)

        val rotateRes = repo.rotateCloudBridgeToken()
        assertTrue(rotateRes.isFailure)

        val deleteRes = repo.deleteCloudAccountData()
        assertTrue(deleteRes.isFailure)
    }

    @Test
    fun `initialize detects config status cleanly without crashing`() {
        val status = FirebaseRuntime.initialize(context)
        // Whether google-services.json is bundled in test resources or absent, initialize must NEVER throw.
        assertNotNull(status)
        if (status is FirebaseConfigStatus.Ready) {
            assertTrue(status.projectId.isNotBlank())
            assertNotNull(FirebaseRuntime.getAuthOrNull(context))
        } else {
            assertTrue((status as FirebaseConfigStatus.Unavailable).reason.isNotBlank())
            assertNull(FirebaseRuntime.getAuthOrNull())
        }
    }

    @Test
    fun `resolveGoogleWebClientId never throws ResourcesNotFoundException`() {
        // Must return either a valid non-blank client ID or null — never throw
        val clientId = FirebaseRuntime.resolveGoogleWebClientId(context)
        if (clientId != null) {
            assertTrue(clientId.isNotBlank())
            assertFalse(clientId.contains("placeholder", ignoreCase = true))
        }
    }

    @Test
    fun `duplicate initialize calls return identical status safely`() {
        val first = FirebaseRuntime.initialize(context)
        val second = FirebaseRuntime.initialize(context)
        assertEquals(first, second)
    }
}
