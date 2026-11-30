package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_memories")
data class LocalMemoryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val category: String,
    val encryptedPayload: String,
    val iv: String,
    val searchTokensJoined: String,
    val sourceDevice: String,
    val importance: Int,
    val updatedAtMillis: Long,
    val syncedToCloud: Boolean = true
)

@Entity(tableName = "local_vault_items")
data class LocalVaultEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val itemType: String,
    val titlePreview: String,
    val encryptedPayload: String,
    val iv: String,
    val searchTokensJoined: String,
    val workspaceSynced: Boolean,
    val sourceDevice: String,
    val updatedAtMillis: Long,
    val syncedToCloud: Boolean = true
)

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val isPinned: Boolean = false,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_messages")
data class LocalMessageEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val role: String,
    val routingLayer: String,
    val actionType: String,
    val encryptedContent: String,
    val iv: String,
    val sourceDevice: String,
    val createdAtMillis: Long,
    val syncedToCloud: Boolean = true,
    val sessionId: String = "default"
)

@Entity(tableName = "pending_sync_queue")
data class PendingSyncEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val collectionName: String,
    val documentId: String,
    val operation: String, // "UPSERT" or "DELETE"
    val createdAtMillis: Long
)

@Entity(tableName = "scheduled_reminders")
data class ScheduledReminderEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val triggerAtMillis: Long,
    val timeLabel: String,
    val repeatRule: String,
    val isDone: Boolean,
    val createdAtMillis: Long,
    val syncedToCloud: Boolean = false,
    val snoozeCount: Int = 0
)
