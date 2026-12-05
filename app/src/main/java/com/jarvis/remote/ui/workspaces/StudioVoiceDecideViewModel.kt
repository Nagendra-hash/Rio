package com.jarvis.remote.ui.workspaces

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.firestore.FirebaseFirestoreException
import com.jarvis.remote.ai.GeminiAiService
import com.jarvis.remote.data.JarvisRepository
import com.jarvis.remote.data.local.LocalImageStore
import com.jarvis.remote.data.model.DecisionRecordItem
import com.jarvis.remote.data.model.DocumentAnalysisItem
import com.jarvis.remote.data.model.GeneratedImageItem
import com.jarvis.remote.data.model.ImageStudioMode
import com.jarvis.remote.data.model.StorageMode
import com.jarvis.remote.data.model.VoiceMode
import com.jarvis.remote.data.model.VoiceRecordItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "WorkspaceVM"

data class ImageStudioState(
    val mode: ImageStudioMode = ImageStudioMode.CREATE,
    val aspectRatio: String = "1:1",
    val isGenerating: Boolean = false,
    val latestBitmap: Bitmap? = null,
    val latestPrompt: String = "",
    val errorMessage: String? = null
)

data class DocumentLabState(
    val selectedFileName: String? = null,
    val selectedMimeType: String? = null,
    val selectedBytes: ByteArray? = null,
    val isAnalyzing: Boolean = false,
    val activeResult: DocumentAnalysisItem? = null,
    val errorMessage: String? = null
)

data class VoiceWorkspaceState(
    val mode: VoiceMode = VoiceMode.ASSISTANT,
    val sourceLang: String = "Auto",
    val targetLang: String = "Spanish",
    val isProcessing: Boolean = false,
    val latestRecord: VoiceRecordItem? = null,
    val errorMessage: String? = null
)

data class DecideWorkspaceState(
    val isEvaluating: Boolean = false,
    val latestDecision: DecisionRecordItem? = null,
    val errorMessage: String? = null
)

