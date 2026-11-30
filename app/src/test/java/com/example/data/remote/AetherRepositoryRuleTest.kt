package com.example.data.remote

import com.example.base.FirestoreEmulatorTestBase
import com.example.core.intent.LocalIntentRouter
import com.example.core.security.CryptoVault
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun saveEncryptedMemory_authenticatedOwner_writesAndObservesDecrypted() = runBlocking {
        val uid = signInTestUser(ALICE_EMAIL)
        val repo = SyncRepository(firestore)
        val vault = CryptoVault(uid, "secret-sync-pass")
        val env = vault.encrypt("Prefers dark roast coffee at 8am")

        val saveResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repo.saveEncryptedMemory(
                category = "preference",
                encryptedPayload = env.ciphertextBase64,
                iv = env.ivBase64,
                searchTokens = vault.extractSearchTokens("Prefers dark roast coffee"),
                importance = 4,
                offlineOnly = false
            )
        }
        assertTrue(saveResult.isSuccess)
        val memId = saveResult.getOrThrow()

        val observed = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeMemories(uid).first { list -> list.any { it.id == memId } }
        }
        val doc = observed.first { it.id == memId }
        assertEquals("Prefers dark roast coffee at 8am", vault.decrypt(doc.encryptedPayload, doc.iv))
    }

    @Test
    fun saveEncryptedVaultItem_authenticatedOwner_persistsKeepNote() = runBlocking {
        val uid = signInTestUser(ALICE_EMAIL)
        val repo = SyncRepository(firestore)
        val vault = CryptoVault(uid)
        val env = vault.encrypt("Groceries\nOat milk and matcha")

        val saveResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repo.saveEncryptedVaultItem(
                itemType = "keep_note",
                titlePreview = "Groceries",
                encryptedPayload = env.ciphertextBase64,
                iv = env.ivBase64,
                searchTokens = listOf("groceries", "matcha"),
                workspaceSynced = true,
                offlineOnly = false
            )
        }
        assertTrue(saveResult.isSuccess)
        val itemId = saveResult.getOrThrow()

        val list = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeVaultItems(uid).first { items -> items.any { it.id == itemId } }
        }
        val saved = list.first { it.id == itemId }
        assertEquals("Groceries\nOat milk and matcha", vault.decrypt(saved.encryptedPayload, saved.iv))
    }

    @Test
    fun crossUserRead_bobReadingAliceVault_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = SyncRepository(firestore)
        val vault = CryptoVault(aliceUid)
        val env = vault.encrypt("Private note")
        val itemId = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.saveEncryptedVaultItem(
                itemType = "keep_note",
                titlePreview = "Private",
                encryptedPayload = env.ciphertextBase64,
                iv = env.ivBase64,
                searchTokens = listOf("private"),
                workspaceSynced = false,
                offlineOnly = false
            ).getOrThrow()
        }

        signInTestUser(BOB_EMAIL)
        var denied = false
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users").document(aliceUid)
                    .collection("vaultItems").document(itemId).get().await()
            }
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx!!.code)
            denied = true
        }
        assertTrue("Cross-user access should be denied", denied)
    }

    @Test
    fun observeMemories_unauthenticated_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        auth.signOut()
        val repo = SyncRepository(firestore)

        var denied = false
        try {
            withTimeout(FLOW_TIMEOUT_MS) {
                repo.observeMemories(aliceUid).first()
            }
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull("Expected FirebaseFirestoreException, got $e", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx!!.code)
            denied = true
        }
        assertTrue("Unauthenticated read should be denied", denied)
    }

    @Test
    fun localIntentRouter_parsesPrivateVoiceCommandsOnDevice() {
        val router = LocalIntentRouter()
        val call = router.route("Call Mom")
        assertNotNull(call)
        assertEquals("CALL_CONTACT", call!!.action.actionType)

        val wa = router.route("WhatsApp Alex saying I am outside")
        assertNotNull(wa)
        assertEquals("WHATSAPP_MESSAGE", wa!!.action.actionType)

        val ps = router.route("Search Play Store for Obsidian")
        assertNotNull(ps)
        assertEquals("SEARCH_PLAY_STORE", ps!!.action.actionType)

        val yt = router.route("Search YouTube for ambient focus music")
        assertNotNull(yt)
        assertEquals("SEARCH_YOUTUBE", yt!!.action.actionType)
    }

    private companion object {
        const val ALICE_EMAIL = "alice_aether@test.com"
        const val BOB_EMAIL = "bob_aether@test.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 4000L
    }
}
