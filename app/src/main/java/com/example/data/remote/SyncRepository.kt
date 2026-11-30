package com.example.data.remote

import android.content.Context
import android.os.Build
import com.example.R
import com.example.data.local.AetherDao
import com.example.data.local.LocalMemoryEntity
import com.example.data.local.LocalMessageEntity
import com.example.data.local.LocalVaultEntity
import com.example.data.local.PendingSyncEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Cross-device real-time encrypted synchronization repository backed by
 * Firebase Firestore (named database) and local Room offline cache.
 */
class SyncRepository(
    private val db: FirebaseFirestore,
    private val dao: AetherDao? = null
) {
    constructor(context: Context, dao: AetherDao? = null) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = dao
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must sign in with Google before accessing synced vault.")
    }

    val currentDeviceName: String
        get() = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(60)

    fun observeMemories(userId: String): Flow<List<EncryptedMemoryDoc>> = flow {
        val path = "users/$userId/memories"
        emitAll(
            db.collection("users").document(userId).collection("memories")
                .snapshots()
                .map { snapshot ->
                    val docs = snapshot.toObjects(
                        EncryptedMemoryDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    dao?.upsertMemories(docs.map { doc ->
                        LocalMemoryEntity(
                            id = doc.id,
                            userId = userId,
                            category = doc.category,
                            encryptedPayload = doc.encryptedPayload,
                            iv = doc.iv,
                            searchTokensJoined = doc.searchTokens.joinToString(","),
                            sourceDevice = doc.sourceDevice,
                            importance = doc.importance.toInt(),
                            updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncedToCloud = true
                        )
                    })
                    docs
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeVaultItems(userId: String): Flow<List<EncryptedVaultItemDoc>> = flow {
        val path = "users/$userId/vaultItems"
        emitAll(
            db.collection("users").document(userId).collection("vaultItems")
                .snapshots()
                .map { snapshot ->
                    val docs = snapshot.toObjects(
                        EncryptedVaultItemDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    dao?.upsertVaultItems(docs.map { doc ->
                        LocalVaultEntity(
                            id = doc.id,
                            userId = userId,
                            itemType = doc.itemType,
                            titlePreview = doc.titlePreview,
                            encryptedPayload = doc.encryptedPayload,
                            iv = doc.iv,
                            searchTokensJoined = doc.searchTokens.joinToString(","),
                            workspaceSynced = doc.workspaceSynced,
                            sourceDevice = doc.sourceDevice,
                            updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncedToCloud = true
                        )
                    })
                    docs
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeConversations(userId: String): Flow<List<ConversationTurnDoc>> = flow {
        val path = "users/$userId/conversations"
        emitAll(
            db.collection("users").document(userId).collection("conversations")
                .snapshots()
                .map { snapshot ->
                    val docs = snapshot.toObjects(
                        ConversationTurnDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                    dao?.upsertMessages(docs.map { doc ->
                        LocalMessageEntity(
                            id = doc.id,
                            userId = userId,
                            role = doc.role,
                            routingLayer = doc.routingLayer,
                            actionType = doc.actionType,
                            encryptedContent = doc.encryptedContent,
                            iv = doc.iv,
                            sourceDevice = doc.sourceDevice,
                            createdAtMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncedToCloud = true
                        )
                    })
                    docs
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeConnectedDevices(userId: String): Flow<List<ConnectedDeviceDoc>> = flow {
        val path = "users/$userId/devices"
        emitAll(
            db.collection("users").document(userId).collection("devices")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ConnectedDeviceDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertUserProfile(
        displayName: String,
        email: String?,
        preferredVoiceTts: Boolean,
        localPrivacyMode: Boolean,
        offlineSyncEnabled: Boolean,
        encryptionKeyFingerprint: String
    ): Result<Unit> {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updatePayload = mutableMapOf<String, Any>(
                    "displayName" to displayName.take(80).ifBlank { "Maya User" },
                    "preferredVoiceTts" to preferredVoiceTts,
                    "localPrivacyMode" to localPrivacyMode,
                    "offlineSyncEnabled" to offlineSyncEnabled,
                    "encryptionKeyFingerprint" to encryptionKeyFingerprint.take(128),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!email.isNullOrBlank()) {
                    updatePayload["email"] = email.take(120)
                }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to displayName.take(80).ifBlank { "Maya User" },
                    "preferredVoiceTts" to preferredVoiceTts,
                    "localPrivacyMode" to localPrivacyMode,
                    "offlineSyncEnabled" to offlineSyncEnabled,
                    "encryptionKeyFingerprint" to encryptionKeyFingerprint.take(128),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!email.isNullOrBlank()) {
                    createPayload["email"] = email.take(120)
                }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun registerDevice(
        deviceId: String,
        e2eeReady: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val safeId = deviceId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        val docRef = db.collection("users").document(uid).collection("devices").document(safeId)
        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "deviceName" to currentDeviceName,
                        "platform" to "android",
                        "appVersion" to "1.0",
                        "e2eeReady" to e2eeReady,
                        "lastSyncAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceName" to currentDeviceName,
                        "platform" to "android",
                        "appVersion" to "1.0",
                        "e2eeReady" to e2eeReady,
                        "lastSyncAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveEncryptedMemory(
        category: String,
        encryptedPayload: String,
        iv: String,
        searchTokens: List<String>,
        importance: Int = 3,
        offlineOnly: Boolean = false
    ): Result<String> {
        val uid = requireUserId()
        val memId = "mem_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val now = System.currentTimeMillis()
        dao?.upsertMemory(
            LocalMemoryEntity(
                id = memId,
                userId = uid,
                category = category,
                encryptedPayload = encryptedPayload,
                iv = iv,
                searchTokensJoined = searchTokens.joinToString(","),
                sourceDevice = currentDeviceName,
                importance = importance.coerceIn(1, 5),
                updatedAtMillis = now,
                syncedToCloud = !offlineOnly
            )
        )

        if (offlineOnly) {
            dao?.enqueuePendingSync(
                PendingSyncEntity(
                    id = "sync_$memId",
                    userId = uid,
                    collectionName = "memories",
                    documentId = memId,
                    operation = "UPSERT",
                    createdAtMillis = now
                )
            )
            return Result.success(memId)
        }

        val docRef = db.collection("users").document(uid).collection("memories").document(memId)
        val payload = mapOf(
            "userId" to uid,
            "category" to category,
            "encryptedPayload" to encryptedPayload.take(4096),
            "iv" to iv.take(64),
            "searchTokens" to searchTokens.take(25).map { it.take(64) },
            "sourceDevice" to currentDeviceName,
            "importance" to importance.coerceIn(1, 5),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.set(payload).await()
            Result.success(memId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            dao?.enqueuePendingSync(
                PendingSyncEntity(
                    id = "sync_$memId",
                    userId = uid,
                    collectionName = "memories",
                    documentId = memId,
                    operation = "UPSERT",
                    createdAtMillis = now
                )
            )
            Result.failure(e)
        }
    }

    suspend fun saveEncryptedVaultItem(
        itemType: String,
        titlePreview: String,
        encryptedPayload: String,
        iv: String,
        searchTokens: List<String>,
        workspaceSynced: Boolean,
        offlineOnly: Boolean = false
    ): Result<String> {
        val uid = requireUserId()
        val itemId = "vault_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val now = System.currentTimeMillis()
        dao?.upsertVaultItem(
            LocalVaultEntity(
                id = itemId,
                userId = uid,
                itemType = itemType,
                titlePreview = titlePreview.take(120),
                encryptedPayload = encryptedPayload,
                iv = iv,
                searchTokensJoined = searchTokens.joinToString(","),
                workspaceSynced = workspaceSynced,
                sourceDevice = currentDeviceName,
                updatedAtMillis = now,
                syncedToCloud = !offlineOnly
            )
        )

        if (offlineOnly) {
            dao?.enqueuePendingSync(
                PendingSyncEntity(
                    id = "sync_$itemId",
                    userId = uid,
                    collectionName = "vaultItems",
                    documentId = itemId,
                    operation = "UPSERT",
                    createdAtMillis = now
                )
            )
            return Result.success(itemId)
        }

        val docRef = db.collection("users").document(uid).collection("vaultItems").document(itemId)
        val payload = mapOf(
            "userId" to uid,
            "itemType" to itemType,
            "titlePreview" to titlePreview.take(120),
            "encryptedPayload" to encryptedPayload.take(16384),
            "iv" to iv.take(64),
            "searchTokens" to searchTokens.take(25).map { it.take(64) },
            "workspaceSynced" to workspaceSynced,
            "sourceDevice" to currentDeviceName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.set(payload).await()
            Result.success(itemId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            dao?.enqueuePendingSync(
                PendingSyncEntity(
                    id = "sync_$itemId",
                    userId = uid,
                    collectionName = "vaultItems",
                    documentId = itemId,
                    operation = "UPSERT",
                    createdAtMillis = now
                )
            )
            Result.failure(e)
        }
    }

    suspend fun saveConversationTurn(
        role: String,
        routingLayer: String,
        actionType: String,
        encryptedContent: String,
        iv: String,
        offlineOnly: Boolean = false,
        sessionId: String = "default"
    ): Result<String> {
        val uid = requireUserId()
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val now = System.currentTimeMillis()
        dao?.upsertMessage(
            LocalMessageEntity(
                id = msgId,
                userId = uid,
                sessionId = sessionId,
                role = role,
                routingLayer = routingLayer,
                actionType = actionType,
                encryptedContent = encryptedContent,
                iv = iv,
                sourceDevice = currentDeviceName,
                createdAtMillis = now,
                syncedToCloud = !offlineOnly
            )
        )

        if (offlineOnly) {
            dao?.enqueuePendingSync(
                PendingSyncEntity(
                    id = "sync_$msgId",
                    userId = uid,
                    collectionName = "conversations",
                    documentId = msgId,
                    operation = "UPSERT",
                    createdAtMillis = now
                )
            )
            return Result.success(msgId)
        }

        val docRef = db.collection("users").document(uid).collection("conversations").document(msgId)
        val payload = mapOf(
            "userId" to uid,
            "role" to role,
            "routingLayer" to routingLayer,
            "actionType" to actionType.take(64),
            "encryptedContent" to encryptedContent.take(16384),
            "iv" to iv.take(64),
            "sourceDevice" to currentDeviceName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.set(payload).await()
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            dao?.enqueuePendingSync(
                PendingSyncEntity(
                    id = "sync_$msgId",
                    userId = uid,
                    collectionName = "conversations",
                    documentId = msgId,
                    operation = "UPSERT",
                    createdAtMillis = now
                )
            )
            Result.failure(e)
        }
    }

    suspend fun deleteVaultItem(itemId: String): Result<Unit> {
        val uid = requireUserId()
        dao?.deleteVaultItem(itemId, uid)
        val docRef = db.collection("users").document(uid).collection("vaultItems").document(itemId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        val uid = requireUserId()
        dao?.deleteMemory(memoryId, uid)
        val docRef = db.collection("users").document(uid).collection("memories").document(memoryId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Drains offline-queued mutations to Firestore when connectivity is restored.
     */
    suspend fun flushPendingSyncQueue(): Int {
        val uid = requireUserId()
        val localDao = dao ?: return 0
        val pending = localDao.getPendingSyncOnce(uid)
        var syncedCount = 0
        for (entry in pending) {
            try {
                when (entry.collectionName) {
                    "memories" -> {
                        val local = localDao.getMemoryById(entry.documentId, uid)
                        if (local != null) {
                            val docRef = db.collection("users").document(uid)
                                .collection("memories").document(local.id)
                            docRef.set(
                                mapOf(
                                    "userId" to uid,
                                    "category" to local.category,
                                    "encryptedPayload" to local.encryptedPayload,
                                    "iv" to local.iv,
                                    "searchTokens" to local.searchTokensJoined.split(",").filter { it.isNotBlank() },
                                    "sourceDevice" to local.sourceDevice,
                                    "importance" to local.importance,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            localDao.upsertMemory(local.copy(syncedToCloud = true))
                        }
                    }
                    "vaultItems" -> {
                        val local = localDao.getVaultItemById(entry.documentId, uid)
                        if (local != null) {
                            val docRef = db.collection("users").document(uid)
                                .collection("vaultItems").document(local.id)
                            docRef.set(
                                mapOf(
                                    "userId" to uid,
                                    "itemType" to local.itemType,
                                    "titlePreview" to local.titlePreview,
                                    "encryptedPayload" to local.encryptedPayload,
                                    "iv" to local.iv,
                                    "searchTokens" to local.searchTokensJoined.split(",").filter { it.isNotBlank() },
                                    "workspaceSynced" to local.workspaceSynced,
                                    "sourceDevice" to local.sourceDevice,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            localDao.upsertVaultItem(local.copy(syncedToCloud = true))
                        }
                    }
                    "conversations" -> {
                        val local = localDao.getMessageById(entry.documentId, uid)
                        if (local != null) {
                            val docRef = db.collection("users").document(uid)
                                .collection("conversations").document(local.id)
                            docRef.set(
                                mapOf(
                                    "userId" to uid,
                                    "role" to local.role,
                                    "routingLayer" to local.routingLayer,
                                    "actionType" to local.actionType,
                                    "encryptedContent" to local.encryptedContent,
                                    "iv" to local.iv,
                                    "sourceDevice" to local.sourceDevice,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            localDao.upsertMessage(local.copy(syncedToCloud = true))
                        }
                    }
                }
                localDao.removePendingSync(entry.id)
                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "users/$uid/${entry.collectionName}/${entry.documentId}")
            }
        }
        return syncedCount
    }
}
