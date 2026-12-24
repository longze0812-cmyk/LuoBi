package com.luobi.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.luobi.app.data.local.dao.StudySessionDao
import com.luobi.app.data.local.dao.SubjectDao
import com.luobi.app.data.local.dao.TodayDao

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
    abstract fun subjectDao(): SubjectDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun todayDao(): TodayDao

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
