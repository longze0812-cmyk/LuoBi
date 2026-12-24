package com.luobi.app.ui.timer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.timer.FocusTimerUiState
import com.luobi.app.timer.TimerMode
import com.luobi.app.timer.TimerStatus
import com.luobi.app.ui.components.formatDurationCompact
import com.luobi.app.ui.components.formatDurationHuman
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.formatTimeHm
import com.luobi.app.ui.components.formatTimerClock
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun FocusTimerScreen(
    timerState: FocusTimerUiState,
    activeSubjects: List<SubjectEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    selectedSubjectId: Long?,
    recentSessions: List<StudySessionEntity>,
    todaySparkNotes: List<DailyNoteEntity>,
    hapticsEnabled: Boolean,
    notificationGuideDismissed: Boolean,
    onBack: () -> Unit,
    onSelectSubject: (SubjectEntity) -> Unit,
    onSetMode: (TimerMode) -> Unit,
    onSetTargetMinutes: (Int) -> Unit,
    onStartTimer: (SubjectEntity) -> Unit,
    onPauseTimer: () -> Unit,
    onResumeTimer: () -> Unit,
    onFinishAndSave: (note: String) -> Unit,
    onDiscardTimer: () -> Unit,
    onAddSparkNote: (content: String) -> Unit,
    onDeleteSparkNote: (Long) -> Unit,
    onRestoreSparkNote: (DailyNoteEntity) -> Unit,
    onAddManualSession: (
        subjectId: Long,
        date: LocalDate,
        startHour: Int,
        startMinute: Int,
        durationMinutes: Int,
        note: String,
    ) -> Unit,
    onUpdateSession: (StudySessionEntity) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDismissNotificationGuide: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()

    val currentSubject = remember(timerState.subjectId, selectedSubjectId, activeSubjects, allSubjectsMap) {
        if (timerState.isActiveSession && timerState.subjectId > 0L) {
            allSubjectsMap[timerState.subjectId]
        } else {
            activeSubjects.firstOrNull { it.id == selectedSubjectId } ?: activeSubjects.firstOrNull()
        }
    }

    val subjectColor = currentSubject?.colorId?.let { subjectColorOptionOf(it).color }
        ?: LuoBiColors.AccentPine

    val todayEpoch = remember { LocalDate.now().toEpochDay() }
    val todaySubjectSeconds = remember(recentSessions, currentSubject?.id, todayEpoch) {
        if (currentSubject == null) 0L
        else recentSessions
            .filter { it.dateEpochDay == todayEpoch && it.subjectId == currentSubject.id }
            .sumOf { it.durationSeconds }
    }
    val todaySessionCount = remember(recentSessions, todayEpoch) {
        recentSessions.count { it.dateEpochDay == todayEpoch }
    }

    var notifPermissionGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            },
        )
    }

    var showCustomMinutesDialog by remember { mutableStateOf(false) }
    var showSubjectPickerSheet by remember { mutableStateOf(false) }
    var showSparkNoteSheet by remember { mutableStateOf(false) }
    var showResourcesPlaceholderSheet by remember { mutableStateOf(false) }
    var showFinishSessionSheet by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showManualBackfillSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }

    // 倒计时自然完成时自动温和弹出「落笔存档」窗
    LaunchedEffect(timerState.status) {
        if (timerState.status == TimerStatus.COMPLETED) {
            showFinishSessionSheet = true
        }
    }

    val animatedRingProgress by animateFloatAsState(
        targetValue = timerState.ringProgress,
        animationSpec = tween(
            durationMillis = if (reduceMotion || timerState.status == TimerStatus.IDLE) 0 else 220,
            easing = LinearEasing,
        ),
        label = "timer_ring_sweep",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 顶部栏：返回 + 科目选择胶囊 + 「资料」占位入口 + 「+」闪念速记
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = LuoBiColors.InkPrimary,
                    )
                }
                Surface(
                    modifier = Modifier.luobiPressFeedback(
                        enabled = timerState.status == TimerStatus.IDLE && activeSubjects.size > 1,
                    ) { showSubjectPickerSheet = true },
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(subjectColor),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currentSubject?.name ?: timerState.subjectName.ifBlank { "未选科目" },
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 资料速查抽屉入口（阶段 4 正式接入真实资料列表）
                Surface(
                    modifier = Modifier.luobiPressFeedback { showResourcesPlaceholderSheet = true },
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = "资料速查",
                            tint = LuoBiColors.InkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "资料",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }

                // 右上角「+」闪念速记
                Surface(
                    modifier = Modifier
                        .size(36.dp)
                        .luobiPressFeedback {
                            haptic.confirm()
                            showSparkNoteSheet = true
                        },
                    shape = CircleShape,
                    color = LuoBiColors.AccentPineSoft,
                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.4f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "闪念速记",
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Android 15 通知权限温和引导（未授权且未主动跳过时展示）
            if (!notifPermissionGranted && !notificationGuideDismissed) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "建议开启通知栏计时常驻",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "切后台或锁屏时可在通知栏看到实时走时，降低系统暂停计时的概率；不开启也能精准本地计时。",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                modifier = Modifier.luobiPressFeedback {
                                    onRequestNotificationPermission()
                                    notifPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS,
                                        ) == PackageManager.PERMISSION_GRANTED
                                    } else {
                                        true
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = LuoBiColors.AccentPine,
                            ) {
                                Text(
                                    text = "去开启",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.CardIvory,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            Surface(
                                modifier = Modifier.luobiPressFeedback(onClick = onDismissNotificationGuide),
                                shape = RoundedCornerShape(10.dp),
                                color = LuoBiColors.SecondaryFill,
                            ) {
                                Text(
                                    text = "暂不开启",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.InkSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // 模式切换：倒计时 / 正计时（仅空闲态可切换，计时中安静收起）
            AnimatedVisibility(
                visible = timerState.status == TimerStatus.IDLE,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LuoBiColors.SecondaryFill,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            listOf(
                                TimerMode.COUNTDOWN to "倒计时",
                                TimerMode.STOPWATCH to "正计时",
                            ).forEach { (mode, label) ->
                                val selected = timerState.mode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) LuoBiColors.CardIvory else Color.Transparent)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            onSetMode(mode)
                                        }
                                        .padding(horizontal = 24.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }

                    // 倒计时预设：25 / 45 / 60 分钟与自定义
                    if (timerState.mode == TimerMode.COUNTDOWN) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val currentMinutes = (timerState.targetDurationSeconds / 60L).toInt()
                        val presets = listOf(25, 45, 60)
                        val isCustomSelected = currentMinutes !in presets

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            presets.forEach { mins ->
                                val selected = currentMinutes == mins
                                PresetDurationChip(
                                    label = "${mins} 分",
                                    selected = selected,
                                    onClick = {
                                        haptic.confirm()
                                        onSetTargetMinutes(mins)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            PresetDurationChip(
                                label = if (isCustomSelected) "${currentMinutes} 分" else "自定义",
                                selected = isCustomSelected,
                                onClick = { showCustomMinutesDialog = true },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "正计时模式 · 不设上限，随心流自然记录",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 居中核心计时圆环 + 等宽数字大表盘
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(236.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 12.dp.toPx()
                            val inset = strokeWidth / 2f
                            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                            val topLeft = Offset(inset, inset)

                            drawArc(
                                color = LuoBiColors.SecondaryFill,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                            )

                            val sweep = if (timerState.status == TimerStatus.IDLE) {
                                0f
                            } else {
                                (360f * animatedRingProgress).coerceAtLeast(3f)
                            }
                            if (sweep > 0f) {
                                drawArc(
                                    color = if (timerState.status == TimerStatus.COMPLETED) {
                                        LuoBiColors.StampVermilion
                                    } else {
                                        subjectColor
                                    },
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val statusLabel = when (timerState.status) {
                                TimerStatus.IDLE -> if (timerState.mode == TimerMode.COUNTDOWN) "倒计时就绪" else "正计时就绪"
                                TimerStatus.RUNNING -> if (timerState.mode == TimerMode.COUNTDOWN) "专注倒计时" else "专注正计时"
                                TimerStatus.PAUSED -> "已暂停"
                                TimerStatus.COMPLETED -> "本轮专注已达成"
                            }
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (timerState.status == TimerStatus.COMPLETED) {
                                    LuoBiColors.StampVermilion
                                } else {
                                    LuoBiColors.InkSecondary
                                },
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            // 等宽数字（tabular），跳动零抖动
                            Text(
                                text = formatTimerClock(timerState.displaySeconds),
                                style = MaterialTheme.typography.displayLarge.tabular().copy(
                                    fontSize = 46.sp,
                                    lineHeight = 52.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val subText = when (timerState.status) {
                                TimerStatus.IDLE -> "今日该科 ${formatDurationCompact(todaySubjectSeconds)}"
                                TimerStatus.RUNNING -> "后台或息屏仍准确计时"
                                TimerStatus.PAUSED -> "已累计 ${formatDurationHuman(timerState.elapsedSeconds)}"
                                TimerStatus.COMPLETED -> "点击下方落笔存档"
                            }
                            Text(
                                text = subText,
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkMuted,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // 核心控制按钮（第一档 120ms 轻快点按反馈）
                    when (timerState.status) {
                        TimerStatus.IDLE -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .luobiPressFeedback(enabled = currentSubject != null) {
                                        currentSubject?.let {
                                            haptic.confirm()
                                            onStartTimer(it)
                                        }
                                    },
                                shape = RoundedCornerShape(16.dp),
                                color = if (currentSubject != null) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = LuoBiColors.CardIvory,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (currentSubject != null) "开始专注" else "请先创建科目",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LuoBiColors.CardIvory,
                                    )
                                }
                            }
                        }

                        TimerStatus.RUNNING -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            onPauseTimer()
                                        },
                                    shape = RoundedCornerShape(15.dp),
                                    color = LuoBiColors.SecondaryFill,
                                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Pause,
                                            contentDescription = null,
                                            tint = LuoBiColors.InkPrimary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "暂停",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = LuoBiColors.InkPrimary,
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            onPauseTimer()
                                            showFinishSessionSheet = true
                                        },
                                    shape = RoundedCornerShape(15.dp),
                                    color = LuoBiColors.AccentPine,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Stop,
                                            contentDescription = null,
                                            tint = LuoBiColors.CardIvory,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "结束并记录",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = LuoBiColors.CardIvory,
                                        )
                                    }
                                }
                            }
                        }

                        TimerStatus.PAUSED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            onResumeTimer()
                                        },
                                    shape = RoundedCornerShape(15.dp),
                                    color = LuoBiColors.AccentPine,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = LuoBiColors.CardIvory,
                                            modifier = Modifier.size(21.dp),
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "继续专注",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = LuoBiColors.CardIvory,
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            showFinishSessionSheet = true
                                        },
                                    shape = RoundedCornerShape(15.dp),
                                    color = LuoBiColors.AccentPineSoft,
                                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.45f)),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "结束并记录",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = LuoBiColors.AccentPine,
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { showDiscardConfirm = true }) {
                                Text(
                                    text = "放弃本次计时",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.InkMuted,
                                )
                            }
                        }

                        TimerStatus.COMPLETED -> {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .luobiPressFeedback { showFinishSessionSheet = true },
                                shape = RoundedCornerShape(16.dp),
                                color = LuoBiColors.StampVermilion,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "落笔存档本轮专注",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LuoBiColors.CardIvory,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 辅助功能入口：漏记补录 & 修改历史记录
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .luobiPressFeedback(enabled = activeSubjects.isNotEmpty()) {
                            showManualBackfillSheet = true
                        },
                    shape = RoundedCornerShape(16.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EditCalendar,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "漏记补录",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                            Text(
                                text = "补记离线学习",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .luobiPressFeedback { showHistorySheet = true },
                    shape = RoundedCornerShape(16.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "历史记录",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                            Text(
                                text = "今日 $todaySessionCount 笔 · 可修改",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkMuted,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    // 自定义倒计时分钟弹窗
    if (showCustomMinutesDialog) {
        CustomMinutesDialog(
            initialMinutes = (timerState.targetDurationSeconds / 60L).toInt(),
            onDismiss = { showCustomMinutesDialog = false },
            onConfirm = { mins ->
                onSetTargetMinutes(mins)
                showCustomMinutesDialog = false
            },
        )
    }

    // 切换科目抽屉
    if (showSubjectPickerSheet) {
        SubjectPickerSheet(
            subjects = activeSubjects,
            selectedId = currentSubject?.id,
            onDismiss = { showSubjectPickerSheet = false },
            onSelect = { subj ->
                onSelectSubject(subj)
                showSubjectPickerSheet = false
            },
        )
    }

    // 资料速查占位抽屉（阶段 4 正式接入）
    if (showResourcesPlaceholderSheet) {
        ResourcesDrawerPlaceholderSheet(onDismiss = { showResourcesPlaceholderSheet = false })
    }

    // 右上角「+」闪念速记抽屉
    if (showSparkNoteSheet) {
        SparkNoteBottomSheet(
            todayNotes = todaySparkNotes,
            onDismiss = { showSparkNoteSheet = false },
            onAddNote = { content ->
                haptic.confirm()
                onAddSparkNote(content)
            },
            onDeleteNote = onDeleteSparkNote,
            onRestoreNote = onRestoreSparkNote,
        )
    }

    // 结束并落笔存档抽屉
    if (showFinishSessionSheet) {
        FinishSessionSheet(
            subjectName = currentSubject?.name ?: timerState.subjectName.ifBlank { "专注" },
            elapsedSeconds = if (timerState.status == TimerStatus.COMPLETED && timerState.mode == TimerMode.COUNTDOWN) {
                timerState.targetDurationSeconds
            } else {
                timerState.elapsedSeconds.coerceAtLeast(1L)
            },
            onDismiss = { showFinishSessionSheet = false },
            onSave = { note ->
                haptic.stamp()
                onFinishAndSave(note)
                showFinishSessionSheet = false
            },
            onDiscard = {
                onDiscardTimer()
                showFinishSessionSheet = false
            },
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("放弃本次专注计时？", color = LuoBiColors.InkPrimary) },
            text = { Text("当前累计时长将不会被写入统计记录。", color = LuoBiColors.InkSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onDiscardTimer()
                    },
                ) {
                    Text("放弃", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("继续计时", color = LuoBiColors.AccentPine)
                }
            },
        )
    }

    // 漏记补录抽屉
    if (showManualBackfillSheet && activeSubjects.isNotEmpty()) {
        ManualBackfillBottomSheet(
            subjects = activeSubjects,
            defaultSubjectId = currentSubject?.id ?: activeSubjects.first().id,
            onDismiss = { showManualBackfillSheet = false },
            onSave = { subjId, date, hour, minute, durMin, note ->
                haptic.confirm()
                onAddManualSession(subjId, date, hour, minute, durMin, note)
                showManualBackfillSheet = false
            },
        )
    }

    // 历史记录查看与编辑抽屉
    if (showHistorySheet) {
        SessionHistoryBottomSheet(
            sessions = recentSessions.take(40),
            allSubjectsMap = allSubjectsMap,
            activeSubjects = activeSubjects,
            onDismiss = { showHistorySheet = false },
            onUpdateSession = {
                haptic.confirm()
                onUpdateSession(it)
            },
            onDeleteSession = onDeleteSession,
        )
    }
}

@Composable
private fun PresetDurationChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
        border = BorderStroke(
            width = if (selected) 1.3.dp else 1.dp,
            color = if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
        ),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun CustomMinutesDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var input by remember { mutableStateOf(initialMinutes.toString()) }
    val parsed = input.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.CardIvory,
        title = { Text("自定义倒计时时长", color = LuoBiColors.InkPrimary) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { s -> input = s.filter { it.isDigit() }.take(3) },
                label = { Text("分钟数（1–240）") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                ),
            )
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed in 1..240,
                onClick = { onConfirm(parsed!!.coerceIn(1, 240)) },
            ) {
                Text("确定", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LuoBiColors.InkSecondary)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubjectPickerSheet(
    subjects: List<SubjectEntity>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    onSelect: (SubjectEntity) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = "切换当前专注科目",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(12.dp))
            subjects.forEach { subject ->
                val opt = subjectColorOptionOf(subject.colorId)
                val selected = subject.id == selectedId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .luobiPressFeedback { onSelect(subject) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                    border = BorderStroke(
                        1.dp,
                        if (selected) LuoBiColors.AccentPine.copy(alpha = 0.45f) else LuoBiColors.DividerStroke,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(opt.color),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResourcesDrawerPlaceholderSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Outlined.FolderOpen,
                contentDescription = null,
                tint = LuoBiColors.AccentPine,
                modifier = Modifier.size(34.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "专注资料速查抽屉",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "专注过程中无需跳出计时器，可在此直接查阅关联科目的讲义 PDF、公式速查笔记与常用学习网址。",
                style = MaterialTheme.typography.bodyMedium,
                color = LuoBiColors.InkSecondary,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = LuoBiColors.SecondaryFill,
            ) {
                Text(
                    text = "阶段 4 正式接入真实资料库",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.AccentPine,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SparkNoteBottomSheet(
    todayNotes: List<DailyNoteEntity>,
    onDismiss: () -> Unit,
    onAddNote: (String) -> Unit,
    onDeleteNote: (Long) -> Unit,
    onRestoreNote: (DailyNoteEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = "闪念速记",
                    style = MaterialTheme.typography.titleLarge,
                    color = LuoBiColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "计时不受影响，随手落笔，自动归入今日记录。",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = "记下冒出的灵感、公式卡点或待查问题",
                            color = LuoBiColors.InkMuted,
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .luobiPressFeedback(enabled = content.isNotBlank()) {
                            onAddNote(content.trim())
                            content = ""
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (content.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "记下一笔",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }

                if (todayNotes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "今日闪念（${todayNotes.size}）",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        todayNotes.take(5).forEach { note ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.CardIvory,
                                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.content,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = LuoBiColors.InkPrimary,
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = formatTimeHm(note.createdAtMillis),
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = LuoBiColors.InkMuted,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val deleted = note
                                            onDeleteNote(deleted.id)
                                            scope.launch {
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                val result = snackbarHostState.showSnackbar(
                                                    message = "已删除一条闪念",
                                                    actionLabel = "撤销",
                                                    duration = SnackbarDuration.Short,
                                                )
                                                if (result == SnackbarResult.ActionPerformed) {
                                                    onRestoreNote(deleted)
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "删除闪念",
                                            tint = LuoBiColors.InkMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) { data ->
                Snackbar(
                    containerColor = LuoBiColors.InkPrimary,
                    shape = RoundedCornerShape(12.dp),
                    action = data.visuals.actionLabel?.let { actionLabel ->
                        {
                            TextButton(onClick = { data.performAction() }) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFD5E6DC),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    },
                ) {
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishSessionSheet(
    subjectName: String,
    elapsedSeconds: Long,
    onDismiss: () -> Unit,
    onSave: (note: String) -> Unit,
    onDiscard: () -> Unit,
) {
    var note by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = "本轮落笔存档",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$subjectName · 本轮已专注 ${formatDurationHuman(elapsedSeconds)}",
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = LuoBiColors.AccentPine,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("简短备注（选填）") },
                placeholder = {
                    Text(
                        text = "例如：完成二重积分 8 道例题",
                        color = LuoBiColors.InkMuted,
                    )
                },
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luobiPressFeedback { onSave(note) },
                shape = RoundedCornerShape(14.dp),
                color = LuoBiColors.AccentPine,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "保存记录",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("暂不结束", color = LuoBiColors.InkSecondary)
                }
                TextButton(onClick = onDiscard) {
                    Text("不保存并清空", color = LuoBiColors.StampVermilion)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualBackfillBottomSheet(
    subjects: List<SubjectEntity>,
    defaultSubjectId: Long,
    onDismiss: () -> Unit,
    onSave: (
        subjectId: Long,
        date: LocalDate,
        startHour: Int,
        startMinute: Int,
        durationMinutes: Int,
        note: String,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val subjectListState = rememberLazyListState()
    val today = remember { LocalDate.now() }
    val nowTime = remember { LocalTime.now() }

    var selectedSubjectId by remember { mutableStateOf(defaultSubjectId) }
    var selectedDate by remember { mutableStateOf(today) }
    var startHour by remember { mutableIntStateOf((nowTime.hour - 1).coerceAtLeast(6)) }
    var startMinute by remember { mutableIntStateOf(0) }
    var durationMinutesText by remember { mutableStateOf("45") }
    var note by remember { mutableStateOf("") }

    val durationMinutes = durationMinutesText.toIntOrNull() ?: 0
    val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId }
    val crossesMidnight = (startHour * 60 + startMinute + durationMinutes) > 24 * 60
    val nextDayAfterSelected = selectedDate.plusDays(1)

    // 打开补录抽屉时自动滚到当前默认选中科目，一眼看清记在哪个科目下
    LaunchedEffect(subjects, defaultSubjectId) {
        val targetIdx = subjects.indexOfFirst { it.id == defaultSubjectId }
        if (targetIdx >= 0) {
            subjectListState.scrollToItem(index = targetIdx)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = "漏记补录",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "忘记开计时器或线下看书时，随时补录一笔计入对应日期统计。",
                style = MaterialTheme.typography.labelMedium,
                color = LuoBiColors.InkSecondary,
            )

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("选择科目", style = MaterialTheme.typography.labelLarge, color = LuoBiColors.InkSecondary)
                if (selectedSubject != null) {
                    Text(
                        text = "当前：${selectedSubject.name}",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.AccentPine,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                state = subjectListState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(subjects, key = { it.id }) { subject ->
                    val opt = subjectColorOptionOf(subject.colorId)
                    val selected = selectedSubjectId == subject.id
                    Surface(
                        modifier = Modifier.luobiPressFeedback { selectedSubjectId = subject.id },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                        border = BorderStroke(
                            1.dp,
                            if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(opt.color),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("学习日期", style = MaterialTheme.typography.labelLarge, color = LuoBiColors.InkSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(today to "今天", today.minusDays(1) to "昨天", today.minusDays(2) to "前天").forEach { (d, label) ->
                    val selected = selectedDate == d
                    Surface(
                        modifier = Modifier.luobiPressFeedback { selectedDate = d },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = formatShortChineseDate(selectedDate),
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = LuoBiColors.InkPrimary,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("开始时段", style = MaterialTheme.typography.labelLarge, color = LuoBiColors.InkSecondary)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            val total = (startHour * 60 + startMinute - 30).coerceAtLeast(0)
                            startHour = total / 60
                            startMinute = total % 60
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = LuoBiColors.SecondaryFill,
                    ) {
                        Text(
                            text = "-30分",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                    Text(
                        text = "%02d:%02d".format(startHour, startMinute),
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = LuoBiColors.InkPrimary,
                    )
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            val total = (startHour * 60 + startMinute + 30).coerceAtMost(23 * 60 + 30)
                            startHour = total / 60
                            startMinute = total % 60
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = LuoBiColors.SecondaryFill,
                    ) {
                        Text(
                            text = "+30分",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("专注时长（分钟）", style = MaterialTheme.typography.labelLarge, color = LuoBiColors.InkSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(15, 30, 45, 60, 90).forEach { mins ->
                    val selected = durationMinutes == mins
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .luobiPressFeedback { durationMinutesText = mins.toString() },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                        border = BorderStroke(
                            1.dp,
                            if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${mins}分",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = durationMinutesText,
                onValueChange = { durationMinutesText = it.filter { ch -> ch.isDigit() }.take(3) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("自定义时长（1–600 分钟）") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(10.dp))
            if (crossesMidnight && durationMinutes in 1..600) {
                Text(
                    text = if (!nextDayAfterSelected.isAfter(today)) {
                        "跨零点时段将按 00:00 自动拆分计入 ${formatShortChineseDate(selectedDate)} 与 ${formatShortChineseDate(nextDayAfterSelected)}"
                    } else {
                        "跨零点部分为明日，本次将整笔归入 ${formatShortChineseDate(selectedDate)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.AccentPine,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("补录备注（选填）") },
                placeholder = {
                    Text(
                        text = "例如：在图书馆纸质刷题",
                        color = LuoBiColors.InkMuted,
                    )
                },
                maxLines = 2,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luobiPressFeedback(enabled = durationMinutes in 1..600) {
                        onSave(selectedSubjectId, selectedDate, startHour, startMinute, durationMinutes, note)
                    },
                shape = RoundedCornerShape(14.dp),
                color = if (durationMinutes in 1..600) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "保存补录记录",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionHistoryBottomSheet(
    sessions: List<StudySessionEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    activeSubjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onUpdateSession: (StudySessionEntity) -> Unit,
    onDeleteSession: (Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingSession by remember { mutableStateOf<StudySessionEntity?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = "专注历史记录",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "点击任意记录可修改科目、时长或备注，也可以删除误记。",
                style = MaterialTheme.typography.labelMedium,
                color = LuoBiColors.InkSecondary,
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (sessions.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Text(
                        text = "暂无专注记录，开始第一轮计时或补录一笔吧。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LuoBiColors.InkMuted,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val subj = allSubjectsMap[session.subjectId]
                        val opt = subj?.colorId?.let { subjectColorOptionOf(it) }
                        val date = LocalDate.ofEpochDay(session.dateEpochDay)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .luobiPressFeedback { editingSession = session },
                            shape = RoundedCornerShape(14.dp),
                            color = LuoBiColors.CardIvory,
                            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(opt?.color ?: LuoBiColors.AccentPine),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = subj?.name ?: "已删除科目",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = LuoBiColors.InkPrimary,
                                        )
                                        if (session.isManualEntry) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "补录",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LuoBiColors.StampVermilion,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(LuoBiColors.StampVermilionSoft)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${formatShortChineseDate(date)} · ${formatTimeHm(session.startTimeMillis)}–${formatTimeHm(session.endTimeMillis)}",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = LuoBiColors.InkMuted,
                                    )
                                    if (session.note.isNotBlank()) {
                                        Text(
                                            text = session.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LuoBiColors.InkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = formatDurationCompact(session.durationSeconds),
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    color = LuoBiColors.AccentPine,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingSession?.let { session ->
        EditSessionDialog(
            session = session,
            subjects = activeSubjects,
            onDismiss = { editingSession = null },
            onSave = { updated ->
                onUpdateSession(updated)
                editingSession = null
            },
            onDelete = {
                onDeleteSession(session.id)
                editingSession = null
            },
        )
    }
}

@Composable
private fun EditSessionDialog(
    session: StudySessionEntity,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (StudySessionEntity) -> Unit,
    onDelete: () -> Unit,
) {
    var selectedSubjectId by remember { mutableStateOf(session.subjectId) }
    var durationMinutesText by remember {
        mutableStateOf((session.durationSeconds / 60L).coerceAtLeast(1L).toString())
    }
    var note by remember { mutableStateOf(session.note) }
    val durationMinutes = durationMinutesText.toIntOrNull() ?: 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.CardIvory,
        title = { Text("修改专注记录", color = LuoBiColors.InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (subjects.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(subjects, key = { it.id }) { subj ->
                            val selected = selectedSubjectId == subj.id
                            val opt = subjectColorOptionOf(subj.colorId)
                            Surface(
                                modifier = Modifier.luobiPressFeedback { selectedSubjectId = subj.id },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) LuoBiColors.AccentPine else Color.Transparent,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(opt.color),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = subj.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = durationMinutesText,
                    onValueChange = { durationMinutesText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("专注时长（分钟）") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDelete) {
                    Text("删除", color = LuoBiColors.StampVermilion)
                }
                TextButton(
                    enabled = durationMinutes in 1..600,
                    onClick = {
                        val newDurSec = durationMinutes * 60L
                        val newEnd = session.startTimeMillis + newDurSec * 1000L
                        onSave(
                            session.copy(
                                subjectId = selectedSubjectId,
                                durationSeconds = newDurSec,
                                endTimeMillis = newEnd,
                                note = note.trim(),
                            ),
                        )
                    },
                ) {
                    Text("保存", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LuoBiColors.InkSecondary)
            }
        },
    )
}
