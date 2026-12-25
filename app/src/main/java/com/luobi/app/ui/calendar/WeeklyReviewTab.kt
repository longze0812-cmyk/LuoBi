package com.luobi.app.ui.calendar

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.WeeklyReviewEntity
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.computeLargestRemainderPercents
import com.luobi.app.ui.components.formatDurationCompact
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.formatTimeHm
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.luobiOutlinedTextFieldColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

enum class StudyTimeBucket(val label: String, val rangeHint: String) {
    EARLY_MORNING("清晨", "05–08点"),
    MORNING("上午", "08–12点"),
    AFTERNOON("下午", "12–18点"),
    EVENING("晚上", "18–23点"),
    LATE_NIGHT("深夜", "23–05点"),
}

data class WeeklySubjectStat(
    val subjectId: Long,
    val subjectName: String,
    val color: Color,
    val seconds: Long,
    val percentInt: Int,
)

data class WeeklyTimeSlotStat(
    val bucket: StudyTimeBucket,
    val seconds: Long,
    val percentInt: Int,
)

data class WeeklySummaryMetrics(
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val totalFocusSeconds: Long,
    val prevWeekFocusSeconds: Long,
    val deltaFromPrevWeekSeconds: Long,
    val studyDays: Int,
    val subjectStats: List<WeeklySubjectStat>,
    val timeSlotStats: List<WeeklyTimeSlotStat>,
    val peakTimeSlot: WeeklyTimeSlotStat?,
    val todosDone: Int,
    val todosTotal: Int,
    val todoCompletionPercent: Int,
    val weekDailyReviews: List<DailyReviewEntity>,
    val reviewDays: Int,
    val stampCounts: Map<String, Int>,
    val weekPhotoPaths: List<String>,
    val blockersAddedInWeek: Int,
    val blockersResolvedInWeek: Int,
    val unresolvedBlockers: List<StuckPointEntity>,
)

