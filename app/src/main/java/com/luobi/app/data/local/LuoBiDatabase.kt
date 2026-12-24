package com.luobi.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GoalEntity::class,
        SubjectGroupEntity::class,
        SubjectEntity::class,
        StudySessionEntity::class,
        TodoEntity::class,
        DailyNoteEntity::class,
        DailyPhotoEntity::class,
        DailyReviewEntity::class,
        StuckPointEntity::class,
        WeeklyReviewEntity::class,
        ResourceFolderEntity::class,
        ResourceItemEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class LuoBiDatabase : RoomDatabase() {
    companion object {
        @Volatile
        private var instance: LuoBiDatabase? = null

        fun getInstance(context: Context): LuoBiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LuoBiDatabase::class.java,
                    "luobi.db",
                ).build().also { instance = it }
            }
        }
    }
}
