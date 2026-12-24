package com.luobi.app.ui.analytics

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.computeLargestRemainderPercents
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

enum class AnalyticsRange(val label: String) {
    DAY("日"),
    WEEK("周"),
    MONTH("月"),
    ALL("全部"),
}

private data class AnalyticsComputedBundle(
    val stageFilteredSessions: List<StudySessionEntity> = emptyList(),
    val rangeSessions: List<StudySessionEntity> = emptyList(),
    val totalSeconds: Long = 0L,
    val sessionCount: Int = 0,
    val activeDaysInRange: Int = 0,
    val subjectItems: List<SubjectDurationItem> = emptyList(),
    val stackedColumns: List<StackedBarColumn> = emptyList(),
    val points7Days: List<DailyTrendPoint> = emptyList(),
    val points30Days: List<DailyTrendPoint> = emptyList(),
)

private fun buildAnalyticsBundle(
    allSessions: List<StudySessionEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    selectedGroupId: Long?,
    selectedRange: AnalyticsRange,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    today: LocalDate,
): AnalyticsComputedBundle {
    val stageFilteredSessions = if (selectedGroupId == null) {
        allSessions
    } else {
        allSessions.filter { s -> allSubjectsMap[s.subjectId]?.groupId == selectedGroupId }
    }

    val rangeSessions = if (selectedRange == AnalyticsRange.ALL) {
        stageFilteredSessions
    } else {
        val sEpoch = rangeStart.toEpochDay()
        val eEpoch = rangeEnd.toEpochDay()
        stageFilteredSessions.filter { it.dateEpochDay in sEpoch..eEpoch }
    }

    val totalSeconds = rangeSessions.sumOf { it.durationSeconds }
    val sessionCount = rangeSessions.size
    val activeDaysInRange = rangeSessions.filter { it.durationSeconds > 0L }
        .map { it.dateEpochDay }
        .distinct()
        .size

    val subjectItems = if (rangeSessions.isEmpty() || totalSeconds <= 0L) {
        emptyList()
    } else {
        val grouped = rangeSessions
            .groupBy { it.subjectId }
            .map { (subjectId, list) -> subjectId to list.sumOf { it.durationSeconds } }
            .sortedByDescending { it.second }
        val percents = computeLargestRemainderPercents(grouped.map { it.second })
        grouped.mapIndexed { idx, (subjectId, sec) ->
            val subj = allSubjectsMap[subjectId]
            val opt = subj?.colorId?.let { subjectColorOptionOf(it) }
            SubjectDurationItem(
                subjectId = subjectId,
                subjectName = subj?.name ?: "已删除科目",
                color = opt?.color ?: LuoBiColors.AccentPine,
                softColor = opt?.softBackground ?: LuoBiColors.AccentPineSoft,
                totalSeconds = sec,
                share = (sec.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f),
                percentInt = percents[idx],
            )
        }
    }

    fun buildSegments(list: List<StudySessionEntity>): List<SubjectDurationItem> {
        val sum = list.sumOf { it.durationSeconds }.coerceAtLeast(1L)
        val grouped = list.groupBy { it.subjectId }
            .map { (subjId, items) -> subjId to items.sumOf { it.durationSeconds } }
            .sortedByDescending { it.second }
        val percents = computeLargestRemainderPercents(grouped.map { it.second })
        return grouped.mapIndexed { idx, (subjId, sec) ->
            val subj = allSubjectsMap[subjId]
            val opt = subj?.colorId?.let { subjectColorOptionOf(it) }
            SubjectDurationItem(
                subjectId = subjId,
                subjectName = subj?.name ?: "科目",
                color = opt?.color ?: LuoBiColors.AccentPine,
                softColor = opt?.softBackground ?: LuoBiColors.AccentPineSoft,
                totalSeconds = sec,
                share = sec.toFloat() / sum.toFloat(),
                percentInt = percents[idx],
            )
        }
    }

    val stageByDay = stageFilteredSessions.groupBy { it.dateEpochDay }
    val rangeByDay = if (selectedRange == AnalyticsRange.ALL) {
        stageByDay
    } else {
        rangeSessions.groupBy { it.dateEpochDay }
    }

    val stackedColumns = when (selectedRange) {
        AnalyticsRange.DAY -> emptyList()

        AnalyticsRange.WEEK -> {
            val weekLabels = listOf("一", "二", "三", "四", "五", "六", "日")
            (0..6).map { offset ->
                val d = rangeStart.plusDays(offset.toLong())
                val dayList = rangeByDay[d.toEpochDay()].orEmpty()
                StackedBarColumn(
                    key = d.toString(),
                    label = weekLabels[offset],
                    detailTitle = "${formatShortChineseDate(d)}（周${weekLabels[offset]}）",
                    segments = buildSegments(dayList),
                )
            }
        }

        AnalyticsRange.MONTH -> {
            val cols = mutableListOf<StackedBarColumn>()
            var cursor = rangeStart
            var weekNo = 1
            while (!cursor.isAfter(rangeEnd)) {
                val bucketEnd = minOf(cursor.plusDays(6), rangeEnd)
                val sE = cursor.toEpochDay()
                val eE = bucketEnd.toEpochDay()
                val list = buildList {
                    for (ep in sE..eE) {
                        rangeByDay[ep]?.let { addAll(it) }
                    }
                }
                cols += StackedBarColumn(
                    key = "$sE-$eE",
                    label = "第${weekNo}段",
                    detailTitle = "${cursor.monthValue}/${cursor.dayOfMonth}–${bucketEnd.monthValue}/${bucketEnd.dayOfMonth}",
                    segments = buildSegments(list),
                )
                cursor = bucketEnd.plusDays(1)
                weekNo++
            }
            cols
        }

        AnalyticsRange.ALL -> {
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            (5 downTo 0).map { weeksBack ->
                val wStart = thisMonday.minusWeeks(weeksBack.toLong())
                val wEnd = wStart.plusDays(6)
                val sE = wStart.toEpochDay()
                val eE = wEnd.toEpochDay()
                val list = buildList {
                    for (ep in sE..eE) {
                        stageByDay[ep]?.let { addAll(it) }
                    }
                }
                StackedBarColumn(
                    key = wStart.toString(),
                    label = "${wStart.monthValue}/${wStart.dayOfMonth}",
                    detailTitle = "${wStart.monthValue}/${wStart.dayOfMonth}–${wEnd.monthValue}/${wEnd.dayOfMonth}",
                    segments = buildSegments(list),
                )
            }
        }
    }

    val byDay = stageByDay.mapValues { (_, list) -> list.sumOf { it.durationSeconds } }
    val points7Days = (6 downTo 0).map { daysAgo ->
        val d = today.minusDays(daysAgo.toLong())
        DailyTrendPoint(d, byDay[d.toEpochDay()] ?: 0L)
    }
    val points30Days = (29 downTo 0).map { daysAgo ->
        val d = today.minusDays(daysAgo.toLong())
        DailyTrendPoint(d, byDay[d.toEpochDay()] ?: 0L)
    }

    return AnalyticsComputedBundle(
        stageFilteredSessions = stageFilteredSessions,
        rangeSessions = rangeSessions,
        totalSeconds = totalSeconds,
        sessionCount = sessionCount,
        activeDaysInRange = activeDaysInRange,
        subjectItems = subjectItems,
        stackedColumns = stackedColumns,
        points7Days = points7Days,
        points30Days = points30Days,
    )
}

