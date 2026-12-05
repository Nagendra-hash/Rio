package com.jarvis.remote.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.jarvis.remote.data.model.ChatMessageItem
import com.jarvis.remote.data.model.ChatPersona
import com.jarvis.remote.data.model.ChatThreadItem
import com.jarvis.remote.data.model.DecisionRecordItem
import com.jarvis.remote.data.model.DecisionVerdict
import com.jarvis.remote.data.model.DocumentAnalysisItem
import com.jarvis.remote.data.model.GeneratedImageItem
import com.jarvis.remote.data.model.ImageStudioMode
import com.jarvis.remote.data.model.MessageRole
import com.jarvis.remote.data.model.ModelTier
import com.jarvis.remote.data.model.VoiceMode
import com.jarvis.remote.data.model.VoiceRecordItem
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class JarvisTypeConverters {
    @TypeConverter
    fun fromStringList(list: List<String>): String = Json.encodeToString(list)

    @TypeConverter
    fun toStringList(raw: String): List<String> =
        runCatching { Json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
}

@Entity(tableName = "chat_threads")
data class ChatThreadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val persona: String,
    val modelTier: String,
    val searchGrounded: Boolean,
    val lastMessagePreview: String,
    val updatedAtMillis: Long
) {
    fun toDomain() = ChatThreadItem(
        id = id,
        title = title,
        persona = ChatPersona.fromRaw(persona),
        modelTier = ModelTier.fromRaw(modelTier),
        searchGrounded = searchGrounded,
        lastMessagePreview = lastMessagePreview,
        updatedAtMillis = updatedAtMillis
    )
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val threadId: String,
    val role: String,
    val text: String,
    val citations: List<String>,
    val createdAtMillis: Long
) {
    fun toDomain() = ChatMessageItem(
        id = id,
        threadId = threadId,
        role = MessageRole.fromRaw(role),
        text = text,
        citations = citations,
        createdAtMillis = createdAtMillis
    )
}

@Entity(tableName = "document_analyses")
data class DocumentAnalysisEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val mimeType: String,
    val summary: String,
    val keyPoints: List<String>,
    val createdAtMillis: Long
) {
    fun toDomain() = DocumentAnalysisItem(
        id = id,
        fileName = fileName,
        mimeType = mimeType,
        summary = summary,
        keyPoints = keyPoints,
        createdAtMillis = createdAtMillis
    )
}

@Entity(tableName = "generated_images")
data class GeneratedImageEntity(
    @PrimaryKey val id: String,
    val prompt: String,
    val mode: String,
    val aspectRatio: String,
    val localFileName: String,
    val createdAtMillis: Long
) {
    fun toDomain() = GeneratedImageItem(
        id = id,
        prompt = prompt,
        mode = ImageStudioMode.fromRaw(mode),
        aspectRatio = aspectRatio,
        localFileName = localFileName,
        createdAtMillis = createdAtMillis
    )
}

@Entity(tableName = "voice_records")
data class VoiceRecordEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val sourceLang: String,
    val targetLang: String,
    val inputTranscript: String,
    val outputText: String,
    val createdAtMillis: Long
) {
    fun toDomain() = VoiceRecordItem(
        id = id,
        mode = VoiceMode.fromRaw(mode),
        sourceLang = sourceLang,
        targetLang = targetLang,
        inputTranscript = inputTranscript,
        outputText = outputText,
        createdAtMillis = createdAtMillis
    )
}

@Entity(tableName = "decision_records")
data class DecisionRecordEntity(
    @PrimaryKey val id: String,
    val rubricName: String,
    val subject: String,
    val verdict: String,
    val confidence: Int,
    val rationale: String,
    val criteriaSummary: List<String>,
    val createdAtMillis: Long
) {
    fun toDomain() = DecisionRecordItem(
        id = id,
        rubricName = rubricName,
        subject = subject,
        verdict = DecisionVerdict.fromRaw(verdict),
        confidence = confidence,
        rationale = rationale,
        criteriaSummary = criteriaSummary,
        createdAtMillis = createdAtMillis
    )
}

@Dao
interface JarvisDao {
    @Query("SELECT * FROM chat_threads ORDER BY updatedAtMillis DESC")
    fun observeThreads(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads ORDER BY updatedAtMillis DESC")
    suspend fun getAllThreadsOnce(): List<ChatThreadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: ChatThreadEntity)

    @Query("DELETE FROM chat_threads WHERE id = :threadId")
    suspend fun deleteThread(threadId: String)

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAtMillis ASC")
    fun observeMessages(threadId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAtMillis ASC")
    suspend fun getMessagesOnce(threadId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId")
    suspend fun deleteMessagesForThread(threadId: String)

    @Query("SELECT * FROM document_analyses ORDER BY createdAtMillis DESC")
    fun observeDocuments(): Flow<List<DocumentAnalysisEntity>>

    @Query("SELECT * FROM document_analyses ORDER BY createdAtMillis DESC")
    suspend fun getAllDocumentsOnce(): List<DocumentAnalysisEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: DocumentAnalysisEntity)

    @Query("DELETE FROM document_analyses WHERE id = :docId")
    suspend fun deleteDocument(docId: String)

    @Query("SELECT * FROM generated_images ORDER BY createdAtMillis DESC")
    fun observeImages(): Flow<List<GeneratedImageEntity>>

    @Query("SELECT * FROM generated_images ORDER BY createdAtMillis DESC")
    suspend fun getAllImagesOnce(): List<GeneratedImageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImage(image: GeneratedImageEntity)

    @Query("DELETE FROM generated_images WHERE id = :imageId")
    suspend fun deleteImage(imageId: String)

    @Query("SELECT * FROM voice_records ORDER BY createdAtMillis DESC")
    fun observeVoices(): Flow<List<VoiceRecordEntity>>

    @Query("SELECT * FROM voice_records ORDER BY createdAtMillis DESC")
    suspend fun getAllVoicesOnce(): List<VoiceRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVoice(voice: VoiceRecordEntity)

    @Query("DELETE FROM voice_records WHERE id = :voiceId")
    suspend fun deleteVoice(voiceId: String)

    @Query("SELECT * FROM decision_records ORDER BY createdAtMillis DESC")
    fun observeDecisions(): Flow<List<DecisionRecordEntity>>

    @Query("SELECT * FROM decision_records ORDER BY createdAtMillis DESC")
    suspend fun getAllDecisionsOnce(): List<DecisionRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDecision(decision: DecisionRecordEntity)

    @Query("DELETE FROM decision_records WHERE id = :decisionId")
    suspend fun deleteDecision(decisionId: String)
}

@Database(
    entities = [
        ChatThreadEntity::class,
        ChatMessageEntity::class,
        DocumentAnalysisEntity::class,
        GeneratedImageEntity::class,
        VoiceRecordEntity::class,
        DecisionRecordEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(JarvisTypeConverters::class)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun jarvisDao(): JarvisDao

    companion object {
        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_rio_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
