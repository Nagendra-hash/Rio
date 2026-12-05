package com.jarvis.remote.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.jarvis.remote.data.model.ChatMessageItem
import com.jarvis.remote.data.model.ChatPersona
import com.jarvis.remote.data.model.DecisionVerdict
import com.jarvis.remote.data.model.MessageRole
import com.jarvis.remote.data.model.ModelTier
import com.jarvis.remote.data.model.VoiceMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val IMAGE_MODEL = "gemini-nano-banana-2.1"

private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L
const val MAX_INLINE_MEDIA_BYTES = 18 * 1024 * 1024 // Stay safely below 20MB inline limit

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

data class ChatStreamResult(
    val text: String,
    val citations: List<String>
)

data class DocumentStructuredResult(
    val summary: String,
    val keyPoints: List<String>
)

data class VoiceStructuredResult(
    val inputTranscript: String,
    val outputText: String
)

data class RubricEvaluationResult(
    val verdict: DecisionVerdict,
    val confidence: Int,
    val rationale: String,
    val criteriaSummary: List<String>
)

class GeminiAiService {

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        preferFastOnly: Boolean = false,
        block: suspend (GenerativeModel) -> T
    ): T {
        if (preferFastOnly) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildTextModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String? = null,
        searchGrounded: Boolean = false,
        responseSchema: Schema? = null,
        maxTokens: Int? = null
    ): GenerativeModel {
        val config = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            if (responseSchema != null) {
                responseMimeType = "application/json"
                this.responseSchema = responseSchema
            }
            if (maxTokens != null) {
                maxOutputTokens = maxTokens
            }
        }
        val sysContent = systemInstructionText?.let { text -> content { text(text) } }
        val tools = if (searchGrounded) listOf(Tool.googleSearch()) else null
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = config,
            systemInstruction = sysContent,
            tools = tools
        )
    }

    // 1. Multi-turn Streaming Chat with Persona & Optional Google Search Grounding
    suspend fun streamChatTurn(
        historyMessages: List<ChatMessageItem>,
        userPrompt: String,
        persona: ChatPersona,
        modelTier: ModelTier,
        searchGrounded: Boolean,
        onDelta: (String) -> Unit
    ): ChatStreamResult {
        val primary by lazy {
            buildTextModel(
                modelName = PRIMARY_MODEL,
                level = ThinkingLevel.LOW,
                systemInstructionText = persona.systemPrompt,
                searchGrounded = searchGrounded
            )
        }
        val fallback by lazy {
            buildTextModel(
                modelName = FALLBACK_MODEL,
                level = ThinkingLevel.MINIMAL,
                systemInstructionText = persona.systemPrompt,
                searchGrounded = searchGrounded
            )
        }

        val chatHistory: List<Content> = historyMessages.takeLast(20).map { msg ->
            content(if (msg.role == MessageRole.USER) "user" else "model") {
                text(msg.text)
            }
        }

        return runWithFallback(
            primary = primary,
            fallback = fallback,
            preferFastOnly = (modelTier == ModelTier.FAST)
        ) { model ->
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            val citations = linkedSetOf<String>()
            chat.sendMessageStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onDelta(accumulated.toString())
                }
                chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                    val web = gChunk.web
                    val label = listOfNotNull(
                        web?.title?.takeIf { it.isNotBlank() },
                        web?.uri?.takeIf { it.isNotBlank() }
                    ).joinToString(" — ")
                    if (label.isNotBlank()) citations.add(label)
                }
            }
            val resultText = accumulated.toString().trim()
            if (resultText.isBlank()) error("Model returned an empty response.")
            ChatStreamResult(text = resultText, citations = citations.take(10))
        }
    }

    // 2. Document & File Analysis (PDF, DOCX, XLSX, PPTX, TXT, Images < 18MB)
    suspend fun analyzeDocument(
        fileName: String,
        mimeType: String,
        fileBytes: ByteArray,
        userQuestion: String
    ): DocumentStructuredResult {
        require(fileBytes.isNotEmpty()) { "Selected file is empty." }
        require(fileBytes.size <= MAX_INLINE_MEDIA_BYTES) {
            "File exceeds the 18 MB inline analysis limit. Please select a smaller file."
        }

        val docSchema = Schema.obj(
            properties = mapOf(
                "summary" to Schema.string(description = "Comprehensive answer or executive summary grounded in the document"),
                "keyPoints" to Schema.array(
                    items = Schema.string(),
                    description = "3 to 8 concise key findings or extracted facts from the file"
                )
            )
        )

        val primary by lazy {
            buildTextModel(
                modelName = PRIMARY_MODEL,
                level = ThinkingLevel.LOW,
                responseSchema = docSchema,
                maxTokens = 4096
            )
        }
        val fallback by lazy {
            buildTextModel(
                modelName = FALLBACK_MODEL,
                level = ThinkingLevel.MINIMAL,
                responseSchema = docSchema,
                maxTokens = 4096
            )
        }

        val prompt = content {
            inlineData(fileBytes, mimeType)
            text(
                "Analyze the attached file ($fileName, $mimeType). " +
                    "User request: $userQuestion. " +
                    "Ground every statement strictly in the document contents."
            )
        }

        val jsonText = runWithFallback(primary = primary, fallback = fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) error("Document analysis returned empty output.")

        val json = JSONObject(jsonText)
        val summary = json.optString("summary", "").trim()
            .ifBlank { error("Model returned an empty document summary.") }
        val pointsArr = json.optJSONArray("keyPoints")
        val keyPoints = buildList {
            if (pointsArr != null) {
                for (i in 0 until pointsArr.length()) {
                    val item = pointsArr.optString(i).trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }
        return DocumentStructuredResult(summary = summary, keyPoints = keyPoints)
    }

    // 3. Image Creation & Editing Studio (gemini-nano-banana-2.1)
    suspend fun generateOrEditImage(
        prompt: String,
        sourceBitmap: Bitmap?,
        aspectRatioLabel: String
    ): Bitmap {
        val model by lazy {
            Firebase.ai.generativeModel(
                modelName = IMAGE_MODEL,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.IMAGE)
                }
            )
        }

        val fullPrompt = if (aspectRatioLabel != "1:1" && sourceBitmap == null) {
            "$prompt (Compose framing for $aspectRatioLabel aspect ratio)"
        } else {
            prompt
        }

        val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            val response = if (sourceBitmap != null) {
                model.generateContent(
                    content {
                        image(sourceBitmap)
                        text(fullPrompt)
                    }
                )
            } else {
                model.generateContent(fullPrompt)
            }
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
        }
        return bitmap ?: error("No image was returned by Gemini Nano Banana 2.1.")
    }

    // 4. Voice Assistant, Audio Transcription, and Speech Translation
    suspend fun processAudio(
        audioBytes: ByteArray,
        mimeType: String,
        mode: VoiceMode,
        sourceLang: String,
        targetLang: String
    ): VoiceStructuredResult {
        require(audioBytes.isNotEmpty()) { "Audio clip is empty." }
        require(audioBytes.size <= MAX_INLINE_MEDIA_BYTES) {
            "Audio clip exceeds the 18 MB limit."
        }

        val voiceSchema = Schema.obj(
            properties = mapOf(
                "inputTranscript" to Schema.string(description = "Accurate verbatim transcript of the spoken audio"),
                "outputText" to Schema.string(description = "Assistant reply, cleaned transcript with summary, or target-language translation")
            )
        )

        val primary by lazy {
            buildTextModel(
                modelName = PRIMARY_MODEL,
                level = ThinkingLevel.LOW,
                responseSchema = voiceSchema,
                maxTokens = 4096
            )
        }
        val fallback by lazy {
            buildTextModel(
                modelName = FALLBACK_MODEL,
                level = ThinkingLevel.MINIMAL,
                responseSchema = voiceSchema,
                maxTokens = 4096
            )
        }

        val instruction = when (mode) {
            VoiceMode.ASSISTANT ->
                "Listen to the spoken audio. Put the exact transcript in inputTranscript, and put a helpful, natural spoken-style response from RIO in outputText."
            VoiceMode.TRANSCRIBE ->
                "Transcribe the audio accurately. Put the verbatim transcript in inputTranscript, and put a cleanly formatted transcript with brief key takeaways in outputText."
            VoiceMode.TRANSLATE ->
                "Listen to the spoken audio (source language hint: $sourceLang). Put the exact original transcript in inputTranscript, and put an idiomatic, natural translation into $targetLang in outputText."
        }

        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(instruction)
        }

        val jsonText = runWithFallback(primary = primary, fallback = fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) error("Audio processing returned empty output.")

        val json = JSONObject(jsonText)
        val transcript = json.optString("inputTranscript", "").trim()
        val output = json.optString("outputText", "").trim()
            .ifBlank { error("Audio processing returned no result text.") }
        return VoiceStructuredResult(inputTranscript = transcript, outputText = output)
    }

    // 5. Structured Rubric Scoring & Quick Decisions
    suspend fun evaluateRubric(
        rubricName: String,
        criteriaList: List<String>,
        subject: String
    ): RubricEvaluationResult {
        val decisionSchema = Schema.obj(
            properties = mapOf(
                "verdict" to Schema.enumeration(
                    values = listOf("PASS", "REVIEW", "FAIL"),
                    description = "Overall calibrated decision verdict"
                ),
                "confidence" to Schema.integer(description = "Confidence score from 0 to 100"),
                "rationale" to Schema.string(description = "Concise, objective justification for the verdict"),
                "criteriaSummary" to Schema.array(
                    items = Schema.string(),
                    description = "Per-criterion evaluation lines formatted as 'Criterion: Score/100 — short note'"
                )
            )
        )

        val primary by lazy {
            buildTextModel(
                modelName = PRIMARY_MODEL,
                level = ThinkingLevel.LOW,
                responseSchema = decisionSchema,
                maxTokens = 4096
            )
        }
        val fallback by lazy {
            buildTextModel(
                modelName = FALLBACK_MODEL,
                level = ThinkingLevel.MINIMAL,
                responseSchema = decisionSchema,
                maxTokens = 4096
            )
        }

        val formattedCriteria = criteriaList.joinToString("\n") { "- $it" }
        val promptText = """
            Evaluate the following subject strictly against the rubric below.
            Rubric: $rubricName
            Criteria:
            $formattedCriteria

            Subject to evaluate:
            $subject

            Provide a calibrated verdict (PASS, REVIEW, or FAIL), an integer confidence from 0 to 100,
            a clear rationale, and one scored line per criterion.
        """.trimIndent()

        val jsonText = runWithFallback(primary = primary, fallback = fallback) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptText).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) error("Rubric evaluation returned empty output.")

        val json = JSONObject(jsonText)
        val verdict = DecisionVerdict.fromRaw(json.optString("verdict", "REVIEW"))
        val confidence = json.optInt("confidence", 50).coerceIn(0, 100)
        val rationale = json.optString("rationale", "").trim()
            .ifBlank { "Evaluation completed." }
        val arr = json.optJSONArray("criteriaSummary")
        val summaryList = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val line = arr.optString(i).trim()
                    if (line.isNotBlank()) add(line)
                }
            }
        }
        return RubricEvaluationResult(
            verdict = verdict,
            confidence = confidence,
            rationale = rationale,
            criteriaSummary = summaryList
        )
    }
}
