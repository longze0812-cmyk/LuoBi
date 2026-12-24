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
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.repository.AppPreferencesState
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.timer.FocusTimerController
import com.luobi.app.ui.analytics.AnalyticsScreen
import com.luobi.app.ui.calendar.AllTodosScreen
import com.luobi.app.ui.calendar.CalendarHubScreen
import com.luobi.app.ui.calendar.DailyReviewBottomSheet
import com.luobi.app.ui.calendar.PhotoFullscreenViewerDialog
import com.luobi.app.ui.calendar.TodoEditorBottomSheet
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

enum class OverlayScreen {
    NONE,
    SUBJECTS,
    FOCUS_TIMER,
    ALL_TODOS,
}

private data class PhotoViewerRequest(
    val paths: List<String>,
    val initialIndex: Int,
    val onDeletePhoto: ((String) -> Unit)?,
)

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

    // 全局复用的阶段 3 抽屉 / 全屏看图状态
    var todoEditorRequest by remember { mutableStateOf<Pair<TodoEntity?, LocalDate>?>(null) }
    var dailyReviewTargetDate by remember { mutableStateOf<LocalDate?>(null) }
    var photoViewerRequest by remember { mutableStateOf<PhotoViewerRequest?>(null) }

    // 启动时静默兜底清理无引用的孤立照片文件
    LaunchedEffect(Unit) {
        repository.cleanupOrphanPhotos()
    }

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
    val allTodos by repository.observeAllTodos().collectAsState(initial = emptyList())
    val allPhotos by repository.observeAllPhotos().collectAsState(initial = emptyList())
    val allDailyReviews by repository.observeAllDailyReviews().collectAsState(initial = emptyList())
    val allNotes by repository.observeAllNotes().collectAsState(initial = emptyList())
    val allStuckPoints by repository.observeAllStuckPoints().collectAsState(initial = emptyList())
    val allWeeklyReviews by repository.observeAllWeeklyReviews().collectAsState(initial = emptyList())
    val latestFirstThingReview by repository.observeLatestFirstThing(today).collectAsState(initial = null)
    val timerState by timerController.uiState.collectAsState()

    val allSubjectsMap = remember(allSubjects) { allSubjects.associateBy { it.id } }
    val photosByTodoId = remember(allPhotos) {
        allPhotos.filter { it.todoId != null }.groupBy { it.todoId!! }
    }
    val todayEpoch = remember(today) { today.toEpochDay() }
    val todayTodos = remember(allTodos, todayEpoch) {
        allTodos
            .filter { it.dateEpochDay == todayEpoch }
            .sortedWith(compareBy<TodoEntity> { it.isDone }.thenByDescending { it.isFirstThing }.thenBy { it.sortOrder }.thenBy { it.id })
    }
    val todayFirstThingTodo = remember(todayTodos) {
        todayTodos.firstOrNull { it.isFirstThing }
    }
    val todayReview = remember(allDailyReviews, todayEpoch) {
        allDailyReviews.firstOrNull { it.dateEpochDay == todayEpoch }
    }
    val todaySparkNotes = remember(allNotes, todayEpoch) {
        allNotes.filter { it.dateEpochDay == todayEpoch }
    }
    val todayTotalSeconds = remember(allSessions, todayEpoch) {
        allSessions.filter { it.dateEpochDay == todayEpoch }.sumOf { it.durationSeconds }
    }
    val streakDays = remember(allSessions, today) {
        LuoBiRepository.calculateStreakDays(allSessions, today)
    }
    val fallbackFirstThingDone = prefs.firstThingDoneEpochDay == todayEpoch
    val hasAnyData = allGroups.isNotEmpty() ||
        allSubjects.isNotEmpty() ||
        allSessions.isNotEmpty() ||
        primaryGoal != null ||
        allTodos.isNotEmpty() ||
        allDailyReviews.isNotEmpty() ||
        allNotes.isNotEmpty() ||
        allStuckPoints.isNotEmpty() ||
        allWeeklyReviews.isNotEmpty()

    val openPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit = { paths, idx, onDelete ->
        if (paths.isNotEmpty()) {
            photoViewerRequest = PhotoViewerRequest(
                paths = paths,
                initialIndex = idx,
                onDeletePhoto = onDelete,
            )
        }
    }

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
                    onRestoreSparkNote = { restored ->
                        scope.launch { repository.restoreSparkNote(restored) }
                    },
                    onAddManualSession = { subjectId, date, hour, minute, durationMin, note ->
                        scope.launch {
                            repository.recordManualStudySession(
                                subjectId = subjectId,
                                date = date,
                                startHour = hour,
                                startMinute = minute,
                                durationMinutes = durationMin,
                                note = note,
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

            OverlayScreen.ALL_TODOS -> {
                AllTodosScreen(
                    allTodos = allTodos,
                    allPhotos = allPhotos,
                    activeSubjects = activeSubjects,
                    allSubjectsMap = allSubjectsMap,
                    hapticsEnabled = prefs.hapticsEnabled,
                    onBack = { overlayScreen = OverlayScreen.NONE },
                    onOpenTodoEditor = { todo, date ->
                        todoEditorRequest = todo to date
                    },
                    onToggleTodoDone = { todo ->
                        scope.launch { repository.toggleTodoDone(todo) }
                    },
                    onDeferTodo = { todo, targetDate ->
                        scope.launch { repository.deferTodoToDate(todo, targetDate) }
                    },
                    onDeleteTodoWithSnapshot = { id ->
                        repository.deleteTodoWithSnapshot(id)
                    },
                    onRestoreDeletedTodo = { snap ->
                        repository.restoreDeletedTodo(snap)
                    },
                    onFinalizeDeletedPhotoFiles = { paths ->
                        repository.finalizeDeletedPhotoFiles(paths)
                    },
                    onOpenPhotoViewer = openPhotoViewer,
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
                                    firstThingTodo = todayFirstThingTodo,
                                    fallbackFirstThingText = latestFirstThingReview?.nextFirstThing,
                                    fallbackFirstThingDone = fallbackFirstThingDone,
                                    todayReview = todayReview,
                                    todayTodos = todayTodos,
                                    photosByTodoId = photosByTodoId,
                                    timerState = timerState,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    hasAnyHistoricalData = hasAnyData,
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
                                            if (todayFirstThingTodo != null) {
                                                repository.toggleTodoDone(todayFirstThingTodo)
                                            } else {
                                                repository.setFirstThingDoneForToday(today, !fallbackFirstThingDone)
                                            }
                                        }
                                    },
                                    onEditFirstThingTodo = { todo ->
                                        todoEditorRequest = todo to today
                                    },
                                    onOpenDailyReview = {
                                        dailyReviewTargetDate = today
                                    },
                                    onToggleTodo = { todo ->
                                        scope.launch { repository.toggleTodoDone(todo) }
                                    },
                                    onOpenTodoDetail = { todo ->
                                        todoEditorRequest = todo to LocalDate.ofEpochDay(todo.dateEpochDay)
                                    },
                                    onOpenAddTodo = {
                                        todoEditorRequest = null to today
                                    },
                                    onOpenAllTodos = {
                                        overlayScreen = OverlayScreen.ALL_TODOS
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

                                LuoBiDestination.CALENDAR -> CalendarHubScreen(
                                    activeSubjects = activeSubjects,
                                    allSubjectsMap = allSubjectsMap,
                                    allSessions = allSessions,
                                    allTodos = allTodos,
                                    allPhotos = allPhotos,
                                    allDailyReviews = allDailyReviews,
                                    allNotes = allNotes,
                                    allStuckPoints = allStuckPoints,
                                    allWeeklyReviews = allWeeklyReviews,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    onOpenAllTodos = {
                                        overlayScreen = OverlayScreen.ALL_TODOS
                                    },
                                    onOpenTodoEditor = { todo, date ->
                                        todoEditorRequest = todo to date
                                    },
                                    onToggleTodoDone = { todo ->
                                        scope.launch { repository.toggleTodoDone(todo) }
                                    },
                                    onDeferTodo = { todo, target ->
                                        scope.launch { repository.deferTodoToDate(todo, target) }
                                    },
                                    onDeleteTodoWithSnapshot = { id ->
                                        repository.deleteTodoWithSnapshot(id)
                                    },
                                    onRestoreDeletedTodo = { snap ->
                                        repository.restoreDeletedTodo(snap)
                                    },
                                    onFinalizeDeletedPhotoFiles = { paths ->
                                        repository.finalizeDeletedPhotoFiles(paths)
                                    },
                                    onOpenPhotoViewer = openPhotoViewer,
                                    onOpenDailyReview = { date ->
                                        dailyReviewTargetDate = date
                                    },
                                    onStartFocusForDate = { _ ->
                                        if (activeSubjects.isNotEmpty()) {
                                            val target = activeSubjects.firstOrNull { it.id == prefs.selectedSubjectId }
                                                ?: activeSubjects.first()
                                            timerController.selectSubjectIfIdle(target.id, target.name)
                                            overlayScreen = OverlayScreen.FOCUS_TIMER
                                        } else {
                                            overlayScreen = OverlayScreen.SUBJECTS
                                        }
                                    },
                                    onAddSparkNote = { content, date ->
                                        scope.launch { repository.addSparkNote(content, date) }
                                    },
                                    onConvertNoteToTodo = { note ->
                                        repository.convertSparkNoteToTodo(note)
                                    },
                                    onConvertNoteToStuckPoint = { note ->
                                        repository.convertSparkNoteToStuckPoint(note)
                                    },
                                    onDeleteSparkNote = { note ->
                                        repository.deleteSparkNote(note.id)
                                    },
                                    onRestoreSparkNote = { note ->
                                        repository.restoreSparkNote(note)
                                    },
                                    onSaveStuckPoint = { existing, content, subjectId, note, solution, resolved, kept, removed ->
                                        repository.saveStuckPointDetail(
                                            existing = existing,
                                            content = content,
                                            subjectId = subjectId,
                                            detailNote = note,
                                            causeAndSolution = solution,
                                            isResolved = resolved,
                                            keptPhotoPaths = kept,
                                            removedPhotoPaths = removed,
                                        )
                                    },
                                    onImportPhotos = { uris ->
                                        repository.importLocalPhotos(uris)
                                    },
                                    onToggleStuckPointResolved = { item, resolved ->
                                        repository.setStuckPointResolved(item.id, resolved)
                                    },
                                    onDeleteStuckPointWithSnapshot = { id ->
                                        repository.deleteStuckPointWithSnapshot(id)
                                    },
                                    onRestoreDeletedStuckPoint = { snap ->
                                        repository.restoreDeletedStuckPoint(snap)
                                    },
                                    onSaveWeeklyReview = { weekStart, highlights, blockers, nextPlan ->
                                        repository.saveWeeklyReview(weekStart, highlights, blockers, nextPlan)
                                    },
                                    onLoadDemoData = {
                                        scope.launch { repository.loadDemoData() }
                                    },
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

    // 全局待办详情/新建抽屉
    todoEditorRequest?.let { (editingTodo, initDate) ->
        val currentPhotos = editingTodo?.let { photosByTodoId[it.id].orEmpty() } ?: emptyList()
        TodoEditorBottomSheet(
            editingTodo = editingTodo,
            initialDate = initDate,
            initialPhotos = currentPhotos,
            activeSubjects = activeSubjects,
            defaultSubjectId = prefs.selectedSubjectId,
            hapticsEnabled = prefs.hapticsEnabled,
            onDismiss = { todoEditorRequest = null },
            onImportPhotos = { uris -> repository.importLocalPhotos(uris) },
            onFinalizeUnusedPhotos = { paths -> repository.finalizeDeletedPhotoFiles(paths) },
            onSave = { existing, title, date, subjectId, isDone, note, isFirstThing, isStuckPoint, kept, removed ->
                scope.launch {
                    repository.saveTodoDetail(
                        existing = existing,
                        title = title,
                        date = date,
                        subjectId = subjectId,
                        isDone = isDone,
                        note = note,
                        isFirstThing = isFirstThing,
                        isStuckPoint = isStuckPoint,
                        keptPhotoPaths = kept,
                        removedPhotoPaths = removed,
                    )
                }
            },
            onDelete = editingTodo?.let { target ->
                {
                    scope.launch {
                        val snap = repository.deleteTodoWithSnapshot(target.id)
                        if (snap != null) {
                            repository.finalizeDeletedPhotoFiles(snap.photos.map { it.relativePath })
                        }
                    }
                }
            },
            onOpenPhotoViewer = openPhotoViewer,
        )
    }

    // 全局完整每日复盘抽屉
    dailyReviewTargetDate?.let { reviewDate ->
        val epoch = reviewDate.toEpochDay()
        val existingRev = allDailyReviews.firstOrNull { it.dateEpochDay == epoch }
        val dayFocusSec = allSessions.filter { it.dateEpochDay == epoch }.sumOf { it.durationSeconds }
        val dayTodosList = allTodos.filter { it.dateEpochDay == epoch }
        DailyReviewBottomSheet(
            date = reviewDate,
            existing = existingRev,
            dayFocusSeconds = dayFocusSec,
            dayTodosDoneCount = dayTodosList.count { it.isDone },
            dayTodosTotalCount = dayTodosList.size,
            hapticsEnabled = prefs.hapticsEnabled,
            onDismiss = { dailyReviewTargetDate = null },
            onCheckNextDayFirstThing = { nextDate -> repository.getFirstThingTodoForDate(nextDate) },
            onSave = { d, stamp, harvest, weakness, nextFirst, sync ->
                repository.saveDailyReview(
                    date = d,
                    stamp = stamp,
                    harvest = harvest,
                    weakness = weakness,
                    nextFirstThing = nextFirst,
                    syncToNextDayFirstThing = sync,
                )
            },
        )
    }

    // 全局全屏看图器（双指缩放 / 双击放大 / 左右滑切 / 删除单张）
    photoViewerRequest?.let { req ->
        PhotoFullscreenViewerDialog(
            photoPaths = req.paths,
            initialIndex = req.initialIndex,
            onDismiss = { photoViewerRequest = null },
            onDeletePhoto = req.onDeletePhoto?.let { deleteCb ->
                { pathToDelete ->
                    deleteCb(pathToDelete)
                    val remaining = req.paths.filterNot { it == pathToDelete }
                    photoViewerRequest = if (remaining.isEmpty()) {
                        null
                    } else {
                        req.copy(
                            paths = remaining,
                            initialIndex = req.initialIndex.coerceAtMost(remaining.lastIndex),
                        )
                    }
                }
            },
        )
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