@Composable
fun WeeklyReviewTab(
    allSubjectsMap: Map<Long, SubjectEntity>,
    allSessions: List<StudySessionEntity>,
    allTodos: List<TodoEntity>,
    allPhotos: List<PhotoAttachmentEntity>,
    allDailyReviews: List<DailyReviewEntity>,
    allStuckPoints: List<StuckPointEntity>,
    allWeeklyReviews: List<WeeklyReviewEntity>,
    hapticsEnabled: Boolean,
    onSaveWeeklyReview: (LocalDate, String, String, String) -> Unit,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
    onOpenDailyReview: (LocalDate) -> Unit,
    onCopiedToast: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val today = LocalTodayDate.current
    val thisMonday = remember(today) { today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }

    var weekOffset by remember { mutableIntStateOf(0) } // 0 = 本周，-1 = 上周
    val weekStart = remember(thisMonday, weekOffset) { thisMonday.plusWeeks(weekOffset.toLong()) }
    val weekEnd = remember(weekStart) { weekStart.plusDays(6) }
    val weekStartEpoch = weekStart.toEpochDay()
    val prevWeekStartEpoch = weekStart.minusWeeks(1).toEpochDay()

    val savedReview = remember(allWeeklyReviews, weekStartEpoch) {
        allWeeklyReviews.firstOrNull { it.weekStartEpochDay == weekStartEpoch }
    }
    val prevWeekReview = remember(allWeeklyReviews, prevWeekStartEpoch) {
        allWeeklyReviews.firstOrNull { it.weekStartEpochDay == prevWeekStartEpoch }
    }

    var highlights by remember(weekStartEpoch) { mutableStateOf(savedReview?.highlights ?: "") }
    var blockersReflection by remember(weekStartEpoch) { mutableStateOf(savedReview?.blockersReflection ?: "") }
    var nextWeekAdjustment by remember(weekStartEpoch) { mutableStateOf(savedReview?.nextWeekAdjustment ?: "") }
    var isDirty by remember(weekStartEpoch) { mutableStateOf(false) }
    var includeBlockersInCopy by remember { mutableStateOf(true) }

    LaunchedEffect(savedReview?.updatedAtMillis, weekStartEpoch) {
        if (!isDirty) {
            highlights = savedReview?.highlights ?: ""
            blockersReflection = savedReview?.blockersReflection ?: ""
            nextWeekAdjustment = savedReview?.nextWeekAdjustment ?: ""
        }
    }

    LaunchedEffect(highlights, blockersReflection, nextWeekAdjustment, isDirty, weekStartEpoch) {
        if (isDirty) {
            delay(700L)
            onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
            isDirty = false
        }
    }

    // 切后台或离开周复盘页面时立刻刷盘未落盘的 700ms 防抖草稿，防止丢字
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, weekStartEpoch) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && isDirty) {
                isDirty = false
                onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (isDirty) {
                isDirty = false
                onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
            }
        }
    }

    val initialMetrics = remember {
        if (allSessions.size + allTodos.size <= 800) {
            computeWeeklyMetrics(
                weekStart = weekStart,
                weekEnd = weekEnd,
                allSessions = allSessions,
                allTodos = allTodos,
                allPhotos = allPhotos,
                allDailyReviews = allDailyReviews,
                allStuckPoints = allStuckPoints,
                allSubjectsMap = allSubjectsMap,
            )
        } else {
            WeeklySummaryMetrics(
                weekStart = weekStart,
                weekEnd = weekEnd,
                totalFocusSeconds = 0L,
                prevWeekFocusSeconds = 0L,
                deltaFromPrevWeekSeconds = 0L,
                studyDays = 0,
                subjectStats = emptyList(),
                timeSlotStats = StudyTimeBucket.entries.map { WeeklyTimeSlotStat(it, 0L, 0) },
                peakTimeSlot = null,
                todosDone = 0,
                todosTotal = 0,
                todoCompletionPercent = 0,
                weekDailyReviews = emptyList(),
                reviewDays = 0,
                stampCounts = emptyMap(),
                weekPhotoPaths = emptyList(),
                blockersAddedInWeek = 0,
                blockersResolvedInWeek = 0,
                unresolvedBlockers = emptyList(),
            )
        }
    }

    // 首帧零闪现 + 后续周数据聚合移至 Dispatchers.Default，翻周与切入不阻塞主线程
    val metrics by produceState(
        initialValue = initialMetrics,
        key1 = Triple(weekStart, weekEnd, allSessions),
        key2 = Triple(allTodos, allPhotos, allDailyReviews),
        key3 = Pair(allStuckPoints, allSubjectsMap),
    ) {
        value = withContext(Dispatchers.Default) {
            computeWeeklyMetrics(
                weekStart = weekStart,
                weekEnd = weekEnd,
                allSessions = allSessions,
                allTodos = allTodos,
                allPhotos = allPhotos,
                allDailyReviews = allDailyReviews,
                allStuckPoints = allStuckPoints,
                allSubjectsMap = allSubjectsMap,
            )
        }
    }

    val isEntireAppEmpty = allSessions.isEmpty() && allTodos.isEmpty() && allDailyReviews.isEmpty() &&
        allStuckPoints.isEmpty() && allWeeklyReviews.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        // 1. 按周左右切换导航条（周一至周日）
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        haptic.confirm()
                        if (isDirty) {
                            onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
                            isDirty = false
                        }
                        weekOffset -= 1
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = "上一周",
                        tint = LuoBiColors.InkSecondary,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val prefix = when (weekOffset) {
                        0 -> "本周 · "
                        -1 -> "上周 · "
                        else -> ""
                    }
                    Text(
                        text = "$prefix${weekStart.monthValue}月${weekStart.dayOfMonth}日 – ${weekEnd.monthValue}月${weekEnd.dayOfMonth}日",
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = LuoBiColors.InkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${weekStart.year}年 · 周一至周日",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (weekOffset != 0) {
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                haptic.confirm()
                                if (isDirty) {
                                    onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
                                    isDirty = false
                                }
                                weekOffset = 0
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = LuoBiColors.AccentPineSoft,
                        ) {
                            Text(
                                text = "本周",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.AccentPine,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            haptic.confirm()
                            if (isDirty) {
                                onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
                                isDirty = false
                            }
                            weekOffset += 1
                        },
                        enabled = weekOffset < 0,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = "下一周",
                            tint = if (weekOffset < 0) LuoBiColors.InkSecondary else LuoBiColors.DividerStroke,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isEntireAppEmpty) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LuoBiEmptyIllustration(
                        kind = EmptyIllustrationKind.DESK_NOTEBOOK,
                        modifier = Modifier.size(76.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "本周还没有沉淀记录",
                        style = MaterialTheme.typography.titleLarge,
                        color = LuoBiColors.InkPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "开启专注或写下每日复盘后，周复盘会自动汇总\n时长变化、黄金时段与分科占比，支持一键复制。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LuoBiColors.InkSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .luobiPressFeedback {
                                haptic.confirm()
                                onOpenDailyReview(today)
                            },
                        shape = RoundedCornerShape(13.dp),
                        color = LuoBiColors.AccentPine,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "先写下今日一分钟复盘",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.CardIvory,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
            return@Column
        }

        // 2. 本周自动汇总统计卡（含：较上周增减时长 + 黄金专注时段 + 分科排行）
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "本周自动汇总",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    // 较上周增减时长标签
                    val (deltaLabel, deltaColor, deltaBg) = formatWeekDeltaBadge(
                        currentSec = metrics.totalFocusSeconds,
                        prevSec = metrics.prevWeekFocusSeconds,
                        deltaSec = metrics.deltaFromPrevWeekSeconds,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = deltaBg,
                    ) {
                        Text(
                            text = deltaLabel,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = deltaColor,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 核心 3 项指标
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    WeeklyStatTile(
                        label = "总专注时长",
                        value = formatDurationCompact(metrics.totalFocusSeconds),
                        sub = "学习 ${metrics.studyDays}/7 天",
                        valueColor = LuoBiColors.AccentPine,
                        modifier = Modifier.weight(1.1f),
                    )
                    WeeklyStatTile(
                        label = "待办完成率",
                        value = if (metrics.todosTotal > 0) "${metrics.todoCompletionPercent}%" else "—",
                        sub = "${metrics.todosDone}/${metrics.todosTotal} 项",
                        valueColor = LuoBiColors.InkPrimary,
                        modifier = Modifier.weight(0.95f),
                    )
                    WeeklyStatTile(
                        label = "复盘落印",
                        value = "${metrics.reviewDays}/7天",
                        sub = "卡点 +${metrics.blockersAddedInWeek} / 解${metrics.blockersResolvedInWeek}",
                        valueColor = LuoBiColors.StampVermilion,
                        modifier = Modifier.weight(1.05f),
                    )
                }

                // 节奏状态分布（严格使用统一 5 枚印章词）
                if (metrics.stampCounts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val stampLine = metrics.stampCounts.entries.joinToString(" · ") { "${it.key} ${it.value}天" }
                    Text(
                        text = "本周印记：$stampLine",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkSecondary,
                    )
                }

                // 黄金专注时段（清晨 / 上午 / 下午 / 晚上 / 深夜）
                val peakSlot = metrics.peakTimeSlot
                if (peakSlot != null && metrics.totalFocusSeconds > 0L) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "黄金专注时段 · ${peakSlot.bucket.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Text(
                            text = "${formatDurationCompact(peakSlot.seconds)} · 占 ${peakSlot.percentInt}%",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = LuoBiColors.AccentPine,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        metrics.timeSlotStats.forEach { slot ->
                            val isPeak = slot.bucket == peakSlot.bucket
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isPeak) LuoBiColors.AccentPineSoft else Color(0xFFF5F0E6),
                                border = BorderStroke(
                                    width = if (isPeak) 1.dp else 0.7.dp,
                                    color = if (isPeak) LuoBiColors.AccentPine.copy(alpha = 0.45f) else LuoBiColors.DividerStroke.copy(alpha = 0.7f),
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = slot.bucket.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isPeak) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        fontWeight = if (isPeak) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                    Text(
                                        text = if (slot.seconds > 0L) "${slot.percentInt}%" else "—",
                                        style = MaterialTheme.typography.labelSmall.tabular().copy(fontSize = 10.sp),
                                        color = if (isPeak) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                                    )
                                }
                            }
                        }
                    }
                }

                // 分科时长排行
                if (metrics.subjectStats.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "分科时长排行",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val maxSec = metrics.subjectStats.maxOf { it.seconds }.coerceAtLeast(1L)
                    metrics.subjectStats.take(5).forEach { stat ->
                        Column(modifier = Modifier.padding(vertical = 3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(stat.color),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stat.subjectName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LuoBiColors.InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${formatDurationCompact(stat.seconds)} · ${stat.percentInt}%",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(LuoBiColors.SecondaryFill),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((stat.seconds.toFloat() / maxSec.toFloat()).coerceIn(0.06f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(stat.color.copy(alpha = 0.85f)),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. 本周照片与高光汇总（本周所有待办/卡点照片 + 本周每日复盘收获要点）
        val weekHighlightNotes = remember(metrics.weekDailyReviews) {
            metrics.weekDailyReviews.filter { it.fieldOne.isNotBlank() }
        }
        if (metrics.weekPhotoPaths.isNotEmpty() || weekHighlightNotes.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "本周照片与高光",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                        )
                        if (metrics.weekPhotoPaths.isNotEmpty()) {
                            Text(
                                text = "${metrics.weekPhotoPaths.size} 张笔记图",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkMuted,
                            )
                        }
                    }

                    if (metrics.weekPhotoPaths.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(metrics.weekPhotoPaths, key = { _, p -> p }) { idx, relPath ->
                                val file = remember(relPath) { LocalPhotoManager.resolveFile(context, relPath) }
                                AsyncImage(
                                    model = file,
                                    contentDescription = "本周笔记照片",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .border(1.dp, LuoBiColors.DividerStroke, RoundedCornerShape(11.dp))
                                        .luobiPressFeedback {
                                            onOpenPhotoViewer(metrics.weekPhotoPaths, idx, null)
                                        },
                                )
                            }
                        }
                    }

                    if (weekHighlightNotes.isNotEmpty()) {
                        if (metrics.weekPhotoPaths.isNotEmpty()) Spacer(modifier = Modifier.height(10.dp))
                        else Spacer(modifier = Modifier.height(8.dp))
                        weekHighlightNotes.take(3).forEachIndexed { idx, rev ->
                            val d = LocalDate.ofEpochDay(rev.dateEpochDay)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "${d.monthValue}/${d.dayOfMonth}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = LuoBiColors.AccentPine,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(42.dp),
                                )
                                Text(
                                    text = rev.fieldOne,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LuoBiColors.InkPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (idx < minOf(2, weekHighlightNotes.lastIndex)) {
                                HorizontalDivider(
                                    color = LuoBiColors.DividerStroke.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 4. 本周手记 + 上周小调整对照 + 下周调整计划
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "本周手记与下周小调整",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isDirty && (savedReview?.updatedAtMillis ?: 0L) > 0L) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "已保存 ${formatTimeHm(savedReview!!.updatedAtMillis)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.AccentPine,
                            )
                        } else if (isDirty) {
                            Text(
                                text = "正在保存…",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                        }
                    }
                }

                // 「上周小调整」对照提示卡
                val lastWeekPlan = prevWeekReview?.nextWeekAdjustment?.trim().orEmpty()
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF4EFE5),
                    border = BorderStroke(0.8.dp, LuoBiColors.DividerStroke.copy(alpha = 0.75f)),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(
                            text = "上周小调整对照",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = lastWeekPlan.ifBlank { "上周未写下周调整计划，本周可为下周定下 1–3 条小目标。" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (lastWeekPlan.isNotBlank()) LuoBiColors.InkPrimary else LuoBiColors.InkMuted,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = highlights,
                    onValueChange = {
                        highlights = it
                        isDirty = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("本周收获") },
                    placeholder = { Text("本周推进最扎实的模块或状态亮点…") },
                    minLines = 2,
                    maxLines = 5,
                    colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.PaperBackground.copy(alpha = 0.55f)),
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = blockersReflection,
                    onValueChange = {
                        blockersReflection = it
                        isDirty = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("卡点与走神反思") },
                    placeholder = { Text("反复卡壳的知识点，或打断专注的诱因…") },
                    minLines = 2,
                    maxLines = 5,
                    colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.PaperBackground.copy(alpha = 0.55f)),
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = nextWeekAdjustment,
                    onValueChange = {
                        nextWeekAdjustment = it
                        isDirty = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("下周小调整计划") },
                    placeholder = { Text("对照上周执行情况，记下下周 1–3 项具体调整…") },
                    minLines = 2,
                    maxLines = 5,
                    colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.PaperBackground.copy(alpha = 0.55f)),
                )

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            haptic.confirm()
                            onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
                            isDirty = false
                        },
                    ) {
                        Text(
                            text = "立即保存",
                            color = LuoBiColors.AccentPine,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 5. 本周历史每日复盘流（点击任意一天可回看或补充编辑）
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "本周每日复盘流",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = "已落印 ${metrics.reviewDays} 天",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (metrics.weekDailyReviews.isEmpty()) {
                    Text(
                        text = "本周尚未落印每日复盘，在首页或日历日程中一分钟即可补记。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LuoBiColors.InkMuted,
                    )
                } else {
                    metrics.weekDailyReviews.forEachIndexed { idx, rev ->
                        val d = LocalDate.ofEpochDay(rev.dateEpochDay)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .luobiPressFeedback { onOpenDailyReview(d) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LuoBiColors.StampVermilionSoft)
                                    .border(
                                        0.9.dp,
                                        LuoBiColors.StampVermilion.copy(alpha = 0.5f),
                                        RoundedCornerShape(6.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = rev.stamp ?: "印",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.StampVermilion,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatShortChineseDate(d),
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = LuoBiColors.InkSecondary,
                                )
                                if (rev.fieldOne.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = rev.fieldOne,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LuoBiColors.InkPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (rev.fieldTwo.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "注意点：${rev.fieldTwo}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = LuoBiColors.InkMuted,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .size(16.dp),
                            )
                        }
                        if (idx < metrics.weekDailyReviews.lastIndex) {
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 6. 降噪后的底部「一键复制本周纯文字」次级描边操作区 + 「包含本周待解卡点」勾选
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // 左侧勾选项：是否包含本周待解卡点（充足 48dp 触控热区）
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .luobiPressFeedback {
                            haptic.confirm()
                            includeBlockersInCopy = !includeBlockersInCopy
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (includeBlockersInCopy) LuoBiColors.AccentPine else Color.Transparent)
                            .border(
                                1.3.dp,
                                if (includeBlockersInCopy) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                                RoundedCornerShape(5.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (includeBlockersInCopy) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = LuoBiColors.CardIvory,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "包含本周待解卡点",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // 克制的次级描边按钮（热区高度 >= 48dp，点击即刻触发）
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .luobiPressFeedback {
                            haptic.stamp()
                            if (isDirty) {
                                onSaveWeeklyReview(weekStart, highlights, blockersReflection, nextWeekAdjustment)
                                isDirty = false
                            }
                            val plainText = buildWeeklyPlainTextReport(
                                metrics = metrics,
                                allSubjectsMap = allSubjectsMap,
                                highlights = highlights,
                                blockersReflection = blockersReflection,
                                nextWeekAdjustment = nextWeekAdjustment,
                                includeBlockers = includeBlockersInCopy,
                            )
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("落笔周复盘", plainText))
                            onCopiedToast()
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = LuoBiColors.AccentPineSoft.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "复制本周纯文字",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(30.dp))
    }
}

@Composable
private fun WeeklyStatTile(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LuoBiColors.InkMuted,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.tabular().copy(fontSize = 18.sp),
            color = valueColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = LuoBiColors.InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatWeekDeltaBadge(
    currentSec: Long,
    prevSec: Long,
    deltaSec: Long,
): Triple<String, Color, Color> {
    if (prevSec <= 0L) {
        return Triple("上周无记录", LuoBiColors.InkSecondary, LuoBiColors.SecondaryFill)
    }
    val absMin = abs(deltaSec) / 60L
    return when {
        absMin == 0L -> Triple("与上周持平", LuoBiColors.InkSecondary, LuoBiColors.SecondaryFill)
        deltaSec > 0L -> Triple(
            "较上周 +${formatDurationCompact(deltaSec)}",
            LuoBiColors.AccentPine,
            LuoBiColors.AccentPineSoft,
        )
        else -> Triple(
            "较上周 -${formatDurationCompact(abs(deltaSec))}",
            LuoBiColors.StampVermilion,
            LuoBiColors.StampVermilionSoft,
        )
    }
}

private fun classifyStudyBucket(startTimeMillis: Long): StudyTimeBucket {
    val hour = Instant.ofEpochMilli(startTimeMillis)
        .atZone(ZoneId.systemDefault())
        .hour
    return when (hour) {
        in 5..7 -> StudyTimeBucket.EARLY_MORNING
        in 8..11 -> StudyTimeBucket.MORNING
        in 12..17 -> StudyTimeBucket.AFTERNOON
        in 18..22 -> StudyTimeBucket.EVENING
        else -> StudyTimeBucket.LATE_NIGHT
    }
}

fun computeWeeklyMetrics(
    weekStart: LocalDate,
    weekEnd: LocalDate,
    allSessions: List<StudySessionEntity>,
    allTodos: List<TodoEntity>,
    allPhotos: List<PhotoAttachmentEntity>,
    allDailyReviews: List<DailyReviewEntity>,
    allStuckPoints: List<StuckPointEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
): WeeklySummaryMetrics {
    val startEpoch = weekStart.toEpochDay()
    val endEpoch = weekEnd.toEpochDay()
    val prevStartEpoch = weekStart.minusWeeks(1).toEpochDay()
    val prevEndEpoch = weekStart.minusDays(1).toEpochDay()

    val weekSessions = allSessions.filter { it.dateEpochDay in startEpoch..endEpoch }
    val totalFocusSeconds = weekSessions.sumOf { it.durationSeconds }
    val prevWeekFocusSeconds = allSessions
        .filter { it.dateEpochDay in prevStartEpoch..prevEndEpoch }
        .sumOf { it.durationSeconds }
    val deltaFromPrev = totalFocusSeconds - prevWeekFocusSeconds
    val studyDays = weekSessions.filter { it.durationSeconds > 0L }.map { it.dateEpochDay }.distinct().size

    // 黄金专注时段（清晨 / 上午 / 下午 / 晚上 / 深夜）
    val bucketSecondsMap = StudyTimeBucket.entries.associateWith { 0L }.toMutableMap()
    weekSessions.forEach { session ->
        val b = classifyStudyBucket(session.startTimeMillis)
        bucketSecondsMap[b] = (bucketSecondsMap[b] ?: 0L) + session.durationSeconds
    }
    val orderedBuckets = StudyTimeBucket.entries
    val bucketPercents = computeLargestRemainderPercents(orderedBuckets.map { bucketSecondsMap[it] ?: 0L })
    val timeSlotStats = orderedBuckets.mapIndexed { idx, bucket ->
        WeeklyTimeSlotStat(
            bucket = bucket,
            seconds = bucketSecondsMap[bucket] ?: 0L,
            percentInt = bucketPercents[idx],
        )
    }
    val peakTimeSlot = timeSlotStats.filter { it.seconds > 0L }.maxByOrNull { it.seconds }

    // 分科排行（最大余数法凑满 100%）
    val grouped = weekSessions
        .groupBy { it.subjectId }
        .map { (subjId, list) -> subjId to list.sumOf { it.durationSeconds } }
        .sortedByDescending { it.second }
    val percents = computeLargestRemainderPercents(grouped.map { it.second })
    val subjectStats = grouped.mapIndexed { idx, (subjId, sec) ->
        val subj = allSubjectsMap[subjId]
        val opt = subj?.colorId?.let { subjectColorOptionOf(it) }
        WeeklySubjectStat(
            subjectId = subjId,
            subjectName = subj?.name ?: "已删除科目",
            color = opt?.color ?: LuoBiColors.AccentPine,
            seconds = sec,
            percentInt = percents[idx],
        )
    }

    val weekTodos = allTodos.filter { it.dateEpochDay in startEpoch..endEpoch }
    val todosTotal = weekTodos.size
    val todosDone = weekTodos.count { it.isDone }
    val todoPercent = if (todosTotal > 0) ((todosDone * 100f) / todosTotal).toInt() else 0

    val weekDailyReviews = allDailyReviews
        .filter { it.dateEpochDay in startEpoch..endEpoch && !it.stamp.isNullOrBlank() }
        .sortedByDescending { it.dateEpochDay }
    val stampCounts = weekDailyReviews
        .groupingBy { it.stamp!! }
        .eachCount()

    // 本周照片墙汇总（涵盖本周待办与本周卡点照片）
    val weekTodoIds = weekTodos.map { it.id }.toSet()
    val weekStuckIds = allStuckPoints
        .filter { it.sourceDateEpochDay in startEpoch..endEpoch }
        .map { it.id }
        .toSet()
    val weekPhotoPaths = allPhotos
        .filter { (it.todoId != null && it.todoId in weekTodoIds) || (it.stuckPointId != null && it.stuckPointId in weekStuckIds) }
        .map { it.relativePath }
        .distinct()

    val blockersAdded = allStuckPoints.count { it.sourceDateEpochDay in startEpoch..endEpoch }
    val blockersResolved = allStuckPoints.count {
        it.isResolved && it.resolvedDateEpochDay != null && it.resolvedDateEpochDay in startEpoch..endEpoch
    }
    val unresolvedBlockers = allStuckPoints.filter { !it.isResolved }

    return WeeklySummaryMetrics(
        weekStart = weekStart,
        weekEnd = weekEnd,
        totalFocusSeconds = totalFocusSeconds,
        prevWeekFocusSeconds = prevWeekFocusSeconds,
        deltaFromPrevWeekSeconds = deltaFromPrev,
        studyDays = studyDays,
        subjectStats = subjectStats,
        timeSlotStats = timeSlotStats,
        peakTimeSlot = peakTimeSlot,
        todosDone = todosDone,
        todosTotal = todosTotal,
        todoCompletionPercent = todoPercent,
        weekDailyReviews = weekDailyReviews,
        reviewDays = weekDailyReviews.size,
        stampCounts = stampCounts,
        weekPhotoPaths = weekPhotoPaths,
        blockersAddedInWeek = blockersAdded,
        blockersResolvedInWeek = blockersResolved,
        unresolvedBlockers = unresolvedBlockers,
    )
}

/**
 * 生成清爽克制、可直接粘贴到微信 / 备忘录的纯文字周复盘报告。
 */
fun buildWeeklyPlainTextReport(
    metrics: WeeklySummaryMetrics,
    allSubjectsMap: Map<Long, SubjectEntity>,
    highlights: String,
    blockersReflection: String,
    nextWeekAdjustment: String,
    includeBlockers: Boolean = true,
): String {
    val sb = StringBuilder()
    sb.appendLine(
        "【落笔 · 周复盘】${metrics.weekStart.year}年${metrics.weekStart.monthValue}月${metrics.weekStart.dayOfMonth}日 - ${metrics.weekEnd.monthValue}月${metrics.weekEnd.dayOfMonth}日",
    )
    sb.appendLine()
    sb.appendLine("一、本周数据概览")
    val deltaText = when {
        metrics.prevWeekFocusSeconds <= 0L -> "上周无记录"
        abs(metrics.deltaFromPrevWeekSeconds) < 60L -> "与上周持平"
        metrics.deltaFromPrevWeekSeconds > 0L -> "较上周 +${formatDurationCompact(metrics.deltaFromPrevWeekSeconds)}"
        else -> "较上周 -${formatDurationCompact(abs(metrics.deltaFromPrevWeekSeconds))}"
    }
    sb.appendLine("- 总专注时长：${formatDurationCompact(metrics.totalFocusSeconds)}（学习 ${metrics.studyDays}/7 天，$deltaText）")
    metrics.peakTimeSlot?.let { peak ->
        sb.appendLine("- 黄金专注时段：${peak.bucket.label}（${formatDurationCompact(peak.seconds)}，占 ${peak.percentInt}%）")
    }
    val todoSummary = if (metrics.todosTotal > 0) {
        "${metrics.todosDone}/${metrics.todosTotal} 项（${metrics.todoCompletionPercent}%）"
    } else {
        "暂无待办"
    }
    sb.appendLine("- 待办完成：$todoSummary")
    val stampPart = if (metrics.stampCounts.isNotEmpty()) {
        "（" + metrics.stampCounts.entries.joinToString(" / ") { "${it.key} ${it.value}天" } + "）"
    } else {
        ""
    }
    sb.appendLine("- 每日复盘：已落印 ${metrics.reviewDays}/7 天$stampPart")
    sb.appendLine(
        "- 卡点进展：本周新增 ${metrics.blockersAddedInWeek} 项，已解决 ${metrics.blockersResolvedInWeek} 项，当前待解 ${metrics.unresolvedBlockers.size} 项",
    )
    // 本周高光摘要（仅从本周每日复盘收获要点提炼，绝不读取资料库或私密/密码卡片）
    val dailyHighlightSummaries = metrics.weekDailyReviews
        .filter { it.fieldOne.isNotBlank() }
        .take(2)
        .map { rev ->
            val d = LocalDate.ofEpochDay(rev.dateEpochDay)
            val snippet = rev.fieldOne.trim().replace("\n", " ").let {
                if (it.length > 26) it.take(26) + "…" else it
            }
            "${d.monthValue}/${d.dayOfMonth} $snippet"
        }
    if (dailyHighlightSummaries.isNotEmpty() || metrics.weekPhotoPaths.isNotEmpty()) {
        val parts = buildList {
            if (dailyHighlightSummaries.isNotEmpty()) add(dailyHighlightSummaries.joinToString("；"))
            if (metrics.weekPhotoPaths.isNotEmpty()) add("共留存 ${metrics.weekPhotoPaths.size} 张笔记照片")
        }
        sb.appendLine("- 本周高光摘要：${parts.joinToString(" · ")}")
    }

    if (metrics.subjectStats.isNotEmpty()) {
        sb.appendLine()
        sb.appendLine("二、分科时长统计")
        metrics.subjectStats.forEachIndexed { idx, stat ->
            sb.appendLine("${idx + 1}. ${stat.subjectName}：${formatDurationCompact(stat.seconds)}（${stat.percentInt}%）")
        }
    }

    var sectionNo = 3
    fun chineseNum(n: Int): String = when (n) {
        3 -> "三"
        4 -> "四"
        5 -> "五"
        6 -> "六"
        else -> n.toString()
    }

    if (includeBlockers) {
        sb.appendLine()
        sb.appendLine("${chineseNum(sectionNo++)}、当前待解卡点")
        if (metrics.unresolvedBlockers.isEmpty()) {
            sb.appendLine("本周无遗留待解卡点。")
        } else {
            metrics.unresolvedBlockers.forEachIndexed { idx, item ->
                val subjName = item.subjectId?.let { allSubjectsMap[it]?.name }
                val prefix = if (subjName != null) "[$subjName] " else ""
                sb.appendLine("${idx + 1}. $prefix${item.content}")
            }
        }
    }

    sb.appendLine()
    sb.appendLine("${chineseNum(sectionNo++)}、本周收获")
    sb.appendLine(highlights.trim().ifBlank { "（未填写）" })

    sb.appendLine()
    sb.appendLine("${chineseNum(sectionNo++)}、卡点与走神反思")
    sb.appendLine(blockersReflection.trim().ifBlank { "（未填写）" })

    sb.appendLine()
    sb.appendLine("${chineseNum(sectionNo)}、下周小调整计划")
    sb.appendLine(nextWeekAdjustment.trim().ifBlank { "（未填写）" })

    return sb.toString().trimEnd()
}
