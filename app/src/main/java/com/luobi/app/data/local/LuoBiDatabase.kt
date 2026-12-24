package com.luobi.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.luobi.app.data.local.dao.CalendarReviewDao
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
        PhotoAttachmentEntity::class,
        DailyNoteEntity::class,
        DailyPhotoEntity::class,
        DailyReviewEntity::class,
        StuckPointEntity::class,
        WeeklyReviewEntity::class,
        ResourceFolderEntity::class,
        ResourceItemEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class LuoBiDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun todayDao(): TodayDao
    abstract fun calendarReviewDao(): CalendarReviewDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Expand todos with note, first-thing, stuck-point flag, created timestamp
                db.execSQL("ALTER TABLE todos ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE todos ADD COLUMN isFirstThing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE todos ADD COLUMN isStuckPoint INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE todos ADD COLUMN createdAtMillis INTEGER NOT NULL DEFAULT 0")

                // 2. Create unified local photo attachments table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `photo_attachments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `todoId` INTEGER,
                        `stuckPointId` INTEGER,
                        `relativePath` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_photo_attachments_todoId` ON `photo_attachments` (`todoId`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_photo_attachments_stuckPointId` ON `photo_attachments` (`stuckPointId`)",
                )

                // 3. Expand stuck_points with sourceTodoId, detailNote, causeAndSolution
                db.execSQL("ALTER TABLE stuck_points ADD COLUMN sourceTodoId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE stuck_points ADD COLUMN detailNote TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE stuck_points ADD COLUMN causeAndSolution TEXT NOT NULL DEFAULT ''")

                // 4. Expand weekly_reviews with highlights and blockersReflection
                db.execSQL("ALTER TABLE weekly_reviews ADD COLUMN highlights TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE weekly_reviews ADD COLUMN blockersReflection TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var instance: LuoBiDatabase? = null

        fun getInstance(context: Context): LuoBiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LuoBiDatabase::class.java,
                    "luobi.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
