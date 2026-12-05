package com.jarvis.remote.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.remote.data.model.ChatMessageItem
import com.jarvis.remote.data.model.ChatPersona
import com.jarvis.remote.data.model.MessageRole
import com.jarvis.remote.data.model.ModelTier
import com.jarvis.remote.ui.components.RioErrorBanner
import com.jarvis.remote.ui.components.RioGlassCard
import com.jarvis.remote.ui.components.RioHeroBanner
import com.jarvis.remote.ui.theme.RioBorder
import com.jarvis.remote.ui.theme.RioBorderAccent
import com.jarvis.remote.ui.theme.RioCyan
import com.jarvis.remote.ui.theme.RioCyanContainer
import com.jarvis.remote.ui.theme.RioPanel
import com.jarvis.remote.ui.theme.RioPanelElevated
import com.jarvis.remote.ui.theme.RioViolet
import com.jarvis.remote.ui.theme.RioVioletContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier
) {
    val composer by viewModel.composer.collectAsStateWithLifecycle()
    val threads by viewModel.threads.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var showThreadsSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, composer.streamingText.length) {
        val total = messages.size + if (composer.isStreaming) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp)
    ) {
        // Control strip: Threads, New Chat, Search Grounding, Speed Tier
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = false,
                onClick = { showThreadsSheet = true },
                label = { Text("Threads (${threads.size})") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "Thread history",
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("chat_threads_button")
            )
            FilterChip(
                selected = composer.searchGrounded,
                onClick = { viewModel.toggleSearchGrounded() },
                label = { Text("Search") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = "Google Search Grounding",
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = RioCyanContainer,
                    selectedLabelColor = RioCyan,
                    selectedLeadingIconColor = RioCyan
                ),
                modifier = Modifier.testTag("chat_search_grounding_toggle")
            )
            FilterChip(
                selected = composer.modelTier == ModelTier.FAST,
                onClick = {
                    val next = if (composer.modelTier == ModelTier.BALANCED) ModelTier.FAST else ModelTier.BALANCED
                    viewModel.setModelTier(next)
                },
                label = { Text(if (composer.modelTier == ModelTier.FAST) "Flash-Lite" else "Hydrogen") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "Switch Gemini model speed",
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = RioVioletContainer,
                    selectedLabelColor = RioViolet,
                    selectedLeadingIconColor = RioViolet
                ),
                modifier = Modifier.testTag("chat_model_tier_toggle")
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(
                onClick = { viewModel.startNewThread() },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("chat_new_thread_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "New conversation",
                    tint = RioViolet
                )
            }
        }

        // Persona Selector Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(ChatPersona.entries) { persona ->
                val selected = composer.persona == persona
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.setPersona(persona) },
                    label = { Text(persona.displayName) },
                    modifier = Modifier.testTag("persona_chip_${persona.name.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        AnimatedVisibility(visible = composer.errorMessage != null) {
            composer.errorMessage?.let { msg ->
                RioErrorBanner(
                    message = msg,
                    onDismiss = { viewModel.dismissError() },
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }

        // Conversation Thread or Empty Command State
        if (messages.isEmpty() && !composer.isStreaming) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                item {
                    RioHeroBanner(
                        title = "RIO Neural Command",
                        subtitle = "Streaming Gemini chat with live Google Search citations",
                        badge = "${composer.modelTier.modelId} · ${composer.persona.displayName}"
                    )
                }
                item {
                    Text(
                        text = "QUICK DIRECTIVES",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                val starters = listOf(
                    "Brief me on today's major AI and mobile engineering news",
                    "Design a clean architecture checklist for an offline-first Android app",
                    "Compare pros and trade-offs of SQLite vs Firestore for mobile sync"
                )
                items(starters) { prompt ->
                    RioGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.sendMessage(prompt) }
                            .testTag("chat_starter_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = RioViolet,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    ChatBubble(message = message)
                }
                if (composer.isStreaming) {
                    item(key = "streaming_bubble") {
                        ChatBubble(
                            message = ChatMessageItem(
                                id = "streaming",
                                threadId = composer.selectedThreadId.orEmpty(),
                                role = MessageRole.MODEL,
                                text = composer.streamingText.ifBlank { "Thinking..." },
                                citations = emptyList(),
                                createdAtMillis = System.currentTimeMillis()
                            ),
                            isStreaming = true
                        )
                    }
                }
            }
        }

        // Composer Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask RIO anything...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_message_input"),
                shape = RoundedCornerShape(16.dp),
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = RioPanelElevated,
                    unfocusedContainerColor = RioPanel,
                    focusedBorderColor = RioViolet,
                    unfocusedBorderColor = RioBorder
                )
            )
            FilledIconButton(
                onClick = {
                    val toSend = inputText
                    inputText = ""
                    viewModel.sendMessage(toSend)
                },
                enabled = inputText.isNotBlank() && !composer.isStreaming,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = RioViolet,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("chat_send_button")
            ) {
                if (composer.isStreaming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send message"
                    )
                }
            }
        }
    }

    if (showThreadsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showThreadsSheet = false },
            containerColor = RioPanel
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Saved Conversations",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = {
                            viewModel.startNewThread()
                            showThreadsSheet = false
                        }
                    ) {
                        Text("New Thread", color = RioCyan)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (threads.isEmpty()) {
                    Text(
                        text = "No conversations saved yet. Send a message to begin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.height(320.dp)
                    ) {
                        items(threads, key = { it.id }) { thread ->
                            RioGlassCard(
                                highlighted = thread.id == composer.selectedThreadId,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.selectThread(thread)
                                        showThreadsSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = thread.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = thread.lastMessagePreview.ifBlank { thread.persona.displayName },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteThread(thread.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete thread",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessageItem,
    isStreaming: Boolean = false
) {
    val isUser = message.role == MessageRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 18.dp
            ),
            color = if (isUser) RioVioletContainer else RioPanel,
            border = BorderStroke(
                width = 1.dp,
                color = if (isUser) RioBorderAccent else RioBorder
            )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isUser) "YOU" else "RIO",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) RioViolet else RioCyan,
                        fontWeight = FontWeight.Bold
                    )
                    if (isStreaming) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "STREAMING",
                            style = MaterialTheme.typography.labelSmall,
                            color = RioViolet
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (message.citations.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "GROUNDED SOURCES",
                        style = MaterialTheme.typography.labelSmall,
                        color = RioCyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    message.citations.forEach { citation ->
                        Box(
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(RioCyanContainer.copy(alpha = 0.7f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = citation,
                                style = MaterialTheme.typography.labelSmall,
                                color = RioCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
