package com.jarvis.remote.data.cloud

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.jarvis.remote.R
import com.jarvis.remote.data.model.ChatMessageDoc
import com.jarvis.remote.data.model.ChatMessageItem
import com.jarvis.remote.data.model.ChatThreadDoc
import com.jarvis.remote.data.model.ChatThreadItem
import com.jarvis.remote.data.model.DecisionRecordDoc
import com.jarvis.remote.data.model.DecisionRecordItem
import com.jarvis.remote.data.model.DocumentAnalysisDoc
import com.jarvis.remote.data.model.DocumentAnalysisItem
import com.jarvis.remote.data.model.GeneratedImageDoc
import com.jarvis.remote.data.model.GeneratedImageItem
import com.jarvis.remote.data.model.VoiceRecordDoc
import com.jarvis.remote.data.model.VoiceRecordItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreJarvisRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Sign-In is required for Cloud Sync.")

    private fun <T> observeScoped(
        userId: String,
        path: String,
        source: Flow<T>
    ): Flow<T> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        emitAll(
            source.catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(toLog, OperationType.LIST, path)
                }
                throw error
            }
        )
    }

    fun observeThreads(userId: String): Flow<List<ChatThreadItem>> {
        val path = "users/$userId/threads"
        return observeScoped(
            userId = userId,
            path = path,
            source = db.collection("users").document(userId).collection("threads")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatThreadDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.toDomain() }
                }
        )
    }

    fun observeMessages(userId: String, threadId: String): Flow<List<ChatMessageItem>> {
        val path = "users/$userId/threads/$threadId/messages"
        return observeScoped(
            userId = userId,
            path = path,
            source = db.collection("users").document(userId)
                .collection("threads").document(threadId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.toDomain() }
                }
        )
    }

    fun observeDocuments(userId: String): Flow<List<DocumentAnalysisItem>> {
        val path = "users/$userId/documents"
        return observeScoped(
            userId = userId,
            path = path,
            source = db.collection("users").document(userId).collection("documents")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DocumentAnalysisDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.toDomain() }
                }
        )
    }

    fun observeImages(userId: String): Flow<List<GeneratedImageItem>> {
        val path = "users/$userId/images"
        return observeScoped(
            userId = userId,
            path = path,
            source = db.collection("users").document(userId).collection("images")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GeneratedImageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.toDomain() }
                }
        )
    }

    fun observeVoices(userId: String): Flow<List<VoiceRecordItem>> {
        val path = "users/$userId/voices"
        return observeScoped(
            userId = userId,
            path = path,
            source = db.collection("users").document(userId).collection("voices")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(VoiceRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.toDomain() }
                }
        )
    }

    fun observeDecisions(userId: String): Flow<List<DecisionRecordItem>> {
        val path = "users/$userId/decisions"
        return observeScoped(
            userId = userId,
            path = path,
            source = db.collection("users").document(userId).collection("decisions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DecisionRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .map { it.toDomain() }
                }
        )
    }

    suspend fun createOrUpdateThread(item: ChatThreadItem, isUpdate: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/threads/${item.id}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("threads").document(item.id)
            docPath = ref.path
            val safeTitle = item.title.trim().ifBlank { "New Thread" }.take(140)
            val safePreview = item.lastMessagePreview.trim().take(300)
            if (isUpdate) {
                ref.update(
                    mapOf(
                        "title" to safeTitle,
                        "persona" to item.persona.name,
                        "modelTier" to item.modelTier.name,
                        "searchGrounded" to item.searchGrounded,
                        "lastMessagePreview" to safePreview,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "title" to safeTitle,
                        "persona" to item.persona.name,
                        "modelTier" to item.modelTier.name,
                        "searchGrounded" to item.searchGrounded,
                        "lastMessagePreview" to safePreview,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isUpdate) OperationType.UPDATE else OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addMessage(message: ChatMessageItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/threads/${message.threadId}/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("threads").document(message.threadId)
                .collection("messages").document(message.id)
            docPath = ref.path
            val safeText = message.text.trim().ifBlank { "(empty)" }.take(20000)
            val safeCitations = message.citations.take(15).map { it.take(300) }
            ref.set(
                mapOf(
                    "userId" to uid,
                    "threadId" to message.threadId,
                    "role" to message.role.name,
                    "text" to safeText,
                    "citations" to safeCitations,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteThread(threadId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/threads/$threadId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("threads").document(threadId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveDocument(item: DocumentAnalysisItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/documents/${item.id}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("documents").document(item.id)
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "fileName" to item.fileName.trim().ifBlank { "Document" }.take(200),
                    "mimeType" to item.mimeType.trim().ifBlank { "application/octet-stream" }.take(120),
                    "summary" to item.summary.trim().ifBlank { "Analysis complete" }.take(15000),
                    "keyPoints" to item.keyPoints.take(30).map { it.take(500) },
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDocument(docId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("documents").document(docId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveImage(item: GeneratedImageItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/images/${item.id}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("images").document(item.id)
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "prompt" to item.prompt.trim().ifBlank { "Generated Image" }.take(1000),
                    "mode" to item.mode.name,
                    "aspectRatio" to item.aspectRatio.trim().ifBlank { "1:1" }.take(20),
                    "localFileName" to item.localFileName.take(200),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteImage(imageId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/images/$imageId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("images").document(imageId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveVoice(item: VoiceRecordItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/voices/${item.id}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("voices").document(item.id)
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "mode" to item.mode.name,
                    "sourceLang" to item.sourceLang.trim().ifBlank { "Auto" }.take(40),
                    "targetLang" to item.targetLang.trim().ifBlank { "English" }.take(40),
                    "inputTranscript" to item.inputTranscript.take(10000),
                    "outputText" to item.outputText.trim().ifBlank { "No output" }.take(15000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVoice(voiceId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/voices/$voiceId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("voices").document(voiceId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveDecision(item: DecisionRecordItem): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/decisions/${item.id}"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("decisions").document(item.id)
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "rubricName" to item.rubricName.trim().ifBlank { "Evaluation" }.take(120),
                    "subject" to item.subject.trim().ifBlank { "Subject" }.take(2000),
                    "verdict" to item.verdict.name,
                    "confidence" to item.confidence.coerceIn(0, 100),
                    "rationale" to item.rationale.trim().ifBlank { "Evaluated" }.take(4000),
                    "criteriaSummary" to item.criteriaSummary.take(15).map { it.take(300) },
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDecision(decisionId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/decisions/$decisionId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid).collection("decisions").document(decisionId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
