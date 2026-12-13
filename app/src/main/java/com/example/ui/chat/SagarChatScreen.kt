package com.example.ui.chat

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ChatMessageEntity
import kotlinx.coroutines.launch

@Composable
fun SagarChatScreen(
    viewModel: ChatViewModel,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val allSessions by viewModel.allSessions.collectAsStateWithLifecycle()
    val filteredSessions by viewModel.filteredSessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val generationState by viewModel.generationState.collectAsStateWithLifecycle()
    val selectedPersona by viewModel.selectedPersona.collectAsStateWithLifecycle()
    val pendingImagePath by viewModel.pendingImagePath.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    val activeSessionTitle by remember(allSessions, activeSessionId) {
        derivedStateOf {
            allSessions.firstOrNull { it.id == activeSessionId }?.title
        }
    }

    val isGenerating = generationState is GenerationUiState.Thinking ||
        generationState is GenerationUiState.Streaming

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onImagePicked(uri)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { event ->
            when (event) {
                is ChatSnackbarEvent.SessionDeleted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = context.getString(R.string.deleted_chat_snackbar),
                        actionLabel = context.getString(R.string.undo),
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoDeleteSession()
                    } else {
                        viewModel.dismissDeletedBackup()
                    }
                }
                is ChatSnackbarEvent.Info -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp

        if (!isExpandedLayout) {
            BackHandler(enabled = drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }
        }

        val drawerBody: @Composable () -> Unit = {
            HistoryDrawerContent(
                sessions = filteredSessions,
                totalSessionCount = allSessions.size,
                activeSessionId = activeSessionId,
                searchQuery = searchQuery,
                onSearchQueryChange = viewModel::onSearchQueryChanged,
                onNewChat = {
                    viewModel.startNewChat()
                    if (!isExpandedLayout) {
                        scope.launch { drawerState.close() }
                    }
                },
                onSelectSession = { sessionId ->
                    viewModel.selectSession(sessionId)
                    if (!isExpandedLayout) {
                        scope.launch { drawerState.close() }
                    }
                },
                onRenameSession = viewModel::renameSession,
                onDeleteSession = viewModel::deleteSession,
                onClearAllHistory = {
                    viewModel.clearAllHistory()
                    if (!isExpandedLayout) {
                        scope.launch { drawerState.close() }
                    }
                }
            )
        }

        val mainContent: @Composable () -> Unit = {
            ChatWorkspaceScaffold(
                showMenuButton = !isExpandedLayout,
                activeTitle = activeSessionTitle,
                selectedPersona = selectedPersona,
                isDarkTheme = isDarkTheme,
                messages = messages,
                generationState = generationState,
                isGenerating = isGenerating,
                composerText = composerText,
                pendingImagePath = pendingImagePath,
                snackbarHostState = snackbarHostState,
                onOpenDrawer = {
                    keyboardController?.hide()
                    scope.launch { drawerState.open() }
                },
                onNewChat = viewModel::startNewChat,
                onSelectPersona = viewModel::selectPersona,
                onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
                onPromptClick = { prompt ->
                    keyboardController?.hide()
                    viewModel.sendMessage(promptOverride = prompt)
                },
                onRegenerate = viewModel::regenerateLastResponse,
                onRetry = viewModel::retryFailedTurn,
                onComposerTextChange = viewModel::onComposerTextChanged,
                onPickImage = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onClearImage = viewModel::clearPendingImage,
                onSend = {
                    keyboardController?.hide()
                    viewModel.sendMessage()
                },
                onStop = viewModel::stopGeneration
            )
        }

        if (isExpandedLayout) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(modifier = Modifier.width(320.dp)) {
                        drawerBody()
                    }
                },
                content = mainContent
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(316.dp)) {
                        drawerBody()
                    }
                },
                content = mainContent
            )
        }
    }
}

@Composable
private fun ChatWorkspaceScaffold(
    showMenuButton: Boolean,
    activeTitle: String?,
    selectedPersona: com.example.domain.ChatPersona,
    isDarkTheme: Boolean,
    messages: List<ChatMessageEntity>,
    generationState: GenerationUiState,
    isGenerating: Boolean,
    composerText: String,
    pendingImagePath: String?,
    snackbarHostState: SnackbarHostState,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onSelectPersona: (com.example.domain.ChatPersona) -> Unit,
    onToggleTheme: () -> Unit,
    onPromptClick: (String) -> Unit,
    onRegenerate: () -> Unit,
    onRetry: () -> Unit,
    onComposerTextChange: (String) -> Unit,
    onPickImage: () -> Unit,
    onClearImage: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    val listState = rememberLazyListState()
    val latestModelIndex = remember(messages) {
        messages.indexOfLast { it.role == ChatMessageEntity.ROLE_MODEL }
    }

    LaunchedEffect(messages.size, generationState) {
        val totalItems = messages.size +
            if (generationState is GenerationUiState.Thinking ||
                generationState is GenerationUiState.Streaming ||
                generationState is GenerationUiState.Error
            ) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            SagarTopBar(
                showMenuButton = showMenuButton,
                activeTitle = activeTitle,
                selectedPersona = selectedPersona,
                isDarkTheme = isDarkTheme,
                onOpenDrawer = onOpenDrawer,
                onNewChat = onNewChat,
                onSelectPersona = onSelectPersona,
                onToggleTheme = onToggleTheme
            )
        },
        bottomBar = {
            ChatComposer(
                text = composerText,
                pendingImagePath = pendingImagePath,
                isGenerating = isGenerating,
                onTextChange = onComposerTextChange,
                onPickImage = onPickImage,
                onClearImage = onClearImage,
                onSend = onSend,
                onStop = onStop
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (messages.isEmpty() && generationState is GenerationUiState.Idle) {
                WelcomeHeroView(
                    selectedPersona = selectedPersona,
                    onSelectPersona = onSelectPersona,
                    onPromptClick = onPromptClick,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                ) {
                    itemsIndexed(
                        items = messages,
                        key = { _, msg -> msg.id }
                    ) { index, message ->
                        ChatMessageBubble(
                            message = message,
                            isLatestModelMessage = index == latestModelIndex,
                            isGenerating = isGenerating,
                            onRegenerate = onRegenerate
                        )
                    }

                    when (val state = generationState) {
                        is GenerationUiState.Thinking -> {
                            item(key = "streaming_thinking") {
                                StreamingAssistantCard(
                                    isThinking = true,
                                    streamedText = ""
                                )
                            }
                        }
                        is GenerationUiState.Streaming -> {
                            item(key = "streaming_live") {
                                StreamingAssistantCard(
                                    isThinking = false,
                                    streamedText = state.text
                                )
                            }
                        }
                        is GenerationUiState.Error -> {
                            item(key = "error_banner") {
                                ErrorRetryCard(
                                    message = state.message,
                                    onRetry = onRetry
                                )
                            }
                        }
                        is GenerationUiState.Idle -> Unit
                    }
                }
            }
        }
    }
}
