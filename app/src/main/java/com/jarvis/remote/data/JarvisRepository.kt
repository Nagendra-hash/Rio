package com.jarvis.remote.data

import com.jarvis.remote.data.cloud.FirestoreJarvisRepository
import com.jarvis.remote.data.local.ChatMessageEntity
import com.jarvis.remote.data.local.ChatThreadEntity
import com.jarvis.remote.data.local.DecisionRecordEntity
import com.jarvis.remote.data.local.DocumentAnalysisEntity
import com.jarvis.remote.data.local.GeneratedImageEntity
import com.jarvis.remote.data.local.JarvisDao
import com.jarvis.remote.data.local.VoiceRecordEntity
import com.jarvis.remote.data.model.ChatMessageItem
import com.jarvis.remote.data.model.ChatThreadItem
import com.jarvis.remote.data.model.DecisionRecordItem
import com.jarvis.remote.data.model.DocumentAnalysisItem
import com.jarvis.remote.data.model.GeneratedImageItem
import com.jarvis.remote.data.model.StorageMode
import com.jarvis.remote.data.model.VoiceRecordItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Dual-storage repository uniting Local (Room SQLite) and Cloud (Firestore) modes.
 * Firestore queries and writes are strictly gated behind a non-blank authenticated UID.
 */
