package com.luobi.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.room.withTransaction
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.LuoBiDatabase
import com.luobi.app.data.local.LuoBiPrefKeys
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.luobiDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class AppPreferencesState(
    val selectedSubjectId: Long? = null,
    val dailyGoalMinutes: Int = 240,
    val hapticsEnabled: Boolean = true,
    val firstThingDoneEpochDay: Long = -1L,
    val demoDataLoaded: Boolean = false,
    val goalMotto: String = "静水流深，一日一进",
    val notificationGuideDismissed: Boolean = false,
)

class LuoBiRepository(
    private val context: Context,
    private val database: LuoBiDatabase,
) {
    private val subjectDao = database.subjectDao()
    private val sessionDao = database.studySessionDao()
    private val todayDao = database.todayDao()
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
        val id = subjectDao.insertSubject(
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
        return id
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
            // 跨零点且次日不超过今天：按 00:00 边界拆分为两笔记录，日/周/热力图归日更准确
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
            // 未跨零点，或次日为未来日期（不写入未来日期以免污染热力图）：整笔归入起始日期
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

    // --- Today (Goal, Todos, Quick Review, Spark Notes) ---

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

    suspend fun addTodo(title: String, date: LocalDate, subjectId: Long? = null): Long {
        return todayDao.insertTodo(
            TodoEntity(
                title = title.trim(),
                dateEpochDay = date.toEpochDay(),
                subjectId = subjectId,
                isDone = false,
            ),
        )
    }

    suspend fun toggleTodoDone(todo: TodoEntity) {
        val nextDone = !todo.isDone
        todayDao.setTodoDone(
            id = todo.id,
            isDone = nextDone,
            completedAtMillis = if (nextDone) System.currentTimeMillis() else null,
        )
    }

    suspend fun saveQuickDailyReview(
        date: LocalDate,
        stamp: String,
        summary: String,
        nextFirstThing: String,
    ) {
        todayDao.upsertReview(
            DailyReviewEntity(
                dateEpochDay = date.toEpochDay(),
                stamp = stamp,
                templateType = "general",
                fieldOne = summary.trim(),
                fieldTwo = "",
                nextFirstThing = nextFirstThing.trim(),
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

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

    // --- Demo Data Management ---

    suspend fun loadDemoData() {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()

        fun millisAt(date: LocalDate, hour: Int, minute: Int): Long =
            date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

        var firstSubjectId = 0L

        database.withTransaction {
            sessionDao.deleteAllSessions()
            subjectDao.deleteAllSubjects()
            subjectDao.deleteAllGroups()
            todayDao.deleteAllGoals()
            todayDao.deleteAllTodos()
            todayDao.deleteAllReviews()
            todayDao.deleteAllNotes()

            // Primary Goal
            todayDao.insertGoal(
                GoalEntity(
                    title = "考研初试",
                    targetDateEpochDay = today.plusDays(128).toEpochDay(),
                    isPrimary = true,
                    sortOrder = 0,
                ),
            )

            // Active Stage Group + 5 Subjects (tests smooth horizontal scrolling with long names too)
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

            // Archived Stage Group + Historical Subjects (keeps historical analytics intact!)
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

            // Build realistic sessions across 65 days (including 12-day consecutive streak ending today)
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

            // Today: total 145 min (2h 25m) across 3 sessions
            addSession(mathId, 0, 8, 30, 65, "二重积分极坐标换元 12 道例题")
            addSession(englishId, 0, 10, 15, 45, "2022 英语阅读 Text 2 精读与生词")
            addSession(dsId, 0, 14, 0, 35, "二叉树非递归遍历手写复习", manual = true)

            // Days 1..11 ago (completes 12-day continuous streak)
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

            // Days 13..34 ago (skip day 12 to keep exact 12-day streak; rich 30-day trend & heatmap)
            val activeIds = listOf(mathId, englishId, dsId, politicsId, coaId)
            for (d in 13L..34L) {
                if (d == 18L || d == 25L || d == 31L) continue // realistic rest days
                val s1 = activeIds[(d.toInt() * 2) % activeIds.size]
                val s2 = activeIds[(d.toInt() * 2 + 1) % activeIds.size]
                val dur1 = 45 + ((d.toInt() * 17) % 55)
                val dur2 = 30 + ((d.toInt() * 13) % 45)
                addSession(s1, d, 9, 15, dur1, "阶段强化训练")
                if (d % 3L != 0L) {
                    addSession(s2, d, 15, 0, dur2, "错题复盘巩固")
                }
            }

            // Days 36..72 ago: archived Spring foundation stage sessions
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

            // Today's Todos (including a 2-line todo to verify multi-line ink strikethrough!)
            todayDao.insertTodos(
                listOf(
                    TodoEntity(
                        title = "完成高数二重积分 12 道例题并整理极坐标易错步骤",
                        dateEpochDay = today.toEpochDay(),
                        subjectId = mathId,
                        sortOrder = 0,
                    ),
                    TodoEntity(
                        title = "精读 2022 英语阅读 Text 2 并整理生词",
                        dateEpochDay = today.toEpochDay(),
                        subjectId = englishId,
                        sortOrder = 1,
                    ),
                    TodoEntity(
                        title = "复习数据结构二叉树遍历模板",
                        dateEpochDay = today.toEpochDay(),
                        subjectId = dsId,
                        sortOrder = 2,
                    ),
                ),
            )

            // Yesterday's review so "坐下第一件事" appears naturally (2-line text!)
            todayDao.upsertReview(
                DailyReviewEntity(
                    dateEpochDay = today.minusDays(1).toEpochDay(),
                    stamp = "笃定",
                    templateType = "general",
                    fieldOne = "上午数学进入状态很快，下午英语略困但坚持写完。",
                    nextFirstThing = "先把高数讲义 P42 那道曲面积分重做一遍，再核对昨天的错题本思路",
                    updatedAtMillis = millisAt(today.minusDays(1), 22, 15),
                ),
            )

            // Spark notes for today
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
        }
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
