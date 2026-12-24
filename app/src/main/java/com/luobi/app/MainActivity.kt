package com.luobi.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.luobi.app.data.backup.BackupInspectResult
import com.luobi.app.data.backup.BackupRestoreManager
import com.luobi.app.data.local.ImportedResourceFile
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.data.local.ResourceTypes
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.repository.AppPreferencesState
import com.luobi.app.data.repository.LuoBiRepository
import com.luobi.app.security.SecretAccountPayload
import com.luobi.app.security.SecretVaultManager
import com.luobi.app.timer.FocusTimerController
import com.luobi.app.timer.FocusTimerUiState
import com.luobi.app.ui.analytics.AnalyticsScreen
import com.luobi.app.ui.calendar.AllTodosScreen
import com.luobi.app.ui.calendar.CalendarHubScreen
import com.luobi.app.ui.calendar.DailyReviewBottomSheet
import com.luobi.app.ui.calendar.PhotoFullscreenViewerDialog
import com.luobi.app.ui.calendar.TodoEditorBottomSheet
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.goal.GoalManagementScreen
import com.luobi.app.ui.motion.LuoBiKeepAliveTabHost
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.navigation.LuoBiDestination
import com.luobi.app.ui.resources.ImportDocumentConfirmSheet
import com.luobi.app.ui.resources.LinkCardEditorSheet
import com.luobi.app.ui.resources.NoteResourceScreen
import com.luobi.app.ui.resources.PdfViewerScreen
import com.luobi.app.ui.resources.ResourcesScreen
import com.luobi.app.ui.resources.SecretAccountEditorSheet
import com.luobi.app.ui.resources.VaultSetupPassphraseSheet
import com.luobi.app.ui.resources.VaultUnlockDialog
import com.luobi.app.ui.resources.WordPreviewScreen
import com.luobi.app.ui.settings.SettingsScreen
import com.luobi.app.ui.subjects.SubjectManagementScreen
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiTheme
import com.luobi.app.ui.timer.FocusTimerScreen
import com.luobi.app.ui.today.TodayScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class OverlayScreen {
    NONE,
    GOAL,
    SUBJECTS,
    FOCUS_TIMER,
    ALL_TODOS,
    SETTINGS,
}

private data class PhotoViewerRequest(
    val paths: List<String>,
    val initialIndex: Int,
    val onDeletePhoto: ((String) -> Unit)?,
)

private data class NoteViewerRequest(
    val item: ResourceItemEntity?,
    val initialPlainBody: String,
    val initialFolderId: Long?,
    val initialSubjectId: Long?,
)

private data class LinkEditorRequest(
    val item: ResourceItemEntity?,
    val initialFolderId: Long?,
    val initialSubjectId: Long?,
)

private data class SecretAccountRequest(
    val item: ResourceItemEntity?,
    val initialPayload: SecretAccountPayload,
    val initialFolderId: Long?,
    val initialSubjectId: Long?,
)

private data class PendingDocImportContext(
    val expectedType: String,
    val folderId: Long?,
    val subjectId: Long?,
)

class MainActivity : FragmentActivity() {

    private var openTimerSignal by mutableStateOf(0)
    private var openDailyReviewSignal by mutableStateOf(0)
    private var currentDate by mutableStateOf(LocalDate.now())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        handleIntent(intent)

