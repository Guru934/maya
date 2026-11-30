package com.example.data.remote

import com.example.base.FirestoreEmulatorTestBase
import com.example.core.intent.LocalIntentRouter
import com.example.core.security.CryptoVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Development & preview verification suite using the Firebase Auth Emulator (127.0.0.1:9099)
 * with the predefined test account `testuser@example.com` rather than a live Google account.
 */
class TestUserEmulatorRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun predefinedTestUser_endToEndEncryptedSyncAndConversationFlow() = runBlocking {
        val uid = signInTestUser(PREDEFINED_TEST_USER)
        val repo = SyncRepository(firestore)
        val vault = CryptoVault(uid, "preview-test-passphrase")
        val router = LocalIntentRouter()

        // 1. Register preview device & profile
        val profileResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repo.upsertUserProfile(
                displayName = "Test User",
                email = PREDEFINED_TEST_USER,
                preferredVoiceTts = true,
                localPrivacyMode = true,
                offlineSyncEnabled = true,
                encryptionKeyFingerprint = vault.keyFingerprint
            )
        }
        assertTrue(profileResult.isSuccess)

        val deviceResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repo.registerDevice(deviceId = "preview_emulator_01", e2eeReady = true)
        }
        assertTrue(deviceResult.isSuccess)

        // 2. Process local voice command on-device & store encrypted conversation turn
        val command = "Save note to Keep: Weekly team sync agenda"
        val match = router.route(command)
        assertNotNull(match)
        assertEquals("KEEP_NOTE", match!!.action.actionType)

        val userEnv = vault.encrypt(command)
        val msgSave = withTimeout(DEFAULT_TIMEOUT_MS) {
            repo.saveConversationTurn(
                role = "user",
                routingLayer = "local_intent",
                actionType = match.action.actionType,
                encryptedContent = userEnv.ciphertextBase64,
                iv = userEnv.ivBase64,
                offlineOnly = false
            )
        }
        assertTrue(msgSave.isSuccess)

        // 3. Save encrypted Keep note & observe in real time
        val noteEnv = vault.encrypt("Weekly team sync agenda\nReview Android milestones")
        val noteId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repo.saveEncryptedVaultItem(
                itemType = "keep_note",
                titlePreview = "Weekly team sync agenda",
                encryptedPayload = noteEnv.ciphertextBase64,
                iv = noteEnv.ivBase64,
                searchTokens = vault.extractSearchTokens("Weekly team sync agenda Android"),
                workspaceSynced = false,
                offlineOnly = false
            ).getOrThrow()
        }

        val syncedNotes = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeVaultItems(uid).first { list -> list.any { it.id == noteId } }
        }
        val decrypted = vault.decrypt(
            syncedNotes.first { it.id == noteId }.encryptedPayload,
            syncedNotes.first { it.id == noteId }.iv
        )
        assertEquals("Weekly team sync agenda\nReview Android milestones", decrypted)
    }

    private companion object {
        const val PREDEFINED_TEST_USER = "testuser@example.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 4000L
    }
}
