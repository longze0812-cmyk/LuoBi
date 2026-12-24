package com.luobi.app.ui.today

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.timer.FocusTimerUiState
import com.luobi.app.timer.TimerStatus
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.InkStrikethroughText
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.formatChineseDate
import com.luobi.app.ui.components.formatTimerClock
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun TodayScreen(
    primaryGoal: GoalEntity?,
    goalMotto: String,
    activeSubjects: List<SubjectEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    selectedSubjectId: Long?,
    todayTotalSeconds: Long,
    dailyGoalMinutes: Int,
    streakDays: Int,
    firstThingText: String?,
    firstThingDone: Boolean,
    todayReview: DailyReviewEntity?,
    todayTodos: List<TodoEntity>,
    timerState: FocusTimerUiState,
    hapticsEnabled: Boolean,
    hasAnyHistoricalData: Boolean,
    onSelectSubject: (Long) -> Unit,
    onStartSprintClick: (SubjectEntity?) -> Unit,
    onResumeActiveTimerClick: () -> Unit,
    onToggleFirstThing: () -> Unit,
    onSaveQuickReview: (stamp: String, summary: String, nextFirstThing: String) -> Unit,
    onToggleTodo: (TodoEntity) -> Unit,
    onAddTodo: (title: String, subjectId: Long?) -> Unit,
    onNavigateToCalendar: () -> Unit,
    onSubjectsClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onLoadDemoData: () -> Unit,
) {
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val selectedSubject = activeSubjects.firstOrNull { it.id == selectedSubjectId }
        ?: activeSubjects.firstOrNull()

    var showAddTodoDialog by remember { mutableStateOf(false) }
    var showQuickReviewSheet by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val today = remember { LocalDate.now() }
    val todayDateText = remember(today) { formatChineseDate(today) }
    val todayFocusedMinutes = (todayTotalSeconds / 60L).toInt()
    val isFirstInstallEmpty = activeSubjects.isEmpty() && !hasAnyHistoricalData

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .verticalScroll(scrollState),
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // 顶部栏：「落笔」与日期拉出 3dp 呼吸感，右上角消歧为「科目」胶囊 + 设置
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "落笔",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LuoBiColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = todayDateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    modifier = Modifier.luobiPressFeedback(onClick = onSubjectsClick),
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = "科目管理",
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "科目",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                IconButton(
                    onClick = onSettingsClick,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = LuoBiColors.InkSecondary,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }

        // 若后台有正在进行/暂停的专注计时，顶部优雅提示可一键返回
        if (timerState.isActiveSession) {
            Spacer(modifier = Modifier.height(8.dp))
            ActiveTimerBanner(
                timerState = timerState,
                onClick = onResumeActiveTimerClick,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 主目标倒计时卡片（真实 Room 数据；空态可轻触去设置）
        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            if (primaryGoal != null) {
                val daysLeft = ChronoUnit.DAYS.between(
                    today,
                    LocalDate.ofEpochDay(primaryGoal.targetDateEpochDay),
                ).coerceAtLeast(0L).toInt()
                GoalCountdownCard(
                    title = primaryGoal.title,
                    daysRemaining = daysLeft,
                    subtitle = goalMotto.ifBlank { "静水流深，一日一进" },
                    onClick = onSettingsClick,
                )
            } else {
                EmptyGoalCard(onClick = onSettingsClick)
            }
        }

        Spacer(modifier = Modifier.height(11.dp))

        // 科目快捷切换胶囊：独立全宽 LazyRow，5-8 科及长名称均顺滑横滑、不挤压不换行
        if (activeSubjects.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(activeSubjects, key = { it.id }) { subject ->
                    val isSelected = subject.id == selectedSubject?.id
                    SubjectChip(
                        subject = subject,
                        isSelected = isSelected,
                        onClick = { onSelectSubject(subject.id) },
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Surface(
                    modifier = Modifier.luobiPressFeedback(onClick = onSubjectsClick),
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.AccentPineSoft,
                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "新建第一门科目",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.AccentPine,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(11.dp))

        // 核心专注卡（收紧内边距与圆环尺寸，并明确口径为「今日全科已专注」）
        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            FocusHeroCard(
                focusedMinutes = todayFocusedMinutes,
                goalMinutes = dailyGoalMinutes,
                streakDays = streakDays,
                selectedSubjectName = selectedSubject?.name,
                hasActiveTimer = timerState.isActiveSession,
                onStartClick = {
                    haptic.confirm()
                    if (timerState.isActiveSession) {
                        onResumeActiveTimerClick()
                    } else if (selectedSubject == null) {
                        onSubjectsClick()
                    } else {
                        onStartSprintClick(selectedSubject)
                    }
                },
            )
        }

        // 全新空状态轻引导卡片（仅在完全无科目且无历史数据时出现）
        if (isFirstInstallEmpty) {
            Spacer(modifier = Modifier.height(12.dp))
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                OnboardingEmptyCard(
                    onCreateSubject = onSubjectsClick,
                    onLoadDemo = {
                        haptic.confirm()
                        onLoadDemoData()
                    },
                )
            }
        }

        // 「坐下第一件事」：亮净象牙白底 + 左侧细黛青竖条提示重点；划掉后再柔和变淡下沉
        if (!firstThingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                FirstThingCard(
                    text = firstThingText,
                    isDone = firstThingDone,
                    onToggle = {
                        haptic.confirm()
                        onToggleFirstThing()
                    },
                )
            }
        }

        // 晚间/每日复盘轻提示（落印态改为浅朱砂描边/低饱和淡红印章）
        Spacer(modifier = Modifier.height(10.dp))
        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            EveningReviewPromptCard(
                review = todayReview,
                onClick = { showQuickReviewSheet = true },
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 今日重点待办（首屏完整舒适露出至少第 1 条，留出呼吸感不压边）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "今日重点",
                style = MaterialTheme.typography.titleMedium,
                color = LuoBiColors.InkPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .luobiPressFeedback { showAddTodoDialog = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "新增待办",
                        modifier = Modifier.size(15.dp),
                        tint = LuoBiColors.AccentPine,
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = "添一条",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.AccentPine,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .luobiPressFeedback(onClick = onNavigateToCalendar)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "全部",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                if (todayTodos.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .luobiPressFeedback { showAddTodoDialog = true }
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "今日暂无待办，点此记下最要紧的 1–3 件事",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LuoBiColors.InkMuted,
                        )
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        todayTodos.forEachIndexed { index, todo ->
                            val subjectName = todo.subjectId?.let { allSubjectsMap[it]?.name } ?: "常规"
                            val subjectColor = todo.subjectId?.let { allSubjectsMap[it]?.colorId }
                                ?.let { subjectColorOptionOf(it).color }
                            TodoRow(
                                todo = todo,
                                subjectName = subjectName,
                                subjectColor = subjectColor,
                                onToggle = {
                                    haptic.confirm()
                                    onToggleTodo(todo)
                                },
                            )
                            if (index < todayTodos.lastIndex) {
                                HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
    }

    if (showAddTodoDialog) {
        AddTodoDialog(
            subjects = activeSubjects,
            defaultSubjectId = selectedSubject?.id,
            onDismiss = { showAddTodoDialog = false },
            onAdd = { title, subjId ->
                onAddTodo(title, subjId)
                showAddTodoDialog = false
            },
        )
    }

    if (showQuickReviewSheet) {
        QuickReviewStampSheet(
            existing = todayReview,
            onDismiss = { showQuickReviewSheet = false },
            onSave = { stamp, summary, nextFirstThing ->
                haptic.stamp()
                onSaveQuickReview(stamp, summary, nextFirstThing)
                showQuickReviewSheet = false
            },
        )
    }
}

@Composable
private fun ActiveTimerBanner(
    timerState: FocusTimerUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when (timerState.status) {
        TimerStatus.RUNNING -> "正在专注"
        TimerStatus.PAUSED -> "计时已暂停"
        TimerStatus.COMPLETED -> "本轮已完成 · 待落笔存档"
        TimerStatus.IDLE -> ""
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (timerState.status == TimerStatus.COMPLETED) {
            LuoBiColors.StampVermilionSoft
        } else {
            LuoBiColors.AccentPineSoft
        },
        border = BorderStroke(
            1.dp,
            if (timerState.status == TimerStatus.COMPLETED) {
                LuoBiColors.StampVermilion.copy(alpha = 0.4f)
            } else {
                LuoBiColors.AccentPine.copy(alpha = 0.35f)
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = if (timerState.status == TimerStatus.COMPLETED) {
                        LuoBiColors.StampVermilion
                    } else {
                        LuoBiColors.AccentPine
                    },
                    modifier = Modifier.size(17.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$label · ${timerState.subjectName.ifBlank { "专注" }}",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkPrimary,
                )
            }
            Text(
                text = formatTimerClock(timerState.displaySeconds),
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = if (timerState.status == TimerStatus.COMPLETED) {
                    LuoBiColors.StampVermilion
                } else {
                    LuoBiColors.AccentPine
                },
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun GoalCountdownCard(
    title: String,
    daysRemaining: Int,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(LuoBiColors.StampVermilion),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 15.dp),
                )
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "还有 ",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    text = daysRemaining.toString(),
                    style = MaterialTheme.typography.displayLarge.tabular().copy(fontSize = 30.sp, lineHeight = 34.sp),
                    color = LuoBiColors.StampVermilion,
                )
                Text(
                    text = " 天",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyGoalCard(onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "设定一个长期目标",
                    style = MaterialTheme.typography.titleMedium,
                    color = LuoBiColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "点此记下考研、考公或任意重要节点倒计时",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = LuoBiColors.InkSecondary,
            )
        }
    }
}

@Composable
private fun SubjectChip(
    subject: SubjectEntity,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val option = subjectColorOptionOf(subject.colorId)
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
        animationSpec = tween(durationMillis = LuoBiMotion.TapDurationMs),
        label = "chip_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) LuoBiColors.AccentPine.copy(alpha = 0.45f) else Color.Transparent,
        animationSpec = tween(durationMillis = LuoBiMotion.TapDurationMs),
        label = "chip_border",
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .luobiPressFeedback(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(option.color),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = subject.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun FocusHeroCard(
    focusedMinutes: Int,
    goalMinutes: Int,
    streakDays: Int,
    selectedSubjectName: String?,
    hasActiveTimer: Boolean,
    onStartClick: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val targetProgress = (focusedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val sweepAnim = remember { Animatable(0f) }

    LaunchedEffect(targetProgress, reduceMotion) {
        if (reduceMotion) {
            sweepAnim.snapTo(targetProgress)
        } else {
            sweepAnim.animateTo(
                targetValue = targetProgress,
                animationSpec = LuoBiMotion.visualSpec(durationMillis = 600),
            )
        }
    }

    val hours = focusedMinutes / 60
    val minutes = focusedMinutes % 60
    val goalLabel = if (goalMinutes % 60 == 0) {
        "${goalMinutes / 60}小时"
    } else {
        "${goalMinutes / 60}时${goalMinutes % 60}分"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 13.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(152.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 9.5.dp.toPx()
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
                    if (sweepAnim.value > 0f) {
                        drawArc(
                            color = LuoBiColors.AccentPine,
                            startAngle = -90f,
                            sweepAngle = 360f * sweepAnim.value,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "今日全科已专注",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = hours.toString(),
                            style = MaterialTheme.typography.displayLarge.tabular().copy(fontSize = 26.sp, lineHeight = 30.sp),
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "时",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(bottom = 3.dp, start = 1.dp, end = 3.dp),
                        )
                        Text(
                            text = minutes.toString().padStart(2, '0'),
                            style = MaterialTheme.typography.displayLarge.tabular().copy(fontSize = 26.sp, lineHeight = 30.sp),
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "分",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(bottom = 3.dp, start = 1.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "目标 $goalLabel · 连续 ${streakDays}天",
                        style = MaterialTheme.typography.labelSmall.tabular().copy(fontSize = 10.sp),
                        color = LuoBiColors.InkMuted,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val buttonLabel = when {
                hasActiveTimer -> "返回正在进行的专注"
                selectedSubjectName != null -> "开始今日冲刺 · $selectedSubjectName"
                else -> "先新建科目，开启专注"
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luobiPressFeedback(onClick = onStartClick),
                shape = RoundedCornerShape(15.dp),
                color = LuoBiColors.AccentPine,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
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
                        text = buttonLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingEmptyCard(
    onCreateSubject: () -> Unit,
    onLoadDemo: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LuoBiEmptyIllustration(
                kind = EmptyIllustrationKind.DESK_NOTEBOOK,
                modifier = Modifier.size(72.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "书桌已备好，提笔开始吧",
                style = MaterialTheme.typography.titleMedium,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "新建你的学习科目即可开始计时；也可以先载入演示数据体验完整首页与图表，随时可在设置中一键清空。",
                style = MaterialTheme.typography.labelMedium,
                color = LuoBiColors.InkSecondary,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .luobiPressFeedback(onClick = onCreateSubject),
                    shape = RoundedCornerShape(12.dp),
                    color = LuoBiColors.AccentPine,
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "新建科目",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .luobiPressFeedback(onClick = onLoadDemo),
                    shape = RoundedCornerShape(12.dp),
                    color = LuoBiColors.SecondaryFill,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "载入演示数据",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 精修 #2：「坐下第一件事」
 * 未完成时为亮净象牙白（#FFFDF9）+ 细描边 + 左侧细黛青竖条提示重点；
 * 完成划掉后才柔和变淡下沉，并支持多行逐行墨线划过。
 */
@Composable
private fun FirstThingCard(
    text: String,
    isDone: Boolean,
    onToggle: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val strikeProgress by animateFloatAsState(
        targetValue = if (isDone) 1f else 0f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 380, reduceMotion = reduceMotion),
        label = "first_thing_strike",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (isDone) 0.50f else 1f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 280, reduceMotion = reduceMotion),
        label = "first_thing_alpha",
    )
    val cardColor by animateColorAsState(
        targetValue = if (isDone) LuoBiColors.SecondaryFill.copy(alpha = 0.52f) else LuoBiColors.CardIvory,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 280, reduceMotion = reduceMotion),
        label = "first_thing_bg",
    )
    val accentBarColor by animateColorAsState(
        targetValue = if (isDone) LuoBiColors.DividerStroke else LuoBiColors.AccentPine,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 280, reduceMotion = reduceMotion),
        label = "first_thing_bar",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onToggle),
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(start = 10.dp, end = 15.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左侧细细的黛青色竖条提示重点
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accentBarColor),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .alpha(contentAlpha),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(19.dp)
                        .clip(CircleShape)
                        .background(if (isDone) LuoBiColors.AccentPine else Color.Transparent)
                        .border(
                            width = 1.5.dp,
                            color = if (isDone) LuoBiColors.AccentPine else LuoBiColors.AccentPine.copy(alpha = 0.65f),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isDone) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = LuoBiColors.CardIvory,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "坐下第一件事",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDone) LuoBiColors.InkMuted else LuoBiColors.AccentPine,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    InkStrikethroughText(
                        text = text,
                        strikeProgress = strikeProgress,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LuoBiColors.InkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 精修 #3：「今日复盘已落印」印章改色
 * 未完成：实心朱砂「记」字 + 浅朱砂提醒卡片；
 * 已落印：书房仪式感的浅朱砂描边 + 低饱和淡红印章「印」，与实心朱砂清晰区分又呼应落印质感。
 */
@Composable
private fun EveningReviewPromptCard(
    review: DailyReviewEntity?,
    onClick: () -> Unit,
) {
    val isCompleted = review != null && !review.stamp.isNullOrBlank()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (isCompleted) LuoBiColors.CardIvory else LuoBiColors.StampVermilionSoft,
        border = BorderStroke(
            1.dp,
            if (isCompleted) LuoBiColors.DividerStroke else LuoBiColors.StampVermilion.copy(alpha = 0.28f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            if (isCompleted) {
                                LuoBiColors.StampVermilionSoft.copy(alpha = 0.72f)
                            } else {
                                LuoBiColors.StampVermilion
                            },
                        )
                        .then(
                            if (isCompleted) {
                                Modifier.border(
                                    width = 1.2.dp,
                                    color = LuoBiColors.StampVermilion.copy(alpha = 0.58f),
                                    shape = RoundedCornerShape(7.dp),
                                )
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isCompleted) "印" else "记",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isCompleted) {
                            LuoBiColors.StampVermilion.copy(alpha = 0.88f)
                        } else {
                            LuoBiColors.CardIvory
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (isCompleted) {
                            "今日复盘已落印 · ${review?.stamp}"
                        } else {
                            "写一笔今日复盘"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = if (isCompleted) {
                            "点击可回看或补充明日第一件事"
                        } else {
                            "一分钟记下今日节奏与明天第一件事"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkSecondary,
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = LuoBiColors.InkSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun TodoRow(
    todo: TodoEntity,
    subjectName: String,
    subjectColor: Color?,
    onToggle: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val strikeProgress by animateFloatAsState(
        targetValue = if (todo.isDone) 1f else 0f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 360, reduceMotion = reduceMotion),
        label = "todo_strike",
    )
    val rowAlpha by animateFloatAsState(
        targetValue = if (todo.isDone) 0.48f else 1f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 260, reduceMotion = reduceMotion),
        label = "todo_alpha",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onToggle)
            .padding(vertical = 10.dp)
            .alpha(rowAlpha),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (todo.isDone) LuoBiColors.AccentPine else Color.Transparent)
                .border(
                    width = 1.4.dp,
                    color = if (todo.isDone) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                    shape = RoundedCornerShape(6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (todo.isDone) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = LuoBiColors.CardIvory,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            InkStrikethroughText(
                text = todo.title,
                strikeProgress = strikeProgress,
                style = MaterialTheme.typography.bodyLarge,
                color = LuoBiColors.InkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (subjectColor != null) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(subjectColor),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = subjectName,
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.InkMuted,
                )
            }
        }
    }
}

@Composable
private fun AddTodoDialog(
    subjects: List<SubjectEntity>,
    defaultSubjectId: Long?,
    onDismiss: () -> Unit,
    onAdd: (title: String, subjectId: Long?) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var selectedSubjId by remember { mutableStateOf(defaultSubjectId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.CardIvory,
        title = { Text("添加今日重点", color = LuoBiColors.InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("例如：完成高数二重积分 10 道例题") },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                if (subjects.isNotEmpty()) {
                    Text(
                        text = "关联科目（可选）",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(subjects, key = { it.id }) { subject ->
                            val isSelected = selectedSubjId == subject.id
                            val colorOpt = subjectColorOptionOf(subject.colorId)
                            Surface(
                                modifier = Modifier.luobiPressFeedback {
                                    selectedSubjId = if (isSelected) null else subject.id
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSelected) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) LuoBiColors.AccentPine.copy(alpha = 0.45f) else Color.Transparent,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(colorOpt.color),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = subject.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onAdd(title.trim(), selectedSubjId) },
            ) {
                Text("添加", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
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
private fun QuickReviewStampSheet(
    existing: DailyReviewEntity?,
    onDismiss: () -> Unit,
    onSave: (stamp: String, summary: String, nextFirstThing: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stamps = listOf("笃定", "平稳", "专注", "疲惫", "走神")
    var selectedStamp by remember { mutableStateOf(existing?.stamp ?: "笃定") }
    var summary by remember { mutableStateOf(existing?.fieldOne ?: "") }
    var nextFirstThing by remember { mutableStateOf(existing?.nextFirstThing ?: "") }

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
                text = "今日一笔复盘 · 落印",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "选一枚状态印章，记下明天坐下的第一件事（完整复盘模板将于阶段 3 联动日历）。",
                style = MaterialTheme.typography.labelMedium,
                color = LuoBiColors.InkSecondary,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                stamps.forEach { stamp ->
                    val selected = selectedStamp == stamp
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .luobiPressFeedback { selectedStamp = stamp },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) LuoBiColors.StampVermilionSoft else LuoBiColors.CardIvory,
                        border = BorderStroke(
                            width = if (selected) 1.4.dp else 1.dp,
                            color = if (selected) LuoBiColors.StampVermilion else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stamp,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) LuoBiColors.StampVermilion else LuoBiColors.InkSecondary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = summary,
                onValueChange = { summary = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("今日小结（选填）") },
                placeholder = { Text("今天做得最稳的一件事是什么？") },
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = nextFirstThing,
                onValueChange = { nextFirstThing = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("明天坐下第一件事（选填）") },
                placeholder = { Text("写清具体到页码或题号的起手动作") },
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
                    .luobiPressFeedback { onSave(selectedStamp, summary, nextFirstThing) },
                shape = RoundedCornerShape(14.dp),
                color = LuoBiColors.StampVermilion,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "落印保存",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }
        }
    }
}
