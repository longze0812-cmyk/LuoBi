package com.luobi.app.ui.today

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiSubjectPalette
import com.luobi.app.ui.theme.LuoBiTheme
import com.luobi.app.ui.theme.tabular
import java.time.DayOfWeek
import java.time.LocalDate

data class PreviewSubject(
    val id: Long,
    val name: String,
    val color: Color,
    val softColor: Color,
)

data class PreviewTodo(
    val id: Long,
    val title: String,
    val subjectName: String,
    val isDone: Boolean = false,
)

private val sampleSubjects = listOf(
    PreviewSubject(1, "数学", LuoBiSubjectPalette[0].color, LuoBiSubjectPalette[0].softBackground),
    PreviewSubject(2, "英语", LuoBiSubjectPalette[1].color, LuoBiSubjectPalette[1].softBackground),
    PreviewSubject(3, "专业课", LuoBiSubjectPalette[4].color, LuoBiSubjectPalette[4].softBackground),
    PreviewSubject(4, "政治", LuoBiSubjectPalette[2].color, LuoBiSubjectPalette[2].softBackground),
)

@Composable
fun TodayScreen(
    showEveningPrompt: Boolean = true,
    reviewCompleted: Boolean = false,
    onNavigateToCalendar: () -> Unit = {},
    onStartSprintClick: (String) -> Unit = {},
    onSubjectsClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onEveningReviewClick: () -> Unit = {},
) {
    val haptic = rememberLuoBiHaptic(enabled = true)
    var selectedSubject by remember { mutableStateOf(sampleSubjects.first()) }
    var firstThingDone by remember { mutableStateOf(false) }
    var isReviewCompleted by remember(reviewCompleted) { mutableStateOf(reviewCompleted) }

    val todos = remember {
        mutableStateListOf(
            PreviewTodo(1, "完成高数二重积分 12 道例题", "数学"),
            PreviewTodo(2, "精读 2022 英语阅读 Text 2 并整理生词", "英语"),
            PreviewTodo(3, "复习数据结构二叉树遍历模板", "专业课"),
        )
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // 顶部栏：日期问候 + 科目管理/设置快捷入口
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                val todayDateText = remember { formatChineseDate(LocalDate.now()) }
                Text(
                    text = "落笔",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LuoBiColors.InkPrimary,
                )
                Text(
                    text = todayDateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onSubjectsClick) {
                    Icon(
                        imageVector = Icons.Outlined.AutoStories,
                        contentDescription = "科目管理",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 顶部主目标倒计时卡片
        GoalCountdownCard(
            title = "考研初试",
            daysRemaining = 128,
            subtitle = "静水流深，一日一进",
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 当前/上次学习科目快捷切换胶囊
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sampleSubjects.forEach { subject ->
                val isSelected = subject.id == selectedSubject.id
                SubjectChip(
                    subject = subject,
                    isSelected = isSelected,
                    onClick = { selectedSubject = subject },
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 核心专注卡：进度环 + 连续天数 + 开始今日冲刺大按钮
        FocusHeroCard(
            focusedMinutes = 145,
            goalMinutes = 240,
            streakDays = 12,
            selectedSubjectName = selectedSubject.name,
            onStartClick = {
                haptic.confirm()
                onStartSprintClick(selectedSubject.name)
            },
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 「明天坐下第一件事」柔和浮现卡片
        FirstThingCard(
            text = "先把高数讲义 P42 那道曲面积分重做一遍",
            isDone = firstThingDone,
            onToggle = {
                haptic.confirm()
                firstThingDone = !firstThingDone
            },
        )

        // 晚间复盘轻提示（预览态：阶段1支持点击切换「待复盘/已落印」效果）
        if (showEveningPrompt) {
            Spacer(modifier = Modifier.height(14.dp))
            EveningReviewPromptCard(
                isCompleted = isReviewCompleted,
                onClick = {
                    haptic.stamp()
                    isReviewCompleted = !isReviewCompleted
                    onEveningReviewClick()
                },
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 下方重点待办
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "今日重点",
                style = MaterialTheme.typography.titleMedium,
                color = LuoBiColors.InkPrimary,
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .luobiPressFeedback(onClick = onNavigateToCalendar)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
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

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                todos.forEachIndexed { index, todo ->
                    TodoPreviewRow(
                        todo = todo,
                        onToggle = {
                            haptic.confirm()
                            todos[index] = todo.copy(isDone = !todo.isDone)
                        },
                    )
                    if (index < todos.lastIndex) {
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun GoalCountdownCard(
    title: String,
    daysRemaining: Int,
    subtitle: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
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
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                    modifier = Modifier.padding(start = 15.dp),
                )
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "还有 ",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
                Text(
                    text = daysRemaining.toString(),
                    style = MaterialTheme.typography.displayLarge.tabular().copy(fontSize = 32.sp),
                    color = LuoBiColors.StampVermilion,
                )
                Text(
                    text = " 天",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun SubjectChip(
    subject: PreviewSubject,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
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
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(subject.color),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = subject.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun FocusHeroCard(
    focusedMinutes: Int,
    goalMinutes: Int,
    streakDays: Int,
    selectedSubjectName: String,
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
                animationSpec = LuoBiMotion.visualSpec(durationMillis = 620),
            )
        }
    }

    val hours = focusedMinutes / 60
    val minutes = focusedMinutes % 60
    val goalHours = goalMinutes / 60

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(180.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 12.dp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val topLeft = Offset(inset, inset)

                    // 轨道底色
                    drawArc(
                        color = LuoBiColors.SecondaryFill,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                    // 黛青进度圆弧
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

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "今日已专注",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = hours.toString(),
                            style = MaterialTheme.typography.displayLarge.tabular().copy(fontSize = 30.sp),
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "时",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(bottom = 5.dp, start = 2.dp, end = 4.dp),
                        )
                        Text(
                            text = minutes.toString().padStart(2, '0'),
                            style = MaterialTheme.typography.displayLarge.tabular().copy(fontSize = 30.sp),
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "分",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                            modifier = Modifier.padding(bottom = 5.dp, start = 2.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "目标 ${goalHours} 小时 · 连续 ${streakDays} 天",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 质感突出、点击利落的主按钮
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .luobiPressFeedback(onClick = onStartClick),
                shape = RoundedCornerShape(16.dp),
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
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "开始今日冲刺 · $selectedSubjectName",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }
        }
    }
}

@Composable
private fun FirstThingCard(
    text: String,
    isDone: Boolean,
    onToggle: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val strikeProgress by animateFloatAsState(
        targetValue = if (isDone) 1f else 0f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 360, reduceMotion = reduceMotion),
        label = "first_thing_strike",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (isDone) 0.5f else 1f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 280, reduceMotion = reduceMotion),
        label = "first_thing_alpha",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onToggle),
        shape = RoundedCornerShape(16.dp),
        color = LuoBiColors.SecondaryFill.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .alpha(contentAlpha),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (isDone) LuoBiColors.AccentPine else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (isDone) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isDone) {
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
                Text(
                    text = "坐下第一件事",
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LuoBiColors.InkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.drawWithContent {
                        drawContent()
                        if (strikeProgress > 0f) {
                            drawLine(
                                color = LuoBiColors.InkPrimary.copy(alpha = 0.72f),
                                start = Offset(0f, size.height / 2f),
                                end = Offset(size.width * strikeProgress, size.height / 2f),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun EveningReviewPromptCard(
    isCompleted: Boolean,
    onClick: () -> Unit,
) {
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isCompleted) LuoBiColors.AccentPineSoft else LuoBiColors.StampVermilion,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isCompleted) "印" else "记",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isCompleted) LuoBiColors.AccentPine else LuoBiColors.CardIvory,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (isCompleted) "今日复盘已落印" else "写一笔今日复盘",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = if (isCompleted) "点击可回看或补充" else "一分钟记下今日节奏与明天第一件事",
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
private fun TodoPreviewRow(
    todo: PreviewTodo,
    onToggle: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val strikeProgress by animateFloatAsState(
        targetValue = if (todo.isDone) 1f else 0f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 320, reduceMotion = reduceMotion),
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
            .padding(vertical = 12.dp)
            .alpha(rowAlpha),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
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
            Text(
                text = todo.title,
                style = MaterialTheme.typography.bodyLarge,
                color = LuoBiColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.drawWithContent {
                    drawContent()
                    if (strikeProgress > 0f) {
                        drawLine(
                            color = LuoBiColors.InkPrimary.copy(alpha = 0.72f),
                            start = Offset(0f, size.height / 2f),
                            end = Offset(size.width * strikeProgress, size.height / 2f),
                            strokeWidth = 1.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                },
            )
            Text(
                text = todo.subjectName,
                style = MaterialTheme.typography.labelSmall,
                color = LuoBiColors.InkMuted,
            )
        }
    }
}

private fun formatChineseDate(date: LocalDate): String {
    val weekDay = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "星期一"
        DayOfWeek.TUESDAY -> "星期二"
        DayOfWeek.WEDNESDAY -> "星期三"
        DayOfWeek.THURSDAY -> "星期四"
        DayOfWeek.FRIDAY -> "星期五"
        DayOfWeek.SATURDAY -> "星期六"
        DayOfWeek.SUNDAY -> "星期日"
    }
    return "${date.monthValue} 月 ${date.dayOfMonth} 日 · $weekDay"
}

@Preview(
    name = "今日首页_晚间待复盘",
    showBackground = true,
    backgroundColor = 0xFFF7F3EB,
    widthDp = 412,
    heightDp = 915,
)
@Composable
fun TodayScreenEveningPreview() {
    LuoBiTheme {
        TodayScreen(showEveningPrompt = true, reviewCompleted = false)
    }
}

@Preview(
    name = "今日首页_已完成复盘",
    showBackground = true,
    backgroundColor = 0xFFF7F3EB,
    widthDp = 412,
    heightDp = 915,
)
@Composable
fun TodayScreenCompletedPreview() {
    LuoBiTheme {
        TodayScreen(showEveningPrompt = true, reviewCompleted = true)
    }
}
