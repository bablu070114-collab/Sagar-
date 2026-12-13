package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.domain.ChatPersona
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "SagarAiService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ChatTurnInput(
    val role: String,
    val text: String,
    val bitmap: Bitmap? = null
)

class SagarAiService {
    private val primaryModelsByPersona = mutableMapOf<ChatPersona, GenerativeModel>()
    private val fallbackModelsByPersona = mutableMapOf<ChatPersona, GenerativeModel>()

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        persona: ChatPersona
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content {
            text(persona.systemInstruction)
        }
    )

    private fun primaryModelFor(persona: ChatPersona): GenerativeModel =
        primaryModelsByPersona.getOrPut(persona) {
            createModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, persona)
        }

    private fun fallbackModelFor(persona: ChatPersona): GenerativeModel =
        fallbackModelsByPersona.getOrPut(persona) {
            createModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, persona)
        }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        persona: ChatPersona,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary = primaryModelFor(persona)
        val fallback = fallbackModelFor(persona)
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamReply(
        persona: ChatPersona,
        history: List<ChatTurnInput>,
        latestPrompt: String,
        latestBitmap: Bitmap?,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val sdkHistory: List<Content> = history.map { turn ->
            content(turn.role) {
                if (turn.bitmap != null) {
                    image(turn.bitmap)
                }
                if (turn.text.isNotBlank()) {
                    text(turn.text)
                }
            }
        }

        val userPromptContent: Content = content("user") {
            if (latestBitmap != null) {
                image(latestBitmap)
            }
            text(latestPrompt.ifBlank { "Please analyze this image." })
        }

        return runWithFallback(persona) { model ->
            val chat = model.startChat(history = sdkHistory)
            val accumulatedText = StringBuilder()
            chat.sendMessageStream(userPromptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulatedText.append(delta)
                    onChunk(accumulatedText.toString())
                }
            }
            accumulatedText.toString()
        }
    }
}
