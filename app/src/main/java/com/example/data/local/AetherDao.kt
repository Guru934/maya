package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AetherDao {

    @Query("SELECT * FROM local_memories WHERE userId = :userId ORDER BY updatedAtMillis DESC")
    fun observeMemories(userId: String): Flow<List<LocalMemoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemories(items: List<LocalMemoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(item: LocalMemoryEntity)

    @Query("DELETE FROM local_memories WHERE id = :id AND userId = :userId")
    suspend fun deleteMemory(id: String, userId: String)

    @Query("SELECT * FROM local_vault_items WHERE userId = :userId ORDER BY updatedAtMillis DESC")
    fun observeVaultItems(userId: String): Flow<List<LocalVaultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaultItems(items: List<LocalVaultEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaultItem(item: LocalVaultEntity)

    @Query("DELETE FROM local_vault_items WHERE id = :id AND userId = :userId")
    suspend fun deleteVaultItem(id: String, userId: String)

    // Chat Sessions (History Drawer: list, search, rename, pin, delete)
    @Query("SELECT * FROM chat_sessions WHERE userId = :userId ORDER BY isPinned DESC, updatedAtMillis DESC")
    fun observeChatSessions(userId: String): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId AND userId = :userId LIMIT 1")
    suspend fun getChatSessionById(sessionId: String, userId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET title = :title, updatedAtMillis = :updatedAtMillis WHERE id = :sessionId AND userId = :userId")
    suspend fun renameChatSession(sessionId: String, userId: String, title: String, updatedAtMillis: Long)

    @Query("UPDATE chat_sessions SET isPinned = :isPinned WHERE id = :sessionId AND userId = :userId")
    suspend fun setChatSessionPinned(sessionId: String, userId: String, isPinned: Boolean)

    @Query("UPDATE chat_sessions SET updatedAtMillis = :updatedAtMillis WHERE id = :sessionId AND userId = :userId")
    suspend fun touchChatSession(sessionId: String, userId: String, updatedAtMillis: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId AND userId = :userId")
    suspend fun deleteChatSession(sessionId: String, userId: String)

    @Query("DELETE FROM chat_sessions WHERE userId = :userId")
    suspend fun deleteAllChatSessions(userId: String)

    @Query("SELECT * FROM local_messages WHERE userId = :userId ORDER BY createdAtMillis ASC")
    fun observeMessages(userId: String): Flow<List<LocalMessageEntity>>

    @Query("SELECT * FROM local_messages WHERE userId = :userId AND sessionId = :sessionId ORDER BY createdAtMillis ASC")
    fun observeMessagesForSession(userId: String, sessionId: String): Flow<List<LocalMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(items: List<LocalMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(item: LocalMessageEntity)

    @Query("DELETE FROM local_messages WHERE userId = :userId AND sessionId = :sessionId")
    suspend fun deleteMessagesForSession(userId: String, sessionId: String)

    @Query("DELETE FROM local_messages WHERE userId = :userId")
    suspend fun deleteAllMessages(userId: String)

    @Query("SELECT * FROM pending_sync_queue WHERE userId = :userId ORDER BY createdAtMillis ASC")
    fun observePendingSync(userId: String): Flow<List<PendingSyncEntity>>

    @Query("SELECT * FROM pending_sync_queue WHERE userId = :userId ORDER BY createdAtMillis ASC")
    suspend fun getPendingSyncOnce(userId: String): List<PendingSyncEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueuePendingSync(item: PendingSyncEntity)

    @Query("DELETE FROM pending_sync_queue WHERE id = :id")
    suspend fun removePendingSync(id: String)

    @Query("SELECT * FROM local_memories WHERE id = :docId AND userId = :userId LIMIT 1")
    suspend fun getMemoryById(docId: String, userId: String): LocalMemoryEntity?

    @Query("SELECT * FROM local_vault_items WHERE id = :docId AND userId = :userId LIMIT 1")
    suspend fun getVaultItemById(docId: String, userId: String): LocalVaultEntity?

    @Query("SELECT * FROM local_messages WHERE id = :docId AND userId = :userId LIMIT 1")
    suspend fun getMessageById(docId: String, userId: String): LocalMessageEntity?

    // Scheduled Reminders (AlarmManager + Boot Rescheduling + Smart 3-Snooze Tracking)
    @Query("SELECT * FROM scheduled_reminders WHERE userId = :userId ORDER BY isDone ASC, triggerAtMillis ASC")
    fun observeScheduledReminders(userId: String): Flow<List<ScheduledReminderEntity>>

    @Query("SELECT * FROM scheduled_reminders WHERE userId = :userId ORDER BY isDone ASC, triggerAtMillis ASC")
    suspend fun getScheduledRemindersOnce(userId: String): List<ScheduledReminderEntity>

    @Query("SELECT * FROM scheduled_reminders WHERE isDone = 0 ORDER BY triggerAtMillis ASC")
    suspend fun getAllActiveRemindersAcrossUsers(): List<ScheduledReminderEntity>

    @Query("SELECT * FROM scheduled_reminders WHERE id = :id LIMIT 1")
    suspend fun getScheduledReminderById(id: String): ScheduledReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertScheduledReminder(item: ScheduledReminderEntity)

    @Query("UPDATE scheduled_reminders SET isDone = :isDone WHERE id = :id")
    suspend fun updateReminderDone(id: String, isDone: Boolean)

    @Query("UPDATE scheduled_reminders SET triggerAtMillis = :triggerAtMillis, timeLabel = :timeLabel, isDone = 0 WHERE id = :id")
    suspend fun updateReminderSchedule(id: String, triggerAtMillis: Long, timeLabel: String)

    @Query("UPDATE scheduled_reminders SET triggerAtMillis = :triggerAtMillis, timeLabel = :timeLabel, isDone = 0, snoozeCount = snoozeCount + 1 WHERE id = :id")
    suspend fun recordReminderSnooze(id: String, triggerAtMillis: Long, timeLabel: String)

    @Query("UPDATE scheduled_reminders SET triggerAtMillis = :triggerAtMillis, timeLabel = :timeLabel, isDone = 0, snoozeCount = 0 WHERE id = :id")
    suspend fun rescheduleReminderResetSnooze(id: String, triggerAtMillis: Long, timeLabel: String)

    @Query("DELETE FROM scheduled_reminders WHERE id = :id")
    suspend fun deleteScheduledReminderById(id: String)

    @Query("DELETE FROM scheduled_reminders WHERE id = :id AND userId = :userId")
    suspend fun deleteScheduledReminder(id: String, userId: String)
}
