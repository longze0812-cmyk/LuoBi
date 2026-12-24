package com.luobi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.TodoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TodayDao {
    // Goals
    @Query("SELECT * FROM goals WHERE isHidden = 0 ORDER BY isPrimary DESC, sortOrder ASC, id ASC LIMIT 1")
    fun observePrimaryGoal(): Flow<GoalEntity?>

    @Query("SELECT * FROM goals ORDER BY isPrimary DESC, sortOrder ASC, id ASC")
    fun observeAllGoals(): Flow<List<GoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(goal: GoalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoals(goals: List<GoalEntity>)

    @Update
    suspend fun updateGoal(goal: GoalEntity)

    @Query("DELETE FROM goals")
    suspend fun deleteAllGoals()

    // Todos
    @Query("SELECT * FROM todos WHERE dateEpochDay = :dateEpochDay ORDER BY isDone ASC, sortOrder ASC, id ASC")
    fun observeTodosByDate(dateEpochDay: Long): Flow<List<TodoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTodo(todo: TodoEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTodos(todos: List<TodoEntity>)

    @Query("UPDATE todos SET isDone = :isDone, completedAtMillis = :completedAtMillis WHERE id = :id")
    suspend fun setTodoDone(id: Long, isDone: Boolean, completedAtMillis: Long?)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteTodoById(id: Long)

    @Query("DELETE FROM todos")
    suspend fun deleteAllTodos()

    // Daily Reviews
    @Query("SELECT * FROM daily_reviews WHERE dateEpochDay = :dateEpochDay LIMIT 1")
    fun observeReviewByDate(dateEpochDay: Long): Flow<DailyReviewEntity?>

    @Query(
        """
        SELECT * FROM daily_reviews
        WHERE dateEpochDay < :todayEpochDay AND TRIM(nextFirstThing) != ''
        ORDER BY dateEpochDay DESC
        LIMIT 1
        """,
    )
    fun observeLatestFirstThing(todayEpochDay: Long): Flow<DailyReviewEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReview(review: DailyReviewEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReviews(reviews: List<DailyReviewEntity>)

    @Query("DELETE FROM daily_reviews")
    suspend fun deleteAllReviews()

    // Quick Spark Notes
    @Query("SELECT * FROM daily_notes WHERE dateEpochDay = :dateEpochDay ORDER BY createdAtMillis DESC, id DESC")
    fun observeNotesByDate(dateEpochDay: Long): Flow<List<DailyNoteEntity>>

    @Query("SELECT * FROM daily_notes ORDER BY createdAtMillis DESC, id DESC LIMIT :limit")
    fun observeRecentNotes(limit: Int = 20): Flow<List<DailyNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: DailyNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotes(notes: List<DailyNoteEntity>)

    @Query("DELETE FROM daily_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM daily_notes")
    suspend fun deleteAllNotes()
}
