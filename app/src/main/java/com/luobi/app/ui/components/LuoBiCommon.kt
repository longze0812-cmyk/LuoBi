package com.luobi.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiSubjectPalette
import com.luobi.app.ui.theme.SubjectColorOption
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun subjectColorOptionOf(colorId: String): SubjectColorOption {
    return LuoBiSubjectPalette.firstOrNull { it.id == colorId } ?: LuoBiSubjectPalette.first()
}

/**
 * 多行逐行墨线划过文字：
 * 根据 TextLayoutResult 精确读取每一行的起止像素宽度和垂直中线，
 * 按进度从第 1 行到最后一行逐行连续划出，不会在两行正中间横穿一条线。
 */
@Composable
fun InkStrikethroughText(
    text: String,
    strikeProgress: Float,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    strokeColor: Color = color.copy(alpha = 0.86f),
    strokeWidth: Dp = 1.5.dp,
) {
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = { layoutResult = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val layout = layoutResult ?: return@drawWithContent
            val clamped = strikeProgress.coerceIn(0f, 1f)
            if (clamped <= 0f || layout.lineCount <= 0) return@drawWithContent

            val lineWidths = FloatArray(layout.lineCount) { i ->
                (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
            }
            val totalWidth = lineWidths.sum()
            if (totalWidth <= 0f) return@drawWithContent

            var remaining = totalWidth * clamped
            val pxStroke = strokeWidth.toPx()
            val yNudge = 0.6.dp.toPx()

            for (i in 0 until layout.lineCount) {
                if (remaining <= 0f) break
                val width = lineWidths[i]
                if (width <= 0f) continue
                val startX = layout.getLineLeft(i)
                val centerY = (layout.getLineTop(i) + layout.getLineBottom(i)) / 2f + yNudge
                val drawLen = minOf(remaining, width)
                drawLine(
                    color = strokeColor,
                    start = Offset(startX, centerY),
                    end = Offset(startX + drawLen, centerY),
                    strokeWidth = pxStroke,
                    cap = StrokeCap.Round,
                )
                remaining -= drawLen
            }
        },
    )
}

fun formatChineseDate(date: LocalDate): String {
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

fun formatShortChineseDate(date: LocalDate): String {
    return "${date.monthValue}月${date.dayOfMonth}日"
}

fun formatDurationHuman(totalSeconds: Long): String {
    val safeSec = totalSeconds.coerceAtLeast(0L)
    if (safeSec == 0L) return "0分钟"
    if (safeSec < 60L) return "${safeSec}秒"
    val totalMinutes = safeSec / 60L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours == 0L -> "${mins}分钟"
        mins == 0L -> "${hours}小时"
        else -> "${hours}时${mins}分"
    }
}

fun formatDurationCompact(totalSeconds: Long): String {
    val safeSec = totalSeconds.coerceAtLeast(0L)
    if (safeSec == 0L) return "0分"
    if (safeSec < 60L) return "${safeSec}秒"
    val totalMinutes = safeSec / 60L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours == 0L -> "${mins}分"
        mins == 0L -> "${hours}小时"
        else -> "${hours}时${mins}分"
    }
}

/**
 * 最大余数法（Hamilton Method）：保证所有非空分科占比整数之和严格等于 100%。
 */
fun computeLargestRemainderPercents(values: List<Long>): List<Int> {
    if (values.isEmpty()) return emptyList()
    val total = values.sum()
    if (total <= 0L) return List(values.size) { 0 }
    val exact = values.map { it.toDouble() * 100.0 / total.toDouble() }
    val floors = exact.map { kotlin.math.floor(it).toInt() }.toMutableList()
    var remainder = 100 - floors.sum()
    val sortedIndices = exact.indices.sortedByDescending { exact[it] - floors[it] }
    var cursor = 0
    while (remainder > 0 && sortedIndices.isNotEmpty()) {
        floors[sortedIndices[cursor % sortedIndices.size]] += 1
        remainder--
        cursor++
    }
    return floors
}