class JarvisRepository(
    private val dao: JarvisDao,
    private val cloud: FirestoreJarvisRepository
) {
    fun generateSafeId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    fun observeThreads(mode: StorageMode, userId: String?): Flow<List<ChatThreadItem>> {
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.observeThreads(userId)
        } else {
            dao.observeThreads().map { list -> list.map { it.toDomain() } }
        }
    }

    fun observeMessages(mode: StorageMode, userId: String?, threadId: String): Flow<List<ChatMessageItem>> {
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.observeMessages(userId, threadId)
        } else {
            dao.observeMessages(threadId).map { list -> list.map { it.toDomain() } }
        }
    }

    fun observeDocuments(mode: StorageMode, userId: String?): Flow<List<DocumentAnalysisItem>> {
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.observeDocuments(userId)
        } else {
            dao.observeDocuments().map { list -> list.map { it.toDomain() } }
        }
    }

    fun observeImages(mode: StorageMode, userId: String?): Flow<List<GeneratedImageItem>> {
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.observeImages(userId)
        } else {
            dao.observeImages().map { list -> list.map { it.toDomain() } }
        }
    }

    fun observeVoices(mode: StorageMode, userId: String?): Flow<List<VoiceRecordItem>> {
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.observeVoices(userId)
        } else {
            dao.observeVoices().map { list -> list.map { it.toDomain() } }
        }
    }

    fun observeDecisions(mode: StorageMode, userId: String?): Flow<List<DecisionRecordItem>> {
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.observeDecisions(userId)
        } else {
            dao.observeDecisions().map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun saveThread(mode: StorageMode, userId: String?, item: ChatThreadItem, isUpdate: Boolean): Result<Unit> {
        dao.upsertThread(
            ChatThreadEntity(
                id = item.id,
                title = item.title,
                persona = item.persona.name,
                modelTier = item.modelTier.name,
                searchGrounded = item.searchGrounded,
                lastMessagePreview = item.lastMessagePreview,
                updatedAtMillis = item.updatedAtMillis
            )
        )
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.createOrUpdateThread(item, isUpdate = isUpdate)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun saveMessage(mode: StorageMode, userId: String?, message: ChatMessageItem): Result<Unit> {
        dao.insertMessage(
            ChatMessageEntity(
                id = message.id,
                threadId = message.threadId,
                role = message.role.name,
                text = message.text,
                citations = message.citations,
                createdAtMillis = message.createdAtMillis
            )
        )
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.addMessage(message)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun deleteThread(mode: StorageMode, userId: String?, threadId: String): Result<Unit> {
        dao.deleteMessagesForThread(threadId)
        dao.deleteThread(threadId)
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.deleteThread(threadId)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun saveDocument(mode: StorageMode, userId: String?, item: DocumentAnalysisItem): Result<Unit> {
        dao.upsertDocument(
            DocumentAnalysisEntity(
                id = item.id,
                fileName = item.fileName,
                mimeType = item.mimeType,
                summary = item.summary,
                keyPoints = item.keyPoints,
                createdAtMillis = item.createdAtMillis
            )
        )
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.saveDocument(item)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun deleteDocument(mode: StorageMode, userId: String?, docId: String): Result<Unit> {
        dao.deleteDocument(docId)
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.deleteDocument(docId)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun saveImage(mode: StorageMode, userId: String?, item: GeneratedImageItem): Result<Unit> {
        dao.upsertImage(
            GeneratedImageEntity(
                id = item.id,
                prompt = item.prompt,
                mode = item.mode.name,
                aspectRatio = item.aspectRatio,
                localFileName = item.localFileName,
                createdAtMillis = item.createdAtMillis
            )
        )
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.saveImage(item)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun deleteImage(mode: StorageMode, userId: String?, imageId: String): Result<Unit> {
        dao.deleteImage(imageId)
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.deleteImage(imageId)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun saveVoice(mode: StorageMode, userId: String?, item: VoiceRecordItem): Result<Unit> {
        dao.upsertVoice(
            VoiceRecordEntity(
                id = item.id,
                mode = item.mode.name,
                sourceLang = item.sourceLang,
                targetLang = item.targetLang,
                inputTranscript = item.inputTranscript,
                outputText = item.outputText,
                createdAtMillis = item.createdAtMillis
            )
        )
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.saveVoice(item)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun deleteVoice(mode: StorageMode, userId: String?, voiceId: String): Result<Unit> {
        dao.deleteVoice(voiceId)
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.deleteVoice(voiceId)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun saveDecision(mode: StorageMode, userId: String?, item: DecisionRecordItem): Result<Unit> {
        dao.upsertDecision(
            DecisionRecordEntity(
                id = item.id,
                rubricName = item.rubricName,
                subject = item.subject,
                verdict = item.verdict.name,
                confidence = item.confidence,
                rationale = item.rationale,
                criteriaSummary = item.criteriaSummary,
                createdAtMillis = item.createdAtMillis
            )
        )
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.saveDecision(item)
        } else {
            Result.success(Unit)
        }
    }

    suspend fun deleteDecision(mode: StorageMode, userId: String?, decisionId: String): Result<Unit> {
        dao.deleteDecision(decisionId)
        return if (mode == StorageMode.CLOUD && !userId.isNullOrBlank()) {
            cloud.deleteDecision(decisionId)
        } else {
            Result.success(Unit)
        }
    }

    /** Uploads all locally cached Room records to the signed-in user's Cloud Firestore namespace. */
    suspend fun syncLocalToCloud(): Result<Int> {
        var syncedCount = 0
        for (threadEntity in dao.getAllThreadsOnce()) {
            val thread = threadEntity.toDomain()
            cloud.createOrUpdateThread(thread, isUpdate = false).onSuccess { syncedCount++ }
            for (msgEntity in dao.getMessagesOnce(thread.id)) {
                cloud.addMessage(msgEntity.toDomain())
            }
        }
        for (docEntity in dao.getAllDocumentsOnce()) {
            cloud.saveDocument(docEntity.toDomain()).onSuccess { syncedCount++ }
        }
        for (imgEntity in dao.getAllImagesOnce()) {
            cloud.saveImage(imgEntity.toDomain()).onSuccess { syncedCount++ }
        }
        for (voiceEntity in dao.getAllVoicesOnce()) {
            cloud.saveVoice(voiceEntity.toDomain()).onSuccess { syncedCount++ }
        }
        for (decisionEntity in dao.getAllDecisionsOnce()) {
            cloud.saveDecision(decisionEntity.toDomain()).onSuccess { syncedCount++ }
        }
        return Result.success(syncedCount)
    }
}