        val app = application as LuoBiApplication
        setContent {
            LuoBiTheme {
                CompositionLocalProvider(LocalTodayDate provides currentDate) {
                    LuoBiAppRoot(
                        repository = app.repository,
                        timerController = app.timerController,
                        vaultManager = app.vaultManager,
                        backupRestoreManager = app.backupRestoreManager,
                        today = currentDate,
                        openTimerSignal = openTimerSignal,
                        openDailyReviewSignal = openDailyReviewSignal,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        val app = application as? LuoBiApplication ?: return
        // 同步校验后台自动上锁（使用内存缓存时长），彻底杜绝回前台异步读取期间的密文闪现
        app.vaultManager.onAppForegrounded()
        lifecycleScope.launch {
            val prefs = app.repository.preferencesFlow.first()
            app.vaultManager.updateAutoLockSeconds(prefs.vaultAutoLockSeconds)
        }
    }

    override fun onResume() {
        super.onResume()
        val nowDate = LocalDate.now()
        if (currentDate != nowDate) {
            currentDate = nowDate
        }
        (application as? LuoBiApplication)?.timerController?.refreshNow()
    }

    override fun onStop() {
        super.onStop()
        // 切后台记录时间戳，用于回前台时自动清空内存密钥并重锁
        if (!isChangingConfigurations) {
            (application as? LuoBiApplication)?.vaultManager?.onAppBackgrounded()
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_TIMER, false) == true) {
            openTimerSignal += 1
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_DAILY_REVIEW, false) == true) {
            openDailyReviewSignal += 1
        }
    }

    companion object {
        const val EXTRA_OPEN_TIMER = "com.luobi.app.EXTRA_OPEN_TIMER"
        const val EXTRA_OPEN_DAILY_REVIEW = "com.luobi.app.EXTRA_OPEN_DAILY_REVIEW"
    }
}

@Composable
fun LuoBiAppRoot(
    repository: LuoBiRepository,
    timerController: FocusTimerController,
    vaultManager: SecretVaultManager,
    backupRestoreManager: BackupRestoreManager,
    today: LocalDate,
    openTimerSignal: Int,
    openDailyReviewSignal: Int,
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()

    var currentDestination by remember { mutableStateOf(LuoBiDestination.TODAY) }
    var overlayScreen by remember { mutableStateOf(OverlayScreen.NONE) }
    var goalReturnOverlay by remember { mutableStateOf(OverlayScreen.NONE) }

    // 全局复用的阶段 3 抽屉 / 全屏看图状态
    var todoEditorRequest by remember { mutableStateOf<Pair<TodoEntity?, LocalDate>?>(null) }
    var dailyReviewTargetDate by remember { mutableStateOf<LocalDate?>(null) }
    var photoViewerRequest by remember { mutableStateOf<PhotoViewerRequest?>(null) }

    // 阶段 4：资料阅览/编辑/导入全屏覆层（独立于 overlayScreen，保证在专注页速查资料时完全不退出计时！）
    var noteViewerRequest by remember { mutableStateOf<NoteViewerRequest?>(null) }
    var pdfViewerItem by remember { mutableStateOf<ResourceItemEntity?>(null) }
    var wordViewerItem by remember { mutableStateOf<ResourceItemEntity?>(null) }
    var linkEditorRequest by remember { mutableStateOf<LinkEditorRequest?>(null) }
    var secretAccountRequest by remember { mutableStateOf<SecretAccountRequest?>(null) }
    var pendingDocImportCtx by remember { mutableStateOf<PendingDocImportContext?>(null) }
    var pendingImportedFile by remember { mutableStateOf<Triple<ImportedResourceFile, Long?, Long?>?>(null) }

    // 阶段 4：私密锁设置 / 解锁弹窗队列
    var showVaultSetupSheet by remember { mutableStateOf(false) }
    var showVaultUnlockDialog by remember { mutableStateOf(false) }
    var pendingVaultSuccessAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // 阶段 4：.zip 备份与恢复状态
    var isBackupBusy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupInspectResult?>(null) }
    var settingsToast by remember { mutableStateOf<String?>(null) }
    var resourcesToast by remember { mutableStateOf<String?>(null) }

    // 启动时静默兜底清理无引用的孤立照片并同步晚间复盘提醒调度
    LaunchedEffect(Unit) {
        repository.cleanupOrphanPhotos()
        repository.syncEveningReviewScheduleIfNeeded()
    }

    // 点击通知栏直达专注页或每日复盘
    LaunchedEffect(openTimerSignal) {
        if (openTimerSignal > 0) {
            overlayScreen = OverlayScreen.FOCUS_TIMER
        }
    }
    LaunchedEffect(openDailyReviewSignal) {
        if (openDailyReviewSignal > 0) {
            dailyReviewTargetDate = LocalDate.now()
        }
    }

