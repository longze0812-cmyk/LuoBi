package com.luobi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subject_groups ORDER BY isArchived ASC, sortOrder ASC, id ASC")
    fun observeAllGroups(): Flow<List<SubjectGroupEntity>>

    @Query("SELECT * FROM subjects ORDER BY isArchived ASC, sortOrder ASC, id ASC")
    fun observeAllSubjects(): Flow<List<SubjectEntity>>

    @Query(
        """
        SELECT s.* FROM subjects s
        INNER JOIN subject_groups g ON s.groupId = g.id
        WHERE s.isArchived = 0 AND g.isArchived = 0
        ORDER BY g.sortOrder ASC, g.id ASC, s.sortOrder ASC, s.id ASC
        """,
    )
    fun observeActiveSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subject_groups ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllGroupsOnce(): List<SubjectGroupEntity>

    @Query("SELECT * FROM subjects WHERE groupId = :groupId ORDER BY sortOrder ASC, id ASC")
    suspend fun getSubjectsByGroupOnce(groupId: Long): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id LIMIT 1")
    suspend fun getSubjectById(id: Long): SubjectEntity?

    @Query("SELECT COUNT(*) FROM subject_groups")
    suspend fun countGroups(): Int

    @Query("SELECT COUNT(*) FROM subjects")
    suspend fun countSubjects(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: SubjectGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<SubjectGroupEntity>)

    @Update
    suspend fun updateGroup(group: SubjectGroupEntity)

    @Update
    suspend fun updateGroups(groups: List<SubjectGroupEntity>)

    @Query("UPDATE subject_groups SET isArchived = :archived WHERE id = :groupId")
    suspend fun setGroupArchived(groupId: Long, archived: Boolean)

    @Query("DELETE FROM subject_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: SubjectEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubjects(subjects: List<SubjectEntity>)

    @Update
    suspend fun updateSubject(subject: SubjectEntity)

    @Update
    suspend fun updateSubjects(subjects: List<SubjectEntity>)

    @Query("UPDATE subjects SET isArchived = :archived WHERE id = :subjectId")
    suspend fun setSubjectArchived(subjectId: Long, archived: Boolean)

    @Query("DELETE FROM subjects WHERE id = :subjectId")
    suspend fun deleteSubjectById(subjectId: Long)

    @Query("DELETE FROM subjects")
    suspend fun deleteAllSubjects()

    @Query("DELETE FROM subject_groups")
    suspend fun deleteAllGroups()

    @Transaction
    suspend fun swapGroupOrder(first: SubjectGroupEntity, second: SubjectGroupEntity) {
        updateGroup(first.copy(sortOrder = second.sortOrder))
        updateGroup(second.copy(sortOrder = first.sortOrder))
    }

    @Transaction
    suspend fun swapSubjectOrder(first: SubjectEntity, second: SubjectEntity) {
        updateSubject(first.copy(sortOrder = second.sortOrder))
        updateSubject(second.copy(sortOrder = first.sortOrder))
    }
}
