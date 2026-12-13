package com.example.ui.chat

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.ChatRepository
import com.example.data.DeletedSessionBackup
import com.example.data.ai.SagarAiService
import com.example.data.local.ChatImageStorage
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.SagarDatabase
import com.example.domain.ChatPersona
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ChatViewModel"

sealed interface GenerationUiState {
    data object Idle : GenerationUiState
    data object Thinking : GenerationUiState
    data class Streaming(val text: String) : GenerationUiState
    data class Error(val message: String, val failedPrompt: String, val failedImagePath: String?) :
        GenerationUiState
}

sealed interface ChatSnackbarEvent {
    data class SessionDeleted(val title: String) : ChatSnackbarEvent
    data class Info(val message: String) : ChatSnackbarEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: ChatRepository by lazy {
        val db = SagarDatabase.getInstance(application)
        ChatRepository(
            chatDao = db.chatDao(),
            imageStorage = ChatImageStorage(application),
            aiService = SagarAiService()
        )
    }

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _pendingImagePath = MutableStateFlow<String?>(null)
    val pendingImagePath: StateFlow<String?> = _pendingImagePath.asStateFlow()

    private val _selectedPersona = MutableStateFlow(ChatPersona.BALANCED)
    val selectedPersona: StateFlow<ChatPersona> = _selectedPersona.asStateFlow()

    private val _generationState = MutableStateFlow<GenerationUiState>(GenerationUiState.Idle)
    val generationState: StateFlow<GenerationUiState> = _generationState.asStateFlow()

    private val _isDarkThemeOverride = MutableStateFlow<Boolean?>(null)
    val isDarkThemeOverride: StateFlow<Boolean?> = _isDarkThemeOverride.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<ChatSnackbarEvent>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<ChatSnackbarEvent> = _snackbarEvents.asSharedFlow()

