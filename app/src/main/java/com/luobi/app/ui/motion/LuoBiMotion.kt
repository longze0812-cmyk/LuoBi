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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
 * 适配全面屏手势与 vivo OriginOS 等 ROM 的安全底部避让：
 * 部分机型在全面屏手势模式下会把 navigationBars / mandatorySystemGestures 报为 0dp，
 * 却仍在屏幕最底约 54px（~19.2dp）盖有一层系统手势拦截窗（如 com.vivo.upslide）。
 * 本修饰符在软键盘收起时兜底保留至少 minBottom（默认 20.dp）安全间距，软键盘弹起时不额外垫高。
 */
@Composable
fun Modifier.luobiSafeNavBarPadding(minBottom: Dp = 20.dp): Modifier {
    val density = LocalDensity.current
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val gestureBottomPx = WindowInsets.mandatorySystemGestures.getBottom(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val systemBottomDp = with(density) { maxOf(navBottomPx, gestureBottomPx).toDp() }
    val effectiveBottom = if (imeBottomPx > 0) systemBottomDp else maxOf(systemBottomDp, minBottom)
    return this.padding(bottom = effectiveBottom)
}

/**
 * 懒加载保活切页容器（State 版本：暖切 0 重组 / 0 重测 / 0 重录绘制指令）：
 * - 首次切到某个标签时才挂载它，避免冷启动压力；
 * - 切走后保持页面处于已测量、已摆放状态，且 Modifier 链结构固定不变（绝不增删 Modifier 导致 RenderNode 失效重录）；
 * - 切页仅在 graphicsLayer（绘制/图层阶段）更新 alpha 与 translationX，120Hz 屏下稳定瞬切。
 */
@Composable
fun <T> LuoBiKeepAliveTabHost(
    currentState: State<T>,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    // 关键：组合期绝不直接订阅 currentState.value！仅通过 snapshotFlow 在首次访问新标签时追加到 visited；
    // 一旦访问过目标标签，后续暖切时本容器与 4 个子页面均 0 重组、0 布局、0 重录 RenderNode。
    val visited = remember { mutableStateListOf(currentState.value) }
    LaunchedEffect(currentState) {
        snapshotFlow { currentState.value }.collect { next ->
            if (next !in visited) {
                visited.add(next)
            }
        }
    }

    Box(modifier = modifier.clipToBounds()) {
        visited.forEach { tab ->
            key(tab) {
                KeepAliveTabSlot(
                    tab = tab,
                    currentState = currentState,
                    content = content,
                )
            }
        }
    }
}

/**
 * 兼容直接传值版本的懒加载保活切页容器（供日历子标签页复用）。
 */
@Composable
fun <T> LuoBiKeepAliveTabHost(
    current: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val currentState = rememberUpdatedState(current)
    LuoBiKeepAliveTabHost(
        currentState = currentState,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun <T> KeepAliveTabSlot(
    tab: T,
    currentState: State<T>,
    content: @Composable (T) -> Unit,
) {
    // 关键：currentState.value 仅在 graphicsLayer 与 semantics 闭包中读取，
    // 绝不在组合阶段读取，因此切页时子页面 0 重组、Modifier 链 0 变更、RenderNode 0 失效重录！
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (currentState.value == tab) {
                    alpha = 1f
                    translationX = 0f
                } else {
                    alpha = 0f
                    translationX = 100_000f
                }
            }
            .semantics {
                if (currentState.value != tab) {
                    hideFromAccessibility()
                }
            },
    ) {
        content(tab)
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
