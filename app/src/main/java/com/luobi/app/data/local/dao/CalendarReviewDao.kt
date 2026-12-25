package com.luobi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyPhotoEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.WeeklyReviewEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarReviewDao {
    // --- Todos ---
    @Query(
        """
        SELECT * FROM todos
        ORDER BY isDone ASC, dateEpochDay DESC, isFirstThing DESC, sortOrder ASC, id DESC
        """,
    )
    fun observeAllTodos(): Flow<List<TodoEntity>>

    @Query("SELECT COUNT(*) FROM todos")
    suspend fun countAllTodos(): Int

    @Query("UPDATE todos SET subjectId = NULL WHERE subjectId = :subjectId")
    suspend fun clearSubjectFromTodos(subjectId: Long)

    @Query("SELECT * FROM todos WHERE id = :id LIMIT 1")
    suspend fun getTodoById(id: Long): TodoEntity?

    @Query("SELECT * FROM todos WHERE dateEpochDay = :dateEpochDay AND isFirstThing = 1 LIMIT 1")
    suspend fun getFirstThingTodoForDate(dateEpochDay: Long): TodoEntity?

    @Query("UPDATE todos SET isFirstThing = 0 WHERE dateEpochDay = :dateEpochDay AND id != :excludeTodoId")
    suspend fun clearFirstThingForDate(dateEpochDay: Long, excludeTodoId: Long = -1L)

    @Update
    suspend fun updateTodo(todo: TodoEntity)

    @Query("UPDATE todos SET dateEpochDay = :targetEpochDay WHERE id = :todoId")
    suspend fun moveTodoToDate(todoId: Long, targetEpochDay: Long)

    @Query("UPDATE todos SET isStuckPoint = :isStuck WHERE id = :todoId")
    suspend fun setTodoStuckFlag(todoId: Long, isStuck: Boolean)

    // --- Photo Attachments ---
    @Query("SELECT * FROM photo_attachments ORDER BY sortOrder ASC, id ASC")
    fun observeAllPhotos(): Flow<List<PhotoAttachmentEntity>>

    @Query("SELECT * FROM photo_attachments WHERE todoId = :todoId ORDER BY sortOrder ASC, id ASC")
    suspend fun getPhotosForTodo(todoId: Long): List<PhotoAttachmentEntity>

    @Query("SELECT * FROM photo_attachments WHERE stuckPointId = :stuckPointId ORDER BY sortOrder ASC, id ASC")
    suspend fun getPhotosForStuckPoint(stuckPointId: Long): List<PhotoAttachmentEntity>

    @Query("SELECT COUNT(*) FROM photo_attachments WHERE relativePath = :relativePath")
    suspend fun countReferencesForPath(relativePath: String): Int

    @Query("SELECT DISTINCT relativePath FROM photo_attachments")
    suspend fun getAllReferencedPaths(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: PhotoAttachmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<PhotoAttachmentEntity>)

    @Query("DELETE FROM photo_attachments WHERE id = :photoId")
    suspend fun deletePhotoById(photoId: Long)

    @Query("DELETE FROM photo_attachments WHERE todoId = :todoId")
    suspend fun deletePhotosForTodo(todoId: Long)

    @Query("DELETE FROM photo_attachments WHERE stuckPointId = :stuckPointId")
    suspend fun deletePhotosForStuckPoint(stuckPointId: Long)

    @Query("DELETE FROM photo_attachments")
    suspend fun deleteAllPhotos()

    @Query("DELETE FROM daily_photos")
    suspend fun deleteAllDailyPhotos()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDailyPhotos(items: List<DailyPhotoEntity>)

    // --- Daily Reviews ---
    @Query("SELECT * FROM daily_reviews ORDER BY dateEpochDay DESC")
    fun observeAllDailyReviews(): Flow<List<DailyReviewEntity>>

    @Query("SELECT COUNT(*) FROM daily_reviews")
    suspend fun countAllDailyReviews(): Int

    @Query("SELECT * FROM daily_reviews WHERE dateEpochDay = :dateEpochDay LIMIT 1")
    suspend fun getDailyReviewByDate(dateEpochDay: Long): DailyReviewEntity?

    // --- All Spark Notes ---
    @Query("SELECT * FROM daily_notes ORDER BY dateEpochDay DESC, createdAtMillis DESC, id DESC")
    fun observeAllNotes(): Flow<List<DailyNoteEntity>>

    // --- Stuck Points (Blockers Pool) ---
    @Query(
        """
        SELECT * FROM stuck_points
        ORDER BY isResolved ASC, createdAtMillis DESC, id DESC
        """,
    )
    fun observeAllStuckPoints(): Flow<List<StuckPointEntity>>

    @Query("SELECT COUNT(*) FROM stuck_points")
    suspend fun countAllStuckPoints(): Int

    @Query("UPDATE stuck_points SET subjectId = NULL WHERE subjectId = :subjectId")
    suspend fun clearSubjectFromStuckPoints(subjectId: Long)

    @Query("UPDATE stuck_points SET sourceTodoId = NULL WHERE sourceTodoId = :todoId")
    suspend fun clearSourceTodoFromStuckPoints(todoId: Long)

    @Query("UPDATE stuck_points SET sourceTodoId = :todoId WHERE id = :stuckPointId")
    suspend fun setSourceTodoForStuckPoint(stuckPointId: Long, todoId: Long?)

    @Query("SELECT * FROM stuck_points WHERE id = :id LIMIT 1")
    suspend fun getStuckPointById(id: Long): StuckPointEntity?

    @Query("SELECT * FROM stuck_points WHERE sourceTodoId = :todoId LIMIT 1")
    suspend fun getStuckPointBySourceTodoId(todoId: Long): StuckPointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStuckPoint(item: StuckPointEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStuckPoints(items: List<StuckPointEntity>)

    @Update
    suspend fun updateStuckPoint(item: StuckPointEntity)

    @Query("UPDATE stuck_points SET isResolved = :resolved, resolvedDateEpochDay = :resolvedDateEpochDay WHERE id = :id")
    suspend fun setStuckPointResolved(id: Long, resolved: Boolean, resolvedDateEpochDay: Long?)

    @Query("DELETE FROM stuck_points WHERE id = :id")
    suspend fun deleteStuckPointById(id: Long)

    @Query("DELETE FROM stuck_points")
    suspend fun deleteAllStuckPoints()

    // --- Weekly Reviews ---
    @Query("SELECT * FROM weekly_reviews ORDER BY weekStartEpochDay DESC")
    fun observeAllWeeklyReviews(): Flow<List<WeeklyReviewEntity>>

    @Query("SELECT * FROM weekly_reviews WHERE weekStartEpochDay = :weekStartEpochDay LIMIT 1")
    fun observeWeeklyReview(weekStartEpochDay: Long): Flow<WeeklyReviewEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeklyReview(review: WeeklyReviewEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeeklyReviews(reviews: List<WeeklyReviewEntity>)

    @Query("DELETE FROM weekly_reviews")
    suspend fun deleteAllWeeklyReviews()
}
