package com.luobi.app.ui.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.formatDurationCompact
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

val DailyReviewRhythmStamps = listOf("笃定", "平稳", "专注", "疲惫", "走神")

/**
 * 完整每日一分钟复盘抽屉（首页与日历共用）：
 * - 顶部自动汇总当日专注时长与完成待办数
 * - 统一 5 枚状态印章词（笃定 / 平稳 / 专注 / 疲惫 / 走神）
 * - 今日收获/推进、今日不足/注意点、明天第一件事（自动同步为次日首页第一件事，若冲突则温和提示是否覆盖）
 * - 保存时呈现克制的朱砂「印」字落印动效
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyReviewBottomSheet(
    date: LocalDate,
    existing: DailyReviewEntity?,
    dayFocusSeconds: Long,
    dayTodosDoneCount: Int,
    dayTodosTotalCount: Int,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onCheckNextDayFirstThing: suspend (LocalDate) -> TodoEntity?,
    onSave: suspend (
        date: LocalDate,
        stamp: String,
        harvest: String,
        weakness: String,
        nextFirstThing: String,
        syncToNextDayFirstThing: Boolean,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val today = LocalTodayDate.current

    val defaultStamp = remember(existing?.stamp) {
        val s = existing?.stamp
        when {
            s.isNullOrBlank() -> "笃定"
            s in DailyReviewRhythmStamps -> s
            else -> "平稳"
        }
    }

    var selectedStamp by remember(date, existing?.updatedAtMillis) { mutableStateOf(defaultStamp) }
    var harvest by remember(date, existing?.updatedAtMillis) { mutableStateOf(existing?.fieldOne ?: "") }
    var weakness by remember(date, existing?.updatedAtMillis) { mutableStateOf(existing?.fieldTwo ?: "") }
    var nextFirstThing by remember(date, existing?.updatedAtMillis) { mutableStateOf(existing?.nextFirstThing ?: "") }
    var syncToNextDay by remember(date) { mutableStateOf(true) }

    var conflictNextFirstTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var isStamping by remember { mutableStateOf(false) }
    val stampScale = remember { Animatable(1.38f) }
    val stampAlpha = remember { Animatable(0f) }

    fun executeSaveWithSealAnimation(syncFlag: Boolean) {
        if (isStamping) return
        scope.launch {
            isStamping = true
            haptic.stamp()
            onSave(
                date,
                selectedStamp,
                harvest.trim(),
                weakness.trim(),
                nextFirstThing.trim(),
                syncFlag,
            )
            if (reduceMotion) {
                stampScale.snapTo(1f)
                stampAlpha.snapTo(1f)
                delay(180L)
            } else {
                stampScale.snapTo(1.38f)
                stampAlpha.snapTo(0f)
                launch {
                    stampAlpha.animateTo(1f, LuoBiMotion.visualSpec(durationMillis = 260))
                }
                stampScale.animateTo(1f, LuoBiMotion.visualSpec(durationMillis = 440))
                delay(200L)
            }
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isStamping) onDismiss() },
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                // 标题栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        val dayTitle = if (date == today) "今日复盘 · 落印" else "${formatShortChineseDate(date)} 复盘 · 落印"
                        Text(
                            text = dayTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "一分钟收束今日节奏，给明天留好起手式",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                    IconButton(onClick = { if (!isStamping) onDismiss() }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "关闭",
                            tint = LuoBiColors.InkSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 顶部自动汇总条：当日专注时长 + 完成待办数
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "当日专注时长",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                            Text(
                                text = if (dayFocusSeconds > 0L) formatDurationCompact(dayFocusSeconds) else "0分",
                                style = MaterialTheme.typography.titleMedium.tabular(),
                                color = LuoBiColors.AccentPine,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "当日待办完成",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                            Text(
                                text = if (dayTodosTotalCount > 0) {
                                    "$dayTodosDoneCount / $dayTodosTotalCount 项"
                                } else {
                                    "暂无待办"
                                },
                                style = MaterialTheme.typography.titleMedium.tabular(),
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 5 枚统一节奏印章自评
                Text(
                    text = "今日节奏状态",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DailyReviewRhythmStamps.forEach { stamp ->
                        val selected = selectedStamp == stamp
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .luobiPressFeedback {
                                    haptic.confirm()
                                    selectedStamp = stamp
                                },
                            shape = RoundedCornerShape(11.dp),
                            color = if (selected) LuoBiColors.StampVermilionSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                width = if (selected) 1.4.dp else 1.dp,
                                color = if (selected) LuoBiColors.StampVermilion else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stamp,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) LuoBiColors.StampVermilion else LuoBiColors.InkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 今日收获 / 推进
                OutlinedTextField(
                    value = harvest,
                    onValueChange = { harvest = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("今日收获 / 推进") },
                    placeholder = { Text("今天推进最稳的一件事或攻克的一个点？") },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 今日不足 / 注意点
                OutlinedTextField(
                    value = weakness,
                    onValueChange = { weakness = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("今日不足 / 注意点（选填）") },
                    placeholder = { Text("哪里走神了，或下次做题要避开什么坑？") },
                    minLines = 2,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // 明天第一件事
                OutlinedTextField(
                    value = nextFirstThing,
                    onValueChange = { nextFirstThing = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (date == today) "明天坐下第一件事" else "次日坐下第一件事") },
                    placeholder = { Text("写清具体到页码或题号的起手动作") },
                    minLines = 2,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )

                if (nextFirstThing.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .luobiPressFeedback { syncToNextDay = !syncToNextDay }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (syncToNextDay) LuoBiColors.AccentPine else Color.Transparent)
                                .border(
                                    1.3.dp,
                                    if (syncToNextDay) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                                    RoundedCornerShape(5.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (syncToNextDay) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = LuoBiColors.CardIvory,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "同步为次日（${formatShortChineseDate(date.plusDays(1))}）首页「坐下第一件事」",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 保存并落印按钮
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .luobiPressFeedback(enabled = !isStamping) {
                            val cleanFirst = nextFirstThing.trim()
                            if (syncToNextDay && cleanFirst.isNotBlank()) {
                                scope.launch {
                                    val existingNext = onCheckNextDayFirstThing(date.plusDays(1))
                                    if (existingNext != null && existingNext.title.trim() != cleanFirst) {
                                        conflictNextFirstTodo = existingNext
                                    } else {
                                        executeSaveWithSealAnimation(syncFlag = true)
                                    }
                                }
                            } else {
                                executeSaveWithSealAnimation(syncFlag = false)
                            }
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = LuoBiColors.StampVermilion,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isStamping) "落印中…" else "落印保存",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // 克制的朱砂「印」字落印叠加动效
            androidx.compose.animation.AnimatedVisibility(
                visible = isStamping,
                enter = fadeIn(LuoBiMotion.visualSpec(durationMillis = 160)),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = LuoBiColors.CardIvory.copy(alpha = 0.96f),
                    border = BorderStroke(1.5.dp, LuoBiColors.StampVermilion.copy(alpha = 0.55f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier.graphicsLayer {
                        scaleX = stampScale.value
                        scaleY = stampScale.value
                        alpha = stampAlpha.value
                    },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(LuoBiColors.StampVermilionSoft)
                                .border(2.dp, LuoBiColors.StampVermilion, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "印",
                                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp),
                                color = LuoBiColors.StampVermilion,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "已落印 · $selectedStamp",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.StampVermilion,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }

    // 次日已有第一件事时的温和确认框
    conflictNextFirstTodo?.let { existingNext ->
        AlertDialog(
            onDismissRequest = { conflictNextFirstTodo = null },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("次日已有「坐下第一件事」", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    text = "${formatShortChineseDate(date.plusDays(1))}当前已设为：\n「${existingNext.title}」\n\n是否替换为新写的内容？",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        conflictNextFirstTodo = null
                        executeSaveWithSealAnimation(syncFlag = true)
                    },
                ) {
                    Text("覆盖替换", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        conflictNextFirstTodo = null
                        executeSaveWithSealAnimation(syncFlag = false)
                    },
                ) {
                    Text("保留原项，仅保存复盘", color = LuoBiColors.AccentPine)
                }
            },
        )
    }
}
