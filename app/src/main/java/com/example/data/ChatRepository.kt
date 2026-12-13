package com.example.data

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.ai.ChatTurnInput
import com.example.data.ai.SagarAiService
import com.example.data.local.ChatDao
import com.example.data.local.ChatImageStorage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.domain.ChatPersona
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class DeletedSessionBackup(
    val session: ChatSessionEntity,
    val messages: List<ChatMessageEntity>
)

class ChatRepository(
    private val chatDao: ChatDao,
    private val imageStorage: ChatImageStorage,
    private val aiService: SagarAiService
) {
    fun observeSessions(): Flow<List<ChatSessionEntity>> = chatDao.observeSessions()

    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>> =
        chatDao.observeMessagesForSession(sessionId)

    suspend fun getSession(sessionId: String): ChatSessionEntity? =
        chatDao.getSessionById(sessionId)

    suspend fun getMessagesOnce(sessionId: String): List<ChatMessageEntity> =
        chatDao.getMessagesForSessionOnce(sessionId)

    suspend fun persistPickedImage(uri: Uri): String? =
        imageStorage.persistFromUri(uri)

    suspend fun loadBitmap(path: String): Bitmap? =
        imageStorage.loadBitmap(path)

    suspend fun createOrEnsureSession(
        existingSessionId: String?,
        firstPrompt: String,
        persona: ChatPersona
    ): ChatSessionEntity {
        if (existingSessionId != null) {
            chatDao.getSessionById(existingSessionId)?.let { return it }
        }
        val now = System.currentTimeMillis()
        val newSession = ChatSessionEntity(
            id = existingSessionId ?: UUID.randomUUID().toString(),
            title = deriveSessionTitle(firstPrompt),
            personaId = persona.id,
            previewText = firstPrompt.take(100),
            createdAt = now,
            updatedAt = now
        )
        chatDao.upsertSession(newSession)
        return newSession
    }

    suspend fun saveUserMessage(
        sessionId: String,
        text: String,
        imagePath: String?,
        isFirstMessage: Boolean
    ): ChatMessageEntity {
        val now = System.currentTimeMillis()
        val msg = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = ChatMessageEntity.ROLE_USER,
            text = text,
            imagePath = imagePath,
            isError = false,
            timestamp = now
        )
        chatDao.insertMessage(msg)
        val preview = text.ifBlank { "Image question" }.take(100)
        if (isFirstMessage) {
            chatDao.updateSessionMeta(
                sessionId = sessionId,
                title = deriveSessionTitle(text.ifBlank { "Image Analysis" }),
                previewText = preview,
                updatedAt = now
            )
        } else {
            chatDao.updateSessionPreview(
                sessionId = sessionId,
                previewText = preview,
                updatedAt = now
            )
        }
        return msg
    }

    suspend fun saveModelMessage(
        sessionId: String,
        text: String,
        isError: Boolean = false
    ): ChatMessageEntity {
        val now = System.currentTimeMillis()
        val msg = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = ChatMessageEntity.ROLE_MODEL,
            text = text,
            imagePath = null,
            isError = isError,
            timestamp = now
        )
        chatDao.insertMessage(msg)
        if (!isError) {
            chatDao.updateSessionPreview(
                sessionId = sessionId,
                previewText = text.replace("\n", " ").take(100),
                updatedAt = now
            )
        }
        return msg
    }

    suspend fun deleteMessage(messageId: String) {
        chatDao.deleteMessageById(messageId)
    }

    suspend fun updateSessionPersona(sessionId: String, persona: ChatPersona) {
        chatDao.updateSessionPersona(sessionId, persona.id)
    }

    suspend fun renameSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isNotEmpty()) {
            chatDao.updateSessionTitle(sessionId, clean, System.currentTimeMillis())
        }
    }

    suspend fun deleteSessionWithBackup(sessionId: String): DeletedSessionBackup? {
        val session = chatDao.getSessionById(sessionId) ?: return null
        val messages = chatDao.getMessagesForSessionOnce(sessionId)
        chatDao.deleteSessionById(sessionId)
        return DeletedSessionBackup(session = session, messages = messages)
    }

    suspend fun finalizeDeletedSessionCleanup(backup: DeletedSessionBackup) {
        val paths = backup.messages.mapNotNull { it.imagePath }
        if (paths.isNotEmpty()) {
            imageStorage.deletePaths(paths)
        }
    }

    suspend fun restoreSession(backup: DeletedSessionBackup) {
        chatDao.restoreSessionWithMessages(backup.session, backup.messages)
    }

    suspend fun clearAllHistory() {
        val allPaths = chatDao.getAllImagePaths()
        chatDao.deleteAllSessions()
        if (allPaths.isNotEmpty()) {
            imageStorage.deletePaths(allPaths)
        }
    }

    suspend fun streamAssistantReply(
        persona: ChatPersona,
        priorMessages: List<ChatMessageEntity>,
        latestPrompt: String,
        latestImagePath: String?,
        onChunk: (String) -> Unit
    ): String {
        val historyInputs = priorMessages
            .filter { !it.isError }
            .takeLast(24)
            .map { entity ->
                val bmp = entity.imagePath?.let { imageStorage.loadBitmap(it) }
                ChatTurnInput(
                    role = entity.role,
                    text = entity.text,
                    bitmap = bmp
                )
            }
        val latestBitmap = latestImagePath?.let { imageStorage.loadBitmap(it) }
        return aiService.streamReply(
            persona = persona,
            history = historyInputs,
            latestPrompt = latestPrompt,
            latestBitmap = latestBitmap,
            onChunk = onChunk
        )
    }

    private fun deriveSessionTitle(prompt: String): String {
        val cleaned = prompt
            .replace("\n", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return "New Conversation"
        return if (cleaned.length <= 40) cleaned else cleaned.take(37).trimEnd() + "…"
    }
}
