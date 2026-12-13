package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessagesForSession(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessagesForSessionOnce(sessionId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ChatSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<ChatMessageEntity>)

    @Query(
        "UPDATE chat_sessions SET title = :title, previewText = :previewText, updatedAt = :updatedAt WHERE id = :sessionId"
    )
    suspend fun updateSessionMeta(
        sessionId: String,
        title: String,
        previewText: String,
        updatedAt: Long
    )

    @Query("UPDATE chat_sessions SET previewText = :previewText, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionPreview(sessionId: String, previewText: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionTitle(sessionId: String, title: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET personaId = :personaId WHERE id = :sessionId")
    suspend fun updateSessionPersona(sessionId: String, personaId: String)

    @Query("DELETE FROM chat_messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAllSessions()

    @Query("SELECT imagePath FROM chat_messages WHERE sessionId = :sessionId AND imagePath IS NOT NULL")
    suspend fun getImagePathsForSession(sessionId: String): List<String>

    @Query("SELECT imagePath FROM chat_messages WHERE imagePath IS NOT NULL")
    suspend fun getAllImagePaths(): List<String>

    @Transaction
    suspend fun restoreSessionWithMessages(
        session: ChatSessionEntity,
        messages: List<ChatMessageEntity>
    ) {
        upsertSession(session)
        if (messages.isNotEmpty()) {
            insertMessages(messages)
        }
    }
}
