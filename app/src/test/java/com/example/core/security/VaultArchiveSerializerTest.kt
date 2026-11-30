package com.example.core.security

import com.example.ui.state.DecryptedMemory
import com.example.ui.state.DecryptedVaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultArchiveSerializerTest {

    @Test
    fun createAndRestoreEncryptedSnapshot_roundTripsVaultItemsAndMemories() {
        val vault = CryptoVault("user_123", "my-secret-passphrase")
        val notes = listOf(
            DecryptedVaultItem(
                id = "v1",
                itemType = "keep_note",
                titlePreview = "Launch Checklist",
                body = "Finalize Q4 release plan and send email to Alex",
                workspaceSynced = true,
                sourceDevice = "Pixel",
                updatedAtMillis = 1000L,
                syncedToCloud = true
            )
        )
        val mems = listOf(
            DecryptedMemory(
                id = "m1",
                category = "preference",
                text = "User prefers bilingual Hindi and English replies",
                sourceDevice = "Pixel",
                importance = 5,
                updatedAtMillis = 2000L,
                syncedToCloud = true
            )
        )

        val json = VaultArchiveSerializer.createEncryptedSnapshotJson(
            vault = vault,
            vaultItems = notes,
            memories = mems,
            exportedAtMillis = 123456789L
        )

        // Zero-knowledge check: no plaintext note body or memory text inside outer JSON
        assertFalse(json.contains("Finalize Q4 release plan"))
        assertFalse(json.contains("bilingual Hindi and English"))
        assertTrue(json.contains(VaultArchiveSerializer.FORMAT_VERSION))

        val restored = VaultArchiveSerializer.restoreEncryptedSnapshot(json, vault)
        assertTrue(restored is SnapshotRestoreResult.Success)
        val data = (restored as SnapshotRestoreResult.Success).data
        assertEquals(123456789L, data.exportedAtMillis)
        assertEquals(1, data.vaultItems.size)
        assertEquals("Launch Checklist", data.vaultItems.first().titlePreview)
        assertEquals("Finalize Q4 release plan and send email to Alex", data.vaultItems.first().body)
        assertEquals(1, data.memories.size)
        assertEquals("User prefers bilingual Hindi and English replies", data.memories.first().text)
    }

    @Test
    fun restoreEncryptedSnapshot_withWrongPassphrase_returnsMismatchError() {
        val ownerVault = CryptoVault("user_123", "correct-key")
        val wrongVault = CryptoVault("user_123", "wrong-key")

        val json = VaultArchiveSerializer.createEncryptedSnapshotJson(
            vault = ownerVault,
            vaultItems = listOf(
                DecryptedVaultItem("v1", "keep_note", "Secret", "Top secret plan", false, "Pixel", 1L, false)
            ),
            memories = emptyList()
        )

        val result = VaultArchiveSerializer.restoreEncryptedSnapshot(json, wrongVault)
        assertTrue(result is SnapshotRestoreResult.Error)
        val err = (result as SnapshotRestoreResult.Error).message
        assertTrue("Expected passphrase error message, got: $err", err.contains("passphrase", ignoreCase = true))
    }

    @Test
    fun restoreEncryptedSnapshot_supportsLegacyAetherV1Format() {
        val vault = CryptoVault("user_legacy", "legacy-passphrase")
        val modernJson = VaultArchiveSerializer.createEncryptedSnapshotJson(
            vault = vault,
            vaultItems = listOf(
                DecryptedVaultItem("v1", "keep_note", "Old Note", "Saved in legacy format", false, "Pixel", 10L, true)
            ),
            memories = listOf(
                DecryptedMemory("m1", "fact", "Legacy memory survives upgrade", "Pixel", 5, 20L, true)
            ),
            exportedAtMillis = 999L
        )
        assertTrue(modernJson.contains(VaultArchiveSerializer.FORMAT_VERSION))

        // Simulate a backup file created before the Maya rename
        val legacyJson = modernJson.replace(
            VaultArchiveSerializer.FORMAT_VERSION,
            VaultArchiveSerializer.LEGACY_FORMAT_VERSION
        )
        assertTrue(legacyJson.contains("aether_e2ee_snapshot_v1"))

        val restored = VaultArchiveSerializer.restoreEncryptedSnapshot(legacyJson, vault)
        assertTrue(restored is SnapshotRestoreResult.Success)
        val data = (restored as SnapshotRestoreResult.Success).data
        assertEquals(1, data.vaultItems.size)
        assertEquals("Saved in legacy format", data.vaultItems.first().body)
        assertEquals(1, data.memories.size)
        assertEquals("Legacy memory survives upgrade", data.memories.first().text)
    }
}
