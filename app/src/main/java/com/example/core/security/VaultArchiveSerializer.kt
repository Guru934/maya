package com.example.core.security

import com.example.ui.state.DecryptedMemory
import com.example.ui.state.DecryptedVaultItem
import org.json.JSONArray
import org.json.JSONObject

data class RestoredVaultItemInput(
    val itemType: String,
    val titlePreview: String,
    val body: String,
    val workspaceSynced: Boolean
)

data class RestoredMemoryInput(
    val category: String,
    val text: String,
    val importance: Int
)

data class RestoredSnapshotData(
    val exportedAtMillis: Long,
    val keyFingerprint: String,
    val vaultItems: List<RestoredVaultItemInput>,
    val memories: List<RestoredMemoryInput>
)

sealed class SnapshotRestoreResult {
    data class Success(val data: RestoredSnapshotData) : SnapshotRestoreResult()
    data class Error(val message: String) : SnapshotRestoreResult()
}

/**
 * Serializes and encrypts Maya's cross-device notes & memories
 * into a portable encrypted JSON backup suitable for Google Drive (`drive.file`)
 * or local Storage Access Framework backups.
 */
object VaultArchiveSerializer {

    const val FORMAT_VERSION = "maya_backup_v2"
    const val LEGACY_FORMAT_VERSION = "aether_e2ee_snapshot_v1"
    private val SUPPORTED_FORMATS = setOf(FORMAT_VERSION, LEGACY_FORMAT_VERSION)

    fun createEncryptedSnapshotJson(
        vault: CryptoVault,
        vaultItems: List<DecryptedVaultItem>,
        memories: List<DecryptedMemory>,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val vaultArray = JSONArray()
        vaultItems.forEach { item ->
            vaultArray.put(
                JSONObject().apply {
                    put("itemType", item.itemType)
                    put("titlePreview", item.titlePreview)
                    put("body", item.body)
                    put("workspaceSynced", item.workspaceSynced)
                }
            )
        }

        val memoryArray = JSONArray()
        memories.forEach { mem ->
            memoryArray.put(
                JSONObject().apply {
                    put("category", mem.category)
                    put("text", mem.text)
                    put("importance", mem.importance)
                }
            )
        }

        val plaintextPayload = JSONObject().apply {
            put("exportedAtMillis", exportedAtMillis)
            put("vaultItems", vaultArray)
            put("memories", memoryArray)
        }.toString()

        val envelope = vault.encrypt(plaintextPayload)

        return JSONObject().apply {
            put("format", FORMAT_VERSION)
            put("exportedAtMillis", exportedAtMillis)
            put("keyFingerprint", vault.keyFingerprint)
            put("itemCount", vaultItems.size)
            put("memoryCount", memories.size)
            put("iv", envelope.ivBase64)
            put("ciphertext", envelope.ciphertextBase64)
        }.toString(2)
    }

    fun restoreEncryptedSnapshot(
        snapshotJson: String,
        vault: CryptoVault
    ): SnapshotRestoreResult {
        return try {
            val outer = JSONObject(snapshotJson)
            val format = outer.optString("format")
            if (format !in SUPPORTED_FORMATS) {
                return SnapshotRestoreResult.Error("This file isn't a supported Maya backup.")
            }

            val iv = outer.optString("iv")
            val ciphertext = outer.optString("ciphertext")
            if (iv.isBlank() || ciphertext.isBlank()) {
                return SnapshotRestoreResult.Error("This backup file is incomplete or damaged.")
            }

            val decryptedJson = vault.decrypt(ciphertext, iv)
            if (decryptedJson.startsWith("[Encrypted with another")) {
                return SnapshotRestoreResult.Error(
                    "Wrong sync passphrase for this backup. Enter the passphrase used when it was created."
                )
            }

            val inner = JSONObject(decryptedJson)
            val exportedAt = inner.optLong("exportedAtMillis", outer.optLong("exportedAtMillis", 0L))

            val itemsJson = inner.optJSONArray("vaultItems") ?: JSONArray()
            val restoredItems = (0 until itemsJson.length()).mapNotNull { idx ->
                val obj = itemsJson.optJSONObject(idx) ?: return@mapNotNull null
                val title = obj.optString("titlePreview").trim()
                val body = obj.optString("body").trim()
                if (title.isBlank() && body.isBlank()) return@mapNotNull null
                RestoredVaultItemInput(
                    itemType = obj.optString("itemType", "keep_note"),
                    titlePreview = title.ifBlank { body.take(60) },
                    body = body,
                    workspaceSynced = obj.optBoolean("workspaceSynced", false)
                )
            }

            val memJson = inner.optJSONArray("memories") ?: JSONArray()
            val restoredMemories = (0 until memJson.length()).mapNotNull { idx ->
                val obj = memJson.optJSONObject(idx) ?: return@mapNotNull null
                val text = obj.optString("text").trim()
                if (text.isBlank()) return@mapNotNull null
                RestoredMemoryInput(
                    category = obj.optString("category", "preference"),
                    text = text,
                    importance = obj.optInt("importance", 3).coerceIn(1, 5)
                )
            }

            SnapshotRestoreResult.Success(
                RestoredSnapshotData(
                    exportedAtMillis = exportedAt,
                    keyFingerprint = outer.optString("keyFingerprint", vault.keyFingerprint),
                    vaultItems = restoredItems,
                    memories = restoredMemories
                )
            )
        } catch (e: Exception) {
            SnapshotRestoreResult.Error(e.localizedMessage ?: "Failed to parse encrypted snapshot.")
        }
    }
}
