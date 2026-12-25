package com.luobi.app.ui.analytics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.ui.components.formatChineseDate
import com.luobi.app.ui.components.formatDurationCompact
import com.luobi.app.ui.components.formatDurationHuman
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.formatTimeHm
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

data class SubjectDurationItem(
    val subjectId: Long,
    val subjectName: String,
    val color: Color,
    val softColor: Color,
    val totalSeconds: Long,
    val share: Float,
    val percentInt: Int,
)

data class StackedBarColumn(
    val key: String,
    val label: String,
    val detailTitle: String,
    val segments: List<SubjectDurationItem>,
) {
    val totalSeconds: Long get() = segments.sumOf { it.totalSeconds }
}

data class DailyTrendPoint(
    val date: LocalDate,
    val totalSeconds: Long,
)

enum class BarChartMode {
    BY_SUBJECT,
    STACKED_DAILY,
}

/**
 * 将纵轴最大值平滑向上取整到清爽的小时刻度（以 0 为底）：
 * - ≤ 1小时：1小时（0 / 0.5h / 1h）
 * - ≤ 4小时：向上取整至 1小时或 0.5小时整档（如 3小时 -> 0 / 1.5h / 3h）
 * - > 4小时：向上取整至 2小时偶档（保证中线整数）
 */
private fun computeNiceAxisMaxSeconds(rawMaxSeconds: Long): Long {
    val safeSec = rawMaxSeconds.coerceAtLeast(30 * 60L)
    val hours = safeSec / 3600.0
    val niceHours = when {
        hours <= 1.0 -> 1.0
        hours <= 2.0 -> 2.0
        hours <= 3.0 -> 3.0
        hours <= 4.0 -> 4.0
        else -> ceil(hours / 2.0) * 2.0
    }
    return (niceHours * 3600.0).toLong()
}

private fun formatAxisHourTick(seconds: Long): String {
    if (seconds <= 0L) return "0"
    val halfHours = (seconds / 1800.0).roundToInt()
    return if (halfHours % 2 == 0) {
        "${halfHours / 2}h"
    } else {
        "${halfHours / 2}.5h"
    }
}

private fun formatBarTopLabel(seconds: Long): String {
    if (seconds <= 0L) return ""
    val mins = (seconds / 60L).toInt()
    if (mins < 60) return "${mins}分"
    val h = mins / 60
    val m = mins % 60
    return if (m == 0) "${h}h" else "${h}h${m}m"
}

/**
 * 图表 1：分科柱状图 / 按日堆叠柱状图
 * - 纵轴固定从 0 起算，左侧带极淡小时刻度（0 / 半程 / 顶值），柱顶配简洁总时长标注
 * - 严格遵循第 2 档顺滑缓动（560ms CubicBezierEasing(0.22, 1, 0.36, 1)，无回弹）
 */
