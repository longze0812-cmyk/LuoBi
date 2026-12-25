package com.luobi.app.ui.components

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiSubjectPalette
import com.luobi.app.ui.theme.SubjectColorOption
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 全局「当前日期」状态（由 MainActivity 在 onResume 时同步刷新），
 * 确保熬夜学习跨过午夜 00:00 后，今日/日历/周复盘/分析/全部待办等全部页面自动翻篇。
 */
val LocalTodayDate = staticCompositionLocalOf { LocalDate.now() }

private val subjectPaletteById: Map<String, SubjectColorOption> =
    LuoBiSubjectPalette.associateBy { it.id }

fun subjectColorOptionOf(colorId: String): SubjectColorOption {
    return subjectPaletteById[colorId] ?: LuoBiSubjectPalette.first()
}

/**
 * 统一检测通知是否真正可用：
 * 同时校验系统总开关 areNotificationsEnabled()、Android 13+ POST_NOTIFICATIONS 权限及指定渠道是否未被禁用。
 */
fun isNotificationUsable(context: Context, channelId: String? = null): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
    }
    if (channelId != null) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val ch = nm?.getNotificationChannel(channelId)
        if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) {
            return false
        }
    }
    return true
}

/**
 * 跳转至系统「落笔」通知管理页（兼容各 ROM，失败回退至应用详情页）。
 */
fun openAppNotificationSettings(context: Context) {
    val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(notifIntent)
    } catch (_: Exception) {
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(detailsIntent) }
    }
}

private data class StrikeLineMetrics(
    val lefts: FloatArray,
    val centerYs: FloatArray,
    val widths: FloatArray,
    val totalWidth: Float,
)

/**
 * 多行逐行墨线划过文字（Lambda 进度版：动画期间仅触发绘制期重绘，不触发整行重组与每帧数组分配）。
 */
