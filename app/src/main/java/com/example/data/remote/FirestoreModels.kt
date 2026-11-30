package com.example.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val preferredVoiceTts: Boolean = true,
    val localPrivacyMode: Boolean = true,
    val offlineSyncEnabled: Boolean = true,
    val encryptionKeyFingerprint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class EncryptedMemoryDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "interaction",
    val encryptedPayload: String = "",
    val iv: String = "",
    val searchTokens: List<String> = emptyList(),
    val sourceDevice: String = "Android",
    val importance: Long = 3L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class EncryptedVaultItemDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val itemType: String = "keep_note",
    val titlePreview: String = "",
    val encryptedPayload: String = "",
    val iv: String = "",
    val searchTokens: List<String> = emptyList(),
    val workspaceSynced: Boolean = false,
    val sourceDevice: String = "Android",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class ConversationTurnDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val routingLayer: String = "local_intent",
    val actionType: String = "NONE",
    val encryptedContent: String = "",
    val iv: String = "",
    val sourceDevice: String = "Android",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class ConnectedDeviceDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val platform: String = "android",
    val appVersion: String = "1.0",
    val e2eeReady: Boolean = true,
    @ServerTimestamp val lastSyncAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
