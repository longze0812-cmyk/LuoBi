package com.luobi.app.ui.motion

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
 * 基于 IndicationNodeFactory + DrawModifierNode 的轻量按压缩放节点：
 * 取代已弃用的 composed {}，避免全站近 200 处按钮各自创建子组合与常驻状态对象，
 * 仅在按压态驱动绘制期缩放，点击抬手即刻响应。
 */
private object LuoBiPressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        LuoBiPressIndicationNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

private class LuoBiPressIndicationNode(
    private val interactionSource: InteractionSource,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null

    override fun onAttach() {
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                val target = when (interaction) {
                    is PressInteraction.Press -> LuoBiMotion.TapScalePressed
                    is PressInteraction.Release, is PressInteraction.Cancel -> 1f
                    else -> return@collect
                }
                animJob?.cancel()
                animJob = launch {
                    val reduceMotion = currentValueOf(LocalReduceMotion)
                    if (reduceMotion) {
                        scaleAnim.snapTo(target)
                    } else {
                        scaleAnim.animateTo(
                            targetValue = target,
                            animationSpec = tween(
                                durationMillis = LuoBiMotion.TapDurationMs,
                                easing = FastOutSlowInEasing,
                            ),
                        )
                    }
                }
            }
        }
    }

    override fun onDetach() {
        animJob?.cancel()
        animJob = null
        collectJob?.cancel()
        collectJob = null
    }

    override fun ContentDrawScope.draw() {
        val s = scaleAnim.value
        if (s != 1f) {
            scale(scale = s, pivot = center) {
                this@draw.drawContent()
            }
        } else {
            drawContent()
        }
    }
}

/**
 * 第一档：轻快利落的按压反馈（缩放 0.97，110ms，无回弹）。
 * onClick 在点击抬手时立刻执行，绝不等待缩放动画完成。
 */
fun Modifier.luobiPressFeedback(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = this.clickable(
    interactionSource = null,
    indication = LuoBiPressIndication,
    enabled = enabled,
    role = Role.Button,
    onClick = onClick,
)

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
 * - 切页仅在 graphicsLayer（绘制/图层阶段）更新 alpha 与 translationX，并屏蔽隐藏槽位的键盘焦点与无障碍语义。
 */
@Composable
fun <T> LuoBiKeepAliveTabHost(
    currentState: State<T>,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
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
            .focusProperties {
                canFocus = (currentState.value == tab)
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
