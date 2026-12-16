package com.nook.chat.ui.chat

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nook.chat.R
import com.nook.chat.a2ui.A2uiAction
import com.nook.chat.a2ui.ResponseParser
import com.nook.chat.domain.Role
import com.nook.chat.llm.EngineStatus
import com.nook.chat.ui.drawer.ChatHistoryDrawer
import java.io.File
import java.util.UUID
import kotlinx.coroutines.launch

/** Everything the chat screen can ask the ViewModel to do. */
data class ChatActions(
    val onSend: (String) -> Unit = {},
    val onStop: () -> Unit = {},
    val onNewChat: () -> Unit = {},
    val onSelectConversation: (Long) -> Unit = {},
    val onDeleteConversation: (Long) -> Unit = {},
    val onPickImage: () -> Unit = {},
    val onTakePhoto: () -> Unit = {},
    val onRemoveImage: () -> Unit = {},
    val onA2uiAction: (A2uiAction) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
)

@Composable
fun ChatRoute(viewModel: ChatViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.attachImage(it.toString()) }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = cameraUri
        if (saved && uri != null) viewModel.attachImage(uri)
        cameraUri = null
    }

    ChatScreen(
        state = state,
        actions = ChatActions(
            onSend = viewModel::send,
            onStop = viewModel::stop,
            onNewChat = viewModel::newChat,
            onSelectConversation = viewModel::selectConversation,
            onDeleteConversation = viewModel::deleteConversation,
            onPickImage = {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onTakePhoto = {
                val uri = newCameraUri(context)
                cameraUri = uri.toString()
                takePhoto.launch(uri)
            },
            onRemoveImage = viewModel::removePendingImage,
            onA2uiAction = viewModel::onA2uiAction,
            onDismissError = viewModel::dismissError,
            onRetryLoad = viewModel::retryLoad,
        ),
    )
}

private fun newCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "${UUID.randomUUID()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(state: ChatUiState, actions: ChatActions) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    fun closeDrawerThen(block: () -> Unit) {
        block()
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatHistoryDrawer(
                conversations = state.conversations,
                activeConversationId = state.activeConversationId,
                onNewChat = { closeDrawerThen(actions.onNewChat) },
                onSelect = { id -> closeDrawerThen { actions.onSelectConversation(id) } },
                onDelete = actions.onDeleteConversation,
            )
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = state.activeTitle ?: stringResource(R.string.chat_new),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            EngineStatusLabel(state.engineStatus)
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("open_drawer"),
                        ) {
                            Icon(painterResource(R.drawable.ic_menu), contentDescription = stringResource(R.string.chat_open_history))
                        }
                    },
                    actions = {
                        IconButton(onClick = actions.onNewChat, modifier = Modifier.testTag("top_new_chat")) {
                            Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.chat_new))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding(),
            ) {
                if (state.messages.isEmpty() && state.streaming == null) {
                    EmptyChat(
                        onSuggestion = actions.onSend,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    MessageList(state, actions.onA2uiAction, Modifier.weight(1f))
                }
                (state.engineStatus as? EngineStatus.Failed)?.let {
                    Banner(stringResource(R.string.status_failed) + ": " + it.message, stringResource(R.string.chat_retry_load), actions.onRetryLoad)
                }
                state.error?.let { Banner(it, stringResource(R.string.error_dismiss), actions.onDismissError) }
                ChatInputBar(
                    isGenerating = state.isGenerating,
                    pendingImagePath = state.pendingImagePath,
                    isImportingImage = state.isImportingImage,
                    onSend = actions.onSend,
                    onStop = actions.onStop,
                    onPickImage = actions.onPickImage,
                    onTakePhoto = actions.onTakePhoto,
                    onRemoveImage = actions.onRemoveImage,
                )
            }
        }
    }
}

@Composable
private fun MessageList(state: ChatUiState, onA2uiAction: (A2uiAction) -> Unit, modifier: Modifier) {
    val listState = rememberLazyListState()
    // Parse every reply once per change, hiding cards that repeat an earlier one in this chat.
    val thread = remember(state.messages) {
        val assistant = state.messages.filter { it.role == Role.ASSISTANT }
        val (parsed, seen) = ResponseParser.parseThread(assistant.map { it.text })
        assistant.map { it.id }.zip(parsed).toMap() to seen
    }
    val itemCount = state.messages.size + if (state.streaming != null) 1 else 0
    val streamLength = state.streaming?.text?.length ?: 0

    // Follow the conversation: animate for new messages, jump while tokens stream in.
    LaunchedEffect(itemCount) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }
    LaunchedEffect(streamLength) {
        if (state.streaming != null && itemCount > 0 && !listState.isAwayFromBottom()) {
            listState.scrollBy(100_000f) // clamped to the end of the list
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().testTag("message_list"),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        items(state.messages, key = { it.id }) { message ->
            MessageItem(message, onA2uiAction, segments = thread.first[message.id])
        }
        state.streaming?.let { reply ->
            item(key = "streaming") {
                AssistantMessage(
                    text = reply.text,
                    streaming = true,
                    onA2uiAction = onA2uiAction,
                    hideSignatures = thread.second,
                )
            }
        }
    }
}

/** True when the user has scrolled up; then streaming shouldn't pull them back down. */
private fun LazyListState.isAwayFromBottom(): Boolean {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return false
    return last.index < info.totalItemsCount - 1
}

@Composable
private fun EngineStatusLabel(status: EngineStatus) {
    val text = when (status) {
        EngineStatus.Idle -> stringResource(R.string.status_idle)
        EngineStatus.Loading -> stringResource(R.string.status_loading)
        is EngineStatus.Ready -> stringResource(R.string.status_ready, status.backend)
        is EngineStatus.Failed -> stringResource(R.string.status_failed)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("engine_status"),
    )
}

@Composable
private fun EmptyChat(onSuggestion: (String) -> Unit, modifier: Modifier = Modifier) {
    val suggestions = listOf(
        stringResource(R.string.suggestion_1),
        stringResource(R.string.suggestion_2),
        stringResource(R.string.suggestion_3),
    )
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("empty_chat"),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.chat_empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.chat_empty_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            suggestions.forEach { suggestion ->
                OutlinedCard(onClick = { onSuggestion(suggestion) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        suggestion,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Banner(message: String, actionLabel: String, onAction: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("error_banner"),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}
