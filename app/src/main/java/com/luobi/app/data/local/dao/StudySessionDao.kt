package com.luobi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.luobi.app.data.local.StudySessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StudySessionDao {
    @Query("SELECT * FROM study_sessions ORDER BY startTimeMillis DESC, id DESC")
    fun observeAllSessions(): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE dateEpochDay = :dateEpochDay ORDER BY startTimeMillis DESC, id DESC")
    fun observeSessionsByDate(dateEpochDay: Long): Flow<List<StudySessionEntity>>

    @Query(
        """
        SELECT * FROM study_sessions
        WHERE dateEpochDay BETWEEN :startEpochDay AND :endEpochDay
        ORDER BY startTimeMillis DESC, id DESC
        """,
    )
    fun observeSessionsInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<StudySessionEntity>>

    @Query("SELECT COUNT(*) FROM study_sessions")
    suspend fun countAllSessions(): Int

    @Query("SELECT COUNT(*) FROM study_sessions WHERE subjectId = :subjectId")
    suspend fun countSessionsForSubject(subjectId: Long): Int

    @Query("SELECT * FROM study_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: Long): StudySessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: StudySessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessions(sessions: List<StudySessionEntity>)

    @Update
    suspend fun updateSession(session: StudySessionEntity)

    @Query("DELETE FROM study_sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)

    @Query("DELETE FROM study_sessions")
    suspend fun deleteAllSessions()
}
