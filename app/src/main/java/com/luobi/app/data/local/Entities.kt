package com.luobi.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val targetDateEpochDay: Long,
    val isPrimary: Boolean = false,
    val isHidden: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(tableName = "subject_groups")
data class SubjectGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "subjects",
    indices = [
        Index(value = ["groupId"]),
    ],
)
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val name: String,
    val colorId: String,
    val dailyGoalMinutes: Int = 0,
    val weeklyGoalMinutes: Int = 0,
    val isArchived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "study_sessions",
    indices = [
        Index(value = ["dateEpochDay"]),
        Index(value = ["subjectId"]),
    ],
)
data class StudySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long,
    val dateEpochDay: Long,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val durationSeconds: Long,
    val note: String = "",
    val isManualEntry: Boolean = false,
)

@Entity(
    tableName = "todos",
    indices = [
        Index(value = ["dateEpochDay"]),
        Index(value = ["subjectId"]),
    ],
)
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dateEpochDay: Long,
    val subjectId: Long? = null,
    val isDone: Boolean = false,
    val isDailyRepeat: Boolean = false,
    val sortOrder: Int = 0,
    val completedAtMillis: Long? = null,
    val note: String = "",
    val isFirstThing: Boolean = false,
    val isStuckPoint: Boolean = false,
    val createdAtMillis: Long = 0L,
)

@Entity(
    tableName = "photo_attachments",
    indices = [
        Index(value = ["todoId"]),
        Index(value = ["stuckPointId"]),
    ],
)
data class PhotoAttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val todoId: Long? = null,
    val stuckPointId: Long? = null,
    val relativePath: String,
    val sortOrder: Int = 0,
    val createdAtMillis: Long = 0L,
)

@Entity(
    tableName = "daily_notes",
    indices = [
        Index(value = ["dateEpochDay"]),
    ],
)
data class DailyNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val content: String,
    val createdAtMillis: Long,
)

@Entity(tableName = "daily_photos")
data class DailyPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val relativePath: String,
    val createdAtMillis: Long,
)

@Entity(tableName = "daily_reviews")
data class DailyReviewEntity(
    @PrimaryKey val dateEpochDay: Long,
    val stamp: String? = null, // 笃定 / 平稳 / 略浮躁 / 疲惫（向后兼容旧词条）
    val templateType: String = "general", // general / exam / free
    val fieldOne: String = "", // 今日收获 / 推进
    val fieldTwo: String = "", // 今日不足 / 注意点
    val nextFirstThing: String = "", // 明天第一件事
    val updatedAtMillis: Long = 0,
)

@Entity(
    tableName = "stuck_points",
    indices = [
        Index(value = ["sourceDateEpochDay"]),
        Index(value = ["sourceTodoId"]),
        Index(value = ["isResolved"]),
    ],
)
data class StuckPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceDateEpochDay: Long,
    val subjectId: Long? = null,
    val content: String,
    val isResolved: Boolean = false,
    val resolvedDateEpochDay: Long? = null,
    val createdAtMillis: Long = 0,
    val sourceTodoId: Long? = null,
    val detailNote: String = "",
    val causeAndSolution: String = "",
)

@Entity(tableName = "weekly_reviews")
data class WeeklyReviewEntity(
    @PrimaryKey val weekStartEpochDay: Long,
    val nextWeekAdjustment: String = "", // 下周调整计划
    val updatedAtMillis: Long = 0,
    val highlights: String = "", // 本周收获
    val blockersReflection: String = "", // 卡点与走神反思
)

object ResourceTypes {
    const val PDF = "pdf"
    const val WORD = "word"
    const val NOTE = "note"
    const val LINK = "link"
    const val SECRET_ACCOUNT = "secret_account"
}

@Entity(
    tableName = "resource_folders",
    indices = [
        Index(value = ["parentId"]),
    ],
)
data class ResourceFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long? = null,
    val name: String,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "resource_items",
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["subjectId"]),
    ],
)
data class ResourceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long? = null,
    val subjectId: Long? = null,
    val type: String, // pdf / word / note / link / secret_account
    val title: String,
    val content: String = "",
    val url: String = "",
    val localRelativePath: String = "",
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val lastOpenedMillis: Long = 0,
    val createdAtMillis: Long = 0,
    val updatedAtMillis: Long = 0,
    val fileSizeBytes: Long = 0,
    val originalFileName: String = "",
)
