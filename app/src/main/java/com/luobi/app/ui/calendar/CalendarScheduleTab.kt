package com.luobi.app.ui.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.InkStrikethroughText
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.chineseWeekdayName
import com.luobi.app.ui.components.formatDurationCompact
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.formatTimeHm
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.luobiOutlinedTextFieldColors
import com.luobi.app.ui.theme.tabular
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

enum class CalendarGridMode(val label: String) {
    MONTH("月"),
    WEEK("周"),
}

private enum class DayTodoFilter(val label: String) {
    ALL("全部"),
    UNDONE("未完成"),
}

private data class DayCellSignals(
    val focusMinutes: Long = 0L,
    val hasUndoneTodo: Boolean = false,
    val hasPhoto: Boolean = false,
    val hasReviewStamp: Boolean = false,
)

@Composable
fun CalendarScheduleTab(
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    allSubjectsMap: Map<Long, SubjectEntity>,
    allSessions: List<StudySessionEntity>,
    allTodos: List<TodoEntity>,
    allPhotos: List<PhotoAttachmentEntity>,
    allDailyReviews: List<DailyReviewEntity>,
    allNotes: List<DailyNoteEntity>,
    hapticsEnabled: Boolean,
    onOpenTodoEditor: (TodoEntity?, LocalDate) -> Unit,
    onToggleTodoDone: (TodoEntity) -> Unit,
    onDeferTodo: (TodoEntity, LocalDate) -> Unit,
    onDeleteTodo: (TodoEntity) -> Unit,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
    onOpenDailyReview: (LocalDate) -> Unit,
    onStartFocusForDate: (LocalDate) -> Unit,
    onAddSparkNote: (String, LocalDate) -> Unit,
    onConvertNoteToTodo: (DailyNoteEntity) -> Unit,
    onConvertNoteToStuckPoint: (DailyNoteEntity) -> Unit,
    onDeleteSparkNote: (DailyNoteEntity) -> Unit,
) {
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val today = LocalTodayDate.current
    val swipeThresholdPx = with(LocalDensity.current) { 28.dp.toPx() }

    var gridMode by remember { mutableStateOf(CalendarGridMode.MONTH) }
    var visibleMonth by remember { mutableStateOf(YearMonth.from(selectedDate)) }
    // 从卡点池跨月跳转源日期时同步翻到对应月份
    LaunchedEffect(selectedDate) {
        val targetMonth = YearMonth.from(selectedDate)
        if (visibleMonth != targetMonth) {
            visibleMonth = targetMonth
        }
    }
    var todoFilter by remember { mutableStateOf(DayTodoFilter.ALL) }
    var focusBreakdownExpanded by remember { mutableStateOf(false) }
    var showAddSparkDialog by remember { mutableStateOf(false) }

    val photosByTodoId = remember(allPhotos) {
        allPhotos.filter { it.todoId != null }.groupBy { it.todoId!! }
    }

    fun buildDaySignalsMap(
        sessions: List<StudySessionEntity>,
        todos: List<TodoEntity>,
        photoMap: Map<Long, List<PhotoAttachmentEntity>>,
        reviews: List<DailyReviewEntity>,
    ): Map<Long, DayCellSignals> {
        val map = HashMap<Long, DayCellSignals>()
        sessions.groupBy { it.dateEpochDay }.forEach { (epoch, list) ->
            val mins = list.sumOf { it.durationSeconds } / 60L
            if (mins > 0L) {
                map[epoch] = (map[epoch] ?: DayCellSignals()).copy(focusMinutes = mins)
            }
        }
        todos.groupBy { it.dateEpochDay }.forEach { (epoch, list) ->
            val undone = list.any { !it.isDone }
            val hasPhoto = list.any { photoMap[it.id].orEmpty().isNotEmpty() }
            if (undone || hasPhoto) {
                val cur = map[epoch] ?: DayCellSignals()
                map[epoch] = cur.copy(
                    hasUndoneTodo = cur.hasUndoneTodo || undone,
                    hasPhoto = cur.hasPhoto || hasPhoto,
                )
            }
        }
        reviews.forEach { rev ->
            if (!rev.stamp.isNullOrBlank()) {
                val cur = map[rev.dateEpochDay] ?: DayCellSignals()
                map[rev.dateEpochDay] = cur.copy(hasReviewStamp = true)
            }
        }
        return map
    }

    val initialSignals = remember {
        if (allSessions.size + allTodos.size <= 800) {
            buildDaySignalsMap(allSessions, allTodos, photosByTodoId, allDailyReviews)
        } else {
            emptyMap()
        }
    }

    // 首帧微标零闪现 + 后续变更放到 Dispatchers.Default 避免阻塞主线程
    val signalsByDay by produceState<Map<Long, DayCellSignals>>(
        initialValue = initialSignals,
        key1 = allSessions,
        key2 = allTodos,
        key3 = Pair(photosByTodoId, allDailyReviews),
    ) {
        value = withContext(Dispatchers.Default) {
            buildDaySignalsMap(allSessions, allTodos, photosByTodoId, allDailyReviews)
        }
    }

    val selectedEpoch = selectedDate.toEpochDay()
    val daySessions = remember(allSessions, selectedEpoch) {
        allSessions.filter { it.dateEpochDay == selectedEpoch }
    }
    val dayFocusSeconds = remember(daySessions) { daySessions.sumOf { it.durationSeconds } }
    val daySubjectBreakdown = remember(daySessions, allSubjectsMap) {
        daySessions.groupBy { it.subjectId }
            .map { (subjId, list) -> subjId to list.sumOf { it.durationSeconds } }
            .sortedByDescending { it.second }
    }
    val dayReview = remember(allDailyReviews, selectedEpoch) {
        allDailyReviews.firstOrNull { it.dateEpochDay == selectedEpoch }
    }
    val dayTodosAll = remember(allTodos, selectedEpoch) {
        allTodos
            .filter { it.dateEpochDay == selectedEpoch }
            .sortedWith(
                compareBy<TodoEntity> { it.isDone }
                    .thenByDescending { it.isFirstThing }
                    .thenBy { it.sortOrder }
                    .thenBy { it.id },
            )
    }
    val dayTodosFiltered = remember(dayTodosAll, todoFilter) {
        when (todoFilter) {
            DayTodoFilter.ALL -> dayTodosAll
            DayTodoFilter.UNDONE -> dayTodosAll.filter { !it.isDone }
        }
    }
    val dayNotes = remember(allNotes, selectedEpoch) {
        allNotes.filter { it.dateEpochDay == selectedEpoch }
    }

    val isEntireAppEmpty = allSessions.isEmpty() && allTodos.isEmpty() && allDailyReviews.isEmpty() && allNotes.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        // 1. 日历主体卡（支持月视图 / 周视图丝滑收展 + 上推收起/下拉展开手势 + 快捷今天 + 4 维克制微标）
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(LuoBiMotion.pageSpec(reduceMotion = reduceMotion))
                .pointerInput(gridMode, swipeThresholdPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalDy = 0f
                        var totalDx = 0f
                        var triggered = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            totalDy += delta.y
                            totalDx += delta.x
                            val isVertical = kotlin.math.abs(totalDy) > kotlin.math.abs(totalDx) * 1.15f
                            if (!triggered && isVertical) {
                                if (gridMode == CalendarGridMode.MONTH && totalDy < -swipeThresholdPx) {
                                    triggered = true
                                    change.consume()
                                    haptic.confirm()
                                    gridMode = CalendarGridMode.WEEK
                                    visibleMonth = YearMonth.from(selectedDate)
                                } else if (gridMode == CalendarGridMode.WEEK && totalDy > swipeThresholdPx) {
                                    triggered = true
                                    change.consume()
                                    haptic.confirm()
                                    gridMode = CalendarGridMode.MONTH
                                    visibleMonth = YearMonth.from(selectedDate)
                                }
                            } else if (triggered) {
                                change.consume()
                            }
                        }
                    }
                },
            shape = RoundedCornerShape(20.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                // 顶部控制栏：年月标题 + 左右翻页 + 快捷今天 + 月/周切换
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                haptic.confirm()
                                if (gridMode == CalendarGridMode.MONTH) {
                                    val nextMonth = visibleMonth.minusMonths(1)
                                    visibleMonth = nextMonth
                                    val clampedDay = selectedDate.dayOfMonth.coerceAtMost(nextMonth.lengthOfMonth())
                                    onSelectDate(nextMonth.atDay(clampedDay))
                                } else {
                                    val prev = selectedDate.minusWeeks(1)
                                    onSelectDate(prev)
                                    visibleMonth = YearMonth.from(prev)
                                }
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronLeft,
                                contentDescription = "上一月或上周",
                                tint = LuoBiColors.InkSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        val headerText = if (gridMode == CalendarGridMode.MONTH) {
                            "${visibleMonth.year}年${visibleMonth.monthValue}月"
                        } else {
                            val monday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                            val sunday = monday.plusDays(6)
                            "${monday.monthValue}/${monday.dayOfMonth} – ${sunday.monthValue}/${sunday.dayOfMonth}"
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = LuoBiColors.InkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(
                            onClick = {
                                haptic.confirm()
                                if (gridMode == CalendarGridMode.MONTH) {
                                    val nextMonth = visibleMonth.plusMonths(1)
                                    visibleMonth = nextMonth
                                    val clampedDay = selectedDate.dayOfMonth.coerceAtMost(nextMonth.lengthOfMonth())
                                    onSelectDate(nextMonth.atDay(clampedDay))
                                } else {
                                    val next = selectedDate.plusWeeks(1)
                                    onSelectDate(next)
                                    visibleMonth = YearMonth.from(next)
                                }
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = "下一月或下周",
                                tint = LuoBiColors.InkSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val isAtToday = selectedDate == today && visibleMonth == YearMonth.from(today)
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                haptic.confirm()
                                onSelectDate(today)
                                visibleMonth = YearMonth.from(today)
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isAtToday) LuoBiColors.SecondaryFill else LuoBiColors.AccentPineSoft,
                            border = BorderStroke(
                                1.dp,
                                if (isAtToday) LuoBiColors.DividerStroke else LuoBiColors.AccentPine.copy(alpha = 0.35f),
                            ),
                        ) {
                            Text(
                                text = "今天",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAtToday) LuoBiColors.InkSecondary else LuoBiColors.AccentPine,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }

                        // 月 / 周 轻胶囊
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LuoBiColors.SecondaryFill,
                            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                        ) {
                            Row(modifier = Modifier.padding(2.dp)) {
                                CalendarGridMode.entries.forEach { mode ->
                                    val active = gridMode == mode
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (active) LuoBiColors.CardIvory else Color.Transparent)
                                            .luobiPressFeedback {
                                                haptic.confirm()
                                                gridMode = mode
                                                visibleMonth = YearMonth.from(selectedDate)
                                            }
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 星期头（周一作为一周起点）
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 月视图 / 周视图日期网格
                val weeks: List<List<LocalDate>> = remember(gridMode, visibleMonth, selectedDate) {
                    if (gridMode == CalendarGridMode.WEEK) {
                        val monday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        listOf((0L..6L).map { monday.plusDays(it) })
                    } else {
                        val firstDay = visibleMonth.atDay(1)
                        val startMonday = firstDay.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        val lastDay = visibleMonth.atEndOfMonth()
                        val endSunday = lastDay.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                        val rows = mutableListOf<List<LocalDate>>()
                        var cursor = startMonday
                        while (!cursor.isAfter(endSunday)) {
                            rows += (0L..6L).map { cursor.plusDays(it) }
                            cursor = cursor.plusWeeks(1)
                        }
                        rows
                    }
                }

                weeks.forEach { weekDates ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp),
                    ) {
                        weekDates.forEach { date ->
                            val isSelected = date == selectedDate
                            val isToday = date == today
                            val inCurrentMonth = gridMode == CalendarGridMode.WEEK ||
                                YearMonth.from(date) == visibleMonth
                            val signals = signalsByDay[date.toEpochDay()] ?: DayCellSignals()

                            CalendarDayCell(
                                date = date,
                                isSelected = isSelected,
                                isToday = isToday,
                                inCurrentMonth = inCurrentMonth,
                                signals = signals,
                                isWeekMode = gridMode == CalendarGridMode.WEEK,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.confirm()
                                    onSelectDate(date)
                                    visibleMonth = YearMonth.from(date)
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(6.dp))

                // 极简一行图例
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendDotItem(color = LuoBiColors.AccentPine, label = "专注墨点")
                    LegendDotItem(color = Color(0xFFA87336), label = "未完待办")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPineMuted,
                            modifier = Modifier.size(10.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "照片附件",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LuoBiColors.InkMuted,
                        )
                    }
                    LegendDotItem(color = LuoBiColors.StampVermilion, label = "复盘落印")
                }

                // 轻巧收展手柄条（支持轻点或上推/下拉切换月/周视图）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                haptic.confirm()
                                gridMode = if (gridMode == CalendarGridMode.MONTH) {
                                    CalendarGridMode.WEEK
                                } else {
                                    CalendarGridMode.MONTH
                                }
                                visibleMonth = YearMonth.from(selectedDate)
                            },
                        )
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(LuoBiColors.DividerStroke),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 选中日期小标题栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val suffix = when (selectedDate) {
                today -> " · 今天"
                today.minusDays(1) -> " · 昨天"
                today.plusDays(1) -> " · 明天"
                else -> ""
            }
            Text(
                text = "${formatShortChineseDate(selectedDate)} · ${chineseWeekdayName(selectedDate.dayOfWeek)}$suffix",
                style = MaterialTheme.typography.titleMedium,
                color = LuoBiColors.InkPrimary,
            )
            Surface(
                modifier = Modifier.luobiPressFeedback { onOpenTodoEditor(null, selectedDate) },
                shape = RoundedCornerShape(999.dp),
                color = LuoBiColors.AccentPineSoft,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = LuoBiColors.AccentPine,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "记待办",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.AccentPine,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isEntireAppEmpty) {
            CalendarEmptyStateCard(
                onAddTodo = { onOpenTodoEditor(null, selectedDate) },
                onStartFocus = { onStartFocusForDate(selectedDate) },
            )
            Spacer(modifier = Modifier.height(28.dp))
            return@Column
        }

        // 3. 当日专注总时长小计（可展开分科明细 / 跳去计时或补录）
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .luobiPressFeedback { focusBreakdownExpanded = !focusBreakdownExpanded },
            shape = RoundedCornerShape(16.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "当日专注小计",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = if (dayFocusSeconds > 0L) formatDurationCompact(dayFocusSeconds) else "暂无记录",
                                style = MaterialTheme.typography.titleMedium.tabular(),
                                color = if (dayFocusSeconds > 0L) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (daySessions.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "共 ${daySessions.size} 笔 · ${daySubjectBreakdown.size} 科",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = LuoBiColors.InkSecondary,
                                    modifier = Modifier.padding(bottom = 1.dp),
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.luobiPressFeedback { onStartFocusForDate(selectedDate) },
                            shape = RoundedCornerShape(999.dp),
                            color = LuoBiColors.SecondaryFill,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    tint = LuoBiColors.AccentPine,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = if (selectedDate == today) "计时/补录" else "去补录",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.AccentPine,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        if (daySubjectBreakdown.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = if (focusBreakdownExpanded) {
                                    Icons.Outlined.ExpandLess
                                } else {
                                    Icons.Outlined.ExpandMore
                                },
                                contentDescription = null,
                                tint = LuoBiColors.InkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = focusBreakdownExpanded && daySubjectBreakdown.isNotEmpty(),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                        Spacer(modifier = Modifier.height(8.dp))
                        daySubjectBreakdown.forEach { (subjId, sec) ->
                            val subj = allSubjectsMap[subjId]
                            val color = subj?.colorId?.let { subjectColorOptionOf(it).color }
                                ?: LuoBiColors.AccentPine
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(color),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = subj?.name ?: "已删除科目",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                }
                                Text(
                                    text = formatDurationCompact(sec),
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 4. 当日复盘摘要卡片
        val isReviewStamped = dayReview != null && !dayReview.stamp.isNullOrBlank()
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .luobiPressFeedback { onOpenDailyReview(selectedDate) },
            shape = RoundedCornerShape(16.dp),
            color = if (isReviewStamped) LuoBiColors.CardIvory else LuoBiColors.StampVermilionSoft.copy(alpha = 0.72f),
            border = BorderStroke(
                1.dp,
                if (isReviewStamped) LuoBiColors.DividerStroke else LuoBiColors.StampVermilion.copy(alpha = 0.28f),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 15.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isReviewStamped) LuoBiColors.StampVermilionSoft else LuoBiColors.StampVermilion,
                        )
                        .then(
                            if (isReviewStamped) {
                                Modifier.border(
                                    1.2.dp,
                                    LuoBiColors.StampVermilion.copy(alpha = 0.6f),
                                    RoundedCornerShape(8.dp),
                                )
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isReviewStamped) "印" else "记",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isReviewStamped) LuoBiColors.StampVermilion else LuoBiColors.CardIvory,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isReviewStamped) {
                            "当日复盘已落印 · ${dayReview?.stamp}"
                        } else {
                            "写一笔${if (selectedDate == today) "今日" else "当日"}复盘"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.InkPrimary,
                    )
                    val summaryLine = when {
                        !isReviewStamped -> "记录节奏状态、今日收获与次日坐下第一件事"
                        dayReview?.fieldOne?.isNotBlank() == true -> dayReview.fieldOne
                        dayReview?.nextFirstThing?.isNotBlank() == true -> "次日第一件事：${dayReview.nextFirstThing}"
                        else -> "已落印，点击可回看或补充复盘内容"
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = LuoBiColors.InkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 5. 当日待办列表（筛选全部/未完成 + 备注/照片角标 + 一键顺延至今天/明天）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val doneCount = dayTodosAll.count { it.isDone }
            Text(
                text = if (dayTodosAll.isEmpty()) "当日待办" else "当日待办 · $doneCount/${dayTodosAll.size}",
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = LuoBiColors.InkPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DayTodoFilter.entries.forEach { f ->
                    val active = todoFilter == f
                    Surface(
                        modifier = Modifier.luobiPressFeedback { todoFilter = f },
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
                    ) {
                        Text(
                            text = f.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = LuoBiColors.CardIvory,
            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        ) {
            if (dayTodosFiltered.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .luobiPressFeedback { onOpenTodoEditor(null, selectedDate) }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (dayTodosAll.isEmpty()) {
                            "这一天暂无待办，点此添一条计划"
                        } else {
                            "当日待办已全部完成"
                        },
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
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    dayTodosFiltered.forEachIndexed { idx, todo ->
                        val photos = photosByTodoId[todo.id].orEmpty()
                        CalendarTodoItemRow(
                            todo = todo,
                            subject = todo.subjectId?.let { allSubjectsMap[it] },
                            photos = photos,
                            today = today,
                            onToggleDone = {
                                haptic.confirm()
                                onToggleTodoDone(todo)
                            },
                            onOpenDetail = { onOpenTodoEditor(todo, selectedDate) },
                            onDeferToToday = {
                                haptic.confirm()
                                onDeferTodo(todo, today)
                            },
                            onDeferToTomorrow = {
                                haptic.confirm()
                                onDeferTodo(todo, today.plusDays(1))
                            },
                            onDelete = { onDeleteTodo(todo) },
                            onClickPhoto = { photoIdx ->
                                onOpenPhotoViewer(photos.map { it.relativePath }, photoIdx, null)
                            },
                        )
                        if (idx < dayTodosFiltered.lastIndex) {
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 6. 当日闪念速记汇总（支持一键「转为待办」或「加入卡点池」）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (dayNotes.isEmpty()) "当日闪念速记" else "当日闪念速记 · ${dayNotes.size}",
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = LuoBiColors.InkPrimary,
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .luobiPressFeedback { showAddSparkDialog = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = LuoBiColors.AccentPine,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = "记一笔",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.AccentPine,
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
            if (dayNotes.isEmpty()) {
                Text(
                    text = "当日暂无闪念速记，计时途中或点右上角可随手记下灵感与错题线索",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LuoBiColors.InkMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                )
            } else {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    dayNotes.forEachIndexed { idx, note ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = note.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LuoBiColors.InkPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onDeleteSparkNote(note) },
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
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = formatTimeHm(note.createdAtMillis),
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = LuoBiColors.InkMuted,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        modifier = Modifier.luobiPressFeedback {
                                            haptic.confirm()
                                            onConvertNoteToTodo(note)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = LuoBiColors.AccentPineSoft,
                                    ) {
                                        Text(
                                            text = "转为待办",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LuoBiColors.AccentPine,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier.luobiPressFeedback {
                                            haptic.confirm()
                                            onConvertNoteToStuckPoint(note)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = LuoBiColors.StampVermilionSoft,
                                    ) {
                                        Text(
                                            text = "加入卡点池",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LuoBiColors.StampVermilion,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < dayNotes.lastIndex) {
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(30.dp))
    }

    if (showAddSparkDialog) {
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSparkDialog = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("记一笔闪念", color = LuoBiColors.InkPrimary) },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    placeholder = { Text("随手记下错题线索、词汇或想法…") },
                    maxLines = 4,
                    colors = luobiOutlinedTextFieldColors(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = noteText.isNotBlank(),
                    onClick = {
                        onAddSparkNote(noteText.trim(), selectedDate)
                        showAddSparkDialog = false
                    },
                ) {
                    Text("保存", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSparkDialog = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    inCurrentMonth: Boolean,
    signals: DayCellSignals,
    isWeekMode: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bgColor = when {
        isSelected -> LuoBiColors.AccentPineSoft
        isToday -> LuoBiColors.SecondaryFill.copy(alpha = 0.72f)
        else -> Color.Transparent
    }
    val borderColor = when {
        isSelected -> LuoBiColors.AccentPine.copy(alpha = 0.72f)
        isToday -> LuoBiColors.AccentPine.copy(alpha = 0.25f)
        else -> Color.Transparent
    }

    val focusDotColor = when {
        signals.focusMinutes >= 150L -> LuoBiColors.AccentPine
        signals.focusMinutes >= 90L -> Color(0xFF5D8A73)
        signals.focusMinutes >= 45L -> Color(0xFF96B5A3)
        signals.focusMinutes > 0L -> Color(0xFFC5D8CD)
        else -> null
    }

    Box(
        modifier = modifier
            .height(if (isWeekMode) 46.dp else 37.dp)
            .padding(horizontal = 3.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(width = if (isSelected) 1.3.dp else 0.8.dp, color = borderColor, shape = RoundedCornerShape(10.dp))
            // 日历月视图有 42 个日期格，使用零额外协程/图层的轻量 clickable，大幅降低首次切进日历页的主线程开销
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        // 右上角照片微角标
        if (signals.hasPhoto && inCurrentMonth) {
            Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = "有照片",
                tint = LuoBiColors.AccentPineMuted.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 3.dp)
                    .size(8.5.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium.tabular().copy(lineHeight = 18.sp),
                color = when {
                    !inCurrentMonth -> LuoBiColors.InkMuted.copy(alpha = 0.45f)
                    isSelected -> LuoBiColors.AccentPine
                    isToday -> LuoBiColors.AccentPine
                    else -> LuoBiColors.InkPrimary
                },
                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
            )

            // 底部 3 枚克制微点：专注墨点 + 未完待办 + 复盘朱砂点
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(6.dp),
            ) {
                if (inCurrentMonth) {
                    if (focusDotColor != null) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(focusDotColor),
                        )
                    }
                    if (signals.hasUndoneTodo) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFA87336)),
                        )
                    }
                    if (signals.hasReviewStamp) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(LuoBiColors.StampVermilion),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDotItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(5.5.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LuoBiColors.InkMuted,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarTodoItemRow(
    todo: TodoEntity,
    subject: SubjectEntity?,
    photos: List<PhotoAttachmentEntity>,
    today: LocalDate,
    showDateBadge: Boolean = false,
    onToggleDone: () -> Unit,
    onOpenDetail: () -> Unit,
    onDeferToToday: () -> Unit,
    onDeferToTomorrow: () -> Unit,
    onDelete: () -> Unit,
    onClickPhoto: (Int) -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = rememberReduceMotion()
    var menuExpanded by remember { mutableStateOf(false) }

    val strikeProgress by animateFloatAsState(
        targetValue = if (todo.isDone) 1f else 0f,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 360, reduceMotion = reduceMotion),
        label = "cal_todo_strike",
    )
    val textColor by animateColorAsState(
        targetValue = if (todo.isDone) LuoBiColors.InkPrimary.copy(alpha = 0.48f) else LuoBiColors.InkPrimary,
        animationSpec = LuoBiMotion.visualSpec(durationMillis = 260, reduceMotion = reduceMotion),
        label = "cal_todo_color",
    )
    val subjectColor = subject?.colorId?.let { subjectColorOptionOf(it).color }
    val todoDate = remember(todo.dateEpochDay) { LocalDate.ofEpochDay(todo.dateEpochDay) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onOpenDetail,
                onLongClick = { menuExpanded = true },
            )
            .padding(vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            // 左侧勾选框（独立点击区，不误触编辑抽屉）
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (todo.isDone) LuoBiColors.AccentPine else Color.Transparent)
                    .border(
                        width = 1.4.dp,
                        color = if (todo.isDone) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        shape = RoundedCornerShape(6.dp),
                    )
                    .luobiPressFeedback(onClick = onToggleDone),
                contentAlignment = Alignment.Center,
            ) {
                if (todo.isDone) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = LuoBiColors.CardIvory,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(11.dp))

            Column(modifier = Modifier.weight(1f)) {
                InkStrikethroughText(
                    text = todo.title,
                    strikeProgress = strikeProgress,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                    strokeColor = LuoBiColors.InkPrimary.copy(alpha = 0.72f),
                    strokeWidth = 1.65.dp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )

                if (todo.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = LuoBiColors.InkMuted,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = todo.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(5.dp))

                // 标签元数据行
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showDateBadge) {
                        val dateLabel = when (todoDate) {
                            today -> "今天"
                            today.minusDays(1) -> "昨天"
                            today.plusDays(1) -> "明天"
                            else -> formatShortChineseDate(todoDate)
                        }
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (!todo.isDone && todoDate.isBefore(today)) {
                                LuoBiColors.StampVermilion
                            } else {
                                LuoBiColors.InkSecondary
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(LuoBiColors.SecondaryFill)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (subject != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (subjectColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(subjectColor),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (todo.isFirstThing) {
                        Text(
                            text = "坐下第一件事",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LuoBiColors.AccentPine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(LuoBiColors.AccentPineSoft)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (todo.isStuckPoint) {
                        Text(
                            text = "卡点",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LuoBiColors.StampVermilion,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(LuoBiColors.StampVermilionSoft)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (photos.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(LuoBiColors.SecondaryFill)
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Image,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPineMuted,
                                modifier = Modifier.size(11.dp),
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "${photos.size}图",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = LuoBiColors.InkSecondary,
                            )
                        }
                    }
                }
            }

            // 右侧顺延/更多菜单
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "更多操作",
                        tint = LuoBiColors.InkMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = LuoBiColors.CardIvory,
                ) {
                    DropdownMenuItem(
                        text = { Text("查看备注与照片", color = LuoBiColors.InkPrimary) },
                        onClick = {
                            menuExpanded = false
                            onOpenDetail()
                        },
                    )
                    if (todoDate != today) {
                        DropdownMenuItem(
                            text = { Text("移至今天", color = LuoBiColors.AccentPine) },
                            onClick = {
                                menuExpanded = false
                                onDeferToToday()
                            },
                        )
                    }
                    if (todoDate != today.plusDays(1)) {
                        DropdownMenuItem(
                            text = { Text("移至明天", color = LuoBiColors.AccentPine) },
                            onClick = {
                                menuExpanded = false
                                onDeferToTomorrow()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("删除待办", color = LuoBiColors.StampVermilion) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }

        // 轻量缩略图行（点缩略图直接全屏看图）
        if (photos.isNotEmpty()) {
            Spacer(modifier = Modifier.height(7.dp))
            LazyRow(
                modifier = Modifier.padding(start = 33.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                itemsIndexed(photos, key = { _, p -> p.id }) { idx, photo ->
                    val file = remember(photo.relativePath) {
                        LocalPhotoManager.resolveFile(context, photo.relativePath)
                    }
                    AsyncImage(
                        model = file,
                        contentDescription = "待办照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .border(1.dp, LuoBiColors.DividerStroke, RoundedCornerShape(9.dp))
                            .luobiPressFeedback { onClickPhoto(idx) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEmptyStateCard(
    onAddTodo: () -> Unit,
    onStartFocus: () -> Unit,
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
                .padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LuoBiEmptyIllustration(
                kind = EmptyIllustrationKind.CALENDAR_DESK,
                modifier = Modifier.size(76.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "书房日历还是一页素纸",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "记下今日待办、附上备注或错题图，\n或开启一轮专注，学习轨迹都会留在这里。",
                style = MaterialTheme.typography.bodyMedium,
                color = LuoBiColors.InkSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .luobiPressFeedback(onClick = onAddTodo),
                    shape = RoundedCornerShape(13.dp),
                    color = LuoBiColors.AccentPine,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "新建一条待办",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .luobiPressFeedback(onClick = onStartFocus),
                    shape = RoundedCornerShape(13.dp),
                    color = LuoBiColors.SecondaryFill,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "去专注计时",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                    }
                }
            }
        }
    }
}
