package com.jarvis.remote.ui.chat

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.firestore.FirebaseFirestoreException
import com.jarvis.remote.ai.GeminiAiService
import com.jarvis.remote.data.JarvisRepository
import com.jarvis.remote.data.model.ChatMessageItem
import com.jarvis.remote.data.model.ChatPersona
import com.jarvis.remote.data.model.ChatThreadItem
import com.jarvis.remote.data.model.MessageRole
import com.jarvis.remote.data.model.ModelTier
import com.jarvis.remote.data.model.StorageMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ChatViewModel"

data class ChatComposerState(
    val selectedThreadId: String? = null,
    val persona: ChatPersona = ChatPersona.RIO,
    val modelTier: ModelTier = ModelTier.BALANCED,
    val searchGrounded: Boolean = true,
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val repository: JarvisRepository,
    private val aiService: GeminiAiService,
    private val storageMode: StorageMode,
    private val userId: String?
) : ViewModel() {

    private val _composer = MutableStateFlow(ChatComposerState())
    val composer: StateFlow<ChatComposerState> = _composer.asStateFlow()

    val threads: StateFlow<List<ChatThreadItem>> = repository.observeThreads(storageMode, userId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing chat threads", root)
            _composer.value = _composer.value.copy(errorMessage = root.message ?: "Failed to load threads")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val messages: StateFlow<List<ChatMessageItem>> = _composer
        .flatMapLatest { state ->
            val tid = state.selectedThreadId
            if (tid.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                repository.observeMessages(storageMode, userId, tid)
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val root = firestoreError ?: error
                        Log.w(TAG, "Error observing messages", root)
                        _composer.value = _composer.value.copy(errorMessage = root.message ?: "Failed to load messages")
                        emit(emptyList())
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun selectThread(thread: ChatThreadItem) {
        _composer.value = _composer.value.copy(
            selectedThreadId = thread.id,
            persona = thread.persona,
            modelTier = thread.modelTier,
            searchGrounded = thread.searchGrounded,
            errorMessage = null
        )
    }

    fun startNewThread() {
        _composer.value = _composer.value.copy(
            selectedThreadId = null,
            streamingText = "",
            errorMessage = null
        )
    }

    fun setPersona(persona: ChatPersona) {
        _composer.value = _composer.value.copy(persona = persona)
    }

    fun setModelTier(tier: ModelTier) {
        _composer.value = _composer.value.copy(modelTier = tier)
    }

    fun toggleSearchGrounded() {
        _composer.value = _composer.value.copy(searchGrounded = !_composer.value.searchGrounded)
    }

    fun dismissError() {
        _composer.value = _composer.value.copy(errorMessage = null)
    }

    fun deleteThread(threadId: String) {
        viewModelScope.launch {
            repository.deleteThread(storageMode, userId, threadId).onFailure { err ->
                _composer.value = _composer.value.copy(errorMessage = err.localizedMessage ?: "Delete failed")
            }
            if (_composer.value.selectedThreadId == threadId) {
                _composer.value = _composer.value.copy(selectedThreadId = null)
            }
        }
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _composer.value.isStreaming) return

        viewModelScope.launch {
            val state = _composer.value
            val now = System.currentTimeMillis()
            val isNewThread = state.selectedThreadId == null
            val threadId = state.selectedThreadId ?: repository.generateSafeId("thr")
            val existingHistory = messages.value

            val threadTitle = if (isNewThread) {
                text.take(48)
            } else {
                threads.value.firstOrNull { it.id == threadId }?.title ?: text.take(48)
            }

            val threadItem = ChatThreadItem(
                id = threadId,
                title = threadTitle,
                persona = state.persona,
                modelTier = state.modelTier,
                searchGrounded = state.searchGrounded,
                lastMessagePreview = text.take(180),
                updatedAtMillis = now
            )

            _composer.value = state.copy(
                selectedThreadId = threadId,
                isStreaming = true,
                streamingText = "",
                errorMessage = null
            )

            repository.saveThread(storageMode, userId, threadItem, isUpdate = !isNewThread)
                .onFailure { err ->
                    _composer.value = _composer.value.copy(
                        errorMessage = err.localizedMessage ?: "Failed to save thread"
                    )
                }

            val userMsg = ChatMessageItem(
                id = repository.generateSafeId("msg"),
                threadId = threadId,
                role = MessageRole.USER,
                text = text,
                citations = emptyList(),
                createdAtMillis = now
            )
            repository.saveMessage(storageMode, userId, userMsg)

            try {
                val result = aiService.streamChatTurn(
                    historyMessages = existingHistory,
                    userPrompt = text,
                    persona = state.persona,
                    modelTier = state.modelTier,
                    searchGrounded = state.searchGrounded,
                    onDelta = { partial ->
                        _composer.value = _composer.value.copy(streamingText = partial)
                    }
                )
                val replyMsg = ChatMessageItem(
                    id = repository.generateSafeId("msg"),
                    threadId = threadId,
                    role = MessageRole.MODEL,
                    text = result.text,
                    citations = result.citations,
                    createdAtMillis = System.currentTimeMillis()
                )
                repository.saveMessage(storageMode, userId, replyMsg)
                repository.saveThread(
                    storageMode,
                    userId,
                    threadItem.copy(
                        lastMessagePreview = result.text.take(180),
                        updatedAtMillis = System.currentTimeMillis()
                    ),
                    isUpdate = true
                )
                _composer.value = _composer.value.copy(
                    isStreaming = false,
                    streamingText = ""
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat generation timed out", e)
                _composer.value = _composer.value.copy(
                    isStreaming = false,
                    streamingText = "",
                    errorMessage = "Response timed out. Please retry or switch to Flash-Lite."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat inference failed", e)
                _composer.value = _composer.value.copy(
                    isStreaming = false,
                    streamingText = "",
                    errorMessage = e.localizedMessage ?: "Gemini request failed."
                )
            }
        }
    }

    companion object {
        fun provideFactory(
            repository: JarvisRepository,
            aiService: GeminiAiService,
            storageMode: StorageMode,
            userId: String?
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChatViewModel(repository, aiService, storageMode, userId) }
        }
    }
}
