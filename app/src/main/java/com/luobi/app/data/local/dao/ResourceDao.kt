package com.luobi.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.luobi.app.data.local.ResourceFolderEntity
import com.luobi.app.data.local.ResourceItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ResourceDao {
    // --- Folders ---

    @Query("SELECT * FROM resource_folders ORDER BY sortOrder ASC, id ASC")
    fun observeAllFolders(): Flow<List<ResourceFolderEntity>>

    @Query("SELECT COUNT(*) FROM resource_folders")
    suspend fun countAllFolders(): Int

    @Query("SELECT * FROM resource_folders ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllFoldersOnce(): List<ResourceFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: ResourceFolderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolders(folders: List<ResourceFolderEntity>)

    @Update
    suspend fun updateFolder(folder: ResourceFolderEntity)

    @Query("DELETE FROM resource_folders WHERE id = :id")
    suspend fun deleteFolderById(id: Long)

    @Query("UPDATE resource_folders SET parentId = :newParentId WHERE parentId = :oldParentId")
    suspend fun reparentChildFolders(oldParentId: Long, newParentId: Long?)

    @Query("UPDATE resource_items SET folderId = :newFolderId WHERE folderId = :oldFolderId")
    suspend fun moveItemsOutOfFolder(oldFolderId: Long, newFolderId: Long?)

    @Query("DELETE FROM resource_folders")
    suspend fun deleteAllFolders()

    // --- Items ---

    @Query("SELECT * FROM resource_items ORDER BY isPinned DESC, updatedAtMillis DESC, createdAtMillis DESC, id DESC")
    fun observeAllItems(): Flow<List<ResourceItemEntity>>

    @Query("SELECT COUNT(*) FROM resource_items")
    suspend fun countAllItems(): Int

    @Query("SELECT COUNT(*) FROM resource_items WHERE isLocked = 1")
    suspend fun countLockedItems(): Int

    @Query("UPDATE resource_items SET subjectId = NULL WHERE subjectId = :subjectId")
    suspend fun clearSubjectFromResources(subjectId: Long)

    @Query("SELECT * FROM resource_items ORDER BY id ASC")
    suspend fun getAllItemsOnce(): List<ResourceItemEntity>

    @Query("SELECT * FROM resource_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): ResourceItemEntity?

    @Query("SELECT * FROM resource_items WHERE isLocked = 1")
    suspend fun getAllLockedItemsOnce(): List<ResourceItemEntity>

    @Query("SELECT localRelativePath FROM resource_items WHERE localRelativePath != ''")
    suspend fun getAllReferencedResourcePaths(): List<String>

    @Query("SELECT COUNT(*) FROM resource_items WHERE localRelativePath = :relativePath")
    suspend fun countReferencesForResourcePath(relativePath: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: ResourceItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ResourceItemEntity>)

    @Update
    suspend fun updateItem(item: ResourceItemEntity)

    @Update
    suspend fun updateItems(items: List<ResourceItemEntity>)

    @Query("UPDATE resource_items SET lastOpenedMillis = :millis WHERE id = :id")
    suspend fun markItemOpened(id: Long, millis: Long)

    @Query("UPDATE resource_items SET isPinned = :pinned, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun setItemPinned(id: Long, pinned: Boolean, updatedAt: Long)

    @Query("DELETE FROM resource_items WHERE id = :id")
    suspend fun deleteItemById(id: Long)

    @Query("DELETE FROM resource_items")
    suspend fun deleteAllItems()
}
