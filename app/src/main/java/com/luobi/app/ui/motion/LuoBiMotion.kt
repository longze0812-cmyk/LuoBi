package com.luobi.app.ui.motion

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * 在根 Theme 中一次性读取系统“减少动画”无障碍开关，通过 CompositionLocal 向下共享，
 * 彻底避免每个按钮/日历格首次渲染时重复发起 Settings.Global 同步 Binder IPC 导致切页卡顿。
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

fun readSystemReduceMotion(context: Context): Boolean {
    val scale = try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    } catch (_: Exception) {
        1f
    }
    return scale == 0f
}

/**
 * 「落笔」三档动效规范：
 * 1. 第一档（日常点按）：110–120ms 轻快克制（轻微缩放 0.97），点击立刻触发不等待动画，无回弹。
 * 2. 第二档（图表/进度/数字/盖印）：400–650ms 舒缓顺滑曲线。
 * 3. 第三档（页面/抽屉/勾选）：自然舒展，底栏切页极短 130ms 利落无拖沓。
 */
object LuoBiMotion {
    const val TapDurationMs = 110
    const val TapScalePressed = 0.97f

    const val VisualDurationMs = 520
    const val VisualQuickMs = 440
    val VisualEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    const val TabSwitchMs = 130
    const val PageTransitionMs = 240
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
 * 零开销读取系统“减少动画”设置（直接读根 CompositionLocal，零 IPC）。
 */
@Composable
fun rememberReduceMotion(): Boolean = LocalReduceMotion.current

/**
 * 第一档：轻快利落的按压反馈（缩放 0.97，110ms，无回弹）。
 * onClick 在点击抬手时立刻执行，绝不等待缩放动画完成。
 */
fun Modifier.luobiPressFeedback(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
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
            if (scale != 1f) {
                scaleX = scale
                scaleY = scale
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/**
 * 懒加载保活切页容器（用于底部 4 个主标签页及日历子标签页）：
 * - 首次切到某个标签时才挂载它，避免冷启动压力；
 * - 切走后保留其在组合树中的状态（滚动位置、目录路径、日历日期、已算好的图表缓存），
 *   再次切回零销毁重建、零重复主线程重算；
 * - 隐藏页不测量、不摆放、不绘制、不拦截点击，仅对当前激活页做 130ms 极轻淡入（无拖沓双页 Crossfade）。
 */
@Composable
fun <T> LuoBiKeepAliveTabHost(
    current: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    // 使用普通 LinkedHashSet（非 SnapshotState），避免在组合期间写入状态触发二次重组；
    // current 变化本身即驱动组合更新，配合 key(tab) 稳固每个页面的状态标识。
    val visited = remember { LinkedHashSet<T>() }
    visited.add(current)
    val orderedTabs = visited.toList()

    val reduceMotion = LocalReduceMotion.current
    val activeAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(current) {
        if (reduceMotion) {
            activeAlpha.snapTo(1f)
        } else {
            activeAlpha.snapTo(0.88f)
            activeAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = LuoBiMotion.TabSwitchMs,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }

    val activeIndex = orderedTabs.indexOf(current).coerceAtLeast(0)

    Layout(
        modifier = modifier,
        content = {
            orderedTabs.forEach { tab ->
                key(tab) {
                    val isCurrent = tab == current
                    Box(
                        modifier = Modifier.graphicsLayer {
                            alpha = if (isCurrent) activeAlpha.value else 0f
                        },
                    ) {
                        content(tab)
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.getOrNull(activeIndex)?.measure(constraints)
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable?.placeRelative(0, 0)
        }
    }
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