@Composable
fun AnalyticsScreen(
    groups: List<SubjectGroupEntity>,
    allSubjects: List<SubjectEntity>,
    allSessions: List<StudySessionEntity>,
    hapticsEnabled: Boolean,
    onStartFocusClick: () -> Unit,
) {
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val today = LocalTodayDate.current

    var selectedRange by remember { mutableStateOf(AnalyticsRange.WEEK) }
    var periodOffset by remember { mutableIntStateOf(0) } // 0 = 当前日/周/月，-1 = 上一周期
    var selectedGroupId by remember { mutableStateOf<Long?>(null) } // null = 全部阶段

    val allSubjectsMap = remember(allSubjects) { allSubjects.associateBy { it.id } }

    // 1. 计算当前日/周/月/全部区间
    val (rangeStart, rangeEnd, periodTitle) = remember(selectedRange, periodOffset, today) {
        when (selectedRange) {
            AnalyticsRange.DAY -> {
                val target = today.plusDays(periodOffset.toLong())
                val title = when (periodOffset) {
                    0 -> "${formatShortChineseDate(target)} · 今天"
                    -1 -> "${formatShortChineseDate(target)} · 昨天"
                    else -> formatShortChineseDate(target)
                }
                Triple(target, target, title)
            }

            AnalyticsRange.WEEK -> {
                val monday = today
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .plusWeeks(periodOffset.toLong())
                val sunday = monday.plusDays(6)
                val prefix = if (periodOffset == 0) "本周 · " else ""
                Triple(
                    monday,
                    sunday,
                    "$prefix${monday.monthValue}/${monday.dayOfMonth} – ${sunday.monthValue}/${sunday.dayOfMonth}",
                )
            }

            AnalyticsRange.MONTH -> {
                val ym = YearMonth.from(today).plusMonths(periodOffset.toLong())
                Triple(
                    ym.atDay(1),
                    ym.atEndOfMonth(),
                    "${ym.year} 年 ${ym.monthValue} 月",
                )
            }

            AnalyticsRange.ALL -> {
                Triple(LocalDate.of(2020, 1, 1), today, "全部历史累计")
            }
        }
    }

    // 2. 首帧零闪现 + 重型分科/堆叠/折线聚合放到 Dispatchers.Default（含 allSubjectsMap 依赖，改科目名/颜色即时同步）
    val initialBundle = remember {
        if (allSessions.size <= 600) {
            buildAnalyticsBundle(
                allSessions = allSessions,
                allSubjectsMap = allSubjectsMap,
                selectedGroupId = selectedGroupId,
                selectedRange = selectedRange,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                today = today,
            )
        } else {
            AnalyticsComputedBundle()
        }
    }
    val computedBundle by produceState(
        initialValue = initialBundle,
        key1 = Pair(allSessions, allSubjectsMap),
        key2 = selectedGroupId,
        key3 = Triple(selectedRange, rangeStart, rangeEnd),
    ) {
        value = withContext(Dispatchers.Default) {
            buildAnalyticsBundle(
                allSessions = allSessions,
                allSubjectsMap = allSubjectsMap,
                selectedGroupId = selectedGroupId,
                selectedRange = selectedRange,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
                today = today,
            )
        }
    }

    val stageFilteredSessions = computedBundle.stageFilteredSessions
    val rangeSessions = computedBundle.rangeSessions
    val totalSeconds = computedBundle.totalSeconds
    val sessionCount = computedBundle.sessionCount
    val activeDaysInRange = computedBundle.activeDaysInRange
    val subjectItems = computedBundle.subjectItems
    val stackedColumns = computedBundle.stackedColumns
    val points7Days = computedBundle.points7Days
    val points30Days = computedBundle.points30Days

    // 概览卡片第 2 档顺滑数字滚动（520ms）
    val animatedTotalMinutes by animateIntAsState(
        targetValue = (totalSeconds / 60L).toInt(),
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 520, reduceMotion = reduceMotion),
        label = "summary_total_min",
    )
    val animatedSessionCount by animateIntAsState(
        targetValue = sessionCount,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 480, reduceMotion = reduceMotion),
        label = "summary_count",
    )
    val animatedActiveDays by animateIntAsState(
        targetValue = activeDaysInRange,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 480, reduceMotion = reduceMotion),
        label = "summary_days",
    )

    val chartKey = "${selectedRange.name}_${periodOffset}_${selectedGroupId ?: "all"}_${rangeSessions.size}_$totalSeconds"
    val stageFilterKey = "${selectedGroupId ?: "all"}_${stageFilteredSessions.size}"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // 顶部标题栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "分析",
                    style = MaterialTheme.typography.headlineMedium,
                    color = LuoBiColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "时长统计 · 每一笔积累皆有迹可循",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = LuoBiColors.SecondaryFill,
            ) {
                Text(
                    text = "时长统计",
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.AccentPine,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 日 / 周 / 月 / 全部 切换栏
        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = LuoBiColors.SecondaryFill,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Row(modifier = Modifier.padding(3.dp)) {
                    AnalyticsRange.entries.forEach { range ->
                        val selected = selectedRange == range
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) LuoBiColors.CardIvory else Color.Transparent)
                                .luobiPressFeedback {
                                    haptic.confirm()
                                    selectedRange = range
                                    periodOffset = 0
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = range.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        // 周期左右翻页器（全部模式居中显示说明）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (selectedRange != AnalyticsRange.ALL) {
                IconButton(
                    onClick = {
                        haptic.confirm()
                        periodOffset -= 1
                    },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = "上一周期",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }

            Text(
                text = periodTitle,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = LuoBiColors.InkPrimary,
            )

            if (selectedRange != AnalyticsRange.ALL) {
                IconButton(
                    onClick = {
                        haptic.confirm()
                        periodOffset += 1
                    },
                    enabled = periodOffset < 0,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "下一周期",
                        tint = if (periodOffset < 0) LuoBiColors.InkSecondary else LuoBiColors.DividerStroke,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }
        }

        // 阶段分组筛选条（含已归档阶段，便于随时回看旧阶段统计）
        if (groups.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "stage_all") {
                    StageFilterChip(
                        label = "全部阶段",
                        selected = selectedGroupId == null,
                        onClick = {
                            haptic.confirm()
                            selectedGroupId = null
                        },
                    )
                }
                items(groups, key = { it.id }) { group ->
                    val label = if (group.isArchived) "${group.name} · 归档" else group.name
                    StageFilterChip(
                        label = label,
                        selected = selectedGroupId == group.id,
                        onClick = {
                            haptic.confirm()
                            selectedGroupId = group.id
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // 空状态检查
        if (allSessions.isEmpty()) {
            Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                AnalyticsEmptyCard(
                    onStartFocusClick = {
                        haptic.confirm()
                        onStartFocusClick()
                    },
                )
            }
        } else {
            // 概览数字卡（第 2 档顺滑数字过渡 + 等宽数字）
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1.35f)) {
                            Text(
                                text = "累计专注时长",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val hrs = animatedTotalMinutes / 60
                            val mins = animatedTotalMinutes % 60
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = hrs.toString(),
                                    style = MaterialTheme.typography.displayLarge.tabular().copy(
                                        fontSize = 30.sp,
                                        lineHeight = 34.sp,
                                    ),
                                    color = LuoBiColors.AccentPine,
                                )
                                Text(
                                    text = "时",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.InkSecondary,
                                    modifier = Modifier.padding(bottom = 4.dp, start = 2.dp, end = 4.dp),
                                )
                                Text(
                                    text = mins.toString().padStart(2, '0'),
                                    style = MaterialTheme.typography.displayLarge.tabular().copy(
                                        fontSize = 30.sp,
                                        lineHeight = 34.sp,
                                    ),
                                    color = LuoBiColors.AccentPine,
                                )
                                Text(
                                    text = "分",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.InkSecondary,
                                    modifier = Modifier.padding(bottom = 4.dp, start = 2.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(0.8f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "专注次数",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$animatedSessionCount 次",
                                style = MaterialTheme.typography.titleLarge.tabular(),
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Column(
                            modifier = Modifier.weight(0.8f),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = "学习天数",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$animatedActiveDays 天",
                                style = MaterialTheme.typography.titleLarge.tabular(),
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (rangeSessions.isEmpty()) {
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "当前周期暂无专注记录",
                                style = MaterialTheme.typography.titleMedium,
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "可切换上方「日 / 周 / 月 / 全部」或阶段筛选查看其它时段数据。",
                                style = MaterialTheme.typography.labelMedium,
                                color = LuoBiColors.InkSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                // 图表 1：分科柱状图 / 堆叠柱状图
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    SubjectOrStackedBarChartCard(
                        subjectItems = subjectItems,
                        stackedColumns = stackedColumns,
                        allowStackedToggle = selectedRange != AnalyticsRange.DAY && stackedColumns.isNotEmpty(),
                        chartKey = chartKey,
                        hapticsEnabled = hapticsEnabled,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 图表 2：交互式占比环图（点击扇区微扩 + 切换环心文字）
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    InteractiveDonutChartCard(
                        subjectItems = subjectItems,
                        totalSeconds = totalSeconds,
                        chartKey = chartKey,
                        hapticsEnabled = hapticsEnabled,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 图表 3：近 7 天 / 近 30 天趋势折线图（绘出动画 + 手指滑动气泡与轻震）
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                InteractiveTrendLineChartCard(
                    points7Days = points7Days,
                    points30Days = points30Days,
                    filterKey = stageFilterKey,
                    hapticsEnabled = hapticsEnabled,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 图表 4：打卡热力图（波纹淡入 + 点击查看当天明细）
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                StudyHeatmapCard(
                    sessions = stageFilteredSessions,
                    allSubjectsMap = allSubjectsMap,
                    today = today,
                    filterKey = stageFilterKey,
                    hapticsEnabled = hapticsEnabled,
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun StageFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
        border = BorderStroke(
            1.dp,
            if (selected) LuoBiColors.AccentPine.copy(alpha = 0.5f) else LuoBiColors.DividerStroke,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun AnalyticsEmptyCard(
    onStartFocusClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LuoBiEmptyIllustration(
                kind = EmptyIllustrationKind.ANALYTICS_CHART,
                modifier = Modifier.size(96.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "还没有专注时长记录",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "完成一轮专注计时或补录离线学习后，分科柱状图、占比环图、趋势折线与打卡热力图都会在这里悄然生长。",
                style = MaterialTheme.typography.bodyMedium,
                color = LuoBiColors.InkSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .luobiPressFeedback(onClick = onStartFocusClick),
                shape = RoundedCornerShape(14.dp),
                color = LuoBiColors.AccentPine,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "去开启第一轮专注",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }
        }
    }
}