@Composable
fun SubjectOrStackedBarChartCard(
    subjectItems: List<SubjectDurationItem>,
    stackedColumns: List<StackedBarColumn>,
    allowStackedToggle: Boolean,
    chartKey: String,
    hapticsEnabled: Boolean,
) {
    val reduceMotion = rememberReduceMotion()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val textMeasurer = rememberTextMeasurer()
    var barMode by remember(allowStackedToggle) {
        mutableStateOf(if (allowStackedToggle) BarChartMode.STACKED_DAILY else BarChartMode.BY_SUBJECT)
    }
    var selectedColumnIdx by remember(chartKey, barMode) { mutableStateOf<Int?>(null) }

    val animProgress = remember { Animatable(0f) }
    LaunchedEffect(chartKey, barMode, reduceMotion) {
        if (reduceMotion) {
            animProgress.snapTo(1f)
        } else {
            animProgress.snapTo(0f)
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = LuoBiMotion.visualSpec(durationMillis = 560),
            )
        }
    }

    val topLabelStyle = MaterialTheme.typography.labelSmall.tabular().copy(
        fontSize = 9.5.sp,
        color = LuoBiColors.InkSecondary,
    )
    val axisTickStyle = MaterialTheme.typography.labelSmall.tabular().copy(
        fontSize = 9.5.sp,
        color = LuoBiColors.InkMuted,
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                ) {
                    Text(
                        text = if (barMode == BarChartMode.STACKED_DAILY) "每日分科堆叠" else "分科时长对比",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = "点击柱体查看详细分钟数",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkMuted,
                    )
                }

                if (allowStackedToggle) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LuoBiColors.SecondaryFill,
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            listOf(
                                BarChartMode.STACKED_DAILY to "堆叠",
                                BarChartMode.BY_SUBJECT to "分科",
                            ).forEach { (mode, label) ->
                                val selected = barMode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) LuoBiColors.CardIvory else Color.Transparent)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            barMode = mode
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (barMode == BarChartMode.STACKED_DAILY && stackedColumns.isNotEmpty()) {
                val rawMaxSec = stackedColumns.maxOfOrNull { it.totalSeconds } ?: 0L
                val axisMaxSec = computeNiceAxisMaxSeconds(rawMaxSec)
                val count = stackedColumns.size
                val yAxisWidthDp = 28.dp

                Row(modifier = Modifier.fillMaxWidth()) {
                    // 极淡纵轴小时刻度（从 0 起算）
                    Column(
                        modifier = Modifier
                            .width(yAxisWidthDp)
                            .height(176.dp)
                            .padding(top = 14.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text(formatAxisHourTick(axisMaxSec), style = axisTickStyle)
                        Text(formatAxisHourTick(axisMaxSec / 2L), style = axisTickStyle)
                        Text("0", style = axisTickStyle)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) }
                    val premeasuredTopLabels = remember(stackedColumns, topLabelStyle, textMeasurer) {
                        stackedColumns.map { col ->
                            if (col.totalSeconds > 0L) {
                                textMeasurer.measure(
                                    text = formatBarTopLabel(col.totalSeconds),
                                    style = topLabelStyle.copy(color = Color.Unspecified),
                                )
                            } else {
                                null
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(176.dp)
                            .pointerInput(stackedColumns) {
                                detectTapGestures { offset ->
                                    val slotW = size.width.toFloat() / count.coerceAtLeast(1)
                                    val idx = (offset.x / slotW).toInt().coerceIn(0, count - 1)
                                    haptic.confirm()
                                    selectedColumnIdx = if (selectedColumnIdx == idx) null else idx
                                }
                            },
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val topPad = 20.dp.toPx()
                            val bottomPad = 6.dp.toPx()
                            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(10f)
                            val baselineY = size.height - bottomPad

                            // 极细暖纸参考线（50% 与 100%）
                            val yHalf = baselineY - chartH * 0.5f
                            val yFull = baselineY - chartH
                            drawLine(
                                color = LuoBiColors.DividerStroke.copy(alpha = 0.55f),
                                start = Offset(0f, yHalf),
                                end = Offset(size.width, yHalf),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                            drawLine(
                                color = LuoBiColors.DividerStroke.copy(alpha = 0.55f),
                                start = Offset(0f, yFull),
                                end = Offset(size.width, yFull),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dashEffect,
                            )
                            drawLine(
                                color = LuoBiColors.DividerStroke,
                                start = Offset(0f, baselineY),
                                end = Offset(size.width, baselineY),
                                strokeWidth = 1.dp.toPx(),
                            )

                            val slotW = size.width / count.coerceAtLeast(1)
                            val barW = (slotW * 0.52f).coerceIn(10.dp.toPx(), 24.dp.toPx())
                            val gapPx = 1.5.dp.toPx()
                            val cornerR = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                            stackedColumns.forEachIndexed { colIdx, col ->
                                val centerX = slotW * colIdx + slotW / 2f
                                val isHighlighted = selectedColumnIdx == null || selectedColumnIdx == colIdx
                                val colAlpha = if (isHighlighted) 1f else 0.35f

                                val stagger = (colIdx.toFloat() / count.coerceAtLeast(1)) * 0.25f
                                val localP = ((animProgress.value - stagger) / 0.75f).coerceIn(0f, 1f)

                                if (selectedColumnIdx == colIdx) {
                                    drawRoundRect(
                                        color = LuoBiColors.SecondaryFill.copy(alpha = 0.65f),
                                        topLeft = Offset(centerX - barW * 0.8f, topPad),
                                        size = Size(barW * 1.6f, chartH),
                                        cornerRadius = CornerRadius(8.dp.toPx()),
                                    )
                                }

                                var currentBottom = baselineY
                                col.segments.forEach { seg ->
                                    val rawH = (seg.totalSeconds.toFloat() / axisMaxSec.toFloat()) * chartH * localP
                                    if (rawH > 1.5f) {
                                        val segH = (rawH - gapPx).coerceAtLeast(2f)
                                        val topY = (currentBottom - segH).coerceAtLeast(topPad)
                                        drawRoundRect(
                                            color = seg.color.copy(alpha = colAlpha),
                                            topLeft = Offset(centerX - barW / 2f, topY),
                                            size = Size(barW, (currentBottom - topY).coerceAtLeast(2f)),
                                            cornerRadius = cornerR,
                                        )
                                        currentBottom = topY - gapPx
                                    }
                                }

                                // 柱顶简洁总时长标注（复用预测量 TextLayoutResult，绘制期仅指定 color/alpha，0 重复排版）
                                val measured = premeasuredTopLabels.getOrNull(colIdx)
                                if (measured != null && localP > 0.75f) {
                                    val labelAlpha = ((localP - 0.75f) / 0.25f).coerceIn(0f, 1f) * colAlpha
                                    val tx = (centerX - measured.size.width / 2f)
                                        .coerceIn(0f, (size.width - measured.size.width).coerceAtLeast(0f))
                                    val ty = (currentBottom - measured.size.height - 2.dp.toPx())
                                        .coerceAtLeast(0f)
                                    drawText(
                                        textLayoutResult = measured,
                                        color = if (selectedColumnIdx == colIdx) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                                        topLeft = Offset(tx, ty),
                                        alpha = labelAlpha,
                                    )
                                }
                            }
                        }
                    }
                }

                // 底部 X 轴标签（与柱体左对齐，跳过左侧 Y 轴宽度）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = yAxisWidthDp + 6.dp),
                ) {
                    stackedColumns.forEachIndexed { idx, col ->
                        val selected = selectedColumnIdx == idx
                        Text(
                            text = col.label,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // 选中某一列时展示详细拆分条
                val activeCol = selectedColumnIdx?.let { stackedColumns.getOrNull(it) }
                if (activeCol != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = LuoBiColors.PaperBackground,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = activeCol.detailTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.InkPrimary,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "共 ${formatDurationHuman(activeCol.totalSeconds)}",
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = LuoBiColors.AccentPine,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (activeCol.segments.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = activeCol.segments.joinToString(" · ") {
                                        "${it.subjectName} ${formatDurationCompact(it.totalSeconds)}"
                                    },
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                        }
                    }
                }
            } else {
                // 分科横向对比（按总时长降序，使用最大余数法百分比；动画进度延迟至图层阶段读取，0 组合/布局重算）
                val maxSec = remember(subjectItems) {
                    subjectItems.maxOfOrNull { it.totalSeconds }?.coerceAtLeast(1L) ?: 1L
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    subjectItems.forEachIndexed { idx, item ->
                        val stagger = (idx.toFloat() / subjectItems.size.coerceAtLeast(1)) * 0.25f
                        val targetFraction = (item.totalSeconds.toFloat() / maxSec.toFloat()).coerceIn(0.03f, 1f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .luobiPressFeedback {
                                    haptic.confirm()
                                    selectedColumnIdx = if (selectedColumnIdx == idx) null else idx
                                }
                                .padding(vertical = 2.dp),
                        ) {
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
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(item.color),
                                    )
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Text(
                                        text = item.subjectName,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${formatDurationHuman(item.totalSeconds)} · ${item.percentInt}%",
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(LuoBiColors.SecondaryFill),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction = targetFraction)
                                        .height(10.dp)
                                        .graphicsLayer {
                                            val localP = ((animProgress.value - stagger) / 0.75f).coerceIn(0f, 1f)
                                            scaleX = localP
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                        }
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(item.color),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 图表 2：交互式科目占比环图
 * - 百分比采用最大余数法凑满 100%，图例精简边距与字号减少长科目截断
 * - 点击扇区或图例：选中扇区平滑微扩（420ms），环心文字柔和切换
 */
@Composable
fun InteractiveDonutChartCard(
    subjectItems: List<SubjectDurationItem>,
    totalSeconds: Long,
    chartKey: String,
    hapticsEnabled: Boolean,
) {
    val reduceMotion = rememberReduceMotion()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    var selectedSubjectId by remember(chartKey) { mutableStateOf<Long?>(null) }

    val sweepProgress = remember { Animatable(0f) }
    LaunchedEffect(chartKey, reduceMotion) {
        if (reduceMotion) {
            sweepProgress.snapTo(1f)
        } else {
            sweepProgress.snapTo(0f)
            sweepProgress.animateTo(
                targetValue = 1f,
                animationSpec = LuoBiMotion.visualSpec(durationMillis = 620),
            )
        }
    }

    val slices = remember(subjectItems) {
        val gapDeg = if (subjectItems.size > 1) 2.2f else 0f
        var cursor = 0f
        subjectItems.map { item ->
            val rawSweep = (item.share * 360f).coerceAtLeast(1f)
            val start = cursor
            val effectiveSweep = (rawSweep - gapDeg).coerceAtLeast(1.5f)
            cursor += rawSweep
            Triple(item, start, effectiveSweep)
        }
    }

    // 保留 State 引用延迟至 Canvas 绘制期读取，避免扇区微扩 420ms 内每帧重组整卡与图例
    val expansionStates = slices.map { (item, _, _) ->
        val isSelected = selectedSubjectId == item.subjectId
        animateFloatAsState(
            targetValue = if (isSelected) 1f else 0f,
            animationSpec = LuoBiMotion.visualSpec(durationMillis = 420, reduceMotion = reduceMotion),
            label = "slice_expand_${item.subjectId}",
        )
    }

    val selectedItem = subjectItems.firstOrNull { it.subjectId == selectedSubjectId }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "科目时长占比",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = "点击任意扇区可微扩并切换环心数据",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkMuted,
                    )
                }
                if (selectedSubjectId != null) {
                    Text(
                        text = "看全部",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.AccentPine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .luobiPressFeedback { selectedSubjectId = null }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .size(204.dp)
                    .pointerInput(slices) {
                        detectTapGestures { tapOffset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = tapOffset.x - cx
                            val dy = tapOffset.y - cy
                            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            val outerR = size.width / 2f
                            val innerR = outerR * 0.42f

                            if (dist < innerR) {
                                if (selectedSubjectId != null) {
                                    haptic.confirm()
                                    selectedSubjectId = null
                                }
                                return@detectTapGestures
                            }

                            if (dist <= outerR) {
                                var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                if (deg < 0f) deg += 360f
                                val hit = slices.firstOrNull { (_, start, sweep) ->
                                    deg >= start && deg <= start + sweep + 2.5f
                                }
                                if (hit != null) {
                                    haptic.confirm()
                                    selectedSubjectId = if (selectedSubjectId == hit.first.subjectId) {
                                        null
                                    } else {
                                        hit.first.subjectId
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val baseStroke = 23.dp.toPx()
                    val extraStroke = 6.dp.toPx()
                    val outerMargin = 14.dp.toPx()
                    val baseRadius = (size.minDimension / 2f) - outerMargin - baseStroke / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    drawCircle(
                        color = LuoBiColors.SecondaryFill.copy(alpha = 0.65f),
                        radius = baseRadius,
                        center = center,
                        style = Stroke(width = baseStroke),
                    )

                    val maxVisibleAngle = 360f * sweepProgress.value

                    slices.forEachIndexed { idx, (item, startDeg, sweepDeg) ->
                        if (startDeg >= maxVisibleAngle) return@forEachIndexed
                        val visibleSweep = (maxVisibleAngle - startDeg).coerceIn(0f, sweepDeg)
                        if (visibleSweep <= 0.1f) return@forEachIndexed

                        val expand = expansionStates[idx].value
                        val strokeW = baseStroke + extraStroke * expand
                        val midRad = Math.toRadians((startDeg + sweepDeg / 2f - 90f).toDouble())
                        val radialShift = 4.5.dp.toPx() * expand
                        val shiftedCenter = Offset(
                            x = center.x + (cos(midRad) * radialShift).toFloat(),
                            y = center.y + (sin(midRad) * radialShift).toFloat(),
                        )
                        val r = baseRadius + 1.5.dp.toPx() * expand
                        val alpha = when {
                            selectedSubjectId == null -> 1f
                            selectedSubjectId == item.subjectId -> 1f
                            else -> 0.50f
                        }

                        drawArc(
                            color = item.color.copy(alpha = alpha),
                            startAngle = -90f + startDeg,
                            sweepAngle = visibleSweep,
                            useCenter = false,
                            topLeft = Offset(shiftedCenter.x - r, shiftedCenter.y - r),
                            size = Size(r * 2f, r * 2f),
                            style = Stroke(width = strokeW, cap = StrokeCap.Butt),
                        )
                    }
                }

                AnimatedContent(
                    targetState = selectedItem,
                    transitionSpec = {
                        fadeIn(LuoBiMotion.visualSpec(320, reduceMotion)) togetherWith
                            fadeOut(LuoBiMotion.visualSpec(200, reduceMotion))
                    },
                    label = "donut_center_text",
                ) { active ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    ) {
                        if (active == null) {
                            Text(
                                text = "累计总时长",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = formatDurationCompact(totalSeconds),
                                style = MaterialTheme.typography.titleLarge.tabular().copy(
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = LuoBiColors.InkPrimary,
                            )
                            Text(
                                text = "共 ${subjectItems.size} 门科目",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkMuted,
                            )
                        } else {
                            Text(
                                text = active.subjectName,
                                style = MaterialTheme.typography.labelMedium,
                                color = active.color,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = formatDurationCompact(active.totalSeconds),
                                style = MaterialTheme.typography.titleLarge.tabular().copy(
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = LuoBiColors.InkPrimary,
                            )
                            Text(
                                text = "占 ${active.percentInt}%",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkSecondary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 紧凑 2 列图例：压缩左右边距并略收字号，减少长科目名称截断；总占比严格 100%
            subjectItems.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pair.forEach { item ->
                        val isSelected = selectedSubjectId == item.subjectId
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) item.softColor else LuoBiColors.PaperBackground)
                                .border(
                                    1.dp,
                                    if (isSelected) item.color.copy(alpha = 0.55f) else Color.Transparent,
                                    RoundedCornerShape(10.dp),
                                )
                                .luobiPressFeedback {
                                    haptic.confirm()
                                    selectedSubjectId = if (isSelected) null else item.subjectId
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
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
                                        .background(item.color),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = item.subjectName,
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                    color = LuoBiColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${item.percentInt}%",
                                style = MaterialTheme.typography.labelSmall.tabular().copy(fontSize = 11.sp),
                                color = LuoBiColors.InkSecondary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * 图表 3：近 7 天 / 近 30 天趋势折线图
 * - 纵轴严格固定从 0 起算，左侧附清晰小时刻度（0 / 半程 / 顶值）
 * - 平滑曲线带防下穿裁剪（严格限制在 [topPad, baselineY]，绝不低于 0）
 * - 绘出动画（620ms）+ 手指按住滑动气泡与刻度轻震动
 */
@Composable
fun InteractiveTrendLineChartCard(
    points7Days: List<DailyTrendPoint>,
    points30Days: List<DailyTrendPoint>,
    filterKey: String,
    hapticsEnabled: Boolean,
) {
    val reduceMotion = rememberReduceMotion()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    var use30Days by remember { mutableStateOf(false) }
    val points = if (use30Days) points30Days else points7Days

    var activeIndex by remember(use30Days, filterKey) { mutableStateOf<Int?>(null) }

    val drawProgress = remember { Animatable(0f) }
    LaunchedEffect(use30Days, filterKey, reduceMotion) {
        if (reduceMotion) {
            drawProgress.snapTo(1f)
        } else {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = LuoBiMotion.visualSpec(durationMillis = 620),
            )
        }
    }

    val rawMaxSeconds = remember(points) { points.maxOfOrNull { it.totalSeconds } ?: 0L }
    val axisMaxSeconds = remember(rawMaxSeconds) { computeNiceAxisMaxSeconds(rawMaxSeconds) }
    val averageSeconds = remember(points) {
        if (points.isEmpty()) 0L else points.sumOf { it.totalSeconds } / points.size
    }

    val axisTickStyle = MaterialTheme.typography.labelSmall.tabular().copy(
        fontSize = 9.5.sp,
        color = LuoBiColors.InkMuted,
    )
    val yAxisWidthDp = 28.dp

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                ) {
                    Text(
                        text = "学习时长趋势",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = "日均 ${formatDurationCompact(averageSeconds)} · 按住左右滑动看明细",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.SecondaryFill,
                ) {
                    Row(modifier = Modifier.padding(2.dp)) {
                        listOf(false to "近7天", true to "近30天").forEach { (is30, label) ->
                            val selected = use30Days == is30
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) LuoBiColors.CardIvory else Color.Transparent)
                                    .luobiPressFeedback {
                                        haptic.confirm()
                                        use30Days = is30
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val activePoint = activeIndex?.let { points.getOrNull(it) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (activePoint != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LuoBiColors.AccentPineSoft,
                        border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatShortChineseDate(activePoint.date),
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = formatDurationHuman(activePoint.totalSeconds),
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = LuoBiColors.AccentPine,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "峰值 ${formatDurationCompact(rawMaxSeconds)} · 纵轴以 0 起算",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 左侧 0-based 纵轴刻度 + 右侧折线画布
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .width(yAxisWidthDp)
                        .height(164.dp)
                        .padding(top = 8.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(formatAxisHourTick(axisMaxSeconds), style = axisTickStyle)
                    Text(formatAxisHourTick(axisMaxSeconds / 2L), style = axisTickStyle)
                    Text("0", style = axisTickStyle)
                }

                Spacer(modifier = Modifier.width(4.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(164.dp)
                        .pointerInput(points) {
                            val hPad = 10.dp.toPx()
                            fun xToIndex(x: Float): Int {
                                val usableW = (size.width - hPad * 2f).coerceAtLeast(1f)
                                val frac = ((x - hPad) / usableW).coerceIn(0f, 1f)
                                return (frac * (points.size - 1).coerceAtLeast(1)).roundToInt()
                                    .coerceIn(0, (points.size - 1).coerceAtLeast(0))
                            }
                            detectTapGestures { offset ->
                                if (points.isEmpty()) return@detectTapGestures
                                val idx = xToIndex(offset.x)
                                if (activeIndex != idx) {
                                    haptic.confirm()
                                    activeIndex = idx
                                }
                            }
                        }
                        .pointerInput(points) {
                            val hPad = 10.dp.toPx()
                            fun xToIndex(x: Float): Int {
                                val usableW = (size.width - hPad * 2f).coerceAtLeast(1f)
                                val frac = ((x - hPad) / usableW).coerceIn(0f, 1f)
                                return (frac * (points.size - 1).coerceAtLeast(1)).roundToInt()
                                    .coerceIn(0, (points.size - 1).coerceAtLeast(0))
                            }
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    if (points.isEmpty()) return@detectHorizontalDragGestures
                                    val idx = xToIndex(offset.x)
                                    if (activeIndex != idx) {
                                        haptic.confirm()
                                        activeIndex = idx
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    if (points.isEmpty()) return@detectHorizontalDragGestures
                                    val idx = xToIndex(change.position.x)
                                    if (activeIndex != idx) {
                                        haptic.confirm()
                                        activeIndex = idx
                                    }
                                },
                            )
                        },
                ) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                val hPad = 10.dp.toPx()
                                val topPad = 12.dp.toPx()
                                val bottomPad = 10.dp.toPx()
                                val usableW = (size.width - hPad * 2f).coerceAtLeast(1f)
                                val usableH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                                val baselineY = size.height - bottomPad

                                val refDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                                val cursorDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
                                val lineStroke = Stroke(
                                    width = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                )
                                val dotStroke = Stroke(width = 1.8.dp.toPx())
                                val fillBrush = Brush.verticalGradient(
                                    colors = listOf(
                                        LuoBiColors.AccentPine.copy(alpha = 0.22f),
                                        LuoBiColors.AccentPine.copy(alpha = 0.01f),
                                    ),
                                    startY = topPad,
                                    endY = baselineY,
                                )

                                val stepX = if (points.size > 1) usableW / (points.size - 1) else 0f
                                val coords = points.mapIndexed { idx, pt ->
                                    val x = hPad + idx * stepX
                                    val ratio = (pt.totalSeconds.toFloat() / axisMaxSeconds.toFloat()).coerceIn(0f, 1f)
                                    val y = (baselineY - ratio * usableH).coerceIn(topPad, baselineY)
                                    Offset(x, y)
                                }

                                val linePath = Path().apply {
                                    if (coords.isNotEmpty()) {
                                        moveTo(coords.first().x, coords.first().y)
                                        for (i in 0 until coords.lastIndex) {
                                            val p0 = coords[i]
                                            val p1 = coords[i + 1]
                                            val midX = (p0.x + p1.x) / 2f
                                            val cy0 = p0.y.coerceIn(topPad, baselineY)
                                            val cy1 = p1.y.coerceIn(topPad, baselineY)
                                            cubicTo(midX, cy0, midX, cy1, p1.x, cy1)
                                        }
                                    }
                                }

                                val fillPath = Path().apply {
                                    if (coords.isNotEmpty()) {
                                        addPath(linePath)
                                        lineTo(coords.last().x, baselineY)
                                        lineTo(coords.first().x, baselineY)
                                        close()
                                    }
                                }

                                val measure = PathMeasure().apply {
                                    if (coords.isNotEmpty()) setPath(linePath, false)
                                }
                                val animatedLine = Path()

                                onDrawBehind {
                                    if (coords.isEmpty()) return@onDrawBehind

                                    // 背景参考线（0 实线基线，50% / 100% 细虚线）
                                    drawLine(
                                        color = LuoBiColors.DividerStroke.copy(alpha = 0.95f),
                                        start = Offset(hPad, baselineY),
                                        end = Offset(size.width - hPad, baselineY),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                    drawLine(
                                        color = LuoBiColors.DividerStroke.copy(alpha = 0.55f),
                                        start = Offset(hPad, baselineY - usableH * 0.5f),
                                        end = Offset(size.width - hPad, baselineY - usableH * 0.5f),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = refDash,
                                    )
                                    drawLine(
                                        color = LuoBiColors.DividerStroke.copy(alpha = 0.55f),
                                        start = Offset(hPad, baselineY - usableH),
                                        end = Offset(size.width - hPad, baselineY - usableH),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = refDash,
                                    )

                                    val progress = drawProgress.value.coerceIn(0f, 1f)

                                    clipRect(
                                        left = hPad - 2.dp.toPx(),
                                        top = topPad - 4.dp.toPx(),
                                        right = hPad + usableW * progress + 2.dp.toPx(),
                                        bottom = baselineY + 1.5.dp.toPx(),
                                    ) {
                                        drawPath(path = fillPath, brush = fillBrush)
                                    }

                                    animatedLine.rewind()
                                    measure.getSegment(0f, measure.length * progress, animatedLine, true)

                                    clipRect(
                                        left = 0f,
                                        top = 0f,
                                        right = size.width,
                                        bottom = baselineY + 1.5.dp.toPx(),
                                    ) {
                                        drawPath(
                                            path = animatedLine,
                                            color = LuoBiColors.AccentPine,
                                            style = lineStroke,
                                        )
                                    }

                                    if (!use30Days && progress > 0.7f) {
                                        val dotAlpha = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f)
                                        val dotR = 3.8.dp.toPx()
                                        coords.forEachIndexed { idx, pt ->
                                            if (idx != activeIndex) {
                                                drawCircle(
                                                    color = LuoBiColors.CardIvory.copy(alpha = dotAlpha),
                                                    radius = dotR,
                                                    center = pt,
                                                )
                                                drawCircle(
                                                    color = LuoBiColors.AccentPine.copy(alpha = dotAlpha),
                                                    radius = dotR,
                                                    center = pt,
                                                    style = dotStroke,
                                                )
                                            }
                                        }
                                    }

                                    val selIdx = activeIndex
                                    if (selIdx != null && selIdx in coords.indices) {
                                        val pt = coords[selIdx]
                                        drawLine(
                                            color = LuoBiColors.StampVermilion.copy(alpha = 0.45f),
                                            start = Offset(pt.x, topPad),
                                            end = Offset(pt.x, baselineY),
                                            strokeWidth = 1.2.dp.toPx(),
                                            pathEffect = cursorDash,
                                        )
                                        drawCircle(
                                            color = LuoBiColors.StampVermilion.copy(alpha = 0.18f),
                                            radius = 9.dp.toPx(),
                                            center = pt,
                                        )
                                        drawCircle(
                                            color = LuoBiColors.CardIvory,
                                            radius = 5.dp.toPx(),
                                            center = pt,
                                        )
                                        drawCircle(
                                            color = LuoBiColors.StampVermilion,
                                            radius = 5.dp.toPx(),
                                            center = pt,
                                            style = Stroke(width = 2.2.dp.toPx()),
                                        )
                                    }
                                }
                            },
                    )
                }
            }

            // 底部日期刻度（与折线画布左对齐）
            if (points.isNotEmpty()) {
                val labelIndices = if (!use30Days) {
                    points.indices.toList()
                } else {
                    listOf(0, 7, 14, 21, points.lastIndex).distinct().filter { it in points.indices }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = yAxisWidthDp + 8.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    labelIndices.forEach { idx ->
                        val d = points[idx].date
                        val isSel = activeIndex == idx
                        Text(
                            text = "${d.monthValue}/${d.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = if (isSel) LuoBiColors.StampVermilion else LuoBiColors.InkMuted,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 图表 4：近 12 周打卡热力图（12 列 × 7 行，每列周一至周日）
 * - 第 12 列（本周）严格按 <= today 渲染（例如周四渲染一至四 4 格，五至日留空）
 * - 点击坐标与绘制几何完全同源，点选任意已过去/今天格子立即精准命中
 * - 对角波纹淡入（640ms，第 2 档缓动）+ 选中当天朱砂描边与下方明细展开
 */
@Composable
fun StudyHeatmapCard(
    sessions: List<StudySessionEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    today: LocalDate,
    filterKey: String,
    hapticsEnabled: Boolean,
) {
    val reduceMotion = rememberReduceMotion()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    val weeks = 12
    val currentWeekMonday = remember(today) {
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val startMonday = remember(currentWeekMonday) {
        currentWeekMonday.minusWeeks((weeks - 1).toLong())
    }

    val sessionsByDay = remember(sessions) {
        sessions.groupBy { it.dateEpochDay }
    }
    val dailyMinutesMap = remember(sessionsByDay) {
        sessionsByDay.mapValues { (_, list) -> (list.sumOf { it.durationSeconds } / 60L).toInt() }
    }

    var selectedDate by remember(filterKey, today) { mutableStateOf(today) }

    val rippleAnim = remember { Animatable(0f) }
    LaunchedEffect(filterKey, reduceMotion) {
        if (reduceMotion) {
            rippleAnim.snapTo(1f)
        } else {
            rippleAnim.snapTo(0f)
            rippleAnim.animateTo(
                targetValue = 1f,
                animationSpec = LuoBiMotion.visualSpec(durationMillis = 640),
            )
        }
    }

    val heatmapPalette = remember {
        listOf(
            LuoBiColors.SecondaryFill,          // 0 分
            Color(0xFFD3E1D8),                  // 1–44 分
            Color(0xFF9EBCA9),                  // 45–89 分
            Color(0xFF5D8A73),                  // 90–149 分
            LuoBiColors.AccentPine,             // 150+ 分
        )
    }

    fun colorForMinutes(mins: Int): Color = when {
        mins <= 0 -> heatmapPalette[0]
        mins < 45 -> heatmapPalette[1]
        mins < 90 -> heatmapPalette[2]
        mins < 150 -> heatmapPalette[3]
        else -> heatmapPalette[4]
    }

    val activeDaysCount = remember(dailyMinutesMap, startMonday, today) {
        var count = 0
        var d = startMonday
        while (!d.isAfter(today)) {
            if ((dailyMinutesMap[d.toEpochDay()] ?: 0) > 0) count++
            d = d.plusDays(1)
        }
        count
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                ) {
                    Text(
                        text = "近 12 周打卡热力图",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = "累计打卡 ${activeDaysCount}天 · 点格子查看当天明细",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("少", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                    heatmapPalette.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(c),
                        )
                    }
                    Text("多", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 月份标题行（首列标起始月，其后在包含每月 1 日的列标示新月份）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp),
            ) {
                for (col in 0 until weeks) {
                    val weekStart = startMonday.plusWeeks(col.toLong())
                    val weekEnd = weekStart.plusDays(6)
                    val label = when {
                        col == 0 -> "${weekStart.monthValue}月"
                        weekStart.dayOfMonth == 1 -> "${weekStart.monthValue}月"
                        weekStart.monthValue != weekEnd.monthValue && !weekEnd.withDayOfMonth(1).isAfter(today) ->
                            "${weekEnd.monthValue}月"
                        else -> ""
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = LuoBiColors.InkMuted,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .width(20.dp)
                        .height(138.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    listOf("一", "", "三", "", "五", "", "日").forEach { w ->
                        Text(
                            text = w,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LuoBiColors.InkMuted,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(138.dp)
                        .pointerInput(startMonday, today) {
                            detectTapGestures { offset ->
                                val gap = 4.dp.toPx()
                                val cellW = (size.width - gap * (weeks - 1)) / weeks
                                val cellH = (size.height - gap * 6) / 7f
                                val cellSize = minOf(cellW, cellH)
                                val stepX = (size.width - cellSize) / (weeks - 1).coerceAtLeast(1)
                                val stepY = (size.height - cellSize) / 6f

                                val col = ((offset.x - cellSize / 2f) / stepX)
                                    .roundToInt()
                                    .coerceIn(0, weeks - 1)
                                val row = ((offset.y - cellSize / 2f) / stepY)
                                    .roundToInt()
                                    .coerceIn(0, 6)
                                val tappedDate = startMonday.plusDays((col * 7 + row).toLong())
                                if (!tappedDate.isAfter(today)) {
                                    haptic.confirm()
                                    selectedDate = tappedDate
                                }
                            }
                        },
                ) {
                    val heatmapCells = remember(startMonday, today, dailyMinutesMap) {
                        val todayEpoch = today.toEpochDay()
                        val startEpoch = startMonday.toEpochDay()
                        buildList(weeks * 7) {
                            for (col in 0 until weeks) {
                                for (row in 0 until 7) {
                                    val epochDay = startEpoch + col * 7 + row
                                    if (epochDay <= todayEpoch) {
                                        val mins = dailyMinutesMap[epochDay] ?: 0
                                        add(
                                            HeatmapCellSpec(
                                                col = col,
                                                row = row,
                                                epochDay = epochDay,
                                                color = colorForMinutes(mins),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    val selectedEpochDay = selectedDate.toEpochDay()
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gap = 4.dp.toPx()
                        val cellW = (size.width - gap * (weeks - 1)) / weeks
                        val cellH = (size.height - gap * 6) / 7f
                        val cellSize = minOf(cellW, cellH)
                        val stepX = (size.width - cellSize) / (weeks - 1).coerceAtLeast(1)
                        val stepY = (size.height - cellSize) / 6f
                        val radius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
                        val selectedRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx())
                        val selectedStroke = Stroke(width = 1.8.dp.toPx())
                        val maxWave = (weeks - 1 + 6).toFloat()
                        val master = rippleAnim.value

                        for (i in heatmapCells.indices) {
                            val cell = heatmapCells[i]
                            val waveDelay = ((cell.col + cell.row).toFloat() / maxWave) * 0.55f
                            val localP = ((master - waveDelay) / 0.45f).coerceIn(0f, 1f)
                            if (localP <= 0.01f) continue

                            val drawSide = cellSize * (0.76f + 0.24f * localP)
                            val offsetInset = (cellSize - drawSide) / 2f
                            val left = cell.col * stepX + offsetInset
                            val top = cell.row * stepY + offsetInset

                            drawRoundRect(
                                color = cell.color.copy(alpha = localP),
                                topLeft = Offset(left, top),
                                size = Size(drawSide, drawSide),
                                cornerRadius = radius,
                            )

                            if (cell.epochDay == selectedEpochDay) {
                                drawRoundRect(
                                    color = LuoBiColors.StampVermilion,
                                    topLeft = Offset(cell.col * stepX - 1.dp.toPx(), cell.row * stepY - 1.dp.toPx()),
                                    size = Size(cellSize + 2.dp.toPx(), cellSize + 2.dp.toPx()),
                                    cornerRadius = selectedRadius,
                                    style = selectedStroke,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(12.dp))

            val daySessions = sessionsByDay[selectedDate.toEpochDay()].orEmpty()
            AnimatedContent(
                targetState = selectedDate to daySessions,
                transitionSpec = {
                    fadeIn(LuoBiMotion.visualSpec(280, reduceMotion)) togetherWith
                        fadeOut(LuoBiMotion.visualSpec(180, reduceMotion))
                },
                label = "heatmap_day_detail",
            ) { (date, list) ->
                val dayTotalSec = list.sumOf { it.durationSeconds }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatChineseDate(date),
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.InkPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (dayTotalSec > 0L) {
                                "共 ${formatDurationHuman(dayTotalSec)} · ${list.size} 笔"
                            } else {
                                "当日无记录"
                            },
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = if (dayTotalSec > 0L) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                            fontWeight = if (dayTotalSec > 0L) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }

                    if (list.isEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "这一天暂无符合当前筛选条件的专注记录。",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkMuted,
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            list.take(4).forEach { session ->
                                val subj = allSubjectsMap[session.subjectId]
                                val colorOpt = subj?.colorId?.let { subjectColorOptionOf(it) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(LuoBiColors.PaperBackground)
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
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
                                                .background(colorOpt?.color ?: LuoBiColors.AccentPine),
                                        )
                                        Spacer(modifier = Modifier.width(7.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = subj?.name ?: "已删除科目",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = LuoBiColors.InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val meta = buildString {
                                                append("${formatTimeHm(session.startTimeMillis)}–${formatTimeHm(session.endTimeMillis)}")
                                                if (session.note.isNotBlank()) {
                                                    append(" · ")
                                                    append(session.note)
                                                }
                                            }
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall.tabular(),
                                                color = LuoBiColors.InkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatDurationCompact(session.durationSeconds),
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = LuoBiColors.AccentPine,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            if (list.size > 4) {
                                Text(
                                    text = "还有 ${list.size - 4} 笔记录未展开",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class HeatmapCellSpec(
    val col: Int,
    val row: Int,
    val epochDay: Long,
    val color: Color,
)
