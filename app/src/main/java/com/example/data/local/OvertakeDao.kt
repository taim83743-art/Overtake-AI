package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OvertakeDao {
    // Chat
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET content = :content, tokenSpeed = :tokenSpeed WHERE id = :id")
    suspend fun updateMessageContent(id: Long, content: String, tokenSpeed: Float?)

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    // Tasks
    @Query("SELECT * FROM task_records ORDER BY createdAt DESC LIMIT 50")
    fun observeTasks(): Flow<List<TaskRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskRecordEntity): Long

    @Update
    suspend fun updateTask(task: TaskRecordEntity)

    @Query("SELECT * FROM task_records WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): TaskRecordEntity?

    @Query("DELETE FROM task_records")
    suspend fun clearTasks()

    // Action logs
    @Query("SELECT * FROM action_logs WHERE taskId = :taskId ORDER BY stepIndex ASC, timestamp ASC")
    fun observeActionLogs(taskId: Long): Flow<List<ActionLogEntity>>

    @Query("SELECT * FROM action_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeRecentActionLogs(): Flow<List<ActionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActionLog(log: ActionLogEntity): Long

    @Query("DELETE FROM action_logs")
    suspend fun clearActionLogs()

    // Installed / downloaded models
    @Query("SELECT * FROM installed_models ORDER BY isImported ASC, sizeBytes ASC")
    fun observeModels(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models WHERE status = 'INSTALLED' ORDER BY lastUsedAt DESC")
    fun observeInstalledModels(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models WHERE id = :id LIMIT 1")
    suspend fun getModelById(id: String): InstalledModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(model: InstalledModelEntity)

    @Query("DELETE FROM installed_models WHERE id = :id")
    suspend fun deleteModelById(id: String)

    @Query(
        "UPDATE installed_models SET status = :status, downloadedBytes = :downloadedBytes, " +
            "lastError = :lastError, verified = :verified, sha256Actual = :sha256Actual " +
            "WHERE id = :id"
    )
    suspend fun updateModelState(
        id: String,
        status: String,
        downloadedBytes: Long,
        lastError: String,
        verified: Boolean,
        sha256Actual: String,
    )

    @Query("UPDATE installed_models SET lastUsedAt = :timestamp WHERE id = :id")
    suspend fun touchModelUsed(id: String, timestamp: Long = System.currentTimeMillis())
}
