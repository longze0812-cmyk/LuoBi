package com.luobi.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luobi.app.data.repository.AppPreferencesState
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.timer.FocusTimerController
import com.luobi.app.ui.analytics.AnalyticsScreen
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.navigation.LuoBiDestination
import com.luobi.app.ui.placeholders.StagePlaceholderScreen
import com.luobi.app.ui.settings.SettingsBottomSheet
import com.luobi.app.ui.subjects.SubjectManagementScreen
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiTheme
import com.luobi.app.ui.timer.FocusTimerScreen
import com.luobi.app.ui.today.TodayScreen
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class OverlayScreen {
    NONE,
    SUBJECTS,
    FOCUS_TIMER,
}

class MainActivity : ComponentActivity() {

    private var openTimerSignal by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)

        val app = application as LuoBiApplication
        setContent {
            LuoBiTheme {
                LuoBiAppRoot(
                    repository = app.repository,
                    timerController = app.timerController,
                    openTimerSignal = openTimerSignal,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        (application as? LuoBiApplication)?.timerController?.refreshNow()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_TIMER, false) == true) {
            openTimerSignal += 1
        }
    }

    companion object {
        const val EXTRA_OPEN_TIMER = "com.luobi.app.EXTRA_OPEN_TIMER"
    }
}

@Composable
fun LuoBiAppRoot(
    repository: LuoBiRepository,
    timerController: FocusTimerController,
    openTimerSignal: Int,
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()
    val today = remember { LocalDate.now() }

    var currentDestination by remember { mutableStateOf(LuoBiDestination.TODAY) }
    var overlayScreen by remember { mutableStateOf(OverlayScreen.NONE) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    // 点击通知栏直达专注页
    LaunchedEffect(openTimerSignal) {
        if (openTimerSignal > 0) {
            overlayScreen = OverlayScreen.FOCUS_TIMER
        }
    }

    // 系统返回键优先退出子页面
    BackHandler(enabled = overlayScreen != OverlayScreen.NONE) {
        overlayScreen = OverlayScreen.NONE
    }

    // Android 13+/15 通知权限请求器
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // 无论允许或拒绝都不阻塞计时器体验
    }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 观察真实 Room & DataStore 数据流
    val prefs by repository.preferencesFlow.collectAsState(initial = AppPreferencesState())
    val allGroups by repository.observeAllGroups().collectAsState(initial = emptyList())
    val allSubjects by repository.observeAllSubjects().collectAsState(initial = emptyList())
    val activeSubjects by repository.observeActiveSubjects().collectAsState(initial = emptyList())
    val allSessions by repository.observeAllSessions().collectAsState(initial = emptyList())
    val primaryGoal by repository.observePrimaryGoal().collectAsState(initial = null)
    val todayTodos by repository.observeTodosByDate(today).collectAsState(initial = emptyList())
    val todayReview by repository.observeReviewByDate(today).collectAsState(initial = null)
    val latestFirstThingReview by repository.observeLatestFirstThing(today).collectAsState(initial = null)
    val todaySparkNotes by repository.observeNotesByDate(today).collectAsState(initial = emptyList())
    val timerState by timerController.uiState.collectAsState()

    val allSubjectsMap = remember(allSubjects) { allSubjects.associateBy { it.id } }
    val todayEpoch = remember(today) { today.toEpochDay() }
    val todayTotalSeconds = remember(allSessions, todayEpoch) {
        allSessions.filter { it.dateEpochDay == todayEpoch }.sumOf { it.durationSeconds }
    }
    val streakDays = remember(allSessions, today) {
        LuoBiRepository.calculateStreakDays(allSessions, today)
    }
    val firstThingDone = prefs.firstThingDoneEpochDay == todayEpoch
    val hasAnyData = allGroups.isNotEmpty() || allSubjects.isNotEmpty() || allSessions.isNotEmpty() || primaryGoal != null

    AnimatedContent(
        targetState = overlayScreen,
        transitionSpec = {
            fadeIn(LuoBiMotion.pageSpec(reduceMotion = reduceMotion)) togetherWith
                fadeOut(LuoBiMotion.pageSpec(reduceMotion = reduceMotion))
        },
        label = "root_overlay_transition",
    ) { overlay ->
        when (overlay) {
            OverlayScreen.SUBJECTS -> {
                SubjectManagementScreen(
                    groups = allGroups,
                    subjects = allSubjects,
                    hapticsEnabled = prefs.hapticsEnabled,
                    onBack = { overlayScreen = OverlayScreen.NONE },
                    onAddStageGroup = { name ->
                        scope.launch { repository.addStageGroup(name) }
                    },
                    onRenameStageGroup = { group, newName ->
                        scope.launch { repository.renameStageGroup(group, newName) }
                    },
                    onSetGroupArchived = { groupId, archived ->
                        scope.launch { repository.setGroupArchived(groupId, archived) }
                    },
                    onMoveGroupOrder = { list, from, to ->
                        scope.launch { repository.moveGroupOrder(list, from, to) }
                    },
                    onAddSubject = { groupId, name, colorId, dailyMin, weeklyMin ->
                        scope.launch {
                            val targetGroupId = groupId ?: repository.ensureDefaultGroup()
                            val newId = repository.addSubject(targetGroupId, name, colorId, dailyMin, weeklyMin)
                            if (prefs.selectedSubjectId == null) {
                                repository.setSelectedSubjectId(newId)
                            }
                        }
                    },
                    onUpdateSubject = { updated ->
                        scope.launch { repository.updateSubject(updated) }
                    },
                    onSetSubjectArchived = { id, archived ->
                        scope.launch { repository.setSubjectArchived(id, archived) }
                    },
                    onMoveSubjectOrder = { list, from, to ->
                        scope.launch { repository.moveSubjectOrder(list, from, to) }
                    },
                    onCheckSubjectSessionCount = { subjectId ->
                        repository.countSessionsForSubject(subjectId)
                    },
                    onDeleteSubject = { id ->
                        scope.launch { repository.deleteSubject(id) }
                    },
                )
            }

            OverlayScreen.FOCUS_TIMER -> {
                FocusTimerScreen(
                    timerState = timerState,
                    activeSubjects = activeSubjects,
                    allSubjectsMap = allSubjectsMap,
                    selectedSubjectId = prefs.selectedSubjectId,
                    recentSessions = allSessions,
                    todaySparkNotes = todaySparkNotes,
                    hapticsEnabled = prefs.hapticsEnabled,
                    notificationGuideDismissed = prefs.notificationGuideDismissed,
                    onBack = { overlayScreen = OverlayScreen.NONE },
                    onSelectSubject = { subj ->
                        scope.launch { repository.setSelectedSubjectId(subj.id) }
                        timerController.selectSubjectIfIdle(subj.id, subj.name)
                    },
                    onSetMode = { mode -> timerController.setMode(mode) },
                    onSetTargetMinutes = { mins -> timerController.setTargetMinutes(mins) },
                    onStartTimer = { subj ->
                        scope.launch { repository.setSelectedSubjectId(subj.id) }
                        timerController.start(subj.id, subj.name)
                    },
                    onPauseTimer = { timerController.pause() },
                    onResumeTimer = { timerController.resume() },
                    onFinishAndSave = { note ->
                        scope.launch { timerController.finishAndSave(note) }
                    },
                    onDiscardTimer = { timerController.discard() },
                    onAddSparkNote = { content ->
                        scope.launch { repository.addSparkNote(content, LocalDate.now()) }
                    },
                    onDeleteSparkNote = { noteId ->
                        scope.launch { repository.deleteSparkNote(noteId) }
                    },
                    onAddManualSession = { subjectId, date, hour, minute, durationMin, note ->
                        scope.launch {
                            val zone = ZoneId.systemDefault()
                            val startMs = date.atTime(LocalTime.of(hour, minute))
                                .atZone(zone)
                                .toInstant()
                                .toEpochMilli()
                            val durSec = durationMin * 60L
                            repository.recordStudySession(
                                subjectId = subjectId,
                                startTimeMillis = startMs,
                                endTimeMillis = startMs + durSec * 1000L,
                                durationSeconds = durSec,
                                note = note,
                                isManualEntry = true,
                                dateOverride = date,
                            )
                        }
                    },
                    onUpdateSession = { updated ->
                        scope.launch { repository.updateStudySession(updated) }
                    },
                    onDeleteSession = { sessionId ->
                        scope.launch { repository.deleteStudySession(sessionId) }
                    },
                    onRequestNotificationPermission = requestNotificationPermission,
                    onDismissNotificationGuide = {
                        scope.launch { repository.setNotificationGuideDismissed(true) }
                    },
                )
            }

            OverlayScreen.NONE -> {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LuoBiColors.PaperBackground)
                        .statusBarsPadding(),
                    containerColor = LuoBiColors.PaperBackground,
                    bottomBar = {
                        LuoBiBottomBar(
                            current = currentDestination,
                            onSelect = { currentDestination = it },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        Crossfade(
                            targetState = currentDestination,
                            animationSpec = LuoBiMotion.pageSpec(reduceMotion = reduceMotion),
                            label = "tab_crossfade",
                        ) { destination ->
                            when (destination) {
                                LuoBiDestination.TODAY -> TodayScreen(
                                    primaryGoal = primaryGoal,
                                    goalMotto = prefs.goalMotto,
                                    activeSubjects = activeSubjects,
                                    allSubjectsMap = allSubjectsMap,
                                    selectedSubjectId = prefs.selectedSubjectId,
                                    todayTotalSeconds = todayTotalSeconds,
                                    dailyGoalMinutes = prefs.dailyGoalMinutes,
                                    streakDays = streakDays,
                                    firstThingText = latestFirstThingReview?.nextFirstThing,
                                    firstThingDone = firstThingDone,
                                    todayReview = todayReview,
                                    todayTodos = todayTodos,
                                    timerState = timerState,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    hasAnyHistoricalData = allSessions.isNotEmpty() || allGroups.isNotEmpty(),
                                    onSelectSubject = { subjId ->
                                        scope.launch { repository.setSelectedSubjectId(subjId) }
                                    },
                                    onStartSprintClick = { subj ->
                                        if (subj != null) {
                                            timerController.selectSubjectIfIdle(subj.id, subj.name)
                                            overlayScreen = OverlayScreen.FOCUS_TIMER
                                        } else {
                                            overlayScreen = OverlayScreen.SUBJECTS
                                        }
                                    },
                                    onResumeActiveTimerClick = {
                                        overlayScreen = OverlayScreen.FOCUS_TIMER
                                    },
                                    onToggleFirstThing = {
                                        scope.launch {
                                            repository.setFirstThingDoneForToday(today, !firstThingDone)
                                        }
                                    },
                                    onSaveQuickReview = { stamp, summary, nextFirstThing ->
                                        scope.launch {
                                            repository.saveQuickDailyReview(today, stamp, summary, nextFirstThing)
                                        }
                                    },
                                    onToggleTodo = { todo ->
                                        scope.launch { repository.toggleTodoDone(todo) }
                                    },
                                    onAddTodo = { title, subjectId ->
                                        scope.launch { repository.addTodo(title, today, subjectId) }
                                    },
                                    onNavigateToCalendar = {
                                        currentDestination = LuoBiDestination.CALENDAR
                                    },
                                    onSubjectsClick = {
                                        overlayScreen = OverlayScreen.SUBJECTS
                                    },
                                    onSettingsClick = {
                                        showSettingsSheet = true
                                    },
                                    onLoadDemoData = {
                                        scope.launch { repository.loadDemoData() }
                                    },
                                )

                                LuoBiDestination.CALENDAR -> StagePlaceholderScreen(
                                    title = "日历",
                                    subtitle = "月/周手势切换、待办顺延\n计时轴与每日一分钟复盘",
                                    stageHint = "阶段 3 上线",
                                )

                                LuoBiDestination.ANALYTICS -> AnalyticsScreen(
                                    groups = allGroups,
                                    allSubjects = allSubjects,
                                    allSessions = allSessions,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    onStartFocusClick = {
                                        if (activeSubjects.isNotEmpty()) {
                                            val target = activeSubjects.firstOrNull { it.id == prefs.selectedSubjectId }
                                                ?: activeSubjects.first()
                                            timerController.selectSubjectIfIdle(target.id, target.name)
                                            overlayScreen = OverlayScreen.FOCUS_TIMER
                                        } else {
                                            overlayScreen = OverlayScreen.SUBJECTS
                                        }
                                    },
                                    onLoadDemoData = {
                                        scope.launch { repository.loadDemoData() }
                                    },
                                )

                                LuoBiDestination.RESOURCES -> StagePlaceholderScreen(
                                    title = "资料",
                                    subtitle = "多级分类文件夹、PDF / Word 阅览\n网址收藏卡片与本地私密锁",
                                    stageHint = "阶段 4 上线",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            prefs = prefs,
            primaryGoal = primaryGoal,
            hasAnyData = hasAnyData,
            onDismiss = { showSettingsSheet = false },
            onUpdateDailyGoal = { mins ->
                scope.launch { repository.setDailyGoalMinutes(mins) }
            },
            onUpdateHaptics = { enabled ->
                scope.launch { repository.setHapticsEnabled(enabled) }
            },
            onSavePrimaryGoal = { title, targetDate, motto ->
                scope.launch { repository.savePrimaryGoal(title, targetDate, motto) }
            },
            onLoadDemoData = {
                scope.launch { repository.loadDemoData() }
            },
            onClearAllData = {
                scope.launch {
                    timerController.discard()
                    repository.clearAllData()
                }
            },
            onRequestNotificationPermission = requestNotificationPermission,
        )
    }
}

@Composable
private fun LuoBiBottomBar(
    current: LuoBiDestination,
    onSelect: (LuoBiDestination) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LuoBiColors.CardIvory)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = LuoBiColors.DividerStroke)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LuoBiDestination.entries.forEach { destination ->
                val selected = destination == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .luobiPressFeedback { onSelect(destination) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (selected) destination.selectedIcon else destination.icon,
                        contentDescription = destination.label,
                        tint = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = destination.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
