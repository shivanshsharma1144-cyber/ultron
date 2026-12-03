package com.example.data.local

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
import kotlinx.coroutines.flow.Flow

enum class MessageSender {
    USER,
    ULTRON,
    SYSTEM_ACTION
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val sender: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isSummarized: Boolean = false,
    val actionSummary: String? = null
)

@Entity(tableName = "session_meta")
data class SessionMetaEntity(
    @PrimaryKey val sessionId: String,
    val summaryText: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId AND isSummarized = 0 ORDER BY timestamp ASC, id ASC")
    suspend fun getUnsummarizedMessages(sessionId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET text = :text WHERE id = :id")
    suspend fun updateMessageText(id: Long, text: String)

    @Query("UPDATE chat_messages SET isSummarized = 1 WHERE id IN (:ids)")
    suspend fun markSummarized(ids: List<Long>)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun clearSessionMessages(sessionId: String)

    @Query("SELECT * FROM session_meta WHERE sessionId = :sessionId LIMIT 1")
    fun observeSessionMeta(sessionId: String): Flow<SessionMetaEntity?>

    @Query("SELECT * FROM session_meta WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSessionMeta(sessionId: String): SessionMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionMeta(meta: SessionMetaEntity)

    @Query("DELETE FROM session_meta WHERE sessionId = :sessionId")
    suspend fun deleteSessionMeta(sessionId: String)
}

@Database(
    entities = [ChatMessageEntity::class, SessionMetaEntity::class],
    version = 1,
    exportSchema = false
)
abstract class UltronDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var instance: UltronDatabase? = null

        fun getInstance(context: Context): UltronDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    UltronDatabase::class.java,
                    "ultron_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
