package com.luobi.app.ui.motion

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * 「落笔」三档动效规范：
 * 1. 第一档（日常点按）：100–160ms 轻快克制（轻微缩放 0.97），无橡皮糖回弹。
 * 2. 第二档（图表/进度/数字/盖印）：400–650ms 舒缓顺滑曲线。
 * 3. 第三档（页面/抽屉/勾选）：自然舒展、有呼吸感。
 */
object LuoBiMotion {
    const val TapDurationMs = 120
    const val TapScalePressed = 0.97f

    const val VisualDurationMs = 520
    const val VisualQuickMs = 420
    val VisualEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    const val PageTransitionMs = 280
    val PageEasing = FastOutSlowInEasing

    fun <T> visualSpec(durationMillis: Int = VisualDurationMs, reduceMotion: Boolean = false) =
        tween<T>(
            durationMillis = if (reduceMotion) 0 else durationMillis,
            easing = VisualEasing,
        )

    fun <T> pageSpec(durationMillis: Int = PageTransitionMs, reduceMotion: Boolean = false) =
        tween<T>(
            durationMillis = if (reduceMotion) 0 else durationMillis,
            easing = PageEasing,
        )
}

/**
 * 读取系统“减少动画”无障碍设置。
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        } catch (_: Exception) {
            1f
        }
        scale == 0f
    }
}

/**
 * 第一档：轻快利落的按压反馈（缩放 0.97，120ms，无回弹）。
 */
fun Modifier.luobiPressFeedback(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = rememberReduceMotion()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) LuoBiMotion.TapScalePressed else 1f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else LuoBiMotion.TapDurationMs,
            easing = FastOutSlowInEasing,
        ),
        label = "press_scale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * 克制的触觉震动助手：仅在关键确认节点调用。
 */
class LuoBiHaptic(
    private val enabled: Boolean,
    private val trigger: (HapticFeedbackType) -> Unit,
) {
    fun confirm() {
        if (enabled) trigger(HapticFeedbackType.TextHandleMove)
    }

    fun stamp() {
        if (enabled) trigger(HapticFeedbackType.LongPress)
    }
}

@Composable
fun rememberLuoBiHaptic(enabled: Boolean = true): LuoBiHaptic {
    val haptic = LocalHapticFeedback.current
    return remember(enabled, haptic) {
        LuoBiHaptic(enabled) { type -> haptic.performHapticFeedback(type) }
    }
}
