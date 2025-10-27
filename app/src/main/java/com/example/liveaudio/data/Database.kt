package com.example.liveaudio.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "transcriptions")
data class TranscriptionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val title: String,
    val transcribedText: String,
    val timestamp: Long,
    val duration: Long = 0,
    val source: TranscriptionSource,
    val audioFilePath: String? = null,
    val keywords: String? = null,
    val language: String = "en-US"
)

enum class TranscriptionSource {
    LIVE_RECORDING,
    FILE_UPLOAD
}

@Dao
interface TranscriptionDao {

    @Query("SELECT * FROM transcriptions ORDER BY timestamp DESC")
    fun getAllTranscriptions(): Flow<List<TranscriptionEntity>>

    @Query("SELECT * FROM transcriptions WHERE id = :id")
    suspend fun getTranscriptionById(id: Long): TranscriptionEntity?

    @Query("SELECT * FROM transcriptions WHERE title LIKE '%' || :query || '%' OR transcribedText LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchTranscriptions(query: String): Flow<List<TranscriptionEntity>>

    @Insert
    suspend fun insertTranscription(transcription: TranscriptionEntity): Long

    @Update
    suspend fun updateTranscription(transcription: TranscriptionEntity)

    @Delete
    suspend fun deleteTranscription(transcription: TranscriptionEntity)

    @Query("DELETE FROM transcriptions WHERE id = :id")
    suspend fun deleteTranscriptionById(id: Long)

    @Query("DELETE FROM transcriptions")
    suspend fun deleteAllTranscriptions()
}

@Database(
    entities = [TranscriptionEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transcriptionDao(): TranscriptionDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "liveaudio_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

class TranscriptionRepository(private val dao: TranscriptionDao) {

    val allTranscriptions = dao.getAllTranscriptions()

    suspend fun getTranscriptionById(id: Long) = dao.getTranscriptionById(id)

    fun searchTranscriptions(query: String) = dao.searchTranscriptions(query)

    suspend fun insertTranscription(transcription: TranscriptionEntity) =
        dao.insertTranscription(transcription)

    suspend fun updateTranscription(transcription: TranscriptionEntity) =
        dao.updateTranscription(transcription)

    suspend fun deleteTranscription(transcription: TranscriptionEntity) =
        dao.deleteTranscription(transcription)

    suspend fun deleteAllTranscriptions() = dao.deleteAllTranscriptions()
}