@Composable
fun InkStrikethroughText(
    text: String,
    strikeProgressProvider: () -> Float,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    strokeColor: Color = LuoBiColors.InkPrimary.copy(alpha = 0.76f),
    strokeWidth: Dp = 1.65.dp,
) {
    var cachedMetrics by remember(text, maxLines) { mutableStateOf<StrikeLineMetrics?>(null) }

    Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = { layout: TextLayoutResult ->
            val count = layout.lineCount
            if (count <= 0) {
                cachedMetrics = null
            } else {
                val lefts = FloatArray(count)
                val centerYs = FloatArray(count)
                val widths = FloatArray(count)
                var total = 0f
                for (i in 0 until count) {
                    val l = layout.getLineLeft(i)
                    val w = (layout.getLineRight(i) - l).coerceAtLeast(0f)
                    lefts[i] = l
                    centerYs[i] = (layout.getLineTop(i) + layout.getLineBottom(i)) / 2f
                    widths[i] = w
                    total += w
                }
                cachedMetrics = StrikeLineMetrics(lefts, centerYs, widths, total)
            }
        },
        modifier = modifier.drawWithContent {
            drawContent()
            val metrics = cachedMetrics ?: return@drawWithContent
            val clamped = strikeProgressProvider().coerceIn(0f, 1f)
            if (clamped <= 0f || metrics.totalWidth <= 0f) return@drawWithContent

            val pxStroke = strokeWidth.toPx()
            val yNudge = 0.5.dp.toPx()
            val lineCount = metrics.widths.size

            if (clamped >= 0.999f) {
                for (i in 0 until lineCount) {
                    val width = metrics.widths[i]
                    if (width <= 0f) continue
                    val startX = metrics.lefts[i]
                    val centerY = metrics.centerYs[i] + yNudge
                    drawLine(
                        color = strokeColor,
                        start = Offset(startX, centerY),
                        end = Offset(startX + width, centerY),
                        strokeWidth = pxStroke,
                        cap = StrokeCap.Round,
                    )
                }
                return@drawWithContent
            }

            var remaining = metrics.totalWidth * clamped
            for (i in 0 until lineCount) {
                if (remaining <= 0f) break
                val width = metrics.widths[i]
                if (width <= 0f) continue
                val startX = metrics.lefts[i]
                val centerY = metrics.centerYs[i] + yNudge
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

/**
 * 兼容值传参版本。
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
    strokeColor: Color = LuoBiColors.InkPrimary.copy(alpha = 0.76f),
    strokeWidth: Dp = 1.65.dp,
) {
    InkStrikethroughText(
        text = text,
        strikeProgressProvider = { strikeProgress },
        style = style,
        color = color,
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        strokeColor = strokeColor,
        strokeWidth = strokeWidth,
    )
}

fun formatChineseDate(date: LocalDate): String {
    val weekDay = chineseWeekdayName(date.dayOfWeek)
    return "${date.monthValue} 月 ${date.dayOfMonth} 日 · $weekDay"
}

fun chineseWeekdayName(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "星期一"
    DayOfWeek.TUESDAY -> "星期二"
    DayOfWeek.WEDNESDAY -> "星期三"
    DayOfWeek.THURSDAY -> "星期四"
    DayOfWeek.FRIDAY -> "星期五"
    DayOfWeek.SATURDAY -> "星期六"
    DayOfWeek.SUNDAY -> "星期日"
}

fun formatShortChineseDate(date: LocalDate): String {
    return "${date.monthValue}月${date.dayOfMonth}日"
}

fun formatRelativeDateLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    return when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.plusDays(1) -> "明天"
        else -> formatShortChineseDate(date)
    }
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
private val dateTimeShortFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm")

fun formatTimeHm(millis: Long): String {
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .toLocalTime()
        .format(timeHmFormatter)
}

fun formatDateTimeShort(millis: Long): String {
    if (millis <= 0L) return ""
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .toLocalDateTime()
        .format(dateTimeShortFormatter)
}

/**
 * 暖纸极简手绘风空状态插画。
 */
enum class EmptyIllustrationKind {
    DESK_NOTEBOOK,
    SUBJECT_TAGS,
    ANALYTICS_CHART,
    CALENDAR_DESK,
    BLOCKER_LIGHT,
    RESOURCE_SHELF,
}

@Composable
fun LuoBiEmptyIllustration(
    kind: EmptyIllustrationKind,
    modifier: Modifier = Modifier.size(96.dp),
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            val checkStroke = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            val analyticsPath = if (kind == EmptyIllustrationKind.ANALYTICS_CHART) {
                Path().apply {
                    moveTo(w * 0.28f, h * 0.54f)
                    lineTo(w * 0.44f, h * 0.40f)
                    lineTo(w * 0.58f, h * 0.45f)
                    lineTo(w * 0.72f, h * 0.28f)
                }
            } else {
                null
            }
            val checkPath = if (kind == EmptyIllustrationKind.BLOCKER_LIGHT) {
                Path().apply {
                    moveTo(w * 0.39f, h * 0.50f)
                    lineTo(w * 0.47f, h * 0.58f)
                    lineTo(w * 0.62f, h * 0.42f)
                }
            } else {
                null
            }
            val tabPath = if (kind == EmptyIllustrationKind.RESOURCE_SHELF) {
                Path().apply {
                    moveTo(w * 0.18f, h * 0.34f)
                    lineTo(w * 0.18f, h * 0.28f)
                    lineTo(w * 0.42f, h * 0.28f)
                    lineTo(w * 0.48f, h * 0.34f)
                    close()
                }
            } else {
                null
            }
            val barHeights = floatArrayOf(0.18f, 0.32f, 0.24f, 0.40f)

            onDrawBehind {
                drawCircle(
                    color = LuoBiColors.SecondaryFill.copy(alpha = 0.85f),
                    radius = w * 0.42f,
                    center = Offset(w * 0.5f, h * 0.52f),
                )

                when (kind) {
                    EmptyIllustrationKind.DESK_NOTEBOOK -> {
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
                        drawRoundRect(
                            color = LuoBiColors.StampVermilion.copy(alpha = 0.78f),
                            topLeft = Offset(w * 0.58f, h * 0.58f),
                            size = Size(w * 0.11f, w * 0.11f),
                            cornerRadius = CornerRadius(2.5.dp.toPx()),
                        )
                        drawLine(
                            color = LuoBiColors.AccentPine,
                            start = Offset(w * 0.62f, h * 0.64f),
                            end = Offset(w * 0.83f, h * 0.28f),
                            strokeWidth = 2.8.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    EmptyIllustrationKind.SUBJECT_TAGS -> {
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
                        val baseY = h * 0.72f
                        drawLine(
                            color = LuoBiColors.DividerStroke,
                            start = Offset(w * 0.20f, baseY),
                            end = Offset(w * 0.80f, baseY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        for (idx in barHeights.indices) {
                            val bx = w * (0.26f + idx * 0.14f)
                            val bh = h * barHeights[idx]
                            drawRoundRect(
                                color = if (idx == 3) LuoBiColors.AccentPine.copy(alpha = 0.75f)
                                else LuoBiColors.AccentPineSoft,
                                topLeft = Offset(bx, baseY - bh),
                                size = Size(w * 0.08f, bh),
                                cornerRadius = CornerRadius(3.dp.toPx()),
                            )
                        }
                        analyticsPath?.let {
                            drawPath(
                                path = it,
                                color = LuoBiColors.StampVermilion.copy(alpha = 0.82f),
                                style = stroke,
                            )
                        }
                        drawCircle(
                            color = LuoBiColors.StampVermilion,
                            radius = 3.5.dp.toPx(),
                            center = Offset(w * 0.72f, h * 0.28f),
                        )
                    }

                    EmptyIllustrationKind.CALENDAR_DESK -> {
                        drawRoundRect(
                            color = LuoBiColors.CardIvory,
                            topLeft = Offset(w * 0.20f, h * 0.26f),
                            size = Size(w * 0.60f, h * 0.50f),
                            cornerRadius = CornerRadius(9.dp.toPx()),
                        )
                        drawRoundRect(
                            color = LuoBiColors.AccentPine.copy(alpha = 0.65f),
                            topLeft = Offset(w * 0.20f, h * 0.26f),
                            size = Size(w * 0.60f, h * 0.50f),
                            cornerRadius = CornerRadius(9.dp.toPx()),
                            style = stroke,
                        )
                        drawLine(
                            color = LuoBiColors.AccentPine.copy(alpha = 0.65f),
                            start = Offset(w * 0.20f, h * 0.40f),
                            end = Offset(w * 0.80f, h * 0.40f),
                            strokeWidth = 1.8.dp.toPx(),
                        )
                        drawLine(
                            color = LuoBiColors.AccentPine,
                            start = Offset(w * 0.36f, h * 0.20f),
                            end = Offset(w * 0.36f, h * 0.30f),
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = LuoBiColors.AccentPine,
                            start = Offset(w * 0.64f, h * 0.20f),
                            end = Offset(w * 0.64f, h * 0.30f),
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        for (r in 0..1) {
                            for (c in 0..2) {
                                val cx = w * (0.34f + c * 0.16f)
                                val cy = h * (0.52f + r * 0.14f)
                                drawCircle(
                                    color = if (r == 0 && c == 1) LuoBiColors.StampVermilion else LuoBiColors.DividerStroke,
                                    radius = if (r == 0 && c == 1) 4.dp.toPx() else 3.dp.toPx(),
                                    center = Offset(cx, cy),
                                )
                            }
                        }
                    }

                    EmptyIllustrationKind.BLOCKER_LIGHT -> {
                        drawRoundRect(
                            color = LuoBiColors.CardIvory,
                            topLeft = Offset(w * 0.26f, h * 0.22f),
                            size = Size(w * 0.48f, h * 0.56f),
                            cornerRadius = CornerRadius(10.dp.toPx()),
                        )
                        drawRoundRect(
                            color = LuoBiColors.AccentPine.copy(alpha = 0.6f),
                            topLeft = Offset(w * 0.26f, h * 0.22f),
                            size = Size(w * 0.48f, h * 0.56f),
                            cornerRadius = CornerRadius(10.dp.toPx()),
                            style = stroke,
                        )
                        checkPath?.let {
                            drawPath(
                                path = it,
                                color = LuoBiColors.AccentPine,
                                style = checkStroke,
                            )
                        }
                    }

                    EmptyIllustrationKind.RESOURCE_SHELF -> {
                        tabPath?.let { drawPath(path = it, color = LuoBiColors.AccentPineSoft) }
                        drawRoundRect(
                            color = LuoBiColors.CardIvory,
                            topLeft = Offset(w * 0.18f, h * 0.34f),
                            size = Size(w * 0.64f, h * 0.42f),
                            cornerRadius = CornerRadius(9.dp.toPx()),
                        )
                        drawRoundRect(
                            color = LuoBiColors.AccentPine.copy(alpha = 0.65f),
                            topLeft = Offset(w * 0.18f, h * 0.34f),
                            size = Size(w * 0.64f, h * 0.42f),
                            cornerRadius = CornerRadius(9.dp.toPx()),
                            style = stroke,
                        )
                        drawLine(
                            color = LuoBiColors.DividerStroke,
                            start = Offset(w * 0.30f, h * 0.49f),
                            end = Offset(w * 0.68f, h * 0.49f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = LuoBiColors.DividerStroke,
                            start = Offset(w * 0.30f, h * 0.60f),
                            end = Offset(w * 0.56f, h * 0.60f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawRoundRect(
                            color = LuoBiColors.StampVermilion.copy(alpha = 0.8f),
                            topLeft = Offset(w * 0.62f, h * 0.55f),
                            size = Size(w * 0.10f, w * 0.12f),
                            cornerRadius = CornerRadius(2.5.dp.toPx()),
                        )
                    }
                }
            }
        },
    )
}