    val allSessions: StateFlow<List<ChatSessionEntity>> = repository.observeSessions()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val filteredSessions: StateFlow<List<ChatSessionEntity>> = combine(
        allSessions,
        _searchQuery
    ) { sessions, query ->
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            sessions
        } else {
            sessions.filter { session ->
                session.title.contains(trimmed, ignoreCase = true) ||
                    session.previewText.contains(trimmed, ignoreCase = true)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val messages: StateFlow<List<ChatMessageEntity>> = _activeSessionId
        .flatMapLatest { sessionId ->
            if (sessionId == null) {
                flowOf(emptyList())
            } else {
                repository.observeMessages(sessionId)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private var activeGenerationJob: Job? = null
    private var latestStreamedText: String = ""
    private var lastDeletedBackup: DeletedSessionBackup? = null

    fun onComposerTextChanged(newText: String) {
        _composerText.value = newText
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
    }

    fun toggleTheme(currentlyDark: Boolean) {
        _isDarkThemeOverride.value = !currentlyDark
    }

    fun selectPersona(persona: ChatPersona) {
        _selectedPersona.value = persona
        val currentSessionId = _activeSessionId.value ?: return
        viewModelScope.launch {
            repository.updateSessionPersona(currentSessionId, persona)
        }
    }

    fun onImagePicked(uri: Uri) {
        viewModelScope.launch {
            val savedPath = repository.persistPickedImage(uri)
            if (savedPath != null) {
                _pendingImagePath.value = savedPath
            } else {
                _snackbarEvents.tryEmit(
                    ChatSnackbarEvent.Info(
                        getApplication<Application>().getString(R.string.error_image_load)
                    )
                )
            }
        }
    }

    fun clearPendingImage() {
        _pendingImagePath.value = null
    }

    fun startNewChat() {
        cancelCurrentGeneration(savePartial = false)
        _activeSessionId.value = null
        _pendingImagePath.value = null
        _generationState.value = GenerationUiState.Idle
    }

    fun selectSession(sessionId: String) {
        if (_activeSessionId.value == sessionId) return
        cancelCurrentGeneration(savePartial = false)
        _activeSessionId.value = sessionId
        _pendingImagePath.value = null
        _generationState.value = GenerationUiState.Idle
        viewModelScope.launch {
            val session = repository.getSession(sessionId)
            if (session != null) {
                _selectedPersona.value = ChatPersona.fromId(session.personaId)
            }
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameSession(sessionId, newTitle)
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            val previousBackup = lastDeletedBackup
            if (previousBackup != null) {
                repository.finalizeDeletedSessionCleanup(previousBackup)
                lastDeletedBackup = null
            }

            if (_activeSessionId.value == sessionId) {
                cancelCurrentGeneration(savePartial = false)
                _activeSessionId.value = null
                _generationState.value = GenerationUiState.Idle
            }

            val backup = repository.deleteSessionWithBackup(sessionId)
            if (backup != null) {
                lastDeletedBackup = backup
                _snackbarEvents.tryEmit(ChatSnackbarEvent.SessionDeleted(backup.session.title))
            }
        }
    }

    fun undoDeleteSession() {
        val backup = lastDeletedBackup ?: return
        lastDeletedBackup = null
        viewModelScope.launch {
            repository.restoreSession(backup)
            _activeSessionId.value = backup.session.id
            _selectedPersona.value = ChatPersona.fromId(backup.session.personaId)
        }
    }

    fun dismissDeletedBackup() {
        val backup = lastDeletedBackup ?: return
        lastDeletedBackup = null
        viewModelScope.launch {
            repository.finalizeDeletedSessionCleanup(backup)
        }
    }

    fun clearAllHistory() {
        cancelCurrentGeneration(savePartial = false)
        lastDeletedBackup = null
        _activeSessionId.value = null
        _pendingImagePath.value = null
        _generationState.value = GenerationUiState.Idle
        viewModelScope.launch {
            repository.clearAllHistory()
        }
    }

    fun sendMessage(promptOverride: String? = null) {
        val currentState = _generationState.value
        if (currentState is GenerationUiState.Thinking || currentState is GenerationUiState.Streaming) {
            return
        }

        val rawPrompt = (promptOverride ?: _composerText.value).trim()
        val attachedImagePath = if (promptOverride == null) _pendingImagePath.value else null
        if (rawPrompt.isEmpty() && attachedImagePath == null) return

        val effectivePrompt = rawPrompt.ifEmpty { "Please analyze this image." }
        if (promptOverride == null) {
            _composerText.value = ""
            _pendingImagePath.value = null
        }

        launchInference(
            promptText = effectivePrompt,
            imagePath = attachedImagePath,
            saveUserTurn = true
        )
    }

    fun retryFailedTurn() {
        val errorState = _generationState.value as? GenerationUiState.Error ?: return
        launchInference(
            promptText = errorState.failedPrompt,
            imagePath = errorState.failedImagePath,
            saveUserTurn = false
        )
    }

    fun regenerateLastResponse() {
        val sessionId = _activeSessionId.value ?: return
        val currentState = _generationState.value
        if (currentState is GenerationUiState.Thinking || currentState is GenerationUiState.Streaming) {
            return
        }
        viewModelScope.launch {
            val sessionMessages = repository.getMessagesOnce(sessionId)
            val lastUserMsg = sessionMessages.lastOrNull { it.role == ChatMessageEntity.ROLE_USER }
                ?: return@launch
            val lastModelMsg = sessionMessages.lastOrNull()
            if (lastModelMsg != null && lastModelMsg.role == ChatMessageEntity.ROLE_MODEL) {
                repository.deleteMessage(lastModelMsg.id)
            }
            launchInference(
                promptText = lastUserMsg.text,
                imagePath = lastUserMsg.imagePath,
                saveUserTurn = false
            )
        }
    }

    fun stopGeneration() {
        cancelCurrentGeneration(savePartial = true)
    }

    private fun cancelCurrentGeneration(savePartial: Boolean) {
        val job = activeGenerationJob
        activeGenerationJob = null
        val partial = latestStreamedText
        latestStreamedText = ""
        job?.cancel()
        val sessionId = _activeSessionId.value
        if (savePartial && partial.isNotBlank() && sessionId != null) {
            viewModelScope.launch {
                repository.saveModelMessage(sessionId, partial)
            }
        }
        _generationState.value = GenerationUiState.Idle
    }

    private fun launchInference(
        promptText: String,
        imagePath: String?,
        saveUserTurn: Boolean
    ) {
        activeGenerationJob?.cancel()
        latestStreamedText = ""
        val persona = _selectedPersona.value

        activeGenerationJob = viewModelScope.launch {
            _generationState.value = GenerationUiState.Thinking
            var sessionId = _activeSessionId.value
            try {
                val isFirstMessage = sessionId == null ||
                    repository.getMessagesOnce(sessionId).isEmpty()

                val session = repository.createOrEnsureSession(
                    existingSessionId = sessionId,
                    firstPrompt = promptText,
                    persona = persona
                )
                sessionId = session.id
                _activeSessionId.value = sessionId

                val priorMessages = repository.getMessagesOnce(sessionId)

                val historyForAi = if (saveUserTurn) {
                    repository.saveUserMessage(
                        sessionId = sessionId,
                        text = promptText,
                        imagePath = imagePath,
                        isFirstMessage = isFirstMessage
                    )
                    priorMessages
                } else {
                    // Exclude the latest user turn so it is passed as the active sendMessageStream turn.
                    val lastUserIdx = priorMessages.indexOfLast {
                        it.role == ChatMessageEntity.ROLE_USER
                    }
                    if (lastUserIdx >= 0) priorMessages.take(lastUserIdx) else priorMessages
                }

                val fullReply = repository.streamAssistantReply(
                    persona = persona,
                    priorMessages = historyForAi,
                    latestPrompt = promptText,
                    latestImagePath = imagePath
                ) { accumulated ->
                    latestStreamedText = accumulated
                    _generationState.value = GenerationUiState.Streaming(accumulated)
                }

                latestStreamedText = ""
                if (fullReply.isNotBlank()) {
                    repository.saveModelMessage(sessionId = sessionId, text = fullReply)
                    _generationState.value = GenerationUiState.Idle
                } else {
                    _generationState.value = GenerationUiState.Error(
                        message = getApplication<Application>().getString(R.string.error_empty_response),
                        failedPrompt = promptText,
                        failedImagePath = imagePath
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Sagar AI inference timed out after fallback", e)
                _generationState.value = GenerationUiState.Error(
                    message = getApplication<Application>().getString(R.string.error_timeout),
                    failedPrompt = promptText,
                    failedImagePath = imagePath
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Sagar AI inference failed", e)
                _generationState.value = GenerationUiState.Error(
                    message = e.localizedMessage
                        ?: getApplication<Application>().getString(R.string.error_generic),
                    failedPrompt = promptText,
                    failedImagePath = imagePath
                )
            } finally {
                activeGenerationJob = null
            }
        }
    }
}