class StudioVoiceDecideViewModel(
    private val repository: JarvisRepository,
    private val aiService: GeminiAiService,
    private val imageStore: LocalImageStore,
    private val storageMode: StorageMode,
    private val userId: String?
) : ViewModel() {

    private val _imageState = MutableStateFlow(ImageStudioState())
    val imageState: StateFlow<ImageStudioState> = _imageState.asStateFlow()

    private val _docState = MutableStateFlow(DocumentLabState())
    val docState: StateFlow<DocumentLabState> = _docState.asStateFlow()

    private val _voiceState = MutableStateFlow(VoiceWorkspaceState())
    val voiceState: StateFlow<VoiceWorkspaceState> = _voiceState.asStateFlow()

    private val _decideState = MutableStateFlow(DecideWorkspaceState())
    val decideState: StateFlow<DecideWorkspaceState> = _decideState.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    val savedImages: StateFlow<List<GeneratedImageItem>> = repository.observeImages(storageMode, userId)
        .catch { err -> handleStreamError(err) { _imageState.value = _imageState.value.copy(errorMessage = it) }; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedDocuments: StateFlow<List<DocumentAnalysisItem>> = repository.observeDocuments(storageMode, userId)
        .catch { err -> handleStreamError(err) { _docState.value = _docState.value.copy(errorMessage = it) }; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedVoices: StateFlow<List<VoiceRecordItem>> = repository.observeVoices(storageMode, userId)
        .catch { err -> handleStreamError(err) { _voiceState.value = _voiceState.value.copy(errorMessage = it) }; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedDecisions: StateFlow<List<DecisionRecordItem>> = repository.observeDecisions(storageMode, userId)
        .catch { err -> handleStreamError(err) { _decideState.value = _decideState.value.copy(errorMessage = it) }; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private fun handleStreamError(error: Throwable, onMessage: (String) -> Unit) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Stream error", root)
        onMessage(root.message ?: "Failed to sync data")
    }

    // ── Image Studio ──────────────────────────────────────────────────────────

    fun setImageMode(mode: ImageStudioMode) {
        _imageState.value = _imageState.value.copy(mode = mode, errorMessage = null)
    }

    fun setAspectRatio(ratio: String) {
        _imageState.value = _imageState.value.copy(aspectRatio = ratio)
    }

    fun dismissImageError() {
        _imageState.value = _imageState.value.copy(errorMessage = null)
    }

    fun generateImage(prompt: String, sourceBitmap: Bitmap?) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _imageState.value.isGenerating) return
        val mode = if (sourceBitmap != null) ImageStudioMode.EDIT else ImageStudioMode.CREATE
        val ratio = _imageState.value.aspectRatio

        viewModelScope.launch {
            _imageState.value = _imageState.value.copy(
                isGenerating = true,
                errorMessage = null
            )
            try {
                val bitmap = aiService.generateOrEditImage(
                    prompt = clean,
                    sourceBitmap = sourceBitmap,
                    aspectRatioLabel = ratio
                )
                val id = repository.generateSafeId("img")
                val fileName = imageStore.saveBitmap("$id.png", bitmap)
                val record = GeneratedImageItem(
                    id = id,
                    prompt = clean,
                    mode = mode,
                    aspectRatio = ratio,
                    localFileName = fileName,
                    createdAtMillis = System.currentTimeMillis()
                )
                repository.saveImage(storageMode, userId, record)
                _imageState.value = _imageState.value.copy(
                    isGenerating = false,
                    latestBitmap = bitmap,
                    latestPrompt = clean
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image generation timed out", e)
                _imageState.value = _imageState.value.copy(
                    isGenerating = false,
                    errorMessage = "Image generation timed out after 60 seconds. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                _imageState.value = _imageState.value.copy(
                    isGenerating = false,
                    errorMessage = e.localizedMessage ?: "Image generation failed."
                )
            }
        }
    }

    fun loadSavedImage(item: GeneratedImageItem) {
        viewModelScope.launch {
            val bmp = imageStore.loadBitmap(item.localFileName)
            if (bmp != null) {
                _imageState.value = _imageState.value.copy(
                    latestBitmap = bmp,
                    latestPrompt = item.prompt,
                    errorMessage = null
                )
            } else {
                _imageState.value = _imageState.value.copy(
                    errorMessage = "Image file is cached on the original device only."
                )
            }
        }
    }

    fun deleteImage(item: GeneratedImageItem) {
        viewModelScope.launch {
            imageStore.deleteBitmap(item.localFileName)
            repository.deleteImage(storageMode, userId, item.id)
        }
    }

    // ── Document Lab ──────────────────────────────────────────────────────────

    fun attachDocument(fileName: String, mimeType: String, bytes: ByteArray) {
        _docState.value = _docState.value.copy(
            selectedFileName = fileName,
            selectedMimeType = mimeType,
            selectedBytes = bytes,
            errorMessage = null
        )
    }

    fun dismissDocError() {
        _docState.value = _docState.value.copy(errorMessage = null)
    }

    fun analyzeAttachedDocument(question: String) {
        val state = _docState.value
        val fileName = state.selectedFileName ?: return
        val mimeType = state.selectedMimeType ?: "application/pdf"
        val bytes = state.selectedBytes ?: return
        val cleanQ = question.trim().ifBlank { "Summarize the key points and extract structured takeaways." }
        if (state.isAnalyzing) return

        viewModelScope.launch {
            _docState.value = state.copy(isAnalyzing = true, errorMessage = null)
            try {
                val result = aiService.analyzeDocument(
                    fileName = fileName,
                    mimeType = mimeType,
                    fileBytes = bytes,
                    userQuestion = cleanQ
                )
                val record = DocumentAnalysisItem(
                    id = repository.generateSafeId("doc"),
                    fileName = fileName,
                    mimeType = mimeType,
                    summary = result.summary,
                    keyPoints = result.keyPoints,
                    createdAtMillis = System.currentTimeMillis()
                )
                repository.saveDocument(storageMode, userId, record)
                _docState.value = _docState.value.copy(
                    isAnalyzing = false,
                    activeResult = record
                )
            } catch (e: TimeoutCancellationException) {
                _docState.value = _docState.value.copy(
                    isAnalyzing = false,
                    errorMessage = "Document analysis timed out. Please try a shorter query or smaller file."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Document analysis failed", e)
                _docState.value = _docState.value.copy(
                    isAnalyzing = false,
                    errorMessage = e.localizedMessage ?: "Failed to analyze document."
                )
            }
        }
    }

    fun selectDocumentRecord(item: DocumentAnalysisItem) {
        _docState.value = _docState.value.copy(activeResult = item, errorMessage = null)
    }

    fun deleteDocument(docId: String) {
        viewModelScope.launch {
            repository.deleteDocument(storageMode, userId, docId)
            if (_docState.value.activeResult?.id == docId) {
                _docState.value = _docState.value.copy(activeResult = null)
            }
        }
    }

    // ── Voice Workspace ───────────────────────────────────────────────────────

    fun setVoiceMode(mode: VoiceMode) {
        _voiceState.value = _voiceState.value.copy(mode = mode, errorMessage = null)
    }

    fun setLanguages(source: String, target: String) {
        _voiceState.value = _voiceState.value.copy(sourceLang = source, targetLang = target)
    }

    fun swapLanguages() {
        val current = _voiceState.value
        val nextSource = if (current.sourceLang == "Auto") "English" else current.targetLang
        val nextTarget = if (current.sourceLang == "Auto") "English" else current.sourceLang
        _voiceState.value = current.copy(sourceLang = nextSource, targetLang = nextTarget)
    }

    fun dismissVoiceError() {
        _voiceState.value = _voiceState.value.copy(errorMessage = null)
    }

    fun processAudioClip(
        audioBytes: ByteArray,
        mimeType: String,
        onSpokenOutput: (String, String) -> Unit
    ) {
        val state = _voiceState.value
        if (state.isProcessing) return
        viewModelScope.launch {
            _voiceState.value = state.copy(isProcessing = true, errorMessage = null)
            try {
                val result = aiService.processAudio(
                    audioBytes = audioBytes,
                    mimeType = mimeType,
                    mode = state.mode,
                    sourceLang = state.sourceLang,
                    targetLang = state.targetLang
                )
                val record = VoiceRecordItem(
                    id = repository.generateSafeId("vox"),
                    mode = state.mode,
                    sourceLang = state.sourceLang,
                    targetLang = state.targetLang,
                    inputTranscript = result.inputTranscript,
                    outputText = result.outputText,
                    createdAtMillis = System.currentTimeMillis()
                )
                repository.saveVoice(storageMode, userId, record)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    latestRecord = record
                )
                val speakLang = if (state.mode == VoiceMode.TRANSLATE) state.targetLang else "English"
                if (state.mode != VoiceMode.TRANSCRIBE) {
                    onSpokenOutput(result.outputText, speakLang)
                }
            } catch (e: TimeoutCancellationException) {
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    errorMessage = "Audio processing timed out. Please try a shorter clip."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio processing failed", e)
                _voiceState.value = _voiceState.value.copy(
                    isProcessing = false,
                    errorMessage = e.localizedMessage ?: "Audio processing failed."
                )
            }
        }
    }

    fun deleteVoice(voiceId: String) {
        viewModelScope.launch {
            repository.deleteVoice(storageMode, userId, voiceId)
            if (_voiceState.value.latestRecord?.id == voiceId) {
                _voiceState.value = _voiceState.value.copy(latestRecord = null)
            }
        }
    }

    // ── Decide Rubric Tool ────────────────────────────────────────────────────

    fun dismissDecideError() {
        _decideState.value = _decideState.value.copy(errorMessage = null)
    }

    fun runDecisionEvaluation(rubricName: String, criteria: List<String>, subject: String) {
        val cleanSubject = subject.trim()
        if (cleanSubject.isEmpty() || _decideState.value.isEvaluating) return
        val cleanCriteria = criteria.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf("Feasibility", "Impact", "Risk") }

        viewModelScope.launch {
            _decideState.value = _decideState.value.copy(isEvaluating = true, errorMessage = null)
            try {
                val result = aiService.evaluateRubric(
                    rubricName = rubricName.ifBlank { "Custom Rubric" },
                    criteriaList = cleanCriteria,
                    subject = cleanSubject
                )
                val record = DecisionRecordItem(
                    id = repository.generateSafeId("dec"),
                    rubricName = rubricName.ifBlank { "Custom Rubric" },
                    subject = cleanSubject,
                    verdict = result.verdict,
                    confidence = result.confidence,
                    rationale = result.rationale,
                    criteriaSummary = result.criteriaSummary,
                    createdAtMillis = System.currentTimeMillis()
                )
                repository.saveDecision(storageMode, userId, record)
                _decideState.value = _decideState.value.copy(
                    isEvaluating = false,
                    latestDecision = record
                )
            } catch (e: TimeoutCancellationException) {
                _decideState.value = _decideState.value.copy(
                    isEvaluating = false,
                    errorMessage = "Evaluation timed out. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Rubric evaluation failed", e)
                _decideState.value = _decideState.value.copy(
                    isEvaluating = false,
                    errorMessage = e.localizedMessage ?: "Evaluation failed."
                )
            }
        }
    }

    fun selectDecision(item: DecisionRecordItem) {
        _decideState.value = _decideState.value.copy(latestDecision = item, errorMessage = null)
    }

    fun deleteDecision(decisionId: String) {
        viewModelScope.launch {
            repository.deleteDecision(storageMode, userId, decisionId)
            if (_decideState.value.latestDecision?.id == decisionId) {
                _decideState.value = _decideState.value.copy(latestDecision = null)
            }
        }
    }

    // ── Local-to-Cloud Sync ───────────────────────────────────────────────────

    fun syncLocalRecordsToCloud() {
        viewModelScope.launch {
            _syncMessage.value = "Syncing local records to Firestore..."
            repository.syncLocalToCloud()
                .onSuccess { count ->
                    _syncMessage.value = "Synced $count local record(s) to Cloud Firestore."
                }
                .onFailure { err ->
                    _syncMessage.value = err.localizedMessage ?: "Cloud sync failed."
                }
        }
    }

    fun clearSyncMessage() {
        _syncMessage.value = null
    }

    companion object {
        fun provideFactory(
            repository: JarvisRepository,
            aiService: GeminiAiService,
            imageStore: LocalImageStore,
            storageMode: StorageMode,
            userId: String?
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                StudioVoiceDecideViewModel(repository, aiService, imageStore, storageMode, userId)
            }
        }
    }
}
