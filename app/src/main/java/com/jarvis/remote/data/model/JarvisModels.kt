package com.jarvis.remote.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StorageMode(val label: String) {
    LOCAL("Local"),
    CLOUD("Cloud Sync");

    companion object {
        fun fromRaw(raw: String?): StorageMode =
            entries.firstOrNull { it.name == raw } ?: LOCAL
    }
}

enum class ModelTier(val label: String, val modelId: String) {
    BALANCED("Gemini 4 Hydrogen", "gemini-4-hydrogen"),
    FAST("Gemini 3.5 Flash-Lite", "gemini-3.5-flash-lite");

    companion object {
        fun fromRaw(raw: String?): ModelTier =
            entries.firstOrNull { it.name == raw } ?: BALANCED
    }
}

enum class ChatPersona(val displayName: String, val systemPrompt: String) {
    RIO(
        "RIO Assistant",
        "You are RIO, a sharp, concise personal AI command-center assistant. Give clear, actionable answers with crisp structure."
    ),
    ANALYST(
        "Deep Analyst",
        "You are a rigorous analytical strategist. Break down complex problems into verified facts, trade-offs, risks, and clear recommendations."
    ),
    ARCHITECT(
        "Code Architect",
        "You are a senior software architect. Provide clean, production-grade technical guidance, edge-case analysis, and idiomatic code."
    ),
    BRIEF(
        "Fast Brief",
        "Respond with high-density executive bullet points in under 120 words unless more detail is explicitly requested."
    );

    companion object {
        fun fromRaw(raw: String?): ChatPersona =
            entries.firstOrNull { it.name == raw } ?: RIO
    }
}

enum class MessageRole {
    USER, MODEL;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: USER
    }
}

enum class ImageStudioMode {
    CREATE, EDIT;

    companion object {
        fun fromRaw(raw: String?): ImageStudioMode =
            entries.firstOrNull { it.name == raw } ?: CREATE
    }
}

enum class VoiceMode(val label: String) {
    ASSISTANT("Voice Chat"),
    TRANSCRIBE("Transcribe"),
    TRANSLATE("Translate");

    companion object {
        fun fromRaw(raw: String?): VoiceMode =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class DecisionVerdict {
    PASS, REVIEW, FAIL;

    companion object {
        fun fromRaw(raw: String?): DecisionVerdict =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: REVIEW
    }
}

// Unified UI domain models (used across both Local Room and Cloud Firestore)

data class ChatThreadItem(
    val id: String,
    val title: String,
    val persona: ChatPersona,
    val modelTier: ModelTier,
    val searchGrounded: Boolean,
    val lastMessagePreview: String,
    val updatedAtMillis: Long
)

data class ChatMessageItem(
    val id: String,
    val threadId: String,
    val role: MessageRole,
    val text: String,
    val citations: List<String>,
    val createdAtMillis: Long
)

data class DocumentAnalysisItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val summary: String,
    val keyPoints: List<String>,
    val createdAtMillis: Long
)

data class GeneratedImageItem(
    val id: String,
    val prompt: String,
    val mode: ImageStudioMode,
    val aspectRatio: String,
    val localFileName: String,
    val createdAtMillis: Long
)

data class VoiceRecordItem(
    val id: String,
    val mode: VoiceMode,
    val sourceLang: String,
    val targetLang: String,
    val inputTranscript: String,
    val outputText: String,
    val createdAtMillis: Long
)

data class DecisionRecordItem(
    val id: String,
    val rubricName: String,
    val subject: String,
    val verdict: DecisionVerdict,
    val confidence: Int,
    val rationale: String,
    val criteriaSummary: List<String>,
    val createdAtMillis: Long
)

// Canonical Firestore DTOs (@Keep + @IgnoreExtraProperties + @DocumentId + defaults + nullable @ServerTimestamp)

@Keep
@IgnoreExtraProperties
data class ChatThreadDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val persona: String = ChatPersona.RIO.name,
    val modelTier: String = ModelTier.BALANCED.name,
    val searchGrounded: Boolean = true,
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): ChatThreadItem = ChatThreadItem(
        id = id,
        title = title.ifBlank { "Untitled Thread" },
        persona = ChatPersona.fromRaw(persona),
        modelTier = ModelTier.fromRaw(modelTier),
        searchGrounded = searchGrounded,
        lastMessagePreview = lastMessagePreview,
        updatedAtMillis = (updatedAt ?: createdAt)?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class ChatMessageDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val threadId: String = "",
    val role: String = MessageRole.USER.name,
    val text: String = "",
    val citations: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toDomain(): ChatMessageItem = ChatMessageItem(
        id = id,
        threadId = threadId,
        role = MessageRole.fromRaw(role),
        text = text,
        citations = citations,
        createdAtMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class DocumentAnalysisDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toDomain(): DocumentAnalysisItem = DocumentAnalysisItem(
        id = id,
        fileName = fileName,
        mimeType = mimeType,
        summary = summary,
        keyPoints = keyPoints,
        createdAtMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class GeneratedImageDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val prompt: String = "",
    val mode: String = ImageStudioMode.CREATE.name,
    val aspectRatio: String = "1:1",
    val localFileName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toDomain(): GeneratedImageItem = GeneratedImageItem(
        id = id,
        prompt = prompt,
        mode = ImageStudioMode.fromRaw(mode),
        aspectRatio = aspectRatio,
        localFileName = localFileName,
        createdAtMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class VoiceRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mode: String = VoiceMode.ASSISTANT.name,
    val sourceLang: String = "Auto",
    val targetLang: String = "English",
    val inputTranscript: String = "",
    val outputText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toDomain(): VoiceRecordItem = VoiceRecordItem(
        id = id,
        mode = VoiceMode.fromRaw(mode),
        sourceLang = sourceLang,
        targetLang = targetLang,
        inputTranscript = inputTranscript,
        outputText = outputText,
        createdAtMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class DecisionRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val rubricName: String = "",
    val subject: String = "",
    val verdict: String = DecisionVerdict.REVIEW.name,
    val confidence: Long = 50L,
    val rationale: String = "",
    val criteriaSummary: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toDomain(): DecisionRecordItem = DecisionRecordItem(
        id = id,
        rubricName = rubricName,
        subject = subject,
        verdict = DecisionVerdict.fromRaw(verdict),
        confidence = confidence.toInt().coerceIn(0, 100),
        rationale = rationale,
        criteriaSummary = criteriaSummary,
        createdAtMillis = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}
