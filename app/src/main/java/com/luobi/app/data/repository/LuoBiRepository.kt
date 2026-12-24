package com.luobi.app.data.repository

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.DemoPhotoGenerator
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.local.LuoBiPrefKeys
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.WeeklyReviewEntity
import com.luobi.app.data.local.luobiDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class AppPreferencesState(
    val selectedSubjectId: Long? = null,
    val dailyGoalMinutes: Int = 240,
    val hapticsEnabled: Boolean = true,
    val firstThingDoneEpochDay: Long = -1L,
    val demoDataLoaded: Boolean = false,
    val goalMotto: String = "静水流深，一日一进",
    val notificationGuideDismissed: Boolean = false,
)

data class DeletedTodoSnapshot(
    val todo: TodoEntity,
    val photos: List<PhotoAttachmentEntity>,
)

data class DeletedStuckPointSnapshot(
    val stuckPoint: StuckPointEntity,
    val photos: List<PhotoAttachmentEntity>,
)

class LuoBiRepository(
    private val context: Context,
    private val database: LuoBiDatabase,
) {
    private val subjectDao = database.subjectDao()
    private val sessionDao = database.studySessionDao()
    private val todayDao = database.todayDao()
    private val calendarReviewDao = database.calendarReviewDao()
    private val dataStore = context.luobiDataStore

    val preferencesFlow: Flow<AppPreferencesState> = dataStore.data.map { prefs ->
        AppPreferencesState(
            selectedSubjectId = prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID],
            dailyGoalMinutes = prefs[LuoBiPrefKeys.DAILY_GOAL_MINUTES] ?: 240,
            hapticsEnabled = prefs[LuoBiPrefKeys.HAPTICS_ENABLED] ?: true,
            firstThingDoneEpochDay = prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] ?: -1L,
            demoDataLoaded = prefs[LuoBiPrefKeys.DEMO_DATA_LOADED] ?: false,
            goalMotto = prefs[LuoBiPrefKeys.GOAL_MOTTO] ?: "静水流深，一日一进",
            notificationGuideDismissed = prefs[LuoBiPrefKeys.NOTIFICATION_GUIDE_DISMISSED] ?: false,
        )
    }

    fun observeAllGroups(): Flow<List<SubjectGroupEntity>> = subjectDao.observeAllGroups()
    fun observeAllSubjects(): Flow<List<SubjectEntity>> = subjectDao.observeAllSubjects()
    fun observeActiveSubjects(): Flow<List<SubjectEntity>> = subjectDao.observeActiveSubjects()

    fun observeAllSessions(): Flow<List<StudySessionEntity>> = sessionDao.observeAllSessions()
    fun observeSessionsByDate(date: LocalDate): Flow<List<StudySessionEntity>> =
        sessionDao.observeSessionsByDate(date.toEpochDay())

    fun observePrimaryGoal(): Flow<GoalEntity?> = todayDao.observePrimaryGoal()
    fun observeTodosByDate(date: LocalDate): Flow<List<TodoEntity>> =
        todayDao.observeTodosByDate(date.toEpochDay())

    fun observeAllTodos(): Flow<List<TodoEntity>> = calendarReviewDao.observeAllTodos()
    fun observeAllPhotos(): Flow<List<PhotoAttachmentEntity>> = calendarReviewDao.observeAllPhotos()
    fun observeAllDailyReviews(): Flow<List<DailyReviewEntity>> = calendarReviewDao.observeAllDailyReviews()
    fun observeAllNotes(): Flow<List<DailyNoteEntity>> = calendarReviewDao.observeAllNotes()
    fun observeAllStuckPoints(): Flow<List<StuckPointEntity>> = calendarReviewDao.observeAllStuckPoints()
    fun observeAllWeeklyReviews(): Flow<List<WeeklyReviewEntity>> = calendarReviewDao.observeAllWeeklyReviews()

    fun observeReviewByDate(date: LocalDate): Flow<DailyReviewEntity?> =
        todayDao.observeReviewByDate(date.toEpochDay())

    fun observeLatestFirstThing(today: LocalDate): Flow<DailyReviewEntity?> =
        todayDao.observeLatestFirstThing(today.toEpochDay())

    fun observeNotesByDate(date: LocalDate): Flow<List<DailyNoteEntity>> =
        todayDao.observeNotesByDate(date.toEpochDay())

    fun observeRecentNotes(limit: Int = 20): Flow<List<DailyNoteEntity>> =
        todayDao.observeRecentNotes(limit)

    // --- Preferences ---

    suspend fun setSelectedSubjectId(subjectId: Long) {
        dataStore.edit { it[LuoBiPrefKeys.SELECTED_SUBJECT_ID] = subjectId }
    }

    suspend fun setDailyGoalMinutes(minutes: Int) {
        dataStore.edit { it[LuoBiPrefKeys.DAILY_GOAL_MINUTES] = minutes.coerceIn(15, 1440) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[LuoBiPrefKeys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setFirstThingDoneForToday(today: LocalDate, done: Boolean) {
        dataStore.edit {
            it[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = if (done) today.toEpochDay() else -1L
        }
    }

    suspend fun setGoalMotto(motto: String) {
        dataStore.edit { it[LuoBiPrefKeys.GOAL_MOTTO] = motto.trim() }
    }

    suspend fun setNotificationGuideDismissed(dismissed: Boolean) {
        dataStore.edit { it[LuoBiPrefKeys.NOTIFICATION_GUIDE_DISMISSED] = dismissed }
    }

    // --- Stage Groups ---

    suspend fun addStageGroup(name: String): Long {
        val existing = subjectDao.getAllGroupsOnce()
        val maxOrder = existing.maxOfOrNull { it.sortOrder } ?: -1
        return subjectDao.insertGroup(
            SubjectGroupEntity(
                name = name.trim(),
                isArchived = false,
                sortOrder = maxOrder + 1,
            ),
        )
    }

    suspend fun renameStageGroup(group: SubjectGroupEntity, newName: String) {
        subjectDao.updateGroup(group.copy(name = newName.trim()))
    }

    suspend fun setGroupArchived(groupId: Long, archived: Boolean) {
        subjectDao.setGroupArchived(groupId, archived)
    }

    suspend fun moveGroupOrder(groups: List<SubjectGroupEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in groups.indices || toIndex !in groups.indices || fromIndex == toIndex) return
        val mutable = groups.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val updated = mutable.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        subjectDao.updateGroups(updated)
    }

    suspend fun deleteEmptyGroup(groupId: Long): Boolean {
        val subjects = subjectDao.getSubjectsByGroupOnce(groupId)
        if (subjects.isNotEmpty()) return false
        subjectDao.deleteGroupById(groupId)
        return true
    }

    // --- Subjects ---

    suspend fun ensureDefaultGroup(): Long {
        val activeGroups = subjectDao.getAllGroupsOnce().filter { !it.isArchived }
        if (activeGroups.isNotEmpty()) return activeGroups.first().id
        return addStageGroup("当前阶段")
    }

    suspend fun addSubject(
        groupId: Long,
        name: String,
        colorId: String,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    ): Long {
        val existing = subjectDao.getSubjectsByGroupOnce(groupId)
        val maxOrder = existing.maxOfOrNull { it.sortOrder } ?: -1
        return subjectDao.insertSubject(
            SubjectEntity(
                groupId = groupId,
                name = name.trim(),
                colorId = colorId,
                dailyGoalMinutes = dailyGoalMinutes.coerceAtLeast(0),
                weeklyGoalMinutes = weeklyGoalMinutes.coerceAtLeast(0),
                isArchived = false,
                sortOrder = maxOrder + 1,
            ),
        )
    }

    suspend fun updateSubject(subject: SubjectEntity) {
        subjectDao.updateSubject(
            subject.copy(
                name = subject.name.trim(),
                dailyGoalMinutes = subject.dailyGoalMinutes.coerceAtLeast(0),
                weeklyGoalMinutes = subject.weeklyGoalMinutes.coerceAtLeast(0),
            ),
        )
    }

    suspend fun setSubjectArchived(subjectId: Long, archived: Boolean) {
        subjectDao.setSubjectArchived(subjectId, archived)
    }

    suspend fun countSessionsForSubject(subjectId: Long): Int =
        sessionDao.countSessionsForSubject(subjectId)

    suspend fun deleteSubject(subjectId: Long) {
        subjectDao.deleteSubjectById(subjectId)
    }

    suspend fun moveSubjectOrder(subjectsInGroup: List<SubjectEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in subjectsInGroup.indices || toIndex !in subjectsInGroup.indices || fromIndex == toIndex) return
        val mutable = subjectsInGroup.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val updated = mutable.mapIndexed { idx, item -> item.copy(sortOrder = idx) }
        subjectDao.updateSubjects(updated)
    }

    // --- Study Sessions ---

    suspend fun recordStudySession(
        subjectId: Long,
        startTimeMillis: Long,
        endTimeMillis: Long,
        durationSeconds: Long,
        note: String = "",
        isManualEntry: Boolean = false,
        dateOverride: LocalDate? = null,
    ): Long {
        val zone = ZoneId.systemDefault()
        val date = dateOverride ?: java.time.Instant.ofEpochMilli(startTimeMillis).atZone(zone).toLocalDate()
        return sessionDao.insertSession(
            StudySessionEntity(
                subjectId = subjectId,
                dateEpochDay = date.toEpochDay(),
                startTimeMillis = startTimeMillis,
                endTimeMillis = endTimeMillis,
                durationSeconds = durationSeconds.coerceAtLeast(1L),
                note = note.trim(),
                isManualEntry = isManualEntry,
            ),
        )
    }

    suspend fun recordManualStudySession(
        subjectId: Long,
        date: LocalDate,
        startHour: Int,
        startMinute: Int,
        durationMinutes: Int,
        note: String = "",
    ) {
        val zone = ZoneId.systemDefault()
        val startZdt = date.atTime(LocalTime.of(startHour, startMinute)).atZone(zone)
        val endZdt = startZdt.plusMinutes(durationMinutes.toLong())
        val startMs = startZdt.toInstant().toEpochMilli()
        val endMs = endZdt.toInstant().toEpochMilli()
        val totalSeconds = (durationMinutes * 60L).coerceAtLeast(60L)

        val nextDate = date.plusDays(1)
        val midnightMs = nextDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val crossesMidnight = endMs > midnightMs
        val today = LocalDate.now()

        if (crossesMidnight && !nextDate.isAfter(today)) {
            val firstSec = ((midnightMs - startMs) / 1000L).coerceAtLeast(1L)
            val secondSec = ((endMs - midnightMs) / 1000L).coerceAtLeast(1L)
            database.withTransaction {
                sessionDao.insertSession(
                    StudySessionEntity(
                        subjectId = subjectId,
                        dateEpochDay = date.toEpochDay(),
                        startTimeMillis = startMs,
                        endTimeMillis = midnightMs,
                        durationSeconds = firstSec,
                        note = note.trim(),
                        isManualEntry = true,
                    ),
                )
                sessionDao.insertSession(
                    StudySessionEntity(
                        subjectId = subjectId,
                        dateEpochDay = nextDate.toEpochDay(),
                        startTimeMillis = midnightMs,
                        endTimeMillis = endMs,
                        durationSeconds = secondSec,
                        note = note.trim(),
                        isManualEntry = true,
                    ),
                )
            }
        } else {
            sessionDao.insertSession(
                StudySessionEntity(
                    subjectId = subjectId,
                    dateEpochDay = date.toEpochDay(),
                    startTimeMillis = startMs,
                    endTimeMillis = endMs,
                    durationSeconds = totalSeconds,
                    note = note.trim(),
                    isManualEntry = true,
                ),
            )
        }
    }

    suspend fun updateStudySession(session: StudySessionEntity) {
        sessionDao.updateSession(session.copy(note = session.note.trim()))
    }

    suspend fun deleteStudySession(sessionId: Long) {
        sessionDao.deleteSessionById(sessionId)
    }

    // --- Goal ---

    suspend fun savePrimaryGoal(title: String, targetDate: LocalDate, motto: String) {
        database.withTransaction {
            todayDao.deleteAllGoals()
            todayDao.insertGoal(
                GoalEntity(
                    title = title.trim(),
                    targetDateEpochDay = targetDate.toEpochDay(),
                    isPrimary = true,
                    isHidden = false,
                    sortOrder = 0,
                ),
            )
        }
        setGoalMotto(motto)
    }

    // --- Todos & Photos (Stage 3 Full Offline System) ---

    suspend fun importLocalPhotos(uris: List<Uri>): List<String> {
        return uris.mapNotNull { uri -> LocalPhotoManager.importAndCompressUri(context, uri) }
    }

    suspend fun addTodo(
        title: String,
        date: LocalDate,
        subjectId: Long? = null,
        note: String = "",
        isFirstThing: Boolean = false,
        isStuckPoint: Boolean = false,
        photoRelativePaths: List<String> = emptyList(),
    ): Long {
        val now = System.currentTimeMillis()
        val epochDay = date.toEpochDay()
        return database.withTransaction {
            if (isFirstThing) {
                calendarReviewDao.clearFirstThingForDate(epochDay)
            }
            val todoId = todayDao.insertTodo(
                TodoEntity(
                    title = title.trim(),
                    dateEpochDay = epochDay,
                    subjectId = subjectId,
                    isDone = false,
                    note = note.trim(),
                    isFirstThing = isFirstThing,
                    isStuckPoint = isStuckPoint,
                    createdAtMillis = now,
                ),
            )
            if (photoRelativePaths.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    photoRelativePaths.mapIndexed { idx, path ->
                        PhotoAttachmentEntity(
                            todoId = todoId,
                            relativePath = path,
                            sortOrder = idx,
                            createdAtMillis = now,
                        )
                    },
                )
            }
            if (isStuckPoint) {
                calendarReviewDao.insertStuckPoint(
                    StuckPointEntity(
                        sourceDateEpochDay = epochDay,
                        subjectId = subjectId,
                        content = title.trim(),
                        isResolved = false,
                        createdAtMillis = now,
                        sourceTodoId = todoId,
                        detailNote = note.trim(),
                    ),
                )
            }
            todoId
        }
    }

    suspend fun saveTodoDetail(
        existing: TodoEntity?,
        title: String,
        date: LocalDate,
        subjectId: Long?,
        isDone: Boolean,
        note: String,
        isFirstThing: Boolean,
        isStuckPoint: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
    ): Long {
        val cleanTitle = title.trim()
        val cleanNote = note.trim()
        val now = System.currentTimeMillis()
        val epochDay = date.toEpochDay()

        val savedTodoId = database.withTransaction {
            val todoId = if (existing == null) {
                if (isFirstThing) {
                    calendarReviewDao.clearFirstThingForDate(epochDay)
                }
                todayDao.insertTodo(
                    TodoEntity(
                        title = cleanTitle,
                        dateEpochDay = epochDay,
                        subjectId = subjectId,
                        isDone = isDone,
                        completedAtMillis = if (isDone) now else null,
                        note = cleanNote,
                        isFirstThing = isFirstThing,
                        isStuckPoint = isStuckPoint,
                        createdAtMillis = now,
                    ),
                )
            } else {
                if (isFirstThing) {
                    calendarReviewDao.clearFirstThingForDate(epochDay, excludeTodoId = existing.id)
                }
                val completedAt = when {
                    isDone && existing.completedAtMillis != null -> existing.completedAtMillis
                    isDone -> now
                    else -> null
                }
                calendarReviewDao.updateTodo(
                    existing.copy(
                        title = cleanTitle,
                        dateEpochDay = epochDay,
                        subjectId = subjectId,
                        isDone = isDone,
                        completedAtMillis = completedAt,
                        note = cleanNote,
                        isFirstThing = isFirstThing,
                        isStuckPoint = isStuckPoint,
                        createdAtMillis = if (existing.createdAtMillis > 0L) existing.createdAtMillis else now,
                    ),
                )
                existing.id
            }

            // 同步照片列表
            calendarReviewDao.deletePhotosForTodo(todoId)
            if (keptPhotoPaths.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    keptPhotoPaths.mapIndexed { idx, relPath ->
                        PhotoAttachmentEntity(
                            todoId = todoId,
                            relativePath = relPath,
                            sortOrder = idx,
                            createdAtMillis = now,
                        )
                    },
                )
            }

            // 同步待解卡点池
            val linkedStuck = calendarReviewDao.getStuckPointBySourceTodoId(todoId)
            if (isStuckPoint) {
                if (linkedStuck == null) {
                    calendarReviewDao.insertStuckPoint(
                        StuckPointEntity(
                            sourceDateEpochDay = epochDay,
                            subjectId = subjectId,
                            content = cleanTitle,
                            isResolved = false,
                            createdAtMillis = now,
                            sourceTodoId = todoId,
                            detailNote = cleanNote,
                        ),
                    )
                } else {
                    calendarReviewDao.updateStuckPoint(
                        linkedStuck.copy(
                            subjectId = subjectId,
                            content = cleanTitle,
                            detailNote = if (cleanNote.isNotBlank()) cleanNote else linkedStuck.detailNote,
                        ),
                    )
                }
            } else if (linkedStuck != null && !linkedStuck.isResolved && linkedStuck.causeAndSolution.isBlank()) {
                // 取消标记且未填写解法心得时移除自动同步项；已解决或有心得的卡点保留历史记录
                calendarReviewDao.deleteStuckPointById(linkedStuck.id)
            }

            todoId
        }

        // 事务提交后清理已删除且不再被任何记录引用的孤立照片文件
        if (removedPhotoPaths.isNotEmpty()) {
            finalizeDeletedPhotoFiles(removedPhotoPaths)
        }
        return savedTodoId
    }

    suspend fun toggleTodoDone(todo: TodoEntity) {
        val nextDone = !todo.isDone
        todayDao.setTodoDone(
            id = todo.id,
            isDone = nextDone,
            completedAtMillis = if (nextDone) System.currentTimeMillis() else null,
        )
    }

    suspend fun deferTodoToDate(todo: TodoEntity, targetDate: LocalDate) {
        val targetEpoch = targetDate.toEpochDay()
        if (todo.dateEpochDay == targetEpoch) return
        database.withTransaction {
            val targetExistingFirst = calendarReviewDao.getFirstThingTodoForDate(targetEpoch)
            val keepFirstThing = todo.isFirstThing && targetExistingFirst == null
            calendarReviewDao.updateTodo(
                todo.copy(
                    dateEpochDay = targetEpoch,
                    isFirstThing = keepFirstThing,
                ),
            )
        }
    }

    /**
     * 删除待办并返回用于「撤销」Snackbar 的快照；此时先不删物理图片，待撤销窗口结束后再调 finalizeDeletedPhotoFiles。
     */
    suspend fun deleteTodoWithSnapshot(todoId: Long): DeletedTodoSnapshot? {
        return database.withTransaction {
            val todo = calendarReviewDao.getTodoById(todoId) ?: return@withTransaction null
            val photos = calendarReviewDao.getPhotosForTodo(todoId)
            calendarReviewDao.deletePhotosForTodo(todoId)
            todayDao.deleteTodoById(todoId)
            DeletedTodoSnapshot(todo = todo, photos = photos)
        }
    }

    suspend fun restoreDeletedTodo(snapshot: DeletedTodoSnapshot) {
        database.withTransaction {
            val restoredId = todayDao.insertTodo(snapshot.todo)
            if (snapshot.photos.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    snapshot.photos.map { it.copy(id = 0, todoId = restoredId) },
                )
            }
        }
    }

    suspend fun deleteSinglePhotoById(photo: PhotoAttachmentEntity) {
        calendarReviewDao.deletePhotoById(photo.id)
        finalizeDeletedPhotoFiles(listOf(photo.relativePath))
    }

    suspend fun finalizeDeletedPhotoFiles(relativePaths: List<String>) {
        relativePaths.distinct().forEach { path ->
            if (calendarReviewDao.countReferencesForPath(path) == 0) {
                LocalPhotoManager.deleteFileQuietly(context, path)
            }
        }
    }

    suspend fun cleanupOrphanPhotos(protectedPaths: Set<String> = emptySet()) {
        val referenced = calendarReviewDao.getAllReferencedPaths().toSet()
        LocalPhotoManager.pruneOrphanFiles(context, referenced, protectedPaths)
    }

    // --- Daily Reviews & Next-Day First Thing Sync ---

    suspend fun getFirstThingTodoForDate(date: LocalDate): TodoEntity? {
        return calendarReviewDao.getFirstThingTodoForDate(date.toEpochDay())
    }

    suspend fun saveDailyReview(
        date: LocalDate,
        stamp: String,
        harvest: String,
        weakness: String,
        nextFirstThing: String,
        syncToNextDayFirstThing: Boolean,
    ) {
        val cleanFirstThing = nextFirstThing.trim()
        val now = System.currentTimeMillis()
        database.withTransaction {
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = date.toEpochDay(),
                    stamp = stamp,
                    templateType = "general",
                    fieldOne = harvest.trim(),
                    fieldTwo = weakness.trim(),
                    nextFirstThing = cleanFirstThing,
                    updatedAtMillis = now,
                ),
            )
            if (syncToNextDayFirstThing && cleanFirstThing.isNotBlank()) {
                val nextEpoch = date.plusDays(1).toEpochDay()
                val existingNextFirst = calendarReviewDao.getFirstThingTodoForDate(nextEpoch)
                if (existingNextFirst != null) {
                    calendarReviewDao.updateTodo(
                        existingNextFirst.copy(
                            title = cleanFirstThing,
                            isDone = false,
                            completedAtMillis = null,
                        ),
                    )
                } else {
                    todayDao.insertTodo(
                        TodoEntity(
                            title = cleanFirstThing,
                            dateEpochDay = nextEpoch,
                            isFirstThing = true,
                            createdAtMillis = now,
                        ),
                    )
                }
            }
        }
    }

    // --- Spark Notes & Conversions ---

    suspend fun addSparkNote(content: String, date: LocalDate = LocalDate.now()): Long {
        return todayDao.insertNote(
            DailyNoteEntity(
                dateEpochDay = date.toEpochDay(),
                content = content.trim(),
                createdAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun deleteSparkNote(noteId: Long) {
        todayDao.deleteNoteById(noteId)
    }

    suspend fun restoreSparkNote(note: DailyNoteEntity): Long {
        return todayDao.insertNote(note.copy(id = 0))
    }

    suspend fun convertSparkNoteToTodo(
        note: DailyNoteEntity,
        targetDate: LocalDate = LocalDate.ofEpochDay(note.dateEpochDay),
        subjectId: Long? = null,
    ): Long {
        return addTodo(
            title = note.content.trim(),
            date = targetDate,
            subjectId = subjectId,
        )
    }

    suspend fun convertSparkNoteToStuckPoint(
        note: DailyNoteEntity,
        subjectId: Long? = null,
    ): Long {
        return calendarReviewDao.insertStuckPoint(
            StuckPointEntity(
                sourceDateEpochDay = note.dateEpochDay,
                subjectId = subjectId,
                content = note.content.trim(),
                isResolved = false,
                createdAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    // --- Stuck Points (Blockers Pool) ---

    suspend fun saveStuckPointDetail(
        existing: StuckPointEntity?,
        content: String,
        subjectId: Long?,
        detailNote: String,
        causeAndSolution: String,
        isResolved: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
        sourceDate: LocalDate = LocalDate.now(),
    ): Long {
        val cleanContent = content.trim()
        val cleanNote = detailNote.trim()
        val cleanSolution = causeAndSolution.trim()
        val now = System.currentTimeMillis()
        val todayEpoch = LocalDate.now().toEpochDay()

        val savedId = database.withTransaction {
            val id = if (existing == null) {
                calendarReviewDao.insertStuckPoint(
                    StuckPointEntity(
                        sourceDateEpochDay = sourceDate.toEpochDay(),
                        subjectId = subjectId,
                        content = cleanContent,
                        isResolved = isResolved,
                        resolvedDateEpochDay = if (isResolved) todayEpoch else null,
                        createdAtMillis = now,
                        detailNote = cleanNote,
                        causeAndSolution = cleanSolution,
                    ),
                )
            } else {
                calendarReviewDao.updateStuckPoint(
                    existing.copy(
                        subjectId = subjectId,
                        content = cleanContent,
                        detailNote = cleanNote,
                        causeAndSolution = cleanSolution,
                        isResolved = isResolved,
                        resolvedDateEpochDay = when {
                            isResolved && existing.resolvedDateEpochDay != null -> existing.resolvedDateEpochDay
                            isResolved -> todayEpoch
                            else -> null
                        },
                    ),
                )
                existing.id
            }

            // 仅重写挂载在该 stuckPointId 下的专属照片（来自关联 todoId 的照片如被移除则从 todo 下移除）
            val existingLinkedTodoId = existing?.sourceTodoId
            val linkedTodoPhotos = if (existingLinkedTodoId != null) {
                calendarReviewDao.getPhotosForTodo(existingLinkedTodoId)
            } else {
                emptyList()
            }
            val linkedTodoPathSet = linkedTodoPhotos.map { it.relativePath }.toSet()

            // 如果用户在卡点详情删掉了某张原本挂在关联 todo 上的照片，也同步摘掉
            if (existingLinkedTodoId != null && removedPhotoPaths.isNotEmpty()) {
                val removedSet = removedPhotoPaths.toSet()
                linkedTodoPhotos.filter { it.relativePath in removedSet }.forEach {
                    calendarReviewDao.deletePhotoById(it.id)
                }
            }

            val ownPhotos = keptPhotoPaths.filter { it !in linkedTodoPathSet }
            calendarReviewDao.deletePhotosForStuckPoint(id)
            if (ownPhotos.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    ownPhotos.mapIndexed { idx, path ->
                        PhotoAttachmentEntity(
                            stuckPointId = id,
                            relativePath = path,
                            sortOrder = idx,
                            createdAtMillis = now,
                        )
                    },
                )
            }
            id
        }

        if (removedPhotoPaths.isNotEmpty()) {
            finalizeDeletedPhotoFiles(removedPhotoPaths)
        }
        return savedId
    }

    suspend fun setStuckPointResolved(id: Long, resolved: Boolean) {
        calendarReviewDao.setStuckPointResolved(
            id = id,
            resolved = resolved,
            resolvedDateEpochDay = if (resolved) LocalDate.now().toEpochDay() else null,
        )
    }

    suspend fun deleteStuckPointWithSnapshot(id: Long): DeletedStuckPointSnapshot? {
        return database.withTransaction {
            val item = calendarReviewDao.getStuckPointById(id) ?: return@withTransaction null
            val photos = calendarReviewDao.getPhotosForStuckPoint(id)
            calendarReviewDao.deletePhotosForStuckPoint(id)
            calendarReviewDao.deleteStuckPointById(id)
            if (item.sourceTodoId != null) {
                calendarReviewDao.setTodoStuckFlag(item.sourceTodoId, false)
            }
            DeletedStuckPointSnapshot(stuckPoint = item, photos = photos)
        }
    }

    suspend fun restoreDeletedStuckPoint(snapshot: DeletedStuckPointSnapshot) {
        database.withTransaction {
            val restoredId = calendarReviewDao.insertStuckPoint(snapshot.stuckPoint)
            if (snapshot.photos.isNotEmpty()) {
                calendarReviewDao.insertPhotos(
                    snapshot.photos.map { it.copy(id = 0, stuckPointId = restoredId) },
                )
            }
            if (snapshot.stuckPoint.sourceTodoId != null) {
                calendarReviewDao.setTodoStuckFlag(snapshot.stuckPoint.sourceTodoId, true)
            }
        }
    }

    // --- Weekly Reviews ---

    suspend fun saveWeeklyReview(
        weekStart: LocalDate,
        highlights: String,
        blockersReflection: String,
        nextWeekAdjustment: String,
    ) {
        calendarReviewDao.upsertWeeklyReview(
            WeeklyReviewEntity(
                weekStartEpochDay = weekStart.toEpochDay(),
                highlights = highlights.trim(),
                blockersReflection = blockersReflection.trim(),
                nextWeekAdjustment = nextWeekAdjustment.trim(),
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    // --- Demo Data Management ---

    suspend fun loadDemoData() {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

        fun millisAt(date: LocalDate, hour: Int, minute: Int): Long =
            date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

        // 清理旧照片并离线生成 2 张暖纸手绘风演示图
        LocalPhotoManager.clearAllPhotoFiles(context)
        val mathDiagramPath = DemoPhotoGenerator.generateMathPolarDiagram(context)
        val dsDiagramPath = DemoPhotoGenerator.generateBinaryTreeDiagram(context)

        var firstSubjectId = 0L

        database.withTransaction {
            sessionDao.deleteAllSessions()
            subjectDao.deleteAllSubjects()
            subjectDao.deleteAllGroups()
            todayDao.deleteAllGoals()
            todayDao.deleteAllTodos()
            todayDao.deleteAllReviews()
            todayDao.deleteAllNotes()
            calendarReviewDao.deleteAllPhotos()
            calendarReviewDao.deleteAllDailyPhotos()
            calendarReviewDao.deleteAllStuckPoints()
            calendarReviewDao.deleteAllWeeklyReviews()

            // Primary Goal
            todayDao.insertGoal(
                GoalEntity(
                    title = "考研初试",
                    targetDateEpochDay = today.plusDays(128).toEpochDay(),
                    isPrimary = true,
                    sortOrder = 0,
                ),
            )

            // Active Stage Group + 5 Subjects
            val activeGroupId = subjectDao.insertGroup(
                SubjectGroupEntity(name = "2026 冲刺强化阶段", isArchived = false, sortOrder = 0),
            )
            val mathId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "高等数学",
                    colorId = "indigo",
                    dailyGoalMinutes = 90,
                    weeklyGoalMinutes = 600,
                    sortOrder = 0,
                ),
            )
            firstSubjectId = mathId
            val englishId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "英语阅读与作文",
                    colorId = "amber",
                    dailyGoalMinutes = 60,
                    weeklyGoalMinutes = 360,
                    sortOrder = 1,
                ),
            )
            val dsId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "专业课 · 数据结构",
                    colorId = "bamboo",
                    dailyGoalMinutes = 60,
                    weeklyGoalMinutes = 420,
                    sortOrder = 2,
                ),
            )
            val politicsId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "思想政治",
                    colorId = "bean",
                    dailyGoalMinutes = 30,
                    weeklyGoalMinutes = 210,
                    sortOrder = 3,
                ),
            )
            val coaId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = activeGroupId,
                    name = "计算机组成原理",
                    colorId = "slate",
                    dailyGoalMinutes = 30,
                    weeklyGoalMinutes = 180,
                    sortOrder = 4,
                ),
            )

            // Archived Stage Group
            val archivedGroupId = subjectDao.insertGroup(
                SubjectGroupEntity(name = "春季基础打底（已结课）", isArchived = true, sortOrder = 1),
            )
            val vocabId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = archivedGroupId,
                    name = "词汇与长难句",
                    colorId = "gamboge",
                    dailyGoalMinutes = 45,
                    isArchived = true,
                    sortOrder = 0,
                ),
            )
            val linearId = subjectDao.insertSubject(
                SubjectEntity(
                    groupId = archivedGroupId,
                    name = "线代基础讲义",
                    colorId = "ochre",
                    dailyGoalMinutes = 60,
                    isArchived = true,
                    sortOrder = 1,
                ),
            )

            // Study sessions (65+ days, exact 12-day continuous streak ending today)
            val sessions = mutableListOf<StudySessionEntity>()
            fun addSession(
                subjectId: Long,
                daysAgo: Long,
                startHour: Int,
                startMin: Int,
                durationMinutes: Int,
                note: String = "",
                manual: Boolean = false,
            ) {
                val date = today.minusDays(daysAgo)
                val startMs = millisAt(date, startHour, startMin)
                val durSec = durationMinutes * 60L
                sessions += StudySessionEntity(
                    subjectId = subjectId,
                    dateEpochDay = date.toEpochDay(),
                    startTimeMillis = startMs,
                    endTimeMillis = startMs + durSec * 1000L,
                    durationSeconds = durSec,
                    note = note,
                    isManualEntry = manual,
                )
            }

            // Today: 145 min (2h 25m)
            addSession(mathId, 0, 8, 30, 65, "二重积分极坐标换元 12 道例题")
            addSession(englishId, 0, 10, 15, 45, "2022 英语阅读 Text 2 精读与生词")
            addSession(dsId, 0, 14, 0, 35, "二叉树非递归遍历手写复习", manual = true)

            val recentPattern = listOf(
                Triple(mathId, 75, "中值定理综合题"),
                Triple(englishId, 50, "真题长难句拆解"),
                Triple(dsId, 60, "图的最短路径算法"),
                Triple(politicsId, 35, "马原辩证法刷题"),
                Triple(coaId, 45, "Cache 映射计算"),
            )
            for (d in 1L..11L) {
                val primary = recentPattern[(d.toInt()) % recentPattern.size]
                val secondary = recentPattern[(d.toInt() + 1) % recentPattern.size]
                val bonus = if (d % 3L == 0L) 30 else if (d % 2L == 0L) 15 else 0
                addSession(primary.first, d, 9, 0, primary.second + bonus, primary.third)
                addSession(secondary.first, d, 14, 30, secondary.second, secondary.third)
                if (d % 2L == 1L) {
                    val tertiary = recentPattern[(d.toInt() + 2) % recentPattern.size]
                    addSession(tertiary.first, d, 19, 30, 35 + (d.toInt() * 3 % 25), tertiary.third)
                }
            }

            val activeIds = listOf(mathId, englishId, dsId, politicsId, coaId)
            for (d in 13L..34L) {
                if (d == 18L || d == 25L || d == 31L) continue
                val s1 = activeIds[(d.toInt() * 2) % activeIds.size]
                val s2 = activeIds[(d.toInt() * 2 + 1) % activeIds.size]
                val dur1 = 45 + ((d.toInt() * 17) % 55)
                val dur2 = 30 + ((d.toInt() * 13) % 45)
                addSession(s1, d, 9, 15, dur1, "阶段强化训练")
                if (d % 3L != 0L) {
                    addSession(s2, d, 15, 0, dur2, "错题复盘巩固")
                }
            }

            for (d in 36L..72L) {
                if (d % 4L == 0L || d % 7L == 0L) continue
                val subj = if (d % 2L == 0L) vocabId else linearId
                val dur = 40 + ((d.toInt() * 11) % 50)
                addSession(subj, d, 10, 0, dur, "春季基础阶段积累")
                if (d % 3L == 1L) {
                    val other = if (subj == vocabId) linearId else vocabId
                    addSession(other, d, 16, 0, 35 + ((d.toInt() * 7) % 30), "基础巩固")
                }
            }
            sessionDao.insertSessions(sessions)

            // Multi-day Todos with notes, photos, first-thing & stuck-point flags
            val todayFirstThingId = todayDao.insertTodo(
                TodoEntity(
                    title = "先把高数讲义 P42 那道曲面积分重做一遍，再核对昨天的错题本思路",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = mathId,
                    isDone = false,
                    isFirstThing = true,
                    note = "昨晚卡在极坐标区域边界判定，今天先重画草图，再对照雅可比行列式 r 核对步骤。",
                    sortOrder = 0,
                    createdAtMillis = millisAt(today.minusDays(1), 22, 15),
                ),
            )
            val mathTodoId = todayDao.insertTodo(
                TodoEntity(
                    title = "完成高数二重积分 12 道例题并整理极坐标易错步骤",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = mathId,
                    isDone = false,
                    isStuckPoint = true,
                    note = "重点复盘偏心圆 r = 2cosθ 的角度上下限，已附手绘错题草图与栈帧笔记方便对照。",
                    sortOrder = 1,
                    createdAtMillis = millisAt(today, 8, 20),
                ),
            )
            val englishTodoId = todayDao.insertTodo(
                TodoEntity(
                    title = "精读 2022 英语阅读 Text 2 并整理生词",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = englishId,
                    isDone = true,
                    completedAtMillis = millisAt(today, 11, 5),
                    note = "拆解第 3 段长难句倒装结构，生词已记入当日闪念。",
                    sortOrder = 2,
                    createdAtMillis = millisAt(today, 8, 22),
                ),
            )
            val dsTodoId = todayDao.insertTodo(
                TodoEntity(
                    title = "复习数据结构二叉树非递归遍历模板",
                    dateEpochDay = today.toEpochDay(),
                    subjectId = dsId,
                    isDone = false,
                    isStuckPoint = true,
                    note = "后序非递归遍历容易漏掉 prev 指针回溯判断，手写一遍栈帧变化过程。",
                    sortOrder = 3,
                    createdAtMillis = millisAt(today, 13, 50),
                ),
            )

            // Yesterday & earlier todos (for calendar markers & weekly completion stats)
            todayDao.insertTodo(
                TodoEntity(
                    title = "整理马原辩证法 20 道高频单选错题",
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    subjectId = politicsId,
                    isDone = true,
                    completedAtMillis = millisAt(today.minusDays(1), 17, 40),
                    note = "区分矛盾的同一性与斗争性表述陷阱。",
                    createdAtMillis = millisAt(today.minusDays(1), 9, 0),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "刷完 Cache 组相联映射计算题 6 道",
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    subjectId = coaId,
                    isDone = false,
                    note = "昨天时间不够剩最后 2 道主存地址划分题，可一键顺延至今天。",
                    createdAtMillis = millisAt(today.minusDays(1), 14, 0),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "英语真题 2021 Text 4 精翻与长难句笔记",
                    dateEpochDay = today.minusDays(2).toEpochDay(),
                    subjectId = englishId,
                    isDone = true,
                    completedAtMillis = millisAt(today.minusDays(2), 16, 20),
                    createdAtMillis = millisAt(today.minusDays(2), 9, 30),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "默写图的最短路径 Dijkstra 与 Floyd 模板",
                    dateEpochDay = today.minusDays(3).toEpochDay(),
                    subjectId = dsId,
                    isDone = true,
                    completedAtMillis = millisAt(today.minusDays(3), 20, 10),
                    createdAtMillis = millisAt(today.minusDays(3), 10, 0),
                ),
            )
            todayDao.insertTodo(
                TodoEntity(
                    title = "完成高数中值定理专项小测（45 分钟限时）",
                    dateEpochDay = today.plusDays(1).toEpochDay(),
                    subjectId = mathId,
                    isDone = false,
                    note = "优先练罗尔定理构造辅助函数的 3 类常见题型。",
                    createdAtMillis = millisAt(today, 15, 0),
                ),
            )

            // Attach the 2 offline hand-drawn demo diagrams
            calendarReviewDao.insertPhotos(
                listOf(
                    PhotoAttachmentEntity(
                        todoId = mathTodoId,
                        relativePath = mathDiagramPath,
                        sortOrder = 0,
                        createdAtMillis = millisAt(today, 9, 40),
                    ),
                    PhotoAttachmentEntity(
                        todoId = mathTodoId,
                        relativePath = dsDiagramPath,
                        sortOrder = 1,
                        createdAtMillis = millisAt(today, 9, 42),
                    ),
                    PhotoAttachmentEntity(
                        todoId = dsTodoId,
                        relativePath = dsDiagramPath,
                        sortOrder = 0,
                        createdAtMillis = millisAt(today, 14, 30),
                    ),
                ),
            )

            // Daily Reviews across recent days (leaving today unstamped initially so user can stamp live,
            // while yesterday/2d/3d/5d ago show rich vermilion stamp markers on the calendar)
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    stamp = "笃定",
                    templateType = "general",
                    fieldOne = "上午数学进入状态很快，中值定理综合题独立做出 4 道；下午马原刷题正确率回升到 85%。",
                    fieldTwo = "晚间计组 Cache 题读题略急，主存块内偏移位数算错 1 次。",
                    nextFirstThing = "先把高数讲义 P42 那道曲面积分重做一遍，再核对昨天的错题本思路",
                    updatedAtMillis = millisAt(today.minusDays(1), 22, 15),
                ),
            )
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(2).toEpochDay(),
                    stamp = "平稳",
                    templateType = "general",
                    fieldOne = "英语真题精读节奏很稳，拆通了 3 个嵌套定语从句。",
                    fieldTwo = "午休超时 20 分钟，下午开局稍慢。",
                    nextFirstThing = "早上先刷 20 道马原单选找手感",
                    updatedAtMillis = millisAt(today.minusDays(2), 22, 5),
                ),
            )
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(3).toEpochDay(),
                    stamp = "走神",
                    templateType = "general",
                    fieldOne = "默写完图的最短路径代码，边界条件写全了。",
                    fieldTwo = "晚上看了一眼手机导致走神 15 分钟，明天手机放书包里。",
                    nextFirstThing = "限时 35 分钟做完英语 2021 Text 4",
                    updatedAtMillis = millisAt(today.minusDays(3), 22, 30),
                ),
            )
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(5).toEpochDay(),
                    stamp = "笃定",
                    templateType = "general",
                    fieldOne = "全天按计划推进 3 门主课，收尾轻松。",
                    fieldTwo = "高数草稿纸太乱，演算时翻找费时间。",
                    nextFirstThing = "把本周错题按题型归类贴好标签",
                    updatedAtMillis = millisAt(today.minusDays(5), 21, 50),
                ),
            )

            // Stuck Points Pool (3 unresolved + 1 resolved with solution notes)
            calendarReviewDao.insertStuckPoints(
                listOf(
                    StuckPointEntity(
                        sourceDateEpochDay = today.toEpochDay(),
                        subjectId = mathId,
                        content = "二重积分极坐标换元：偏心圆区域上限与雅可比行列式易漏",
                        isResolved = false,
                        createdAtMillis = millisAt(today, 9, 45),
                        sourceTodoId = mathTodoId,
                        detailNote = "遇到圆心不在原点的区域（如 x²+y²≤2x）容易直接把上限写成常数 2，或忘记乘 r。",
                        causeAndSolution = "先画草图从原点引射线解出 r(θ)=2cosθ；列式先写雅可比 r dr dθ，再填被积函数。",
                    ),
                    StuckPointEntity(
                        sourceDateEpochDay = today.toEpochDay(),
                        subjectId = dsId,
                        content = "二叉树后序非递归遍历：如何判断右子树已访问过",
                        isResolved = false,
                        createdAtMillis = millisAt(today, 14, 35),
                        sourceTodoId = dsTodoId,
                        detailNote = "手写时经常反复压入右孩子导致死循环。",
                        causeAndSolution = "维护 prev 记录最近一次出栈访问的节点，当 cur.right == null || cur.right == prev 时即可出栈。",
                    ),
                    StuckPointEntity(
                        sourceDateEpochDay = today.minusDays(1).toEpochDay(),
                        subjectId = coaId,
                        content = "组相联 Cache 地址划分：Tag / 组号 / 块内偏移位数易混",
                        isResolved = false,
                        createdAtMillis = millisAt(today.minusDays(1), 20, 20),
                        detailNote = "按字节编址与按字编址切换时，块内偏移位数经常多算或少算 2 位。",
                        causeAndSolution = "",
                    ),
                    StuckPointEntity(
                        sourceDateEpochDay = today.minusDays(4).toEpochDay(),
                        subjectId = englishId,
                        content = "阅读理解态度题中 ambivalent 与 indifferent 辨析",
                        isResolved = true,
                        resolvedDateEpochDay = today.minusDays(2).toEpochDay(),
                        createdAtMillis = millisAt(today.minusDays(4), 16, 10),
                        detailNote = "真题里常把两者当干扰项互换。",
                        causeAndSolution = "ambivalent = 矛盾纠结（正反兼有）；indifferent = 漠不关心（真题常为陪跑错项）。已做完 5 道真题复验掌握。",
                    ),
                ),
            )

            // Weekly Reviews (this week & last week)
            calendarReviewDao.upsertWeeklyReview(
                WeeklyReviewEntity(
                    weekStartEpochDay = thisMonday.toEpochDay(),
                    highlights = "本周高数二重积分与数据结构树/图专题推进稳健，连续专注节奏保持良好，英语阅读精读方法已经顺手。",
                    blockersReflection = "偏心圆极坐标换元和后序非递归栈帧还不够熟练；周三晚间被消息打断一次，晚自习开手机飞行模式最省心。",
                    nextWeekAdjustment = "1. 每天早上前 60 分钟固定主攻高数错题复盘；\n2. 计组 Cache 映射专题集中刷完 10 道真题并清掉卡点；\n3. 保持每晚 22:00 一分钟落印复盘。",
                    updatedAtMillis = millisAt(today, 17, 20),
                ),
            )
            calendarReviewDao.upsertWeeklyReview(
                WeeklyReviewEntity(
                    weekStartEpochDay = thisMonday.minusWeeks(1).toEpochDay(),
                    highlights = "完成高数多元微分收尾与英语 2021 真题 4 篇精读，全周累计专注突破 16 小时。",
                    blockersReflection = "草稿纸演算偏乱，回查错因耗时长。",
                    nextWeekAdjustment = "启用分区草稿纸习惯，每道题标清题号再演算。",
                    updatedAtMillis = millisAt(thisMonday.minusDays(1), 21, 45),
                ),
            )

            // Spark notes for today & yesterday
            todayDao.insertNote(
                DailyNoteEntity(
                    dateEpochDay = today.toEpochDay(),
                    content = "极坐标换元时记得检查 r 的下限是否穿过原点，别漏掉雅可比行列式 r。",
                    createdAtMillis = millisAt(today, 9, 12),
                ),
            )
            todayDao.insertNote(
                DailyNoteEntity(
                    dateEpochDay = today.toEpochDay(),
                    content = "英语完形高频词组：attribute A to B / account for，晚点整理进错词本。",
                    createdAtMillis = millisAt(today, 10, 48),
                ),
            )
            todayDao.insertNote(
                DailyNoteEntity(
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    content = "写计组题前先在草稿纸顶部标明「按字节编址还是按字编址」，防低级失误。",
                    createdAtMillis = millisAt(today.minusDays(1), 19, 55),
                ),
            )
            // Keep unused IDs cleanly referenced
            @Suppress("UNUSED_VARIABLE")
            val _refs = listOf(todayFirstThingId, englishTodoId)
        }

        dataStore.edit { prefs ->
            prefs[LuoBiPrefKeys.SELECTED_SUBJECT_ID] = firstSubjectId
            prefs[LuoBiPrefKeys.DAILY_GOAL_MINUTES] = 240
            prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = -1L
            prefs[LuoBiPrefKeys.DEMO_DATA_LOADED] = true
            prefs[LuoBiPrefKeys.GOAL_MOTTO] = "静水流深，一日一进"
        }
    }

    suspend fun clearAllData() {
        database.withTransaction {
            sessionDao.deleteAllSessions()
            subjectDao.deleteAllSubjects()
            subjectDao.deleteAllGroups()
            todayDao.deleteAllGoals()
            todayDao.deleteAllTodos()
            todayDao.deleteAllReviews()
            todayDao.deleteAllNotes()
            calendarReviewDao.deleteAllPhotos()
            calendarReviewDao.deleteAllDailyPhotos()
            calendarReviewDao.deleteAllStuckPoints()
            calendarReviewDao.deleteAllWeeklyReviews()
        }
        LocalPhotoManager.clearAllPhotoFiles(context)
        dataStore.edit { prefs ->
            prefs.remove(LuoBiPrefKeys.SELECTED_SUBJECT_ID)
            prefs[LuoBiPrefKeys.FIRST_THING_DONE_EPOCH_DAY] = -1L
            prefs[LuoBiPrefKeys.DEMO_DATA_LOADED] = false
        }
    }

    companion object {
        fun calculateStreakDays(
            sessions: List<StudySessionEntity>,
            today: LocalDate = LocalDate.now(),
        ): Int {
            if (sessions.isEmpty()) return 0
            val activeDays = sessions
                .filter { it.durationSeconds > 0L }
                .map { it.dateEpochDay }
                .toHashSet()
            val todayEpoch = today.toEpochDay()
            var cursor = when {
                todayEpoch in activeDays -> todayEpoch
                (todayEpoch - 1L) in activeDays -> todayEpoch - 1L
                else -> return 0
            }
            var streak = 0
            while (cursor in activeDays) {
                streak++
                cursor--
            }
            return streak
        }
    }
}