    // 系统返回键优先退出最上层资料阅览器，再退出子页面
    BackHandler(
        enabled = noteViewerRequest != null || pdfViewerItem != null || wordViewerItem != null ||
            overlayScreen != OverlayScreen.NONE,
    ) {
        when {
            noteViewerRequest != null -> noteViewerRequest = null
            pdfViewerItem != null -> pdfViewerItem = null
            wordViewerItem != null -> wordViewerItem = null
            overlayScreen != OverlayScreen.NONE -> {
                overlayScreen = if (overlayScreen == OverlayScreen.GOAL) goalReturnOverlay else OverlayScreen.NONE
            }
        }
    }

    // Android 13+/15 通知权限请求器
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // SAF 文档导入选择器（PDF / Word）
    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val ctx = pendingDocImportCtx
        pendingDocImportCtx = null
        if (uri != null && ctx != null) {
            scope.launch {
                val imported = repository.importDocumentResource(uri, ctx.expectedType)
                if (imported != null) {
                    pendingImportedFile = Triple(imported, ctx.folderId, ctx.subjectId)
                } else {
                    resourcesToast = "导入文件失败，请确认文件可读"
                }
            }
        }
    }

    // SAF .zip 一键导出备份（ACTION_CREATE_DOCUMENT）
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            isBackupBusy = true
            scope.launch {
                val result = backupRestoreManager.exportBackupToUri(uri)
                isBackupBusy = false
                result.fold(
                    onSuccess = { summary ->
                        val sizeStr = LocalResourceManager.formatFileSize(summary.totalZipBytes)
                        settingsToast = "备份已导出（$sizeStr · 照片 ${summary.photoFileCount} 张 · 文档 ${summary.resourceFileCount} 份）"
                    },
                    onFailure = { err ->
                        settingsToast = "导出失败：${err.message ?: "请重试"}"
                    },
                )
            }
        }
    }

    // SAF .zip 一键恢复（ACTION_OPEN_DOCUMENT -> 校验 -> 展示备份时间确认）
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            isBackupBusy = true
            scope.launch {
                val inspect = backupRestoreManager.inspectBackupUri(uri)
                isBackupBusy = false
                if (inspect.isValid) {
                    pendingRestoreUri = uri
                    pendingRestorePreview = inspect
                } else {
                    settingsToast = inspect.errorMessage ?: "备份包格式无效"
                }
            }
        }
    }

    // 观察真实 Room & DataStore & Vault 数据流
    val prefs by repository.preferencesFlow.collectAsState(initial = AppPreferencesState())
    val isVaultUnlocked by vaultManager.isUnlocked.collectAsState()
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
    val allResourceFolders by repository.observeAllResourceFolders().collectAsState(initial = emptyList())
    val allResourceItems by repository.observeAllResourceItems().collectAsState(initial = emptyList())
    val latestFirstThingReview by repository.observeLatestFirstThing(today).collectAsState(initial = null)
    // 注意：timerController.uiState 每秒刷新一次，不在此顶层 collect，避免专注走时触发底栏与其他 Tab 反复整树重组！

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
        allWeeklyReviews.isNotEmpty() ||
        allResourceFolders.isNotEmpty() ||
        allResourceItems.isNotEmpty()

    // 实时同步用户设置的自动上锁时长到内存，保证 onStop / onStart 同步立即生效
    LaunchedEffect(prefs.vaultAutoLockSeconds) {
        vaultManager.updateAutoLockSeconds(prefs.vaultAutoLockSeconds)
    }

    // 切后台超时自动重锁时，立刻关闭已打开的账号密码详情抽屉
    LaunchedEffect(isVaultUnlocked) {
        if (!isVaultUnlocked) {
            secretAccountRequest = null
        }
    }

    // 统一私密锁门禁调度（未设主口令 -> 引导设置；已设未解锁 -> 校验解锁；已解锁 -> 直接执行）
    val requestVaultSetupOrUnlock: (onUnlocked: () -> Unit) -> Unit = { onUnlocked ->
        when {
            !prefs.hasVaultPassphrase -> {
                pendingVaultSuccessAction = onUnlocked
                showVaultSetupSheet = true
            }
            isVaultUnlocked -> onUnlocked()
            else -> {
                pendingVaultSuccessAction = onUnlocked
                showVaultUnlockDialog = true
            }
        }
    }

    // 统一打开任意类型资料（供「资料」Tab 和专注页速查抽屉共同复用，专注中不退出计时！）
    val openAnyResource: (ResourceItemEntity) -> Unit = { item ->
        scope.launch { repository.markResourceOpened(item.id) }
        when (item.type) {
            ResourceTypes.PDF -> pdfViewerItem = item
            ResourceTypes.WORD -> wordViewerItem = item
            ResourceTypes.LINK -> {
                linkEditorRequest = LinkEditorRequest(item, item.folderId, item.subjectId)
            }
            ResourceTypes.NOTE -> {
                if (item.isLocked) {
                    requestVaultSetupOrUnlock {
                        val plain = repository.decryptResourceNote(item)
                        if (plain != null) {
                            noteViewerRequest = NoteViewerRequest(item, plain, item.folderId, item.subjectId)
                        } else {
                            resourcesToast = "解密失败，请确认私密主口令"
                        }
                    }
                } else {
                    noteViewerRequest = NoteViewerRequest(item, item.content, item.folderId, item.subjectId)
                }
            }
            ResourceTypes.SECRET_ACCOUNT -> {
                requestVaultSetupOrUnlock {
                    val payload = repository.decryptSecretAccount(item)
                    if (payload != null) {
                        secretAccountRequest = SecretAccountRequest(item, payload, item.folderId, item.subjectId)
                    } else {
                        resourcesToast = "解密失败，请确认私密主口令"
                    }
                }
            }
        }
    }

    val openPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit = { paths, idx, onDelete ->
        if (paths.isNotEmpty()) {
            photoViewerRequest = PhotoViewerRequest(
                paths = paths,
                initialIndex = idx,
                onDeletePhoto = onDelete,
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = overlayScreen,
            transitionSpec = {
                fadeIn(LuoBiMotion.pageSpec(reduceMotion = reduceMotion)) togetherWith
                    fadeOut(LuoBiMotion.pageSpec(reduceMotion = reduceMotion))
            },
            label = "root_overlay_transition",
        ) { overlay ->
            when (overlay) {
                OverlayScreen.GOAL -> {
                    GoalManagementScreen(
                        primaryGoal = primaryGoal,
                        initialMotto = prefs.goalMotto,
                        initialBgPhotoPath = prefs.goalBgPhotoPath,
                        initialScrimLevel = prefs.goalBgScrimLevel,
                        initialPosterRatio = prefs.goalPosterRatio,
                        hapticsEnabled = prefs.hapticsEnabled,
                        onImportBgPhoto = { uri -> repository.importGoalBackgroundPhoto(uri) },
                        onDiscardTempPhoto = { path -> repository.discardTempGoalPhoto(path) },
                        onSaveGoal = { title, targetDate, motto, bgPath, scrim, ratio ->
                            repository.savePrimaryGoalWithStyle(
                                title = title,
                                targetDate = targetDate,
                                motto = motto,
                                bgPhotoPath = bgPath,
                                scrimLevel = scrim,
                                posterRatio = ratio,
                            )
                        },
                        onClearGoal = { repository.clearPrimaryGoal() },
                        onBack = { overlayScreen = goalReturnOverlay },
                    )
                }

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
                    val timerState by timerController.uiState.collectAsState()
                    FocusTimerScreen(
                        timerState = timerState,
                        activeSubjects = activeSubjects,
                        allSubjectsMap = allSubjectsMap,
                        selectedSubjectId = prefs.selectedSubjectId,
                        recentSessions = allSessions,
                        todaySparkNotes = todaySparkNotes,
                        resourceFolders = allResourceFolders,
                        allResources = allResourceItems,
                        isVaultUnlocked = isVaultUnlocked,
                        hapticsEnabled = prefs.hapticsEnabled,
                        notificationGuideDismissed = prefs.notificationGuideDismissed,
                        onBack = { overlayScreen = OverlayScreen.NONE },
                        onOpenResourceFromFocus = openAnyResource,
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

                OverlayScreen.SETTINGS -> {
                    SettingsScreen(
                        prefs = prefs,
                        primaryGoal = primaryGoal,
                        hasAnyData = hasAnyData,
                        isVaultUnlocked = isVaultUnlocked,
                        isBackupBusy = isBackupBusy,
                        pendingRestorePreview = pendingRestorePreview,
                        externalToast = settingsToast,
                        onConsumeExternalToast = { settingsToast = null },
                        onBack = { overlayScreen = OverlayScreen.NONE },
                        onUpdateDailyGoal = { mins ->
                            scope.launch { repository.setDailyGoalMinutes(mins) }
                        },
                        onUpdateHaptics = { enabled ->
                            scope.launch { repository.setHapticsEnabled(enabled) }
                        },
                        onUpdateEveningReminder = { enabled, hour, minute ->
                            scope.launch { repository.setEveningReviewReminder(enabled, hour, minute) }
                        },
                        onUpdateBackupReminder = { enabled ->
                            scope.launch { repository.setBackupReminderEnabled(enabled) }
                        },
                        onOpenGoalScreen = {
                            goalReturnOverlay = OverlayScreen.SETTINGS
                            overlayScreen = OverlayScreen.GOAL
                        },
                        onSavePrimaryGoal = { title, targetDate, motto ->
                            scope.launch { repository.savePrimaryGoal(title, targetDate, motto) }
                        },
                        onRequestExportBackup = {
                            exportBackupLauncher.launch(BackupRestoreManager.suggestedBackupFileName())
                        },
                        onRequestImportBackup = {
                            importBackupLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                        },
                        onConfirmRestoreBackup = {
                            val uri = pendingRestoreUri
                            pendingRestorePreview = null
                            pendingRestoreUri = null
                            if (uri != null) {
                                isBackupBusy = true
                                scope.launch {
                                    timerController.discard()
                                    val res = backupRestoreManager.restoreFromBackupUri(uri)
                                    isBackupBusy = false
                                    res.fold(
                                        onSuccess = { sum ->
                                            val extra = if (sum.hasVaultPassphrase) "，私密资料可凭原口令解锁" else ""
                                            settingsToast = "已成功恢复（照片 ${sum.photoFileCount} 张 · 资料 ${sum.resourceItemCount} 项$extra）"
                                        },
                                        onFailure = { err ->
                                            settingsToast = "恢复失败：${err.message ?: "请检查备份包"}"
                                        },
                                    )
                                }
                            }
                        },
                        onCancelRestoreBackup = {
                            pendingRestorePreview = null
                            pendingRestoreUri = null
                        },
                        onRequestVaultSetupOrUnlock = requestVaultSetupOrUnlock,
                        onLockVaultNow = { vaultManager.lock() },
                        onSetVaultBiometricEnabled = { enabled ->
                            repository.setVaultBiometricEnabled(enabled)
                        },
                        onSetVaultAutoLockSeconds = { sec ->
                            scope.launch { repository.setVaultAutoLockSeconds(sec) }
                        },
                        onChangeVaultPassphrase = { oldP, newP ->
                            repository.changeVaultPassphrase(oldP, newP)
                        },
                        onLoadStorageStats = { repository.calculateLocalStorageStats() },
                        onCleanCacheAndOrphans = { repository.cleanCacheAndOrphans() },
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
                            // 懒加载保活切页容器：首次访问时加载，切换后保持各 Tab 滚动与计算缓存，点击底栏瞬间切换零重建卡顿
                            LuoBiKeepAliveTabHost(
                                current = currentDestination,
                                modifier = Modifier.fillMaxSize(),
                            ) { destination ->
                                when (destination) {
                                    LuoBiDestination.TODAY -> {
                                        // 仅在「今日」页可见时按“秒级变化”订阅计时状态：
                                        // 1) 切到其他标签页时隐藏今日页 0 重组；
                                        // 2) 在今日页停留时由 5 次/秒降为最多 1 次/秒（减少 80% 无谓重组）。
                                        val isTodayVisible = currentDestination == LuoBiDestination.TODAY
                                        val todayTimerFlow = remember(timerController) {
                                            timerController.uiState.distinctUntilChanged { old, new ->
                                                old.status == new.status &&
                                                    old.mode == new.mode &&
                                                    old.subjectId == new.subjectId &&
                                                    old.subjectName == new.subjectName &&
                                                    old.displaySeconds == new.displaySeconds
                                            }
                                        }
                                        val timerState = if (isTodayVisible) {
                                            todayTimerFlow.collectAsState(initial = timerController.uiState.value).value
                                        } else {
                                            FocusTimerUiState()
                                        }
                                        TodayScreen(
                                            today = today,
                                            primaryGoal = primaryGoal,
                                            goalMotto = prefs.goalMotto,
                                            goalBgPhotoPath = prefs.goalBgPhotoPath,
                                            goalBgScrimLevel = prefs.goalBgScrimLevel,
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
                                            showBackupOverdueBanner = prefs.backupReminderEnabled &&
                                                hasAnyData &&
                                                prefs.lastBackupMillis > 0L &&
                                                (System.currentTimeMillis() - prefs.lastBackupMillis) >= 7L * 24L * 3600L * 1000L,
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
                                            onGoalClick = {
                                                goalReturnOverlay = OverlayScreen.NONE
                                                overlayScreen = OverlayScreen.GOAL
                                            },
                                            onSettingsClick = {
                                                overlayScreen = OverlayScreen.SETTINGS
                                            },
                                        )
                                    }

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
                                    )

                                    LuoBiDestination.RESOURCES -> ResourcesScreen(
                                        folders = allResourceFolders,
                                        items = allResourceItems,
                                        activeSubjects = activeSubjects,
                                        allSubjectsMap = allSubjectsMap,
                                        hasVaultPassphrase = prefs.hasVaultPassphrase,
                                        isVaultUnlocked = isVaultUnlocked,
                                        isTabActive = currentDestination == LuoBiDestination.RESOURCES &&
                                            overlayScreen == OverlayScreen.NONE &&
                                            noteViewerRequest == null &&
                                            pdfViewerItem == null &&
                                            wordViewerItem == null,
                                        hapticsEnabled = prefs.hapticsEnabled,
                                        externalToastMessage = resourcesToast,
                                        onConsumeExternalToast = { resourcesToast = null },
                                        onLockVaultNow = { vaultManager.lock() },
                                        onRequestVaultSetupOrUnlock = requestVaultSetupOrUnlock,
                                        onCreateFolder = { parentId, name ->
                                            scope.launch { repository.createResourceFolder(parentId, name) }
                                        },
                                        onRenameFolder = { folder, newName ->
                                            scope.launch { repository.renameResourceFolder(folder, newName) }
                                        },
                                        onDeleteFolder = { folder ->
                                            scope.launch { repository.deleteResourceFolder(folder) }
                                        },
                                        onOpenNote = { item, folderId, subjId ->
                                            if (item == null) {
                                                noteViewerRequest = NoteViewerRequest(null, "", folderId, subjId)
                                            } else {
                                                openAnyResource(item)
                                            }
                                        },
                                        onCreateOrEditLink = { item, folderId, subjId ->
                                            linkEditorRequest = LinkEditorRequest(item, folderId, subjId)
                                        },
                                        onOpenSecretAccount = { item, folderId, subjId ->
                                            if (item == null) {
                                                secretAccountRequest = SecretAccountRequest(
                                                    item = null,
                                                    initialPayload = SecretAccountPayload(),
                                                    initialFolderId = folderId,
                                                    initialSubjectId = subjId,
                                                )
                                            } else {
                                                openAnyResource(item)
                                            }
                                        },
                                        onImportPdf = { folderId, subjId ->
                                            pendingDocImportCtx = PendingDocImportContext(ResourceTypes.PDF, folderId, subjId)
                                            importDocumentLauncher.launch(arrayOf("application/pdf"))
                                        },
                                        onImportWord = { folderId, subjId ->
                                            pendingDocImportCtx = PendingDocImportContext(ResourceTypes.WORD, folderId, subjId)
                                            importDocumentLauncher.launch(
                                                arrayOf(
                                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                    "application/msword",
                                                ),
                                            )
                                        },
                                        onOpenPdf = { item -> openAnyResource(item) },
                                        onOpenWord = { item -> openAnyResource(item) },
                                        onTogglePin = { item ->
                                            scope.launch { repository.toggleResourcePinned(item) }
                                        },
                                        onDeleteItem = { item ->
                                            scope.launch { repository.deleteResourceItem(item) }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // =========================================================
        // 阶段 4 全屏资料阅览覆盖层（叠加于当前页面之上，专注计时中不退出计时器！）
        // =========================================================
        noteViewerRequest?.let { req ->
            NoteResourceScreen(
                existingItem = req.item,
                initialPlainBody = req.initialPlainBody,
                initialFolderId = req.initialFolderId,
                initialSubjectId = req.initialSubjectId,
                folders = allResourceFolders,
                activeSubjects = activeSubjects,
                isVaultUnlocked = isVaultUnlocked,
                hapticsEnabled = prefs.hapticsEnabled,
                onRequestVaultUnlock = requestVaultSetupOrUnlock,
                onBack = { noteViewerRequest = null },
                onSave = { current, title, plainBody, folderId, subjectId, isPinned, isLocked ->
                    val savedId = repository.saveNoteResource(
                        existing = current,
                        title = title,
                        plainBody = plainBody,
                        folderId = folderId,
                        subjectId = subjectId,
                        isPinned = isPinned,
                        isLocked = isLocked,
                    ) ?: return@NoteResourceScreen null
                    val now = System.currentTimeMillis()
                    (current ?: ResourceItemEntity(
                        id = savedId,
                        type = ResourceTypes.NOTE,
                        title = title,
                        createdAtMillis = now,
                    )).copy(
                        id = savedId,
                        folderId = folderId,
                        subjectId = subjectId,
                        title = title,
                        isPinned = isPinned,
                        isLocked = isLocked,
                        updatedAtMillis = now,
                    )
                },
                onDelete = { item ->
                    scope.launch { repository.deleteResourceItem(item) }
                },
            )
        }

        pdfViewerItem?.let { item ->
            PdfViewerScreen(
                item = item,
                hapticsEnabled = prefs.hapticsEnabled,
                onBack = { pdfViewerItem = null },
            )
        }

        wordViewerItem?.let { item ->
            WordPreviewScreen(
                item = item,
                hapticsEnabled = prefs.hapticsEnabled,
                onBack = { wordViewerItem = null },
            )
        }
    }

    // 网址收藏卡片编辑抽屉
    linkEditorRequest?.let { req ->
        LinkCardEditorSheet(
            editingItem = req.item,
            initialFolderId = req.initialFolderId,
            initialSubjectId = req.initialSubjectId,
            folders = allResourceFolders,
            activeSubjects = activeSubjects,
            hapticsEnabled = prefs.hapticsEnabled,
            onDismiss = { linkEditorRequest = null },
            onSave = { existing, title, url, note, folderId, subjectId, isPinned ->
                scope.launch {
                    repository.saveLinkResource(existing, title, url, note, folderId, subjectId, isPinned)
                    resourcesToast = if (existing == null) "已收藏网址卡片" else "已更新网址卡片"
                }
            },
            onDelete = req.item?.let { target ->
                { scope.launch { repository.deleteResourceItem(target) } }
            },
        )
    }

    // 账号密码卡片详情与编辑抽屉（全程动态开启 FLAG_SECURE）
    secretAccountRequest?.let { req ->
        SecretAccountEditorSheet(
            editingItem = req.item,
            initialPayload = req.initialPayload,
            initialFolderId = req.initialFolderId,
            initialSubjectId = req.initialSubjectId,
            folders = allResourceFolders,
            activeSubjects = activeSubjects,
            hapticsEnabled = prefs.hapticsEnabled,
            onToast = { msg -> resourcesToast = msg },
            onDismiss = { secretAccountRequest = null },
            onSave = { existing, platformName, payload, folderId, subjectId, isPinned ->
                repository.saveSecretAccountResource(
                    existing = existing,
                    platformName = platformName,
                    payload = payload,
                    folderId = folderId,
                    subjectId = subjectId,
                    isPinned = isPinned,
                ) != null
            },
            onDelete = req.item?.let { target ->
                { scope.launch { repository.deleteResourceItem(target) } }
            },
        )
    }

    // 导入本地 PDF/Word 后的确认命名抽屉
    pendingImportedFile?.let { (imported, folderId, subjId) ->
        ImportDocumentConfirmSheet(
            imported = imported,
            initialFolderId = folderId,
            initialSubjectId = subjId,
            folders = allResourceFolders,
            activeSubjects = activeSubjects,
            hapticsEnabled = prefs.hapticsEnabled,
            onDismissAndDiscard = {
                repository.discardImportedResourceFile(imported.relativePath)
                pendingImportedFile = null
            },
            onConfirmSave = { title, chosenFolder, chosenSubj, pinned ->
                scope.launch {
                    repository.saveImportedDocumentResource(
                        imported = imported,
                        title = title,
                        folderId = chosenFolder,
                        subjectId = chosenSubj,
                        isPinned = pinned,
                    )
                    pendingImportedFile = null
                    resourcesToast = "已导入到本地资料库"
                }
            },
        )
    }

    // 首次设置私密主口令抽屉（含大白话醒目提醒）
    if (showVaultSetupSheet) {
        VaultSetupPassphraseSheet(
            hapticsEnabled = prefs.hapticsEnabled,
            onDismiss = {
                showVaultSetupSheet = false
                pendingVaultSuccessAction = null
            },
            onSetupPassphrase = { pass -> repository.setupVaultPassphrase(pass) },
            onSetupSuccess = {
                showVaultSetupSheet = false
                val action = pendingVaultSuccessAction
                pendingVaultSuccessAction = null
                action?.invoke()
            },
        )
    }

    // 私密锁解锁验证弹窗（主口令 + 可选生物识别）
    if (showVaultUnlockDialog) {
        VaultUnlockDialog(
            biometricEnabled = prefs.vaultBiometricEnabled,
            hapticsEnabled = prefs.hapticsEnabled,
            onDismiss = {
                showVaultUnlockDialog = false
                pendingVaultSuccessAction = null
            },
            onUnlockWithPassphrase = { pass -> repository.unlockVaultWithPassphrase(pass) },
            onUnlockWithBiometric = { repository.unlockVaultWithBiometric() },
            onUnlocked = {
                showVaultUnlockDialog = false
                val action = pendingVaultSuccessAction
                pendingVaultSuccessAction = null
                action?.invoke()
            },
        )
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
            .navigationBarsPadding()
            // 额外留出 4dp 呼吸边距，避免紧贴 Android 15 全面屏底部手势横条引发系统手势判定延迟
            .padding(bottom = 4.dp),
    ) {
        HorizontalDivider(color = LuoBiColors.DividerStroke)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LuoBiDestination.entries.forEach { destination ->
                val selected = destination == current
                val interactionSource = remember(destination) { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // 底部主导航即时触发切换与高亮，零等待动画，同一页重复点不重复触发（launchSingleTop）
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                if (!selected) onSelect(destination)
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) LuoBiColors.AccentPineSoft else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) destination.selectedIcon else destination.icon,
                            contentDescription = destination.label,
                            tint = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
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
