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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.luobi.app.ui.analytics.AnalyticsScreen
import com.luobi.app.ui.calendar.AllTodosScreen
import com.luobi.app.ui.calendar.CalendarHubScreen
import com.luobi.app.ui.calendar.DailyReviewBottomSheet
import com.luobi.app.ui.calendar.PhotoFullscreenViewerDialog
import com.luobi.app.ui.calendar.TodoEditorBottomSheet
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.openAppNotificationSettings
import com.luobi.app.ui.goal.GoalManagementScreen
import com.luobi.app.ui.motion.LuoBiKeepAliveTabHost
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiSafeNavBarPadding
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

private sealed interface ActiveResourceViewer {
    data class Note(
        val item: ResourceItemEntity?,
        val initialPlainBody: String,
        val initialFolderId: Long?,
        val initialSubjectId: Long?,
    ) : ActiveResourceViewer

    data class Pdf(val item: ResourceItemEntity) : ActiveResourceViewer
    data class Word(val item: ResourceItemEntity) : ActiveResourceViewer
}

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
        // 仅在首次创建消费启动 Intent，防止旋转或分屏重建时重复弹出专注/复盘页
        if (savedInstanceState == null) {
            handleIntent(intent)
        }

        val app = application as LuoBiApplication
        app.runStartupMaintenanceOnce()
        setContent {
            LuoBiTheme {
                CompositionLocalProvider(LocalTodayDate provides currentDate) {
                    LuoBiAppRoot(
                        app = app,
                        repository = app.repository,
                        timerController = app.timerController,
                        vaultManager = app.vaultManager,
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
            intent.removeExtra(EXTRA_OPEN_TIMER)
            openTimerSignal += 1
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_DAILY_REVIEW, false) == true) {
            intent.removeExtra(EXTRA_OPEN_DAILY_REVIEW)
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
    app: LuoBiApplication,
    repository: LuoBiRepository,
    timerController: FocusTimerController,
    vaultManager: SecretVaultManager,
    today: LocalDate,
    openTimerSignal: Int,
    openDailyReviewSignal: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotion()

    val currentDestinationState = rememberSaveable { mutableStateOf(LuoBiDestination.TODAY) }
    var overlayScreen by rememberSaveable { mutableStateOf(OverlayScreen.NONE) }
    var goalReturnOverlay by rememberSaveable { mutableStateOf(OverlayScreen.NONE) }

    // 全局复用的阶段 3 抽屉 / 全屏看图状态
    var todoEditorRequest by remember { mutableStateOf<Pair<TodoEntity?, LocalDate>?>(null) }
    var dailyReviewTargetEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val dailyReviewTargetDate = dailyReviewTargetEpochDay?.let { LocalDate.ofEpochDay(it) }
    var photoViewerRequest by remember { mutableStateOf<PhotoViewerRequest?>(null) }

    // 阶段 4：资料阅览/编辑/导入全屏覆层（单一互斥栈顶，保证返回键与绘制层级严格一致，且专注中不退出计时！）
    var activeResourceViewer by remember { mutableStateOf<ActiveResourceViewer?>(null) }
    var linkEditorRequest by remember { mutableStateOf<LinkEditorRequest?>(null) }
    var secretAccountRequest by remember { mutableStateOf<SecretAccountRequest?>(null) }
    // SAF 文档导入上下文采用 rememberSaveable 持久化基础字段，防止选文件返回时 Activity 重建丢上下文
    var pendingDocImportType by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDocImportFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDocImportSubjectId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingImportedFile by remember { mutableStateOf<Triple<ImportedResourceFile, Long?, Long?>?>(null) }

    // 阶段 4：私密锁设置 / 解锁弹窗队列
    var showVaultSetupSheet by remember { mutableStateOf(false) }
    var showVaultUnlockDialog by remember { mutableStateOf(false) }
    var pendingVaultSuccessAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // 阶段 4：.zip 备份与恢复状态（托管于 Application 协程，旋转/分屏不断链）
    val isBackupBusy by app.isBackupBusy.collectAsStateWithLifecycle()
    val pendingBackupEvent by app.pendingBackupEvent.collectAsStateWithLifecycle()
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupInspectResult?>(null) }
    var settingsToast by remember { mutableStateOf<String?>(null) }
    var resourcesToast by remember { mutableStateOf<String?>(null) }

    // 消费 Application 级备份/校验/恢复结果事件
    LaunchedEffect(pendingBackupEvent) {
        when (val evt = pendingBackupEvent) {
            is BackupTaskEvent.ExportFinished -> {
                app.consumeBackupEvent()
                evt.result.fold(
                    onSuccess = { summary ->
                        val sizeStr = LocalResourceManager.formatFileSize(summary.totalZipBytes)
                        settingsToast = "备份已导出（$sizeStr · 照片 ${summary.photoFileCount} 张 · 文档 ${summary.resourceFileCount} 份）"
                    },
                    onFailure = { err ->
                        settingsToast = "导出失败：${err.message ?: "请重试"}"
                    },
                )
            }
            is BackupTaskEvent.InspectFinished -> {
                app.consumeBackupEvent()
                if (evt.inspect.isValid) {
                    pendingRestoreUri = evt.uri
                    pendingRestorePreview = evt.inspect
                } else {
                    settingsToast = evt.inspect.errorMessage ?: "备份包格式无效"
                }
            }
            is BackupTaskEvent.RestoreFinished -> {
                app.consumeBackupEvent()
                evt.result.fold(
                    onSuccess = { sum ->
                        val extra = if (sum.hasVaultPassphrase) "，私密资料可凭原口令解锁" else ""
                        settingsToast = "已成功恢复（照片 ${sum.photoFileCount} 张 · 资料 ${sum.resourceItemCount} 项$extra）"
                    },
                    onFailure = { err ->
                        settingsToast = "恢复失败：${err.message ?: "请检查备份包"}"
                    },
                )
            }
            null -> Unit
        }
    }

    // 点击通知栏直达专注页或每日复盘
    LaunchedEffect(openTimerSignal) {
        if (openTimerSignal > 0) {
            overlayScreen = OverlayScreen.FOCUS_TIMER
        }
    }
    LaunchedEffect(openDailyReviewSignal) {
        if (openDailyReviewSignal > 0) {
            dailyReviewTargetEpochDay = LocalDate.now().toEpochDay()
        }
    }

    // 系统返回键优先退出最上层资料阅览器，再退出子页面
    BackHandler(
        enabled = activeResourceViewer != null || overlayScreen != OverlayScreen.NONE,
    ) {
        when {
            activeResourceViewer != null -> activeResourceViewer = null
            overlayScreen != OverlayScreen.NONE -> {
                overlayScreen = if (overlayScreen == OverlayScreen.GOAL) goalReturnOverlay else OverlayScreen.NONE
            }
        }
    }

    // Android 13+/15/16 通知权限请求器（永久拒绝或系统关闭通知时自动引导至系统通知设置页，彻底消除按钮死锁）
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context as? FragmentActivity
            val shouldExplain = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS,
            )
            if (!shouldExplain) {
                openAppNotificationSettings(context)
            }
        }
    }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val alreadyGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (alreadyGranted) {
                // 运行时权限已授但总开关或渠道被关闭，直接跳转系统通知页
                openAppNotificationSettings(context)
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            openAppNotificationSettings(context)
        }
    }

    // SAF 文档导入选择器（PDF / Word）
    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val expectedType = pendingDocImportType
        val folderId = pendingDocImportFolderId
        val subjectId = pendingDocImportSubjectId
        pendingDocImportType = null
        pendingDocImportFolderId = null
        pendingDocImportSubjectId = null
        if (uri != null && expectedType != null) {
            scope.launch {
                val imported = repository.importDocumentResource(uri, expectedType)
                if (imported != null) {
                    pendingImportedFile = Triple(imported, folderId, subjectId)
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
            app.startExportBackup(uri)
        }
    }

    // SAF .zip 一键恢复（ACTION_OPEN_DOCUMENT -> 校验 -> 展示备份时间确认）
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            app.startInspectBackup(uri)
        }
    }

    // 观察真实 Room & DataStore & Vault 数据流（全部采用生命周期感知收集 + Repository 固化稳定 Flow 引用）
    val prefs by repository.preferencesFlow.collectAsStateWithLifecycle(initialValue = AppPreferencesState())
    val isVaultUnlocked by vaultManager.isUnlocked.collectAsStateWithLifecycle()
    val allGroups by repository.observeAllGroups().collectAsStateWithLifecycle(initialValue = emptyList())
    val allSubjects by repository.observeAllSubjects().collectAsStateWithLifecycle(initialValue = emptyList())
    val activeSubjects by repository.observeActiveSubjects().collectAsStateWithLifecycle(initialValue = emptyList())
    val allSessions by repository.observeAllSessions().collectAsStateWithLifecycle(initialValue = emptyList())
    val primaryGoal by repository.observePrimaryGoal().collectAsStateWithLifecycle(initialValue = null)
    val allTodos by repository.observeAllTodos().collectAsStateWithLifecycle(initialValue = emptyList())
    val allPhotos by repository.observeAllPhotos().collectAsStateWithLifecycle(initialValue = emptyList())
    val allDailyReviews by repository.observeAllDailyReviews().collectAsStateWithLifecycle(initialValue = emptyList())
    val allNotes by repository.observeAllNotes().collectAsStateWithLifecycle(initialValue = emptyList())
    val allStuckPoints by repository.observeAllStuckPoints().collectAsStateWithLifecycle(initialValue = emptyList())
    val allWeeklyReviews by repository.observeAllWeeklyReviews().collectAsStateWithLifecycle(initialValue = emptyList())
    val allResourceFolders by repository.observeAllResourceFolders().collectAsStateWithLifecycle(initialValue = emptyList())
    val allResourceItems by repository.observeAllResourceItems().collectAsStateWithLifecycle(initialValue = emptyList())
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
            ResourceTypes.PDF -> activeResourceViewer = ActiveResourceViewer.Pdf(item)
            ResourceTypes.WORD -> activeResourceViewer = ActiveResourceViewer.Word(item)
            ResourceTypes.LINK -> {
                linkEditorRequest = LinkEditorRequest(item, item.folderId, item.subjectId)
            }
            ResourceTypes.NOTE -> {
                if (item.isLocked) {
                    requestVaultSetupOrUnlock {
                        val plain = repository.decryptResourceNote(item)
                        if (plain != null) {
                            activeResourceViewer = ActiveResourceViewer.Note(item, plain, item.folderId, item.subjectId)
                        } else {
                            resourcesToast = "解密失败，请确认私密主口令"
                        }
                    }
                } else {
                    activeResourceViewer = ActiveResourceViewer.Note(item, item.content, item.folderId, item.subjectId)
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
        // 主 Tab 脚手架常驻底层，避免进出专注/设置/目标/科目等二级页时被 AnimatedContent 整树销毁并丢滚动位置与目录态
        val mainTabsVisible = overlayScreen == OverlayScreen.NONE && activeResourceViewer == null
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = mainTabsVisible }
                .semantics {
                    if (!mainTabsVisible) {
                        hideFromAccessibility()
                    }
                },
        ) {
            LuoBiMainTabsScaffold(
                currentDestinationState = currentDestinationState,
                todayContent = {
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
                        todayReview = todayReview,
                        todayTodos = todayTodos,
                        photosByTodoId = photosByTodoId,
                        timerFlow = timerController.uiState,
                        isTodayVisibleProvider = {
                            currentDestinationState.value == LuoBiDestination.TODAY &&
                                overlayScreen == OverlayScreen.NONE
                        },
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
                                todayFirstThingTodo?.let { repository.toggleTodoDone(it) }
                            }
                        },
                        onEditFirstThingTodo = { todo ->
                            todoEditorRequest = todo to today
                        },
                        onOpenDailyReview = {
                            dailyReviewTargetEpochDay = today.toEpochDay()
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
                },
                calendarContent = {
                    CalendarHubScreen(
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
                            dailyReviewTargetEpochDay = date.toEpochDay()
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
                },
                analyticsContent = {
                    AnalyticsScreen(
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
                },
                resourcesContent = {
                    ResourcesScreen(
                        folders = allResourceFolders,
                        items = allResourceItems,
                        activeSubjects = activeSubjects,
                        allSubjectsMap = allSubjectsMap,
                        hasVaultPassphrase = prefs.hasVaultPassphrase,
                        isVaultUnlocked = isVaultUnlocked,
                        isTabActiveProvider = {
                            currentDestinationState.value == LuoBiDestination.RESOURCES &&
                                overlayScreen == OverlayScreen.NONE &&
                                activeResourceViewer == null
                        },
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
                                activeResourceViewer = ActiveResourceViewer.Note(null, "", folderId, subjId)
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
                            pendingDocImportType = ResourceTypes.PDF
                            pendingDocImportFolderId = folderId
                            pendingDocImportSubjectId = subjId
                            importDocumentLauncher.launch(arrayOf("application/pdf"))
                        },
                        onImportWord = { folderId, subjId ->
                            pendingDocImportType = ResourceTypes.WORD
                            pendingDocImportFolderId = folderId
                            pendingDocImportSubjectId = subjId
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
                },
            )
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
                OverlayScreen.NONE -> Unit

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
                    FocusTimerScreen(
                        timerFlow = timerController.uiState,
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
                                app.startRestoreBackup(uri)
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
                            timerController.discard()
                            repository.loadDemoData()
                        },
                        onClearAllData = {
                            timerController.discard()
                            repository.clearAllData()
                        },
                        onRequestNotificationPermission = requestNotificationPermission,
                    )
                }
            }
        }

        // =========================================================
        // 阶段 4 全屏资料阅览覆盖层（叠加于当前页面之上，专注计时中不退出计时器！）
        // =========================================================
        when (val viewer = activeResourceViewer) {
            is ActiveResourceViewer.Note -> {
                NoteResourceScreen(
                    existingItem = viewer.item,
                    initialPlainBody = viewer.initialPlainBody,
                    initialFolderId = viewer.initialFolderId,
                    initialSubjectId = viewer.initialSubjectId,
                    folders = allResourceFolders,
                    activeSubjects = activeSubjects,
                    isVaultUnlocked = isVaultUnlocked,
                    hapticsEnabled = prefs.hapticsEnabled,
                    onRequestVaultUnlock = requestVaultSetupOrUnlock,
                    onBack = { activeResourceViewer = null },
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

            is ActiveResourceViewer.Pdf -> {
                PdfViewerScreen(
                    item = viewer.item,
                    hapticsEnabled = prefs.hapticsEnabled,
                    onBack = { activeResourceViewer = null },
                )
            }

            is ActiveResourceViewer.Word -> {
                WordPreviewScreen(
                    item = viewer.item,
                    hapticsEnabled = prefs.hapticsEnabled,
                    onBack = { activeResourceViewer = null },
                )
            }

            null -> Unit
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
                scope.launch { repository.discardImportedResourceFile(imported.relativePath) }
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
            onDismiss = { dailyReviewTargetEpochDay = null },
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
private fun LuoBiMainTabsScaffold(
    currentDestinationState: androidx.compose.runtime.MutableState<LuoBiDestination>,
    todayContent: @Composable () -> Unit,
    calendarContent: @Composable () -> Unit,
    analyticsContent: @Composable () -> Unit,
    resourcesContent: @Composable () -> Unit,
) {
    // 关键：不在 LuoBiMainTabsScaffold 顶层读取 currentDestinationState.value，
    // 仅在 LuoBiBottomBar 与 LuoBiKeepAliveTabHost 的图层阶段读取，切页时 Scaffold 与 4 个内容页 0 重组！
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding(),
        containerColor = LuoBiColors.PaperBackground,
        bottomBar = {
            LuoBiBottomBar(
                currentState = currentDestinationState,
                onSelect = { dest ->
                    currentDestinationState.value = dest
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LuoBiKeepAliveTabHost(
                currentState = currentDestinationState,
                modifier = Modifier.fillMaxSize(),
            ) { destination ->
                when (destination) {
                    LuoBiDestination.TODAY -> todayContent()
                    LuoBiDestination.CALENDAR -> calendarContent()
                    LuoBiDestination.ANALYTICS -> analyticsContent()
                    LuoBiDestination.RESOURCES -> resourcesContent()
                }
            }
        }
    }
}

@Composable
private fun LuoBiBottomBar(
    currentState: androidx.compose.runtime.State<LuoBiDestination>,
    onSelect: (LuoBiDestination) -> Unit,
) {
    val current = currentState.value
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LuoBiColors.CardIvory)
            // vivo OriginOS 等机型全面屏手势模式报 navigationBars=0dp 却在最底 54px(19.2dp) 盖有手势拦截窗，
            // 保底留出 22dp 安全净空，彻底让 4 个底栏标签与文字完全高于系统手势拦截区，点击零拦截延迟
            .luobiSafeNavBarPadding(minBottom = 22.dp),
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