fun formatTimerClock(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    val seconds = safe % 60L
    return if (hours > 0L) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private val timeHmFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun formatTimeHm(millis: Long): String {
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .toLocalTime()
        .format(timeHmFormatter)
}

/**
 * 暖纸极简手绘风占位插画（收到正式空状态插画图片前使用，保证空状态依然有书房呼吸感）。
 */
enum class EmptyIllustrationKind {
    DESK_NOTEBOOK,
    SUBJECT_TAGS,
    ANALYTICS_CHART,
}

@Composable
fun LuoBiEmptyIllustration(
    kind: EmptyIllustrationKind,
    modifier: Modifier = Modifier.size(96.dp),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)

        // 柔和的米色圆底
        drawCircle(
            color = LuoBiColors.SecondaryFill.copy(alpha = 0.85f),
            radius = w * 0.42f,
            center = Offset(w * 0.5f, h * 0.52f),
        )

        when (kind) {
            EmptyIllustrationKind.DESK_NOTEBOOK -> {
                // 素雅摊开笔记本 + 钢笔线条
                drawRoundRect(
                    color = LuoBiColors.CardIvory,
                    topLeft = Offset(w * 0.22f, h * 0.25f),
                    size = Size(w * 0.52f, h * 0.52f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                drawRoundRect(
                    color = LuoBiColors.AccentPine.copy(alpha = 0.65f),
                    topLeft = Offset(w * 0.22f, h * 0.25f),
                    size = Size(w * 0.52f, h * 0.52f),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = stroke,
                )
                drawLine(
                    color = LuoBiColors.DividerStroke,
                    start = Offset(w * 0.32f, h * 0.41f),
                    end = Offset(w * 0.63f, h * 0.41f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = LuoBiColors.DividerStroke,
                    start = Offset(w * 0.32f, h * 0.53f),
                    end = Offset(w * 0.56f, h * 0.53f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // 朱砂小印点缀
                drawRoundRect(
                    color = LuoBiColors.StampVermilion.copy(alpha = 0.78f),
                    topLeft = Offset(w * 0.58f, h * 0.58f),
                    size = Size(w * 0.11f, w * 0.11f),
                    cornerRadius = CornerRadius(2.5.dp.toPx()),
                )
                // 斜放钢笔
                drawLine(
                    color = LuoBiColors.AccentPine,
                    start = Offset(w * 0.62f, h * 0.64f),
                    end = Offset(w * 0.83f, h * 0.28f),
                    strokeWidth = 2.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            EmptyIllustrationKind.SUBJECT_TAGS -> {
                // 叠放的科目标签卡
                drawRoundRect(
                    color = LuoBiColors.CardIvory,
                    topLeft = Offset(w * 0.20f, h * 0.26f),
                    size = Size(w * 0.60f, h * 0.20f),
                    cornerRadius = CornerRadius(7.dp.toPx()),
                )
                drawRoundRect(
                    color = LuoBiColors.AccentPine.copy(alpha = 0.55f),
                    topLeft = Offset(w * 0.20f, h * 0.26f),
                    size = Size(w * 0.60f, h * 0.20f),
                    cornerRadius = CornerRadius(7.dp.toPx()),
                    style = stroke,
                )
                drawCircle(
                    color = LuoBiSubjectPalette[0].color,
                    radius = 4.dp.toPx(),
                    center = Offset(w * 0.30f, h * 0.36f),
                )
                drawRoundRect(
                    color = LuoBiColors.CardIvory,
                    topLeft = Offset(w * 0.20f, h * 0.54f),
                    size = Size(w * 0.60f, h * 0.20f),
                    cornerRadius = CornerRadius(7.dp.toPx()),
                )
                drawRoundRect(
                    color = LuoBiColors.DividerStroke,
                    topLeft = Offset(w * 0.20f, h * 0.54f),
                    size = Size(w * 0.60f, h * 0.20f),
                    cornerRadius = CornerRadius(7.dp.toPx()),
                    style = stroke,
                )
                drawCircle(
                    color = LuoBiSubjectPalette[1].color,
                    radius = 4.dp.toPx(),
                    center = Offset(w * 0.30f, h * 0.64f),
                )
            }

            EmptyIllustrationKind.ANALYTICS_CHART -> {
                // 柔和的柱状与上升折线
                val baseY = h * 0.72f
                drawLine(
                    color = LuoBiColors.DividerStroke,
                    start = Offset(w * 0.20f, baseY),
                    end = Offset(w * 0.80f, baseY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                val barHeights = listOf(0.18f, 0.32f, 0.24f, 0.40f)
                barHeights.forEachIndexed { idx, frac ->
                    val bx = w * (0.26f + idx * 0.14f)
                    val bh = h * frac
                    drawRoundRect(
                        color = if (idx == 3) LuoBiColors.AccentPine.copy(alpha = 0.75f)
                        else LuoBiColors.AccentPineSoft,
                        topLeft = Offset(bx, baseY - bh),
                        size = Size(w * 0.08f, bh),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
                val linePath = Path().apply {
                    moveTo(w * 0.28f, h * 0.54f)
                    lineTo(w * 0.44f, h * 0.40f)
                    lineTo(w * 0.58f, h * 0.45f)
                    lineTo(w * 0.72f, h * 0.28f)
                }
                drawPath(
                    path = linePath,
                    color = LuoBiColors.StampVermilion.copy(alpha = 0.82f),
                    style = stroke,
                )
                drawCircle(
                    color = LuoBiColors.StampVermilion,
                    radius = 3.5.dp.toPx(),
                    center = Offset(w * 0.72f, h * 0.28f),
                )
            }
        }
    }
}
